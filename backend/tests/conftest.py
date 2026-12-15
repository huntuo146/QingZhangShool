"""pytest 公共 fixture：每个测试使用独立的临时 SQLite 文件。"""

from __future__ import annotations

import sys
from collections.abc import Iterator
from pathlib import Path

import pytest
from fastapi.testclient import TestClient
from sqlalchemy.engine import Engine
from sqlalchemy.orm import Session

# 允许在仓库根目录以 `pytest backend/tests/` 方式运行时导入 backend/app 包。
BACKEND_ROOT = Path(__file__).resolve().parents[1]
if str(BACKEND_ROOT) not in sys.path:
    sys.path.insert(0, str(BACKEND_ROOT))

from app.db.database import create_engine_for_path, get_db, init_db  # noqa: E402
from app.main import app  # noqa: E402
from app.services.captcha_service import (  # noqa: E402
    auth_rate_limiter,
    email_ip_rate_limiter,
    email_user_rate_limiter,
)
from app.services.email_service import (  # noqa: E402
    clear_console_email_outbox,
    get_latest_console_code,
)

ALICE_USERNAME = "alice"
ALICE_EMAIL = "alice@example.edu.cn"
ALICE_PASSWORD = "alice12345"
BOB_USERNAME = "bob"
BOB_EMAIL = "bob@example.edu.cn"
BOB_PASSWORD = "bob123456"


@pytest.fixture()
def db_engine(tmp_path: Path, monkeypatch: pytest.MonkeyPatch) -> Iterator[Engine]:
    """创建独立临时 SQLite 文件并初始化全部 14 张表（测试默认使用 console 邮件模式）。"""
    db_path = tmp_path / "campus_ledger_test.db"
    monkeypatch.setenv("DB_PATH", str(db_path))
    monkeypatch.setenv("EMAIL_PROVIDER", "console")
    monkeypatch.setenv("CAPTCHA_PROVIDER", "none")
    monkeypatch.delenv("JWT_SECRET_KEY", raising=False)
    auth_rate_limiter.reset()
    email_ip_rate_limiter.reset()
    email_user_rate_limiter.reset()
    clear_console_email_outbox()

    engine = create_engine_for_path(str(db_path))
    init_db(engine)
    try:
        yield engine
    finally:
        engine.dispose()
        auth_rate_limiter.reset()
        email_ip_rate_limiter.reset()
        email_user_rate_limiter.reset()
        clear_console_email_outbox()


@pytest.fixture()
def db_session(db_engine: Engine) -> Iterator[Session]:
    """返回绑定临时数据库的 SQLAlchemy 会话。"""
    session = Session(bind=db_engine, autoflush=False, expire_on_commit=False)
    try:
        yield session
    finally:
        session.close()


def _session_override(engine: Engine):
    def _get_db() -> Iterator[Session]:
        session = Session(bind=engine, autoflush=False, expire_on_commit=False)
        try:
            yield session
        finally:
            session.close()

    return _get_db


@pytest.fixture()
def client(db_engine: Engine) -> Iterator[TestClient]:
    """FastAPI 测试客户端，get_db 依赖已指向临时数据库。"""
    app.dependency_overrides[get_db] = _session_override(db_engine)
    test_client = TestClient(app)
    try:
        yield test_client
    finally:
        test_client.close()
        app.dependency_overrides.pop(get_db, None)


def issue_test_email_code(
    client: TestClient,
    *,
    purpose: str,
    email: str | None = None,
    headers: dict[str, str] | None = None,
) -> str:
    """发送验证码并从 console 测试缓冲区取回明文 6 位验证码。"""
    payload: dict[str, str] = {"purpose": purpose}
    if email is not None:
        payload["email"] = email
    resp = client.post("/api/v1/auth/email-code/send", json=payload, headers=headers)
    assert resp.status_code == 200, resp.text
    lookup_email = email
    if lookup_email is None and headers is not None:
        me_resp = client.get("/api/v1/auth/me", headers=headers)
        assert me_resp.status_code == 200, me_resp.text
        lookup_email = me_resp.json()["email"]
    assert lookup_email is not None
    code = get_latest_console_code(lookup_email, purpose)
    assert code is not None
    return code


def register_user_with_email(
    client: TestClient,
    *,
    username: str,
    password: str,
    email: str,
):
    """通过强制邮箱验证完整流程注册新用户并返回响应对象。"""
    code = issue_test_email_code(client, purpose="register", email=email)
    return client.post(
        "/api/v1/auth/register",
        json={
            "username": username,
            "password": password,
            "email": email,
            "email_code": code,
        },
    )


def _register_and_get_headers(
    client: TestClient, username: str, password: str, email: str
) -> dict[str, str]:
    response = register_user_with_email(
        client, username=username, password=password, email=email
    )
    assert response.status_code == 201, response.text
    token = response.json()["access_token"]
    return {"Authorization": f"Bearer {token}"}


@pytest.fixture()
def auth_headers(client: TestClient) -> dict[str, str]:
    """自动注册 alice 并返回其 Bearer 请求头。"""
    return _register_and_get_headers(client, ALICE_USERNAME, ALICE_PASSWORD, ALICE_EMAIL)


@pytest.fixture()
def second_user_headers(client: TestClient) -> dict[str, str]:
    """自动注册 bob 并返回其 Bearer 请求头。"""
    return _register_and_get_headers(client, BOB_USERNAME, BOB_PASSWORD, BOB_EMAIL)
