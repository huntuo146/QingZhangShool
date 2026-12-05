"""应用配置：环境变量优先，JWT 密钥自动持久化到数据库所在目录。"""

from __future__ import annotations

import os
import secrets
from dataclasses import dataclass
from pathlib import Path

_DEFAULT_DB_PATH = Path(__file__).resolve().parents[2] / "data" / "campus_ledger.db"
_TRUE_VALUES = {"1", "true", "yes", "on"}


@dataclass(slots=True)
class Settings:
    """运行时配置。"""

    db_path: str
    jwt_secret_key: str
    jwt_algorithm: str = "HS256"
    jwt_expire_days: int = 7
    allow_private_ai_endpoints: bool = False
    ocr_max_image_edge: int = 1280
    ocr_subprocess_timeout_sec: int = 25


def _env_bool(name: str, default: bool = False) -> bool:
    raw = os.getenv(name)
    if raw is None:
        return default
    return raw.strip().lower() in _TRUE_VALUES


def _env_int(name: str, default: int) -> int:
    raw = os.getenv(name)
    if raw is None or not raw.strip():
        return default
    try:
        return int(raw.strip())
    except ValueError:
        return default


def _resolve_jwt_secret(db_path: str) -> str:
    """读取 JWT 密钥：环境变量优先，否则复用（或创建）数据目录下的 .jwt_secret 文件。"""
    env_secret = (os.getenv("JWT_SECRET_KEY") or "").strip()
    if env_secret:
        return env_secret

    secret_file = Path(db_path).expanduser().resolve().parent / ".jwt_secret"
    secret_file.parent.mkdir(parents=True, exist_ok=True)
    try:
        stored = secret_file.read_text(encoding="utf-8").strip()
    except OSError:
        stored = ""
    if stored:
        return stored

    generated = secrets.token_hex(32)
    try:
        secret_file.write_text(generated, encoding="utf-8")
    except OSError:
        # 数据目录不可写时仍保证本次运行可用，避免服务无法启动。
        return generated
    return generated


def get_settings() -> Settings:
    """每次调用都读取环境变量，便于测试通过 monkeypatch 覆盖。"""
    db_path = (os.getenv("DB_PATH") or "").strip() or str(_DEFAULT_DB_PATH)
    return Settings(
        db_path=db_path,
        jwt_secret_key=_resolve_jwt_secret(db_path),
        jwt_algorithm="HS256",
        jwt_expire_days=_env_int("JWT_EXPIRE_DAYS", 7),
        allow_private_ai_endpoints=_env_bool("ALLOW_PRIVATE_AI_ENDPOINTS", False),
        ocr_max_image_edge=1280,
        ocr_subprocess_timeout_sec=25,
    )
