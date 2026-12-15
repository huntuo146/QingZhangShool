"""应用配置：环境变量优先，JWT 密钥自动持久化到数据库所在目录。"""

from __future__ import annotations

import os
import secrets
from dataclasses import dataclass, field
from pathlib import Path

_DEFAULT_DB_PATH = Path(__file__).resolve().parents[2] / "data" / "campus_ledger.db"
_TRUE_VALUES = {"1", "true", "yes", "on"}
_DEFAULT_CAPTCHA_SCENES = ("login", "register", "send_code", "reset_password")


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

    # Resend 邮箱验证配置（适配国内 ECS 网络环境：支持边缘反代、代理、超时与重试）
    email_provider: str = "resend"
    resend_api_key: str = ""
    resend_from_email: str = "轻账校园 <auth@yumeacg.com>"
    email_brand_logo_url: str = "https://ledger.mikufans520.top/static/brand-logo.png"
    resend_api_base_url: str = "https://api.resend.com"
    resend_http_proxy: str = ""
    resend_timeout_sec: int = 12
    resend_max_retries: int = 2

    # 邮箱验证码生命周期与防轰炸频控
    email_code_ttl_seconds: int = 600
    email_code_cooldown_seconds: int = 60
    email_code_max_attempts: int = 5
    email_code_daily_limit_per_email: int = 12
    email_code_ip_window_seconds: int = 600
    email_code_ip_max_requests: int = 15
    email_code_user_window_seconds: int = 600
    email_code_user_max_requests: int = 5
    email_code_global_hourly_limit: int = 80
    auth_ip_window_seconds: int = 300
    auth_ip_max_attempts: int = 30
    trust_proxy_headers: bool = True

    # 阿里云 ESA / 验证码 2.0 / 通用 Webhook 三模式可插拔人机验证预留
    captcha_provider: str = "none"
    captcha_scenes: tuple[str, ...] = _DEFAULT_CAPTCHA_SCENES
    captcha_esa_require_verify_param: bool = True
    captcha_esa_header_name: str = "X-ESA-Human-Verified"
    captcha_esa_header_value: str = ""
    aliyun_captcha_access_key_id: str = ""
    aliyun_captcha_access_key_secret: str = ""
    aliyun_captcha_scene_id: str = ""
    aliyun_captcha_scene_ids: dict[str, str] = field(default_factory=dict)
    aliyun_captcha_prefix: str = ""
    aliyun_captcha_endpoint: str = "https://captcha.cn-shanghai.aliyuncs.com"
    captcha_webhook_url: str = ""
    captcha_webhook_secret: str = ""
    captcha_verify_page_url: str = ""
    captcha_timeout_sec: int = 8


def _env_bool(name: str, default: bool = False) -> bool:
    raw = os.getenv(name)
    if raw is None:
        return default
    return raw.strip().lower() in _TRUE_VALUES


def _env_int(name: str, default: int, *, minimum: int | None = None) -> int:
    raw = os.getenv(name)
    if raw is None or not raw.strip():
        value = default
    else:
        try:
            value = int(raw.strip())
        except ValueError:
            value = default
    if minimum is not None and value < minimum:
        return minimum
    return value


def _env_str(name: str, default: str = "") -> str:
    raw = os.getenv(name)
    if raw is None:
        return default
    return raw.strip()


def _env_csv(name: str, default: tuple[str, ...]) -> tuple[str, ...]:
    raw = os.getenv(name)
    if raw is None:
        return default
    items = tuple(part.strip().lower() for part in raw.split(",") if part.strip())
    return items


def _env_kv_map(name: str) -> dict[str, str]:
    """解析 `k1:v1,k2:v2` 格式映射（例如 ESA 4 场景 SceneId）。"""
    raw = os.getenv(name)
    if not raw or not raw.strip():
        return {}
    result: dict[str, str] = {}
    for pair in raw.split(","):
        if ":" not in pair:
            continue
        k, v = pair.split(":", 1)
        key = k.strip().lower()
        val = v.strip()
        if key and val:
            result[key] = val
    return result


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
        email_provider=(_env_str("EMAIL_PROVIDER", "resend") or "resend").lower(),
        resend_api_key=_env_str("RESEND_API_KEY", ""),
        resend_from_email=_env_str(
            "RESEND_FROM_EMAIL", "轻账校园 <auth@yumeacg.com>"
        ),
        email_brand_logo_url=_env_str(
            "EMAIL_BRAND_LOGO_URL",
            "https://ledger.mikufans520.top/static/brand-logo.png",
        ),
        resend_api_base_url=(
            _env_str("RESEND_API_BASE_URL", "https://api.resend.com")
            or "https://api.resend.com"
        ).rstrip("/"),
        resend_http_proxy=_env_str("RESEND_HTTP_PROXY", ""),
        resend_timeout_sec=_env_int("RESEND_TIMEOUT_SEC", 12),
        resend_max_retries=_env_int("RESEND_MAX_RETRIES", 2),
        email_code_ttl_seconds=_env_int("EMAIL_CODE_TTL_SECONDS", 600),
        email_code_cooldown_seconds=_env_int("EMAIL_CODE_COOLDOWN_SECONDS", 60),
        email_code_max_attempts=_env_int("EMAIL_CODE_MAX_ATTEMPTS", 5),
        email_code_daily_limit_per_email=_env_int(
            "EMAIL_CODE_DAILY_LIMIT_PER_EMAIL", 12
        ),
        email_code_ip_window_seconds=_env_int(
            "EMAIL_CODE_IP_WINDOW_SECONDS", 600
        ),
        email_code_ip_max_requests=_env_int("EMAIL_CODE_IP_MAX_REQUESTS", 15),
        email_code_user_window_seconds=_env_int("EMAIL_CODE_USER_WINDOW_SECONDS", 600),
        email_code_user_max_requests=_env_int("EMAIL_CODE_USER_MAX_REQUESTS", 5),
        email_code_global_hourly_limit=_env_int("EMAIL_CODE_GLOBAL_HOURLY_LIMIT", 80),
        auth_ip_window_seconds=_env_int("AUTH_IP_WINDOW_SECONDS", 300),
        auth_ip_max_attempts=_env_int("AUTH_IP_MAX_ATTEMPTS", 30),
        trust_proxy_headers=_env_bool("TRUST_PROXY_HEADERS", True),
        captcha_provider=(_env_str("CAPTCHA_PROVIDER", "none") or "none").lower(),
        captcha_scenes=_env_csv("CAPTCHA_SCENES", _DEFAULT_CAPTCHA_SCENES),
        captcha_esa_require_verify_param=_env_bool(
            "CAPTCHA_ESA_REQUIRE_VERIFY_PARAM", True
        ),
        captcha_esa_header_name=_env_str(
            "CAPTCHA_ESA_HEADER_NAME", "X-ESA-Human-Verified"
        )
        or "X-ESA-Human-Verified",
        captcha_esa_header_value=_env_str("CAPTCHA_ESA_HEADER_VALUE", ""),
        aliyun_captcha_access_key_id=_env_str("ALIYUN_CAPTCHA_ACCESS_KEY_ID", ""),
        aliyun_captcha_access_key_secret=_env_str(
            "ALIYUN_CAPTCHA_ACCESS_KEY_SECRET", ""
        ),
        aliyun_captcha_scene_id=_env_str("ALIYUN_CAPTCHA_SCENE_ID", ""),
        aliyun_captcha_scene_ids=_env_kv_map("ALIYUN_CAPTCHA_SCENE_IDS"),
        aliyun_captcha_prefix=_env_str("ALIYUN_CAPTCHA_PREFIX", ""),
        aliyun_captcha_endpoint=(
            _env_str(
                "ALIYUN_CAPTCHA_ENDPOINT", "https://captcha.cn-shanghai.aliyuncs.com"
            )
            or "https://captcha.cn-shanghai.aliyuncs.com"
        ).rstrip("/"),
        captcha_webhook_url=_env_str("CAPTCHA_WEBHOOK_URL", ""),
        captcha_webhook_secret=_env_str("CAPTCHA_WEBHOOK_SECRET", ""),
        captcha_verify_page_url=_env_str("CAPTCHA_VERIFY_PAGE_URL", ""),
        captcha_timeout_sec=_env_int("CAPTCHA_TIMEOUT_SEC", 8),
    )
