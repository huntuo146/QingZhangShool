"""邮箱验证码生成、冷却、日限流、哈希存储与一次性消费服务。"""

from __future__ import annotations

import hashlib
import hmac
import math
import re
import secrets
from datetime import datetime, timedelta, timezone

from fastapi import HTTPException, status
from sqlalchemy import func, select
from sqlalchemy.orm import Session

from app.core.config import Settings
from app.db.models import EmailVerificationCode, utc_now
from app.services.email_service import send_verification_email

EMAIL_REGEX = re.compile(
    r"^[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+(?:\.[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]+)*"
    r"@(?:[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?\.)+[A-Za-z]{2,63}$"
)
CODE_REGEX = re.compile(r"^\d{6}$")


def normalize_email(raw: str) -> str:
    """去除首尾空格并转小写，拦截控制字符并严格校验邮箱格式（拒绝连续点、首尾点与非法域名标签）。"""
    if raw and any(ord(ch) < 32 or ord(ch) == 127 for ch in raw):
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail="请输入有效的电子邮箱地址",
        )
    cleaned = (raw or "").strip().lower()
    if not cleaned or len(cleaned) > 254:
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail="请输入有效的电子邮箱地址",
        )
    local, separator, _domain = cleaned.partition("@")
    if not separator or not local or len(local) > 64:
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail="请输入有效的电子邮箱地址",
        )
    if not EMAIL_REGEX.match(cleaned):
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail="请输入有效的电子邮箱地址",
        )
    return cleaned


def mask_email(email: str) -> str:
    """脱敏邮箱用于前端回显，例如 `ab***@qq.com`。"""
    cleaned = email.strip().lower()
    if "@" not in cleaned:
        return "***"
    local, domain = cleaned.split("@", 1)
    masked_local = f"{local[:2]}***" if local else "***"
    return f"{masked_local}@{domain}"


def _ensure_aware_utc(dt: datetime) -> datetime:
    if dt.tzinfo is None:
        return dt.replace(tzinfo=timezone.utc)
    return dt.astimezone(timezone.utc)


def hash_email_code(code: str, salt: str | None = None) -> str:
    """对 6 位验证码加随机盐做 SHA-256 摘要，数据库不落明文。"""
    use_salt = salt or secrets.token_hex(16)
    digest = hashlib.sha256(f"{use_salt}:{code}".encode("utf-8")).hexdigest()
    return f"{use_salt}${digest}"


def verify_email_code_hash(code: str, stored_hash: str) -> bool:
    """常量时间比对验证码摘要。"""
    if not code or "$" not in stored_hash:
        return False
    salt, expected = stored_hash.split("$", 1)
    actual = hashlib.sha256(f"{salt}:{code}".encode("utf-8")).hexdigest()
    return hmac.compare_digest(actual, expected)


def hash_code(code: str, salt: str | None = None) -> str:
    """任务契约命名：SHA-256 + 随机盐摘要，返回 `salt$digest`。"""
    return hash_email_code(code, salt)


def verify_code_hash(code: str, stored_hash: str) -> bool:
    """任务契约命名：常量时间校验 `salt$digest`。"""
    return verify_email_code_hash(code, stored_hash)


def issue_email_code(
    db: Session,
    email: str,
    purpose: str,
    client_ip: str,
    settings: Settings,
    user_id: int | None = None,
) -> tuple[str, int, int]:
    """
    签发并发送 6 位邮箱验证码：
    - 校验同邮箱同场景冷却时间（默认 60s）
    - 校验单邮箱 24 小时发送上限（防刷爆 Resend 免费额度）
    - 先发邮件成功后再落库，避免上游抖动把用户锁进冷却期
    返回 `(masked_email, cooldown_seconds, ttl_seconds)`。
    """
    normalized = normalize_email(email)
    now = utc_now()

    latest = db.scalar(
        select(EmailVerificationCode)
        .where(
            EmailVerificationCode.email == normalized,
            EmailVerificationCode.purpose == purpose,
        )
        .order_by(EmailVerificationCode.created_at.desc(), EmailVerificationCode.id.desc())
        .limit(1)
    )
    if latest is not None:
        elapsed = (now - _ensure_aware_utc(latest.created_at)).total_seconds()
        remaining_seconds = settings.email_code_cooldown_seconds - elapsed
        if remaining_seconds > 0:
            remaining = max(1, math.ceil(remaining_seconds))
            raise HTTPException(
                status_code=status.HTTP_429_TOO_MANY_REQUESTS,
                detail=f"验证码发送过于频繁，请 {remaining} 秒后再试",
            )

    day_ago = now - timedelta(hours=24)
    daily_count = (
        db.scalar(
            select(func.count())
            .select_from(EmailVerificationCode)
            .where(
                EmailVerificationCode.email == normalized,
                EmailVerificationCode.created_at >= day_ago,
            )
        )
        or 0
    )
    if daily_count >= settings.email_code_daily_limit_per_email:
        raise HTTPException(
            status_code=status.HTTP_429_TOO_MANY_REQUESTS,
            detail="该邮箱今日获取验证码次数已达上限，请明天再试",
        )

    hour_ago = now - timedelta(hours=1)
    hourly_global_count = (
        db.scalar(
            select(func.count())
            .select_from(EmailVerificationCode)
            .where(EmailVerificationCode.created_at >= hour_ago)
        )
        or 0
    )
    if hourly_global_count >= settings.email_code_global_hourly_limit:
        raise HTTPException(
            status_code=status.HTTP_429_TOO_MANY_REQUESTS,
            detail="当前验证码发送请求过多，请稍后再试",
        )

    code = f"{secrets.randbelow(1_000_000):06d}"
    # 先发信，成功后再落库，避免上游失败把用户锁进 60 秒冷却
    send_verification_email(
        to_email=normalized,
        code=code,
        purpose=purpose,
        settings=settings,
    )

    record = EmailVerificationCode(
        email=normalized,
        purpose=purpose,
        code_hash=hash_email_code(code),
        user_id=user_id,
        client_ip=client_ip[:64],
        attempts=0,
        expires_at=now + timedelta(seconds=settings.email_code_ttl_seconds),
        created_at=now,
    )
    db.add(record)
    db.commit()

    return (
        mask_email(normalized),
        settings.email_code_cooldown_seconds,
        settings.email_code_ttl_seconds,
    )


def verify_and_consume_email_code(
    db: Session,
    email: str,
    purpose: str,
    code: str,
    settings: Settings,
    user_id: int | None = None,
) -> None:
    """校验并一次性消费最新未使用的 6 位邮箱验证码；输错累加次数达到上限即锁定失效。"""
    normalized = normalize_email(email)
    cleaned_code = (code or "").strip()
    if not CODE_REGEX.match(cleaned_code):
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="请输入 6 位数字邮箱验证码",
        )

    query = select(EmailVerificationCode).where(
        EmailVerificationCode.email == normalized,
        EmailVerificationCode.purpose == purpose,
        EmailVerificationCode.used_at.is_(None),
    )
    if user_id is not None:
        query = query.where(EmailVerificationCode.user_id == user_id)

    record = db.scalar(
        query.order_by(
            EmailVerificationCode.created_at.desc(),
            EmailVerificationCode.id.desc(),
        ).limit(1)
    )
    if record is None:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="请先获取邮箱验证码或验证码已失效",
        )

    now = utc_now()
    if now > _ensure_aware_utc(record.expires_at):
        record.used_at = now
        db.commit()
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="邮箱验证码已过期，请重新获取",
        )

    if record.attempts >= settings.email_code_max_attempts:
        record.used_at = now
        db.commit()
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="验证码已失效，请重新获取",
        )

    if not verify_email_code_hash(cleaned_code, record.code_hash):
        record.attempts += 1
        if record.attempts >= settings.email_code_max_attempts:
            record.used_at = now
            db.commit()
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="验证码已失效，请重新获取",
            )
        db.commit()
        remaining = settings.email_code_max_attempts - record.attempts
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail=f"邮箱验证码不正确（还可尝试 {remaining} 次）",
        )

    # 验证通过：标记当前及同邮箱同场景其余未使用记录为已消费（防重放）
    unused_records = db.scalars(
        select(EmailVerificationCode).where(
            EmailVerificationCode.email == normalized,
            EmailVerificationCode.purpose == purpose,
            EmailVerificationCode.used_at.is_(None),
        )
    ).all()
    for item in unused_records:
        item.used_at = now
    db.commit()
