"""Resend 邮箱验证（注册/绑邮箱/改密/忘记密码/邮箱登录）与 ESA 人机验证三模式全覆盖单测。"""

from __future__ import annotations

from datetime import timedelta

import httpx
import pytest
from fastapi import HTTPException
from fastapi.testclient import TestClient
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.core.security import create_access_token, hash_password
from app.db.models import EmailVerificationCode, User, utc_now
from app.services import captcha_service, email_service
from app.services.verification_service import (
    hash_code,
    mask_email,
    normalize_email,
    verify_code_hash,
)
from tests.conftest import issue_test_email_code, register_user_with_email


def test_security_config_default_and_enabled_modes(
    client: TestClient, monkeypatch: pytest.MonkeyPatch
) -> None:
    resp = client.get("/api/v1/auth/security-config")
    assert resp.status_code == 200
    body = resp.json()
    assert body["email_verification_required"] is True
    assert body["captcha"]["enabled"] is False
    assert body["captcha"]["provider"] == "none"

    monkeypatch.setenv("CAPTCHA_PROVIDER", "aliyun_captcha")
    monkeypatch.setenv("ALIYUN_CAPTCHA_SCENE_ID", "scene-123")
    monkeypatch.setenv("ALIYUN_CAPTCHA_PREFIX", "prefix-abc")
    monkeypatch.setenv("CAPTCHA_VERIFY_PAGE_URL", "https://example.com/verify.html")
    enabled_resp = client.get("/api/v1/auth/security-config")
    assert enabled_resp.status_code == 200
    cap = enabled_resp.json()["captcha"]
    assert cap["enabled"] is True
    assert cap["provider"] == "aliyun_captcha"
    assert cap["scene_id"] == "scene-123"
    assert cap["prefix"] == "prefix-abc"
    assert cap["verify_url"] == "https://example.com/verify.html"
    assert "login" in cap["scenes"]


def test_esa_ai_captcha_scene_ids_and_static_assets(
    client: TestClient, monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setenv("CAPTCHA_PROVIDER", "esa_ai_captcha")
    monkeypatch.setenv("ALIYUN_CAPTCHA_PREFIX", "esa-demo-prefix")
    monkeypatch.setenv(
        "ALIYUN_CAPTCHA_SCENE_IDS",
        "send_code:scene_send_demo,register:scene_reg_demo,login:scene_login_demo,reset_password:scene_reset_demo",
    )
    monkeypatch.setenv("CAPTCHA_VERIFY_PAGE_URL", "https://example.com/static/captcha.html")

    cfg = client.get("/api/v1/auth/security-config")
    assert cfg.status_code == 200
    cap = cfg.json()["captcha"]
    assert cap["enabled"] is True
    assert cap["provider"] == "esa_ai_captcha"
    assert cap["prefix"] == "esa-demo-prefix"
    assert cap["scene_ids"]["send_code"] == "scene_send_demo"
    assert cap["scene_ids"]["register"] == "scene_reg_demo"
    assert cap["scene_ids"]["login"] == "scene_login_demo"
    assert cap["scene_ids"]["reset_password"] == "scene_reset_demo"

    # 静态托管的真实 App Logo、方案 A 验证页与登录注册页均可正常访问
    logo = client.get("/static/brand-logo.png")
    assert logo.status_code == 200
    assert logo.content[:4] == b"\x89PNG"

    cap_page = client.get("/static/captcha.html")
    assert cap_page.status_code == 200
    assert "AliyunCaptcha.js" in cap_page.text

    auth_page = client.get("/static/auth-portal.html")
    assert auth_page.status_code == 200
    assert "/api/v1/auth/security-config" in auth_page.text

    # esa_ai_captcha 后端兜底：缺票据直接 403，带有效 captcha_verify_param 放行
    blocked = client.post(
        "/api/v1/auth/email-code/send",
        json={"purpose": "register", "email": "guard_esa@example.edu.cn"},
    )
    assert blocked.status_code == 403

    allowed = client.post(
        "/api/v1/auth/email-code/send?captcha_verify_param=esa-valid-ticket-123456",
        json={"purpose": "register", "email": "guard_esa@example.edu.cn"},
    )
    assert allowed.status_code == 200


def test_email_user_rate_limit_and_global_hourly_circuit_breaker(
    client: TestClient, auth_headers: dict[str, str], monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setenv("EMAIL_CODE_COOLDOWN_SECONDS", "0")
    monkeypatch.setenv("EMAIL_CODE_USER_MAX_REQUESTS", "2")
    captcha_service.email_user_rate_limiter.reset()

    for idx in range(2):
        ok = client.post(
            "/api/v1/auth/email-code/send",
            headers=auth_headers,
            json={"purpose": "bind_email", "email": f"u{idx}@example.edu.cn"},
        )
        assert ok.status_code == 200, ok.text

    user_limited = client.post(
        "/api/v1/auth/email-code/send",
        headers=auth_headers,
        json={"purpose": "bind_email", "email": "u3@example.edu.cn"},
    )
    assert user_limited.status_code == 429

    # 全局每小时发信熔断保护（防止分布式刷爆 Resend 免费额度）
    monkeypatch.setenv("EMAIL_CODE_GLOBAL_HOURLY_LIMIT", "2")
    global_limited = client.post(
        "/api/v1/auth/email-code/send",
        json={"purpose": "register", "email": "fresh_other@example.edu.cn"},
    )
    assert global_limited.status_code == 429
    assert "过多" in global_limited.json()["detail"]


def test_resend_provider_missing_key_returns_503_without_locking_cooldown(
    client: TestClient, monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setenv("EMAIL_PROVIDER", "resend")
    monkeypatch.setenv("RESEND_API_KEY", "")

    resp = client.post(
        "/api/v1/auth/email-code/send",
        json={"purpose": "register", "email": "nokey@example.edu.cn"},
    )
    assert resp.status_code == 503
    assert "RESEND_API_KEY" in resp.json()["detail"]

    # 发信失败不落库冷却，切回 console 后可立即重试
    monkeypatch.setenv("EMAIL_PROVIDER", "console")
    ok = client.post(
        "/api/v1/auth/email-code/send",
        json={"purpose": "register", "email": "nokey@example.edu.cn"},
    )
    assert ok.status_code == 200


def test_resend_http_delivery_supports_custom_base_url_proxy_and_retry(
    client: TestClient, monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setenv("EMAIL_PROVIDER", "resend")
    monkeypatch.setenv("RESEND_API_KEY", "re_secret_never_leak_999")
    monkeypatch.setenv("RESEND_FROM_EMAIL", "轻账校园 <noreply@example.edu.cn>")
    monkeypatch.setenv("RESEND_API_BASE_URL", "https://resend-proxy.example.cn/v1/")
    monkeypatch.setenv("RESEND_HTTP_PROXY", "http://127.0.0.1:7890")
    monkeypatch.setenv("RESEND_MAX_RETRIES", "2")

    captured: list[dict[str, object]] = []
    call_count = {"n": 0}

    class FakeHttpxClient:
        def __init__(self, *, timeout, proxy=None, http2=False):
            captured.append({"proxy": proxy, "http2": http2})

        def __enter__(self):
            return self

        def __exit__(self, exc_type, exc, tb):
            return False

        def post(self, url, headers=None, json=None):
            call_count["n"] += 1
            captured.append({"url": url, "headers": headers, "json": json})
            if call_count["n"] == 1:
                raise httpx.ConnectTimeout("simulated cross-border tls timeout")
            return httpx.Response(status_code=200, json={"id": "email_123"})

    monkeypatch.setattr(email_service.httpx, "Client", FakeHttpxClient)
    monkeypatch.setattr(email_service.time, "sleep", lambda _sec: None)

    resp = client.post(
        "/api/v1/auth/email-code/send",
        json={"purpose": "register", "email": "student@example.edu.cn"},
    )
    assert resp.status_code == 200, resp.text
    assert call_count["n"] == 2
    assert captured[0]["proxy"] == "http://127.0.0.1:7890"
    assert captured[0]["http2"] is False
    assert captured[1]["url"] == "https://resend-proxy.example.cn/v1/emails"
    assert captured[1]["headers"]["Authorization"] == "Bearer re_secret_never_leak_999"
    assert captured[1]["json"]["to"] == ["student@example.edu.cn"]
    assert "cid:campus-ledger-brand-logo" in captured[1]["json"]["html"]
    attachments = captured[1]["json"].get("attachments") or []
    assert len(attachments) == 1
    assert attachments[0]["content_id"] == "campus-ledger-brand-logo"
    assert attachments[0]["content_type"] == "image/png"
    assert len(attachments[0]["content"]) > 100
    assert "垃圾箱" in resp.json()["message"]


def test_email_code_cooldown_expiry_max_attempts_and_replay_protection(
    client: TestClient, db_session: Session, monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setenv("EMAIL_CODE_COOLDOWN_SECONDS", "60")
    monkeypatch.setenv("EMAIL_CODE_MAX_ATTEMPTS", "3")

    code = issue_test_email_code(
        client, purpose="register", email="guard@example.edu.cn"
    )

    # 60 秒内重复发送返回 429
    too_fast = client.post(
        "/api/v1/auth/email-code/send",
        json={"purpose": "register", "email": "guard@example.edu.cn"},
    )
    assert too_fast.status_code == 429

    # 连续输错 3 次即作废
    for idx in range(3):
        bad = client.post(
            "/api/v1/auth/register",
            json={
                "username": "guarduser",
                "password": "password123",
                "email": "guard@example.edu.cn",
                "email_code": "000000" if code != "000000" else "999999",
            },
        )
        assert bad.status_code == 400, (idx, bad.text)

    # 即使之后输入原本正确的验证码也已经锁定作废
    locked = client.post(
        "/api/v1/auth/register",
        json={
            "username": "guarduser",
            "password": "password123",
            "email": "guard@example.edu.cn",
            "email_code": code,
        },
    )
    assert locked.status_code == 400

    # 测试过期验证码被拒
    monkeypatch.setenv("EMAIL_CODE_COOLDOWN_SECONDS", "5")
    record = db_session.scalar(
        select(EmailVerificationCode).where(
            EmailVerificationCode.email == "guard@example.edu.cn"
        )
    )
    assert record is not None
    record.created_at = utc_now() - timedelta(minutes=2)
    db_session.commit()

    code2 = issue_test_email_code(
        client, purpose="register", email="guard@example.edu.cn"
    )
    latest = db_session.scalar(
        select(EmailVerificationCode)
        .where(
            EmailVerificationCode.email == "guard@example.edu.cn",
            EmailVerificationCode.used_at.is_(None),
        )
        .order_by(EmailVerificationCode.id.desc())
    )
    assert latest is not None
    latest.expires_at = utc_now() - timedelta(seconds=1)
    latest.created_at = utc_now() - timedelta(minutes=2)
    db_session.commit()

    expired = client.post(
        "/api/v1/auth/register",
        json={
            "username": "guarduser",
            "password": "password123",
            "email": "guard@example.edu.cn",
            "email_code": code2,
        },
    )
    assert expired.status_code == 400
    assert "过期" in expired.json()["detail"]


def test_legacy_user_must_bind_email_before_change_password_and_can_reset_password(
    client: TestClient, db_session: Session
) -> None:
    # 模拟线上 3 个未绑定邮箱的历史老账号
    legacy_user = User(
        username="legacy_old",
        email=None,
        email_verified=False,
        password_hash=hash_password("oldpass123"),
    )
    db_session.add(legacy_user)
    db_session.commit()
    db_session.refresh(legacy_user)

    token = create_access_token(legacy_user.id, legacy_user.username)
    headers = {"Authorization": f"Bearer {token}"}

    # 1) 未绑邮箱时无法发改密验证码，也无法直接改密码
    send_denied = client.post(
        "/api/v1/auth/email-code/send",
        headers=headers,
        json={"purpose": "change_password"},
    )
    assert send_denied.status_code == 400
    assert "绑定验证邮箱" in send_denied.json()["detail"]

    change_denied = client.post(
        "/api/v1/auth/change-password",
        headers=headers,
        json={
            "old_password": "oldpass123",
            "new_password": "newpass123",
            "email_code": "123456",
        },
    )
    assert change_denied.status_code == 400

    # 2) 老账号绑定验证邮箱
    bind_code = issue_test_email_code(
        client,
        purpose="bind_email",
        email="legacy@example.edu.cn",
        headers=headers,
    )
    bound = client.post(
        "/api/v1/auth/bind-email",
        headers=headers,
        json={
            "email": "legacy@example.edu.cn",
            "email_code": bind_code,
            "password": "oldpass123",
        },
    )
    assert bound.status_code == 200, bound.text
    assert bound.json()["email"] == "legacy@example.edu.cn"
    assert bound.json()["email_verified"] is True

    # 3) 绑定后即可通过邮箱验证码修改密码
    change_code = issue_test_email_code(
        client, purpose="change_password", headers=headers
    )
    changed = client.post(
        "/api/v1/auth/change-password",
        headers=headers,
        json={
            "old_password": "oldpass123",
            "new_password": "midpass123",
            "email_code": change_code,
        },
    )
    assert changed.status_code == 200, changed.text

    # 4) 忘记密码：通过邮箱验证码重置密码并用邮箱登录
    reset_code = issue_test_email_code(
        client, purpose="reset_password", email="legacy@example.edu.cn"
    )
    reset_resp = client.post(
        "/api/v1/auth/reset-password",
        json={
            "email": "legacy@example.edu.cn",
            "email_code": reset_code,
            "new_password": "finalpass123",
        },
    )
    assert reset_resp.status_code == 200, reset_resp.text

    login_resp = client.post(
        "/api/v1/auth/login",
        json={"username": "legacy@example.edu.cn", "password": "finalpass123"},
    )
    assert login_resp.status_code == 200
    assert login_resp.json()["user"]["username"] == "legacy_old"


def test_esa_header_captcha_mode_and_ip_rate_limit(
    client: TestClient, monkeypatch: pytest.MonkeyPatch
) -> None:
    assert (
        register_user_with_email(
            client, username="capuser", password="password123", email="cap@example.edu.cn"
        ).status_code
        == 201
    )

    monkeypatch.setenv("CAPTCHA_PROVIDER", "esa_header")
    monkeypatch.setenv("CAPTCHA_ESA_HEADER_NAME", "X-ESA-Human-Verified")
    monkeypatch.setenv("CAPTCHA_ESA_HEADER_VALUE", "esa-pass-token-888")

    # 缺失 ESA 头被拦 403
    blocked = client.post(
        "/api/v1/auth/login",
        json={"username": "capuser", "password": "password123"},
    )
    assert blocked.status_code == 403

    # 携带正确 ESA 头放行
    ok = client.post(
        "/api/v1/auth/login",
        headers={"X-ESA-Human-Verified": "esa-pass-token-888"},
        json={"username": "capuser", "password": "password123"},
    )
    assert ok.status_code == 200

    # 验证真实客户端 IP 限流（Ali-CDN-Real-IP 优先）
    monkeypatch.setenv("CAPTCHA_PROVIDER", "none")
    monkeypatch.setenv("AUTH_IP_MAX_ATTEMPTS", "2")
    captcha_service.auth_rate_limiter.reset()
    for _ in range(2):
        r = client.post(
            "/api/v1/auth/login",
            headers={"Ali-CDN-Real-IP": "1.2.3.4"},
            json={"username": "capuser", "password": "password123"},
        )
        assert r.status_code == 200
    limited = client.post(
        "/api/v1/auth/login",
        headers={"Ali-CDN-Real-IP": "1.2.3.4"},
        json={"username": "capuser", "password": "password123"},
    )
    assert limited.status_code == 429


def test_aliyun_captcha_v3_signature_and_webhook_modes(
    client: TestClient, monkeypatch: pytest.MonkeyPatch
) -> None:
    assert (
        register_user_with_email(
            client, username="aliuser", password="password123", email="ali@example.edu.cn"
        ).status_code
        == 201
    )

    # 1) 阿里云验证码 2.0 模式
    monkeypatch.setenv("CAPTCHA_PROVIDER", "aliyun_captcha")
    monkeypatch.setenv("ALIYUN_CAPTCHA_ACCESS_KEY_ID", "ak_test")
    monkeypatch.setenv("ALIYUN_CAPTCHA_ACCESS_KEY_SECRET", "sk_test")
    monkeypatch.setenv("ALIYUN_CAPTCHA_SCENE_ID", "scene_999")

    missing = client.post(
        "/api/v1/auth/login",
        json={"username": "aliuser", "password": "password123"},
    )
    assert missing.status_code == 400

    seen_calls: list[dict[str, object]] = []

    class FakeCaptchaClient:
        def __init__(self, *args, **kwargs):
            pass

        def __enter__(self):
            return self

        def __exit__(self, exc_type, exc, tb):
            return False

        def post(self, url, headers=None, content=None, json=None):
            seen_calls.append({"url": url, "headers": headers, "json": json})
            if "CaptchaVerifyParam=valid-param" in url:
                return httpx.Response(
                    200, json={"Success": True, "Result": {"VerifyResult": True}}
                )
            if json and json.get("token") == "hook-ok":
                return httpx.Response(200, json={"success": True})
            return httpx.Response(
                200, json={"Success": True, "Result": {"VerifyResult": False}, "success": False}
            )

    monkeypatch.setattr(captcha_service.httpx, "Client", FakeCaptchaClient)

    ok_aliyun = client.post(
        "/api/v1/auth/login",
        json={
            "username": "aliuser",
            "password": "password123",
            "captcha_token": "valid-param",
        },
    )
    assert ok_aliyun.status_code == 200, ok_aliyun.text
    assert seen_calls[0]["headers"]["x-acs-action"] == "VerifyIntelligentCaptcha"
    assert seen_calls[0]["headers"]["Authorization"].startswith("ACS3-HMAC-SHA256 ")

    bad_aliyun = client.post(
        "/api/v1/auth/login",
        json={
            "username": "aliuser",
            "password": "password123",
            "captcha_token": "bad-param",
        },
    )
    assert bad_aliyun.status_code == 403

    # 2) Webhook 模式
    monkeypatch.setenv("CAPTCHA_PROVIDER", "webhook")
    monkeypatch.setenv("CAPTCHA_WEBHOOK_URL", "https://edge.example.cn/verify-human")
    monkeypatch.setenv("CAPTCHA_WEBHOOK_SECRET", "hook-secret")

    ok_hook = client.post(
        "/api/v1/auth/login",
        headers={"X-Real-IP": "9.8.7.6"},
        json={
            "username": "aliuser",
            "password": "password123",
            "captcha_token": "hook-ok",
        },
    )
    assert ok_hook.status_code == 200
    assert seen_calls[-1]["headers"]["X-Captcha-Secret"] == "hook-secret"
    assert seen_calls[-1]["json"]["client_ip"] == "9.8.7.6"

    bad_hook = client.post(
        "/api/v1/auth/login",
        json={
            "username": "aliuser",
            "password": "password123",
            "captcha_token": "hook-bad",
        },
    )
    assert bad_hook.status_code == 403


def test_resend_5xx_retries_exponentially_then_succeeds_without_leaking_key(
    client: TestClient, monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setenv("EMAIL_PROVIDER", "resend")
    monkeypatch.setenv("RESEND_API_KEY", "re_secret_5xx_999")
    monkeypatch.setenv("RESEND_API_BASE_URL", "https://edge.example.cn/resend")
    monkeypatch.setenv("RESEND_MAX_RETRIES", "2")

    state = {"calls": 0}
    sleeps: list[float] = []

    class FakeHttpxClient:
        def __init__(self, *, timeout, proxy=None, http2=False):
            pass

        def __enter__(self):
            return self

        def __exit__(self, exc_type, exc, tb):
            return False

        def post(self, url, headers=None, json=None):
            state["calls"] += 1
            if state["calls"] < 3:
                return httpx.Response(503, json={"message": "service unavailable"})
            return httpx.Response(200, json={"id": "email_retry_ok"})

    monkeypatch.setattr(email_service.httpx, "Client", FakeHttpxClient)
    monkeypatch.setattr(email_service.time, "sleep", lambda sec: sleeps.append(sec))

    resp = client.post(
        "/api/v1/auth/email-code/send",
        json={"purpose": "register", "email": "retry5xx@example.edu.cn"},
    )
    assert resp.status_code == 200, resp.text
    assert state["calls"] == 3
    assert sleeps == [0.4, 0.8]
    assert "re_secret_5xx_999" not in resp.text


def test_resend_4xx_fails_without_retry_and_never_leaks_key(
    client: TestClient, monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setenv("EMAIL_PROVIDER", "resend")
    monkeypatch.setenv("RESEND_API_KEY", "re_secret_4xx_888")
    monkeypatch.setenv("RESEND_MAX_RETRIES", "2")
    state = {"calls": 0}

    class FakeHttpxClient:
        def __init__(self, *, timeout, proxy=None, http2=False):
            pass

        def __enter__(self):
            return self

        def __exit__(self, exc_type, exc, tb):
            return False

        def post(self, url, headers=None, json=None):
            state["calls"] += 1
            return httpx.Response(401, json={"message": "invalid api key"})

    monkeypatch.setattr(email_service.httpx, "Client", FakeHttpxClient)
    resp = client.post(
        "/api/v1/auth/email-code/send",
        json={"purpose": "register", "email": "badrequest@example.edu.cn"},
    )
    assert resp.status_code == 502
    assert state["calls"] == 1
    assert "re_secret_4xx_888" not in resp.text


def test_email_code_single_use_prevents_replay(
    client: TestClient,
) -> None:
    assert (
        register_user_with_email(
            client,
            username="replayuser",
            password="oldpass123",
            email="replay@example.edu.cn",
        ).status_code
        == 201
    )
    reset_code = issue_test_email_code(
        client, purpose="reset_password", email="replay@example.edu.cn"
    )
    first = client.post(
        "/api/v1/auth/reset-password",
        json={
            "email": "replay@example.edu.cn",
            "email_code": reset_code,
            "new_password": "newpass456",
        },
    )
    assert first.status_code == 200, first.text

    replay = client.post(
        "/api/v1/auth/reset-password",
        json={
            "email": "replay@example.edu.cn",
            "email_code": reset_code,
            "new_password": "anotherpass789",
        },
    )
    assert replay.status_code == 400


def test_client_cannot_choose_captcha_scene_to_bypass(
    client: TestClient, monkeypatch: pytest.MonkeyPatch
) -> None:
    monkeypatch.setenv("CAPTCHA_PROVIDER", "esa_header")
    monkeypatch.setenv("CAPTCHA_ESA_HEADER_VALUE", "edge-only-value")

    resp = client.post(
        "/api/v1/auth/email-code/send",
        json={
            "purpose": "register",
            "email": "scene-bypass@example.edu.cn",
            "captcha_scene": "not-configured-scene",
        },
    )
    assert resp.status_code == 403
    assert resp.json()["detail"] == "人机验证未通过，请刷新后重试"


def test_email_normalize_mask_and_code_hash_contract() -> None:
    assert normalize_email("  Alice@Example.EDU.cn ") == "alice@example.edu.cn"
    assert mask_email("ab@qq.com") == "ab***@qq.com"
    for invalid in ("", "not-an-email", "a@b", "a..b@example.com", ".a@example.com"):
        with pytest.raises(HTTPException):
            normalize_email(invalid)

    salt = "00112233445566778899aabbccddeeff"
    hashed = hash_code("123456", salt)
    assert hashed.startswith(f"{salt}$")
    assert verify_code_hash("123456", hashed) is True
    assert verify_code_hash("123457", hashed) is False
