"""Resend 邮件发送服务（适配国内 ECS 网络环境：支持边缘反代、代理与重试）。"""

from __future__ import annotations

import base64
import logging
import time
from dataclasses import dataclass
from functools import lru_cache
from pathlib import Path

import httpx

from app.core.config import Settings

logger = logging.getLogger(__name__)
_INLINE_LOGO_CID = "campus-ledger-brand-logo"
_STATIC_BRAND_LOGO_PATH = Path(__file__).resolve().parents[1] / "static" / "brand-logo.png"


@lru_cache(maxsize=1)
def _load_inline_brand_logo_base64() -> str | None:
    """读取本地 App Logo 并转为 Base64，供 Resend 通过 MIME CID 内联嵌入，避免 Gmail 代理拦图。"""
    try:
        if _STATIC_BRAND_LOGO_PATH.is_file():
            raw = _STATIC_BRAND_LOGO_PATH.read_bytes()
            if raw:
                return base64.b64encode(raw).decode("ascii")
    except OSError:
        logger.warning("读取内联邮件 Logo 失败：%s", _STATIC_BRAND_LOGO_PATH)
    return None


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

_PURPOSE_COPY: dict[str, tuple[str, str, str, str]] = {
    "register": (
        "注册账号",
        "验证你的邮箱以完成注册",
        "你正在使用 {email} 注册轻账校园新账号。请在 App 中输入以下 6 位数字验证码：",
        "如果你没有在轻账校园发起注册，直接忽略这封邮件即可，不会创建任何账号。",
    ),
    "change_password": (
        "修改登录密码",
        "确认修改你的登录密码",
        "你的轻账校园账号正在修改登录密码。为确认是本人操作，请在设置页输入以下验证码：",
        "若非本人操作，说明你的当前密码可能已泄露，建议尽快登录并重新修改密码。",
    ),
    "bind_email": (
        "绑定验证邮箱",
        "确认绑定你的验证邮箱",
        "你正在将 {email} 绑定为轻账校园的安全验证邮箱，用于后续改密与找回账号：",
        "如果这不是你发起的操作，请直接忽略此邮件，你的邮箱不会被绑定。",
    ),
    "reset_password": (
        "重置登录密码",
        "重置你的登录密码",
        "我们收到了你的密码重置请求。请在登录页输入以下 6 位数字验证码以设置新密码：",
        "若非本人发起重置，请忽略此邮件，你的原密码将继续保持有效。",
    ),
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


def _render_email_content(
    to_email: str,
    code: str,
    purpose: str,
    ttl_seconds: int,
    logo_url: str,
) -> tuple[str, str, str]:
    """构造方案 A「极简账纸」纯 Table 邮件 HTML 与纯文本正文（沿用 App Logo 与 2.0 语义色）。"""
    action_name, heading, lead_tpl, footnote = _PURPOSE_COPY.get(
        purpose,
        (
            "账号安全验证",
            "完成你的账号安全验证",
            "你正在进行轻账校园账号安全验证，请在客户端输入以下 6 位数字验证码：",
            "如果这不是你本人的操作，请直接忽略这封邮件。",
        ),
    )
    lead = lead_tpl.format(email=to_email)
    ttl_minutes = max(1, ttl_seconds // 60)
    subject = f"【轻账校园】{action_name}验证码：{code}"
    text = (
        f"轻账校园 · CampusLedger\n\n"
        f"{heading}\n"
        f"{lead}\n\n"
        f"验证码：{code}\n"
        f"一次性验证码 · {ttl_minutes} 分钟内有效。\n\n"
        f"请勿将验证码转发给任何人。{footnote}\n"
    )
    logo_cell = ""
    if logo_url.strip():
        logo_cell = (
            f'<td style="vertical-align:middle;padding-right:10px;">'
            f'<img src="{logo_url.strip()}" width="32" height="32" alt="轻账校园" '
            f'style="display:block;border-radius:8px;border:1px solid #E6E8EC;" />'
            f"</td>"
        )
    html = f"""<!doctype html>
<html lang="zh-CN">
<body style="margin:0;padding:0;background-color:#F4F5F7;font-family:-apple-system,BlinkMacSystemFont,'PingFang SC','Microsoft YaHei','Segoe UI',sans-serif;color:#14171C;">
  <table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="background-color:#F4F5F7;padding:28px 16px;">
    <tr>
      <td align="center">
        <table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="max-width:480px;background-color:#FFFFFF;border:1px solid #E6E8EC;border-radius:16px;overflow:hidden;">
          <tr>
            <td style="padding:24px 28px 18px 28px;border-bottom:1px solid #E6E8EC;">
              <table role="presentation" cellpadding="0" cellspacing="0">
                <tr>
                  {logo_cell}
                  <td style="vertical-align:middle;">
                    <div style="font-size:15px;font-weight:600;color:#14171C;line-height:1.2;">轻账校园</div>
                    <div style="font-size:11px;color:#8A909C;margin-top:2px;">CampusLedger</div>
                  </td>
                </tr>
              </table>
            </td>
          </tr>
          <tr>
            <td style="padding:26px 28px 24px 28px;">
              <h1 style="margin:0 0 10px 0;font-size:19px;font-weight:600;color:#14171C;line-height:1.35;">{heading}</h1>
              <p style="margin:0 0 22px 0;font-size:14px;color:#5B6270;line-height:1.65;">{lead}</p>

              <table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="background-color:#F0F2F5;border-radius:12px;">
                <tr>
                  <td style="padding:18px 20px;">
                    <div style="font-size:11px;color:#8A909C;margin-bottom:6px;letter-spacing:0.5px;">一次性验证码 · {ttl_minutes} 分钟内有效</div>
                    <div style="font-family:ui-monospace,SFMono-Regular,Menlo,Consolas,monospace;font-size:30px;font-weight:700;letter-spacing:8px;color:#2D5B8C;line-height:1.2;">{code}</div>
                  </td>
                </tr>
              </table>

              <p style="margin:20px 0 0 0;font-size:12px;color:#8A909C;line-height:1.6;">
                请勿将验证码转发给任何人。{footnote}
              </p>
            </td>
          </tr>
          <tr>
            <td style="padding:14px 28px;background-color:#FAFBFD;border-top:1px solid #E6E8EC;font-size:11px;color:#8A909C;">
              轻账校园 · 每一笔都清楚，月底不慌
            </td>
          </tr>
        </table>
      </td>
    </tr>
  </table>
</body>
</html>"""
    return subject, text, html


def send_verification_email(
    to_email: str,
    code: str,
    purpose: str,
    settings: Settings,
) -> None:
    """发送邮箱验证码；支持 console 模式与 Resend REST API（含 CID 内联 Logo 与国内重试）。"""
    normalized_to = to_email.strip().lower()
    inline_logo_b64 = _load_inline_brand_logo_base64()
    effective_logo_src = (
        f"cid:{_INLINE_LOGO_CID}" if inline_logo_b64 else settings.email_brand_logo_url
    )
    subject, text_body, html_body = _render_email_content(
        to_email=normalized_to,
        code=code,
        purpose=purpose,
        ttl_seconds=settings.email_code_ttl_seconds,
        logo_url=effective_logo_src,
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
    payload: dict[str, object] = {
        "from": from_email,
        "to": [normalized_to],
        "subject": subject,
        "html": html_body,
        "text": text_body,
    }
    if inline_logo_b64:
        payload["attachments"] = [
            {
                "filename": "brand-logo.png",
                "content": inline_logo_b64,
                "content_type": "image/png",
                "content_id": _INLINE_LOGO_CID,
            }
        ]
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
