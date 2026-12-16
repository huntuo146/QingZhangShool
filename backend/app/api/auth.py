"""认证路由：/api/v1/auth/*（含 Resend 强制邮箱验证、忘记密码与 ESA 人机验证预留）。"""

from __future__ import annotations

from fastapi import APIRouter, Depends, HTTPException, Request, Response, status
from sqlalchemy import func, select
from sqlalchemy.exc import IntegrityError
from sqlalchemy.orm import Session

from app.core.config import get_settings
from app.core.security import (
    AUTH_ERROR_HEADERS,
    create_access_token,
    get_current_user,
    get_optional_current_user,
    hash_password,
    verify_password,
)
from app.db.database import get_db
from app.db.models import User
from app.schemas.auth import (
    AuthSecurityConfigOut,
    BindEmailRequest,
    ChangePasswordRequest,
    DeleteAccountRequest,
    LoginRequest,
    RegisterRequest,
    ResetPasswordRequest,
    ResetPasswordResponse,
    SendEmailCodeRequest,
    SendEmailCodeResponse,
    TokenResponse,
    UserOut,
)
from app.services.captcha_service import (
    auth_rate_limiter,
    email_ip_rate_limiter,
    email_user_rate_limiter,
    extract_client_ip,
    get_public_security_config,
    verify_captcha,
)
from app.services.email_service import EmailConfigError, EmailDeliveryError
from app.services.verification_service import (
    issue_email_code,
    normalize_email,
    verify_and_consume_email_code,
)

router = APIRouter(prefix="/api/v1/auth", tags=["auth"])


def _build_token_response(user: User) -> TokenResponse:
    return TokenResponse(
        access_token=create_access_token(user.id, user.username),
        user=UserOut.model_validate(user),
    )


def _check_auth_ip_limit(request: Request, action: str) -> str:
    settings = get_settings()
    client_ip = extract_client_ip(request, trust_proxy=settings.trust_proxy_headers)
    auth_rate_limiter.check_and_record(
        f"{action}:{client_ip}",
        limit=settings.auth_ip_max_attempts,
        window_seconds=settings.auth_ip_window_seconds,
        detail="操作过于频繁，请稍后再试",
    )
    return client_ip


@router.get("/security-config", response_model=AuthSecurityConfigOut)
def read_security_config() -> AuthSecurityConfigOut:
    """返回公开的邮箱验证与 ESA 人机验证配置（客户端登录/注册前调用）。"""
    settings = get_settings()
    return AuthSecurityConfigOut.model_validate(get_public_security_config(settings))


@router.post("/email-code/send", response_model=SendEmailCodeResponse)
def send_email_code(
    payload: SendEmailCodeRequest,
    request: Request,
    current_user: User | None = Depends(get_optional_current_user),
    db: Session = Depends(get_db),
) -> SendEmailCodeResponse:
    """发送 6 位邮箱验证码（支持注册 / 绑邮箱 / 修改密码 / 忘记密码）。"""
    settings = get_settings()
    client_ip = _check_auth_ip_limit(request, "send_code")
    email_ip_rate_limiter.check_and_record(
        f"send_code:{client_ip}",
        limit=settings.email_code_ip_max_requests,
        window_seconds=settings.email_code_ip_window_seconds,
        detail="当前网络发送验证码过于频繁，请稍后再试",
    )
    if current_user is not None:
        email_user_rate_limiter.check_and_record(
            f"send_code_user:{current_user.id}",
            limit=settings.email_code_user_max_requests,
            window_seconds=settings.email_code_user_window_seconds,
            detail="当前账号发送验证码过于频繁，请稍后再试",
        )

    verify_captcha(
        scene="send_code",
        captcha_token=payload.captcha_token,
        request=request,
        settings=settings,
    )

    target_user_id: int | None = None
    target_email: str

    if payload.purpose == "register":
        if not payload.email:
            raise HTTPException(
                status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
                detail="请输入注册邮箱",
            )
        target_email = normalize_email(payload.email)
        existing_email_user = db.scalar(
            select(User.id).where(func.lower(User.email) == target_email)
        )
        if existing_email_user is not None:
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail="该邮箱已被注册",
            )

    elif payload.purpose == "bind_email":
        if current_user is None:
            raise HTTPException(
                status_code=status.HTTP_401_UNAUTHORIZED,
                detail="请先登录后再绑定邮箱",
                headers=AUTH_ERROR_HEADERS,
            )
        if not payload.email:
            raise HTTPException(
                status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
                detail="请输入要绑定的邮箱",
            )
        target_email = normalize_email(payload.email)
        if current_user.email and current_user.email.lower() == target_email and current_user.email_verified:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="当前账号已绑定该邮箱",
            )
        occupied = db.scalar(
            select(User.id).where(
                func.lower(User.email) == target_email,
                User.id != current_user.id,
            )
        )
        if occupied is not None:
            raise HTTPException(
                status_code=status.HTTP_409_CONFLICT,
                detail="该邮箱已被其他账号绑定",
            )
        target_user_id = current_user.id

    elif payload.purpose == "change_password":
        if current_user is None:
            raise HTTPException(
                status_code=status.HTTP_401_UNAUTHORIZED,
                detail="请先登录后再修改密码",
                headers=AUTH_ERROR_HEADERS,
            )
        if not current_user.email or not current_user.email_verified:
            raise HTTPException(
                status_code=status.HTTP_400_BAD_REQUEST,
                detail="请先在账号设置中绑定验证邮箱后再修改密码",
            )
        target_email = normalize_email(current_user.email)
        target_user_id = current_user.id

    else:  # reset_password
        if not payload.email:
            raise HTTPException(
                status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
                detail="请输入账号绑定的邮箱",
            )
        target_email = normalize_email(payload.email)
        matched_user = db.scalar(
            select(User).where(
                func.lower(User.email) == target_email,
                User.email_verified.is_(True),
            )
        )
        if matched_user is None:
            raise HTTPException(
                status_code=status.HTTP_404_NOT_FOUND,
                detail="该邮箱尚未注册账号",
            )
        target_user_id = matched_user.id

    try:
        masked_email, cooldown_seconds, ttl_seconds = issue_email_code(
            db=db,
            email=target_email,
            purpose=payload.purpose,
            client_ip=client_ip,
            settings=settings,
            user_id=target_user_id,
        )
    except EmailConfigError as exc:
        raise HTTPException(
            status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
            detail=str(exc),
        ) from None
    except EmailDeliveryError as exc:
        raise HTTPException(
            status_code=status.HTTP_502_BAD_GATEWAY,
            detail=str(exc),
        ) from None
    return SendEmailCodeResponse(
        message="验证码已发送，请查收邮件（如长时间未收到验证码，请检查垃圾箱）",
        masked_email=masked_email,
        cooldown_seconds=cooldown_seconds,
        expires_in_seconds=ttl_seconds,
    )


@router.post("/register", response_model=TokenResponse, status_code=status.HTTP_201_CREATED)
def register(
    payload: RegisterRequest,
    request: Request,
    db: Session = Depends(get_db),
) -> TokenResponse:
    """注册新用户：强制邮箱验证码 + 预留 ESA 人机校验；用户名或邮箱重复返回 409。"""
    settings = get_settings()
    _check_auth_ip_limit(request, "register")
    verify_captcha(
        scene="register",
        captcha_token=payload.captcha_token,
        request=request,
        settings=settings,
    )

    if "@" in payload.username:
        raise HTTPException(
            status_code=status.HTTP_422_UNPROCESSABLE_ENTITY,
            detail="用户名不能包含 @ 符号",
        )

    normalized_email = normalize_email(payload.email)

    existing_username = db.scalar(select(User.id).where(User.username == payload.username))
    if existing_username is not None:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="用户名已被注册",
        )

    existing_email = db.scalar(
        select(User.id).where(func.lower(User.email) == normalized_email)
    )
    if existing_email is not None:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="该邮箱已被注册",
        )

    verify_and_consume_email_code(
        db=db,
        email=normalized_email,
        purpose="register",
        code=payload.email_code,
        settings=settings,
    )

    user = User(
        username=payload.username,
        email=normalized_email,
        email_verified=True,
        password_hash=hash_password(payload.password),
    )
    db.add(user)
    try:
        db.commit()
    except IntegrityError as exc:
        db.rollback()
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="用户名或邮箱已被注册",
        ) from exc

    db.refresh(user)
    return _build_token_response(user)


@router.post("/login", response_model=TokenResponse)
def login(
    payload: LoginRequest,
    request: Request,
    db: Session = Depends(get_db),
) -> TokenResponse:
    """用户名或已验证邮箱登录；支持预留 ESA 人机校验与防爆破限流。"""
    settings = get_settings()
    _check_auth_ip_limit(request, "login")
    verify_captcha(
        scene="login",
        captcha_token=payload.captcha_token,
        request=request,
        settings=settings,
    )

    identifier = payload.username
    if "@" in identifier:
        user = db.scalar(
            select(User).where(
                func.lower(User.email) == identifier.lower(),
                User.email_verified.is_(True),
            )
        )
    else:
        user = db.scalar(select(User).where(User.username == identifier))

    if user is None or not verify_password(payload.password, user.password_hash):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="用户名/邮箱或密码错误",
            headers=AUTH_ERROR_HEADERS,
        )
    return _build_token_response(user)


@router.get("/me", response_model=UserOut)
def read_current_user(current_user: User = Depends(get_current_user)) -> UserOut:
    """返回当前登录用户信息（含已绑定邮箱与验证状态）。"""
    return UserOut.model_validate(current_user)


@router.post("/bind-email", response_model=UserOut)
def bind_email(
    payload: BindEmailRequest,
    request: Request,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> UserOut:
    """老账号绑定邮箱或更换验证邮箱：校验当前密码 + 6 位邮箱验证码。"""
    settings = get_settings()
    _check_auth_ip_limit(request, "bind_email")

    if not verify_password(payload.password, current_user.password_hash):
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="当前密码不正确",
        )

    normalized_email = normalize_email(payload.email)
    if (
        current_user.email
        and current_user.email_verified
        and current_user.email.lower() == normalized_email
    ):
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="当前账号已绑定该邮箱",
        )
    occupied = db.scalar(
        select(User.id).where(
            func.lower(User.email) == normalized_email,
            User.id != current_user.id,
        )
    )
    if occupied is not None:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="该邮箱已被其他账号绑定",
        )

    verify_and_consume_email_code(
        db=db,
        email=normalized_email,
        purpose="bind_email",
        code=payload.email_code,
        settings=settings,
        user_id=current_user.id,
    )

    current_user.email = normalized_email
    current_user.email_verified = True
    try:
        db.commit()
    except IntegrityError as exc:
        db.rollback()
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="该邮箱已被其他账号绑定",
        ) from exc

    db.refresh(current_user)
    return UserOut.model_validate(current_user)


@router.post("/change-password", response_model=TokenResponse)
def change_password(
    payload: ChangePasswordRequest,
    request: Request,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> TokenResponse:
    """强制邮箱验证改密：校验已绑邮箱、旧密码与 6 位邮箱验证码，签发新令牌。"""
    settings = get_settings()
    _check_auth_ip_limit(request, "change_password")

    if not current_user.email or not current_user.email_verified:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="请先在账号设置中绑定验证邮箱后再修改密码",
        )
    if not verify_password(payload.old_password, current_user.password_hash):
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="旧密码不正确",
        )
    if payload.old_password == payload.new_password:
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="新密码不能与旧密码相同",
        )

    verify_and_consume_email_code(
        db=db,
        email=current_user.email,
        purpose="change_password",
        code=payload.email_code,
        settings=settings,
        user_id=current_user.id,
    )

    current_user.password_hash = hash_password(payload.new_password)
    db.commit()
    db.refresh(current_user)
    return _build_token_response(current_user)


@router.post("/reset-password", response_model=ResetPasswordResponse)
def reset_password(
    payload: ResetPasswordRequest,
    request: Request,
    db: Session = Depends(get_db),
) -> ResetPasswordResponse:
    """忘记密码：通过已验证邮箱验证码重置登录密码。"""
    settings = get_settings()
    _check_auth_ip_limit(request, "reset_password")
    verify_captcha(
        scene="reset_password",
        captcha_token=payload.captcha_token,
        request=request,
        settings=settings,
    )

    normalized_email = normalize_email(payload.email)
    user = db.scalar(
        select(User).where(
            func.lower(User.email) == normalized_email,
            User.email_verified.is_(True),
        )
    )
    if user is None:
        raise HTTPException(
            status_code=status.HTTP_404_NOT_FOUND,
            detail="该邮箱尚未注册账号",
        )

    verify_and_consume_email_code(
        db=db,
        email=normalized_email,
        purpose="reset_password",
        code=payload.email_code,
        settings=settings,
        user_id=None,
    )

    user.password_hash = hash_password(payload.new_password)
    db.commit()
    return ResetPasswordResponse(message="密码已重置，请使用新密码登录")


@router.post("/delete-account", status_code=status.HTTP_204_NO_CONTENT)
def delete_account(
    payload: DeleteAccountRequest,
    current_user: User = Depends(get_current_user),
    db: Session = Depends(get_db),
) -> Response:
    """校验当前密码后删除当前用户，外键级联清除其全部数据。"""
    if not verify_password(payload.password, current_user.password_hash):
        raise HTTPException(
            status_code=status.HTTP_400_BAD_REQUEST,
            detail="密码不正确",
        )
    db.delete(current_user)
    db.commit()
    return Response(status_code=status.HTTP_204_NO_CONTENT)
