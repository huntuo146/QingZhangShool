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

ALICE_USERNAME = "alice"
ALICE_PASSWORD = "alice12345"
BOB_USERNAME = "bob"
BOB_PASSWORD = "bob123456"


@pytest.fixture()
def db_engine(tmp_path: Path, monkeypatch: pytest.MonkeyPatch) -> Iterator[Engine]:
    """创建独立临时 SQLite 文件并初始化全部 10 张表。"""
    db_path = tmp_path / "campus_ledger_test.db"
    monkeypatch.setenv("DB_PATH", str(db_path))
    monkeypatch.delenv("JWT_SECRET_KEY", raising=False)
    engine = create_engine_for_path(str(db_path))
    init_db(engine)
    try:
        yield engine
    finally:
        engine.dispose()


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


def _register_and_get_headers(
    client: TestClient, username: str, password: str
) -> dict[str, str]:
    response = client.post(
        "/api/v1/auth/register",
        json={"username": username, "password": password},
    )
    assert response.status_code == 201, response.text
    token = response.json()["access_token"]
    return {"Authorization": f"Bearer {token}"}


@pytest.fixture()
def auth_headers(client: TestClient) -> dict[str, str]:
    """自动注册 alice 并返回其 Bearer 请求头。"""
    return _register_and_get_headers(client, ALICE_USERNAME, ALICE_PASSWORD)


@pytest.fixture()
def second_user_headers(client: TestClient) -> dict[str, str]:
    """自动注册 bob 并返回其 Bearer 请求头。"""
    return _register_and_get_headers(client, BOB_USERNAME, BOB_PASSWORD)
