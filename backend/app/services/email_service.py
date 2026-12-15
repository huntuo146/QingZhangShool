"""Resend 邮件发送服务（适配国内 ECS 网络环境：支持边缘反代、代理与重试）。"""

from __future__ import annotations

import logging
import time
from dataclasses import dataclass

import httpx

from app.core.config import Settings

logger = logging.getLogger(__name__)


class EmailConfigError(RuntimeError):
    """服务端邮件凭据未配置或配置无效。"""


class EmailDeliveryError(RuntimeError):
    """邮件上游发送失败（已脱敏，绝不暴露 API Key）。"""


@dataclass(slots=True)
class ConsoleEmailRecord:
    """开发 / 测试模式下记录的邮件快照。"""

    to_email: str
    purpose: str
    code: str
    subject: str
    sent_at: float

    def __getitem__(self, key: str) -> object:
        """兼容把测试缓冲区记录当字典读取的写法。"""
        if key == "to":
            return self.to_email
        return getattr(self, key)


# 仅供 EMAIL_PROVIDER=console 开发或 pytest 验证使用
_CONSOLE_EMAIL_OUTBOX: list[ConsoleEmailRecord] = []
# 兼容测试直接检查最新发码缓冲区的别名
_LAST_CONSOLE_EMAILS = _CONSOLE_EMAIL_OUTBOX

_PURPOSE_LABELS: dict[str, tuple[str, str]] = {
    "register": ("注册轻账校园账号", "你正在注册轻账校园新账号"),
    "change_password": ("修改登录密码", "你正在修改轻账校园账号的登录密码"),
    "bind_email": ("绑定验证邮箱", "你正在为轻账校园账号绑定验证邮箱"),
    "reset_password": ("重置登录密码", "你正在通过邮箱验证码重置轻账校园登录密码"),
}


def clear_console_email_outbox() -> None:
    """清空 console 邮件测试缓冲区。"""
    _CONSOLE_EMAIL_OUTBOX.clear()


def get_console_email_outbox() -> list[ConsoleEmailRecord]:
    """返回 console 模式下发出的邮件记录列表副本。"""
    return list(_CONSOLE_EMAIL_OUTBOX)


def get_last_console_email() -> ConsoleEmailRecord | None:
    """返回 console 模式下最近一封邮件记录。"""
    if not _CONSOLE_EMAIL_OUTBOX:
        return None
    return _CONSOLE_EMAIL_OUTBOX[-1]


def get_latest_console_code(to_email: str, purpose: str | None = None) -> str | None:
    """读取最近一次发往指定邮箱的验证码（仅用于 console 开发/测试模式）。"""
    normalized = to_email.strip().lower()
    for record in reversed(_CONSOLE_EMAIL_OUTBOX):
        if record.to_email == normalized and (purpose is None or record.purpose == purpose):
            return record.code
    return None


def _render_email_content(code: str, purpose: str, ttl_seconds: int) -> tuple[str, str, str]:
    """构造简洁克制的 HTML 与纯文本邮件正文。"""
    action_title, action_desc = _PURPOSE_LABELS.get(
        purpose, ("账号安全验证", "你正在进行轻账校园账号安全验证")
    )
    ttl_minutes = max(1, ttl_seconds // 60)
    subject = f"【轻账校园】{action_title}验证码：{code}"
    text = (
        f"轻账校园安全验证\n\n"
        f"{action_desc}，本次验证码为：{code}\n"
        f"验证码 {ttl_minutes} 分钟内有效，请勿泄露给他人。\n"
        f"如果这不是你的操作，请直接忽略此邮件。"
    )
    html = f"""<!doctype html>
<html lang="zh-CN">
<body style="margin:0;padding:24px;background:#F4F1EA;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,'PingFang SC','Microsoft YaHei',sans-serif;color:#14171C;">
  <div style="max-width:480px;margin:0 auto;background:#FBFAF7;border:1px solid #E7E0D2;border-radius:16px;padding:28px 24px;">
    <div style="font-size:13px;color:#5B6270;margin-bottom:8px;">轻账校园 · CampusLedger</div>
    <h1 style="margin:0 0 12px;font-size:20px;font-weight:600;color:#14171C;">{action_title}</h1>
    <p style="margin:0 0 20px;font-size:14px;line-height:1.6;color:#5B6270;">{action_desc}，请在客户端输入以下 6 位数字验证码：</p>
    <div style="background:#F1F4F6;border:1px solid #D7E2EA;border-radius:12px;padding:16px;text-align:center;margin-bottom:20px;">
      <span style="font-family:ui-monospace,SFMono-Regular,Menlo,Consolas,monospace;font-size:30px;font-weight:700;letter-spacing:8px;color:#2F5D7C;">{code}</span>
    </div>
    <p style="margin:0 0 8px;font-size:13px;line-height:1.6;color:#5B6270;">验证码将在 <strong>{ttl_minutes} 分钟</strong> 后失效，且仅限使用一次，请勿转发给他人。</p>
    <p style="margin:0;font-size:12px;line-height:1.5;color:#8A909C;">如果这不是你本人的操作，请直接忽略本邮件，你的账号不会发生变更。</p>
  </div>
</body>
</html>"""
    return subject, text, html


def send_verification_email(
    to_email: str,
    code: str,
    purpose: str,
    settings: Settings,
) -> None:
    """发送邮箱验证码；支持 console 模式与 Resend REST API（含国内网络代理/反代/重试）。"""
    normalized_to = to_email.strip().lower()
    subject, text_body, html_body = _render_email_content(
        code=code,
        purpose=purpose,
        ttl_seconds=settings.email_code_ttl_seconds,
    )

    provider = (settings.email_provider or "resend").strip().lower()
    if provider == "console":
        _CONSOLE_EMAIL_OUTBOX.append(
            ConsoleEmailRecord(
                to_email=normalized_to,
                purpose=purpose,
                code=code,
                subject=subject,
                sent_at=time.time(),
            )
        )
        # 限制内存缓冲区大小，避免长时间调试内存增长
        if len(_CONSOLE_EMAIL_OUTBOX) > 100:
            del _CONSOLE_EMAIL_OUTBOX[:-50]
        logger.info("[Email:console] to=%s purpose=%s sent", normalized_to, purpose)
        return

    if provider != "resend":
        raise EmailConfigError(f"不支持的邮件服务商配置：{provider}")

    api_key = (settings.resend_api_key or "").strip()
    if not api_key:
        raise EmailConfigError("邮件服务尚未配置 RESEND_API_KEY，请联系管理员")

    from_email = (settings.resend_from_email or "").strip()
    if not from_email:
        raise EmailConfigError("邮件服务尚未配置 RESEND_FROM_EMAIL，请联系管理员")

    base_url = (settings.resend_api_base_url or "https://api.resend.com").strip().rstrip("/")
    endpoint = f"{base_url}/emails"
    payload = {
        "from": from_email,
        "to": [normalized_to],
        "subject": subject,
        "html": html_body,
        "text": text_body,
    }
    headers = {
        "Authorization": f"Bearer {api_key}",
        "Content-Type": "application/json",
        "User-Agent": "CampusLedger-API/3.0",
    }

    timeout = httpx.Timeout(
        connect=10.0,
        read=float(settings.resend_timeout_sec),
        write=10.0,
        pool=5.0,
    )
    proxy = settings.resend_http_proxy.strip() or None
    max_attempts = max(1, settings.resend_max_retries + 1)

    last_error_reason = "邮件服务连接超时，请稍后重试"
    with httpx.Client(timeout=timeout, proxy=proxy, http2=False) as client:
        for attempt in range(max_attempts):
            try:
                response = client.post(endpoint, headers=headers, json=payload)
            except httpx.TimeoutException:
                last_error_reason = "邮件服务连接超时，请稍后重试"
                logger.warning(
                    "Resend timeout (attempt %d/%d, base=%s)",
                    attempt + 1,
                    max_attempts,
                    base_url,
                )
                if attempt + 1 < max_attempts:
                    time.sleep(0.4 * (2**attempt))
                    continue
                raise EmailDeliveryError(last_error_reason) from None
            except httpx.HTTPError as exc:
                last_error_reason = "邮件服务网络异常，请稍后重试"
                logger.warning(
                    "Resend transport error (attempt %d/%d, type=%s)",
                    attempt + 1,
                    max_attempts,
                    type(exc).__name__,
                )
                if attempt + 1 < max_attempts:
                    time.sleep(0.4 * (2**attempt))
                    continue
                raise EmailDeliveryError(last_error_reason) from None

            if 200 <= response.status_code < 300:
                return

            # 429 或 5xx 属于可重试瞬时错误
            if response.status_code == 429 or response.status_code >= 500:
                last_error_reason = "邮件服务暂时繁忙，请稍后再试"
                logger.warning(
                    "Resend retryable status=%d (attempt %d/%d)",
                    response.status_code,
                    attempt + 1,
                    max_attempts,
                )
                if attempt + 1 < max_attempts:
                    time.sleep(0.4 * (2**attempt))
                    continue
                raise EmailDeliveryError(last_error_reason)

            # 4xx 业务/配置错：直接按投递失败处理，记录脱敏摘要，绝不把 API Key 写入日志或响应
            logger.error("Resend rejected request status=%d", response.status_code)
            if response.status_code in (401, 403):
                raise EmailDeliveryError("邮件服务凭据或发信域名未通过 Resend 验证，请联系管理员")
            if response.status_code == 422:
                raise EmailDeliveryError("收件邮箱格式不被邮件服务接受，请检查邮箱地址")
            raise EmailDeliveryError("验证码邮件发送失败，请稍后重试")

    raise EmailDeliveryError(last_error_reason)
