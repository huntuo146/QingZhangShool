"""认证相关 Pydantic v2 请求/响应模型。"""

from __future__ import annotations

from datetime import datetime

from pydantic import BaseModel, ConfigDict, Field, field_validator


class _CredentialsRequest(BaseModel):
    """注册与登录共用的凭据结构：用户名去空格后 3-32 字符，密码 6-128 字符。"""

    username: str = Field(min_length=3, max_length=32)
    password: str = Field(min_length=6, max_length=128)

    @field_validator("username", mode="before")
    @classmethod
    def _strip_username(cls, value: object) -> object:
        if isinstance(value, str):
            return value.strip()
        return value


class RegisterRequest(_CredentialsRequest):
    """注册请求。"""


class LoginRequest(_CredentialsRequest):
    """登录请求。"""


class UserOut(BaseModel):
    """用户公开信息。"""

    model_config = ConfigDict(from_attributes=True)

    id: int
    username: str
    created_at: datetime


class TokenResponse(BaseModel):
    """登录/注册成功后的令牌响应。"""

    access_token: str
    token_type: str = "bearer"
    user: UserOut


class ChangePasswordRequest(BaseModel):
    """修改密码请求：旧密码 + 6-128 位新密码。"""

    old_password: str = Field(min_length=1, max_length=128)
    new_password: str = Field(min_length=6, max_length=128)


class DeleteAccountRequest(BaseModel):
    """注销账号请求：需要再次校验当前密码。"""

    password: str = Field(min_length=1, max_length=128)
