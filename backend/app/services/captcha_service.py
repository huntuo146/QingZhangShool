"""阿里云 ESA / 验证码 2.0 / Webhook 三模式可插拔人机验证与真实 IP 限流服务。"""

from __future__ import annotations

import hashlib
import hmac
import logging
import secrets
import threading
import time
from collections import deque
from datetime import datetime, timezone
from urllib.parse import quote, urlparse

import httpx
from fastapi import HTTPException, Request, status

from app.core.config import Settings

logger = logging.getLogger(__name__)


class SlidingWindowRateLimiter:
    """线程安全的内存滑动窗口限流器（按 IP / 键统计窗口内请求数）。"""

    def __init__(self) -> None:
        self._lock = threading.Lock()
        self._buckets: dict[str, deque[float]] = {}

    def check_and_record(
        self,
        key: str,
        *,
        limit: int,
        window_seconds: int,
        detail: str = "请求过于频繁，请稍后再试",
    ) -> None:
        now = time.monotonic()
        cutoff = now - float(window_seconds)
        with self._lock:
            bucket = self._buckets.get(key)
            if bucket is None:
                bucket = deque()
                self._buckets[key] = bucket
            while bucket and bucket[0] <= cutoff:
                bucket.popleft()
            if len(bucket) >= limit:
                raise HTTPException(
                    status_code=status.HTTP_429_TOO_MANY_REQUESTS,
                    detail=detail,
                )
            bucket.append(now)
            # 防止异常情况下键无限增长
            if len(self._buckets) > 4096:
                stale = [k for k, q in self._buckets.items() if not q or q[-1] <= cutoff]
                for k in stale:
                    self._buckets.pop(k, None)

    def reset(self) -> None:
        """清空全部限流桶（供单元测试隔离使用）。"""
        with self._lock:
            self._buckets.clear()

    def check(
        self,
        key: str,
        max_requests: int,
        window_seconds: int,
        detail: str = "请求过于频繁，请稍后再试",
    ) -> None:
        """兼容直接以 max_requests 命名的调用方。"""
        self.check_and_record(
            key,
            limit=max_requests,
            window_seconds=window_seconds,
            detail=detail,
        )


auth_rate_limiter = SlidingWindowRateLimiter()
email_ip_rate_limiter = SlidingWindowRateLimiter()
email_user_rate_limiter = SlidingWindowRateLimiter()


def extract_client_ip(request: Request, trust_proxy: bool = True) -> str:
    """优先从阿里云 ESA / Nginx 代理头提取真实客户端 IP。"""
    if trust_proxy:
        for header_name in ("Ali-CDN-Real-IP", "X-Real-IP"):
            value = (request.headers.get(header_name) or "").strip()
            if value:
                return value[:64]
        xff = (request.headers.get("X-Forwarded-For") or "").strip()
        if xff:
            first_hop = xff.split(",", 1)[0].strip()
            if first_hop:
                return first_hop[:64]
    client = request.client
    if client and client.host:
        return str(client.host)[:64]
    return "unknown"


def get_public_security_config(settings: Settings) -> dict[str, object]:
    """生成给客户端公开消费的安全配置（绝不包含任何密钥）。"""
    provider = (settings.captcha_provider or "none").strip().lower()
    enabled = provider in {"esa_header", "esa_ai_captcha", "aliyun_captcha", "webhook"}
    uses_aliyun_widget = provider in {"esa_ai_captcha", "aliyun_captcha"}
    scene_ids = dict(settings.aliyun_captcha_scene_ids) if uses_aliyun_widget else {}
    captcha_config: dict[str, object] = {
        "enabled": enabled,
        "provider": provider if enabled else "none",
        "scene_id": settings.aliyun_captcha_scene_id if uses_aliyun_widget else "",
        "scene_ids": scene_ids,
        "prefix": settings.aliyun_captcha_prefix if uses_aliyun_widget else "",
        "verify_url": settings.captcha_verify_page_url if enabled else "",
        "aliyun_scene_id": settings.aliyun_captcha_scene_id if uses_aliyun_widget else "",
        "aliyun_prefix": settings.aliyun_captcha_prefix if uses_aliyun_widget else "",
        "verify_page_url": settings.captcha_verify_page_url if enabled else "",
        "scenes": list(settings.captcha_scenes) if enabled else [],
    }
    return {
        "email_verification_required": True,
        "email_code_ttl_seconds": settings.email_code_ttl_seconds,
        "email_code_cooldown_seconds": settings.email_code_cooldown_seconds,
        "captcha": captcha_config,
    }


def _percent_encode(value: str) -> str:
    return quote(value, safe="-_.~")


def build_aliyun_v3_headers(
    *,
    endpoint: str,
    action: str,
    version: str,
    query_params: dict[str, str],
    access_key_id: str,
    access_key_secret: str,
    timestamp: str | None = None,
    nonce: str | None = None,
) -> tuple[str, dict[str, str]]:
    """按阿里云 OpenAPI V3 (ACS3-HMAC-SHA256) 规范构造请求 URL 与签名头。"""
    parsed = urlparse(endpoint)
    host = parsed.netloc
    raw_path = parsed.path or ""
    if not raw_path:
        canonical_uri = "/"
    elif raw_path.endswith("/"):
        canonical_uri = raw_path
    else:
        canonical_uri = f"{raw_path}/"

    sorted_items = sorted(query_params.items(), key=lambda kv: kv[0])
    canonical_query = "&".join(
        f"{_percent_encode(k)}={_percent_encode(v)}" for k, v in sorted_items
    )

    body_sha256 = hashlib.sha256(b"").hexdigest()
    acs_date = timestamp or datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
    acs_nonce = nonce or secrets.token_hex(16)

    sign_headers = {
        "host": host,
        "x-acs-action": action,
        "x-acs-content-sha256": body_sha256,
        "x-acs-date": acs_date,
        "x-acs-signature-nonce": acs_nonce,
        "x-acs-version": version,
    }
    signed_header_names = sorted(sign_headers.keys())
    canonical_headers = "".join(f"{k}:{sign_headers[k]}\n" for k in signed_header_names)
    signed_headers_str = ";".join(signed_header_names)

    canonical_request = "\n".join(
        [
            "POST",
            canonical_uri,
            canonical_query,
            canonical_headers,
            signed_headers_str,
            body_sha256,
        ]
    )
    hashed_canonical = hashlib.sha256(canonical_request.encode("utf-8")).hexdigest()
    string_to_sign = f"ACS3-HMAC-SHA256\n{hashed_canonical}"
    signature = hmac.new(
        access_key_secret.encode("utf-8"),
        string_to_sign.encode("utf-8"),
        hashlib.sha256,
    ).hexdigest()

    authorization = (
        f"ACS3-HMAC-SHA256 Credential={access_key_id},"
        f"SignedHeaders={signed_headers_str},"
        f"Signature={signature}"
    )

    request_headers = {
        "host": host,
        "x-acs-action": action,
        "x-acs-version": version,
        "x-acs-date": acs_date,
        "x-acs-signature-nonce": acs_nonce,
        "x-acs-content-sha256": body_sha256,
        "Authorization": authorization,
    }
    base_url = f"{parsed.scheme}://{parsed.netloc}" if parsed.scheme and parsed.netloc else endpoint.rstrip("/")
    url = f"{base_url}{canonical_uri}"
    if canonical_query:
        url = f"{url}?{canonical_query}"
    return url, request_headers


def _verify_esa_header(request: Request, settings: Settings) -> None:
    header_name = settings.captcha_esa_header_name or "X-ESA-Human-Verified"
    actual = (request.headers.get(header_name) or "").strip()
    expected = settings.captcha_esa_header_value.strip()

    if expected:
        ok = bool(actual) and hmac.compare_digest(
            actual.encode("utf-8"), expected.encode("utf-8")
        )
    else:
        ok = actual.lower() in {"1", "true", "passed", "ok"}

    if not ok:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="人机验证未通过，请刷新后重试",
        )


def _verify_aliyun_captcha(captcha_token: str | None, settings: Settings) -> None:
    token = (captcha_token or "").strip()
    if not token:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="请先完成人机验证",
        )

    ak = settings.aliyun_captcha_access_key_id.strip()
    sk = settings.aliyun_captcha_access_key_secret.strip()
    scene_id = settings.aliyun_captcha_scene_id.strip()
    if not ak or not sk or not scene_id:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail="阿里云人机验证服务端参数尚未配置完整",
        )

    url, headers = build_aliyun_v3_headers(
        endpoint=settings.aliyun_captcha_endpoint,
        action="VerifyIntelligentCaptcha",
        version="2023-03-05",
        query_params={
            "SceneId": scene_id,
            "CaptchaVerifyParam": token,
        },
        access_key_id=ak,
        access_key_secret=sk,
    )

    try:
        with httpx.Client(timeout=float(settings.captcha_timeout_sec), http2=False) as client:
            resp = client.post(url, headers=headers)
    except httpx.HTTPError as exc:
        logger.warning("Aliyun Captcha request error: %s", type(exc).__name__)
        raise HTTPException(
            status_code=status.HTTP_502_BAD_GATEWAY,
            detail="人机验证服务暂时不可用，请稍后重试",
        ) from None

    if resp.status_code != 200:
        logger.warning("Aliyun Captcha non-200 status=%d", resp.status_code)
        raise HTTPException(
            status_code=status.HTTP_502_BAD_GATEWAY,
            detail="人机验证服务响应异常，请稍后重试",
        )

    try:
        data = resp.json()
    except ValueError:
        raise HTTPException(
            status_code=status.HTTP_502_BAD_GATEWAY,
            detail="人机验证服务响应格式异常",
        ) from None

    result_obj = data.get("Result") if isinstance(data, dict) else None
    verified = isinstance(result_obj, dict) and result_obj.get("VerifyResult") is True
    if not verified:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="人机验证未通过，请刷新后重试",
        )


def _verify_webhook(
    scene: str,
    captcha_token: str | None,
    client_ip: str,
    settings: Settings,
) -> None:
    token = (captcha_token or "").strip()
    if not token:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="请先完成人机验证",
        )

    webhook_url = settings.captcha_webhook_url.strip()
    if not webhook_url:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail="人机验证 Webhook 地址尚未配置",
        )

    headers = {"Content-Type": "application/json"}
    if settings.captcha_webhook_secret.strip():
        headers["X-Captcha-Secret"] = settings.captcha_webhook_secret.strip()

    try:
        with httpx.Client(timeout=float(settings.captcha_timeout_sec), http2=False) as client:
            resp = client.post(
                webhook_url,
                headers=headers,
                json={"token": token, "scene": scene, "client_ip": client_ip},
            )
    except httpx.HTTPError as exc:
        logger.warning("Captcha webhook error: %s", type(exc).__name__)
        raise HTTPException(
            status_code=status.HTTP_502_BAD_GATEWAY,
            detail="人机验证服务暂时不可用，请稍后重试",
        ) from None

    if resp.status_code != 200:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="人机验证未通过，请刷新后重试",
        )

    try:
        body = resp.json()
    except ValueError:
        body = {}

    if not isinstance(body, dict) or body.get("success") is not True:
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="人机验证未通过，请刷新后重试",
        )


def verify_captcha(
    scene: str,
    captcha_token: str | None,
    request: Request,
    settings: Settings,
) -> None:
    """按配置执行可插拔人机验证；默认 none 直接放行。"""
    provider = (settings.captcha_provider or "none").strip().lower()
    if provider == "none":
        return
    if scene.lower() not in settings.captcha_scenes:
        return

    client_ip = extract_client_ip(request, trust_proxy=settings.trust_proxy_headers)
    if provider == "esa_ai_captcha":
        # 阿里云 ESA 边缘 http_captcha 模块在回源前完成验签，配合 Nginx X-Origin-Token 防穿透；
        # 后端额外做票据存在性与最小长度兜底校验，避免绕过或规则误关时裸奔放行。
        if settings.captcha_esa_require_verify_param:
            query_param = (request.query_params.get("captcha_verify_param") or "").strip()
            body_param = (captcha_token or "").strip()
            effective_param = query_param or body_param
            if len(effective_param) < 8:
                raise HTTPException(
                    status_code=status.HTTP_403_FORBIDDEN,
                    detail="请先完成人机安全验证后再试",
                )
        return
    if provider == "esa_header":
        _verify_esa_header(request, settings)
    elif provider == "aliyun_captcha":
        _verify_aliyun_captcha(captcha_token, settings)
    elif provider == "webhook":
        _verify_webhook(scene, captcha_token, client_ip, settings)
    else:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail=f"不支持的人机验证模式：{provider}",
        )
