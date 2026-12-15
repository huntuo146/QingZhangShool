"""v3 账号管理验收测试：强制邮箱验证改密与注销账号级联清除。"""

from __future__ import annotations

from fastapi.testclient import TestClient
from sqlalchemy import func, select
from sqlalchemy.orm import Session

from app.db.models import SavingsGoal, Transaction, User
from tests.conftest import issue_test_email_code


def test_change_password_flow(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    code = issue_test_email_code(
        client, purpose="change_password", headers=auth_headers
    )

    wrong_old = client.post(
        "/api/v1/auth/change-password",
        headers=auth_headers,
        json={
            "old_password": "wrong-old",
            "new_password": "newsecret123",
            "email_code": code,
        },
    )
    assert wrong_old.status_code == 400

    same_password = client.post(
        "/api/v1/auth/change-password",
        headers=auth_headers,
        json={
            "old_password": "alice12345",
            "new_password": "alice12345",
            "email_code": code,
        },
    )
    assert same_password.status_code == 400

    too_short = client.post(
        "/api/v1/auth/change-password",
        headers=auth_headers,
        json={
            "old_password": "alice12345",
            "new_password": "123",
            "email_code": code,
        },
    )
    assert too_short.status_code == 422

    # 校验旧密码失败时不会提前消耗验证码，此时携带正确旧密码与验证码仍可成功改密
    changed = client.post(
        "/api/v1/auth/change-password",
        headers=auth_headers,
        json={
            "old_password": "alice12345",
            "new_password": "newsecret123",
            "email_code": code,
        },
    )
    assert changed.status_code == 200, changed.text
    body = changed.json()
    assert body["token_type"] == "bearer"
    assert body["access_token"]
    assert body["user"]["username"] == "alice"

    old_login = client.post(
        "/api/v1/auth/login",
        json={"username": "alice", "password": "alice12345"},
    )
    assert old_login.status_code == 401

    new_login = client.post(
        "/api/v1/auth/login",
        json={"username": "alice", "password": "newsecret123"},
    )
    assert new_login.status_code == 200, new_login.text

    me = client.get(
        "/api/v1/auth/me",
        headers={"Authorization": f"Bearer {body['access_token']}"},
    )
    assert me.status_code == 200
    assert me.json()["username"] == "alice"


def test_change_password_requires_authentication(client: TestClient) -> None:
    response = client.post(
        "/api/v1/auth/change-password",
        json={
            "old_password": "abc12345",
            "new_password": "abcd12345",
            "email_code": "123456",
        },
    )
    assert response.status_code == 401


def test_delete_account_cascades_all_user_data(
    client: TestClient,
    db_session: Session,
    auth_headers: dict[str, str],
) -> None:
    bill = client.post(
        "/api/v1/bills",
        headers=auth_headers,
        json={
            "direction": "expense",
            "amount_cents": 1200,
            "item_desc": "待删除账单",
            "merchant": "测试商户",
            "category": "其他支出",
        },
    )
    assert bill.status_code == 201, bill.text
    goal = client.post(
        "/api/v1/goals",
        headers=auth_headers,
        json={"name": "删除前目标", "target_cents": 5000},
    )
    assert goal.status_code == 201, goal.text

    wrong = client.post(
        "/api/v1/auth/delete-account",
        headers=auth_headers,
        json={"password": "wrong-password"},
    )
    assert wrong.status_code == 400

    deleted = client.post(
        "/api/v1/auth/delete-account",
        headers=auth_headers,
        json={"password": "alice12345"},
    )
    assert deleted.status_code == 204
    assert deleted.content == b""

    after_delete = client.get("/api/v1/auth/me", headers=auth_headers)
    assert after_delete.status_code == 401
    assert client.get("/api/v1/bills", headers=auth_headers).status_code == 401

    login = client.post(
        "/api/v1/auth/login",
        json={"username": "alice", "password": "alice12345"},
    )
    assert login.status_code == 401

    assert db_session.scalar(select(func.count()).select_from(User)) == 0
    assert db_session.scalar(select(func.count()).select_from(Transaction)) == 0
    assert db_session.scalar(select(func.count()).select_from(SavingsGoal)) == 0


def test_delete_account_requires_auth(client: TestClient) -> None:
    response = client.post(
        "/api/v1/auth/delete-account", json={"password": "whatever123"}
    )
    assert response.status_code == 401
