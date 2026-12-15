"""认证相关 Pydantic v2 请求/响应模型（含强制邮箱验证与 ESA 人机验证预留）。"""

from __future__ import annotations

from datetime import datetime
from typing import Literal

from pydantic import BaseModel, ConfigDict, Field, field_validator

EmailCodePurpose = Literal["register", "change_password", "bind_email", "reset_password"]


class CaptchaPayloadMixin(BaseModel):
    """预留阿里云 ESA / 验证码 2.0 / Webhook 人机验证透传字段。"""

    captcha_token: str | None = Field(default=None, max_length=4096)
    captcha_scene: str | None = Field(default=None, max_length=64)

    @field_validator("captcha_token", "captcha_scene", mode="before")
    @classmethod
    def _strip_optional_captcha(cls, value: object) -> object:
        if isinstance(value, str):
            trimmed = value.strip()
            return trimmed or None
        return value


class RegisterRequest(CaptchaPayloadMixin):
    """注册请求：无条件强制邮箱验证码。"""

    username: str = Field(min_length=3, max_length=32)
    password: str = Field(min_length=6, max_length=128)
    email: str = Field(min_length=5, max_length=254)
    email_code: str = Field(min_length=6, max_length=6, pattern=r"^\d{6}$")

    @field_validator("username", "email", "email_code", mode="before")
    @classmethod
    def _strip_fields(cls, value: object) -> object:
        if isinstance(value, str):
            return value.strip()
        return value


class LoginRequest(CaptchaPayloadMixin):
    """登录请求：username 字段兼容输入用户名或已验证邮箱。"""

    username: str = Field(min_length=3, max_length=254)
    password: str = Field(min_length=6, max_length=128)

    @field_validator("username", mode="before")
    @classmethod
    def _strip_username(cls, value: object) -> object:
        if isinstance(value, str):
            return value.strip()
        return value


class UserOut(BaseModel):
    """用户公开信息。"""

    model_config = ConfigDict(from_attributes=True)

    id: int
    username: str
    email: str | None = None
    email_verified: bool = False
    created_at: datetime


class TokenResponse(BaseModel):
    """登录/注册/改密成功后的令牌响应。"""

    access_token: str
    token_type: str = "bearer"
    user: UserOut


class CaptchaPublicConfigOut(BaseModel):
    """向客户端公开的人机验证配置（绝不含任何私钥）。"""

    enabled: bool = False
    provider: str = "none"
    scene_id: str = ""
    scene_ids: dict[str, str] = Field(default_factory=dict)
    prefix: str = ""
    verify_url: str = ""
    aliyun_scene_id: str = ""
    aliyun_prefix: str = ""
    verify_page_url: str = ""
    scenes: list[str] = Field(default_factory=list)


class AuthSecurityConfigOut(BaseModel):
    """公开认证安全策略配置。"""

    email_verification_required: bool = True
    email_code_ttl_seconds: int = 600
    email_code_cooldown_seconds: int = 60
    captcha: CaptchaPublicConfigOut = Field(default_factory=CaptchaPublicConfigOut)


class SendEmailCodeRequest(CaptchaPayloadMixin):
    """请求发送 6 位邮箱验证码。"""

    purpose: EmailCodePurpose
    email: str | None = Field(default=None, max_length=254)

    @field_validator("email", mode="before")
    @classmethod
    def _strip_email(cls, value: object) -> object:
        if isinstance(value, str):
            trimmed = value.strip()
            return trimmed or None
        return value


class SendEmailCodeResponse(BaseModel):
    """发送验证码成功响应。"""

    message: str
    masked_email: str
    cooldown_seconds: int
    expires_in_seconds: int


class BindEmailRequest(BaseModel):
    """已登录老账号绑定或更换验证邮箱（需校验当前密码与邮箱验证码）。"""

    email: str = Field(min_length=5, max_length=254)
    email_code: str = Field(min_length=6, max_length=6, pattern=r"^\d{6}$")
    password: str = Field(min_length=1, max_length=128)

    @field_validator("email", "email_code", mode="before")
    @classmethod
    def _strip_bind_fields(cls, value: object) -> object:
        if isinstance(value, str):
            return value.strip()
        return value


class ChangePasswordRequest(BaseModel):
    """修改密码请求：强制校验旧密码 + 已绑定邮箱的 6 位验证码。"""

    old_password: str = Field(min_length=1, max_length=128)
    new_password: str = Field(min_length=6, max_length=128)
    email_code: str = Field(min_length=6, max_length=6, pattern=r"^\d{6}$")

    @field_validator("email_code", mode="before")
    @classmethod
    def _strip_code(cls, value: object) -> object:
        if isinstance(value, str):
            return value.strip()
        return value


class ResetPasswordRequest(CaptchaPayloadMixin):
    """忘记密码重置请求：通过已验证邮箱验证码重置登录密码。"""

    email: str = Field(min_length=5, max_length=254)
    email_code: str = Field(min_length=6, max_length=6, pattern=r"^\d{6}$")
    new_password: str = Field(min_length=6, max_length=128)

    @field_validator("email", "email_code", mode="before")
    @classmethod
    def _strip_reset_fields(cls, value: object) -> object:
        if isinstance(value, str):
            return value.strip()
        return value


class ResetPasswordResponse(BaseModel):
    """忘记密码重置结果。"""

    message: str


class DeleteAccountRequest(BaseModel):
    """注销账号请求：需要再次校验当前密码。"""

    password: str = Field(min_length=1, max_length=128)
