"""Task 1 验收测试：健康检查、认证流程、14 表结构与级联删除。"""

from __future__ import annotations

from datetime import date, datetime, timezone

import pytest
from fastapi.testclient import TestClient
from sqlalchemy import delete, func, inspect, select
from sqlalchemy.engine import Engine
from sqlalchemy.orm import Session

from app.core.security import hash_password
from app.db.models import (
    AIReport,
    Budget,
    CategoryBudget,
    CustomCategory,
    EmailVerificationCode,
    MerchantCategoryRule,
    RecurringRule,
    SavingsGoal,
    SplitBill,
    SplitGroup,
    SplitItem,
    SplitSettlement,
    Transaction,
    User,
)

EXPECTED_TABLES = {
    "users",
    "transactions",
    "custom_categories",
    "merchant_category_rules",
    "budgets",
    "split_groups",
    "split_bills",
    "split_items",
    "split_settlements",
    "ai_reports",
    "category_budgets",
    "recurring_rules",
    "savings_goals",
    "email_verification_codes",
}

CASCADE_MODELS = (
    Transaction,
    CustomCategory,
    MerchantCategoryRule,
    Budget,
    SplitGroup,
    SplitBill,
    SplitItem,
    SplitSettlement,
    AIReport,
    CategoryBudget,
    RecurringRule,
    SavingsGoal,
    EmailVerificationCode,
)


def test_health_returns_ok(client: TestClient) -> None:
    response = client.get("/health")
    assert response.status_code == 200
    body = response.json()
    assert body["status"] == "ok"
    assert body["version"] == "1.0.0"


def test_register_returns_token_and_user(client: TestClient) -> None:
    from tests.conftest import register_user_with_email

    response = register_user_with_email(
        client,
        username="  alice  ",
        password="secret123",
        email="Alice@Example.EDU.cn",
    )
    assert response.status_code == 201
    body = response.json()
    assert body["token_type"] == "bearer"
    assert body["access_token"]
    assert body["user"]["username"] == "alice"
    assert body["user"]["email"] == "alice@example.edu.cn"
    assert body["user"]["email_verified"] is True
    assert body["user"]["id"] > 0
    assert isinstance(body["user"]["created_at"], str)


def test_register_duplicate_username_returns_409(client: TestClient) -> None:
    from tests.conftest import issue_test_email_code, register_user_with_email

    assert (
        register_user_with_email(
            client, username="alice", password="secret123", email="alice1@example.edu.cn"
        ).status_code
        == 201
    )
    code2 = issue_test_email_code(client, purpose="register", email="alice2@example.edu.cn")
    duplicate = client.post(
        "/api/v1/auth/register",
        json={
            "username": "alice",
            "password": "secret123",
            "email": "alice2@example.edu.cn",
            "email_code": code2,
        },
    )
    assert duplicate.status_code == 409
    assert duplicate.json()["detail"] == "用户名已被注册"


@pytest.mark.parametrize(
    "payload",
    [
        {"username": "ab", "password": "secret123", "email": "a@example.com", "email_code": "123456"},
        {"username": "abc", "password": "12345", "email": "a@example.com", "email_code": "123456"},
        {"username": "   ", "password": "secret123", "email": "a@example.com", "email_code": "123456"},
        {"username": "a" * 33, "password": "secret123", "email": "a@example.com", "email_code": "123456"},
        {"username": "alice", "password": "secret123"},
        {"username": "alice", "password": "secret123", "email": "a@example.com", "email_code": "123"},
    ],
)
def test_register_rejects_invalid_payload(
    client: TestClient, payload: dict[str, str]
) -> None:
    response = client.post("/api/v1/auth/register", json=payload)
    assert response.status_code == 422


def test_password_hash_uses_stdlib_pbkdf2_format(
    client: TestClient, db_session: Session
) -> None:
    from tests.conftest import register_user_with_email

    response = register_user_with_email(
        client, username="hashuser", password="secret123", email="hash@example.edu.cn"
    )
    assert response.status_code == 201

    stored = db_session.scalar(select(User.password_hash).where(User.username == "hashuser"))
    assert stored is not None
    algorithm, iterations, salt_hex, hash_hex = stored.split("$")
    assert algorithm == "pbkdf2_sha256"
    assert iterations == "200000"
    assert len(bytes.fromhex(salt_hex)) == 16
    assert len(bytes.fromhex(hash_hex)) == 32


def test_login_with_correct_password_returns_token(client: TestClient) -> None:
    from tests.conftest import register_user_with_email

    assert (
        register_user_with_email(
            client, username="alice", password="secret123", email="alice@example.edu.cn"
        ).status_code
        == 201
    )

    response = client.post(
        "/api/v1/auth/login",
        json={"username": "alice", "password": "secret123"},
    )
    assert response.status_code == 200
    body = response.json()
    assert body["access_token"]
    assert body["user"]["username"] == "alice"

    email_login = client.post(
        "/api/v1/auth/login",
        json={"username": "ALICE@example.edu.cn", "password": "secret123"},
    )
    assert email_login.status_code == 200
    assert email_login.json()["user"]["username"] == "alice"


def test_login_with_wrong_password_returns_401(client: TestClient) -> None:
    from tests.conftest import register_user_with_email

    assert (
        register_user_with_email(
            client, username="alice", password="secret123", email="alice@example.edu.cn"
        ).status_code
        == 201
    )

    response = client.post(
        "/api/v1/auth/login",
        json={"username": "alice", "password": "wrongpass"},
    )
    assert response.status_code == 401


def test_login_with_unknown_user_returns_401(client: TestClient) -> None:
    response = client.post(
        "/api/v1/auth/login",
        json={"username": "nobody", "password": "secret123"},
    )
    assert response.status_code == 401


def test_me_with_valid_token_returns_current_user(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    response = client.get("/api/v1/auth/me", headers=auth_headers)
    assert response.status_code == 200
    assert response.json()["username"] == "alice"


def test_me_without_token_returns_401(client: TestClient) -> None:
    assert client.get("/api/v1/auth/me").status_code == 401


def test_me_with_malformed_token_returns_401(client: TestClient) -> None:
    headers = {"Authorization": "Bearer not-a-valid-jwt"}
    assert client.get("/api/v1/auth/me", headers=headers).status_code == 401


def test_me_with_tampered_signature_returns_401(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    token = auth_headers["Authorization"].split(" ", 1)[1]
    header, payload, signature = token.split(".")
    forged_char = "A" if signature[0] != "A" else "B"
    tampered = f"{header}.{payload}.{forged_char}{signature[1:]}"
    response = client.get(
        "/api/v1/auth/me",
        headers={"Authorization": f"Bearer {tampered}"},
    )
    assert response.status_code == 401


def test_schema_contains_exactly_fourteen_tables(db_engine: Engine) -> None:
    table_names = set(inspect(db_engine).get_table_names())
    assert table_names == EXPECTED_TABLES
    assert len(table_names) == 14


def test_deleting_user_cascades_to_all_related_rows(db_session: Session) -> None:
    now = datetime.now(timezone.utc)
    user = User(username="cascade_user", password_hash=hash_password("secret123"))
    db_session.add(user)
    db_session.commit()
    db_session.refresh(user)

    db_session.add_all(
        [
            Transaction(
                user_id=user.id,
                occurred_at=now,
                direction="expense",
                amount_cents=1234,
                category="食堂正餐",
                source="manual",
                dedup_hash="cascade-hash",
            ),
            CustomCategory(user_id=user.id, direction="expense", name="夜宵"),
            MerchantCategoryRule(
                user_id=user.id, merchant_pattern="食堂%", category="食堂正餐"
            ),
            Budget(user_id=user.id, year_month="2026-12", limit_cents=100000),
            SplitGroup(user_id=user.id, name="308 宿舍", members_json='["alice"]'),
            AIReport(
                user_id=user.id,
                year_month="2026-12",
                model_name="demo-model",
                persona="理性学长",
                summary_json="{}",
                report_markdown="# 月报",
            ),
            CategoryBudget(
                user_id=user.id,
                year_month="2026-12",
                category="食堂正餐",
                limit_cents=80000,
            ),
            RecurringRule(
                user_id=user.id,
                direction="expense",
                amount_cents=1500,
                category="食堂正餐",
                frequency="monthly",
                day_of_period=1,
                next_run_date=date(2026, 12, 1),
            ),
            SavingsGoal(
                user_id=user.id,
                name="相机",
                target_cents=300000,
            ),
            EmailVerificationCode(
                user_id=user.id,
                email="cascade@example.edu.cn",
                purpose="change_password",
                code_hash="salt$digest",
                expires_at=now,
            ),
        ]
    )
    db_session.commit()

    group = db_session.scalar(select(SplitGroup).where(SplitGroup.user_id == user.id))
    assert group is not None
    bill = SplitBill(
        user_id=user.id,
        group_id=group.id,
        title="宿舍火锅",
        bill_date=date(2026, 12, 1),
        payer_name="alice",
        total_cents=9000,
    )
    db_session.add(bill)
    db_session.commit()
    db_session.refresh(bill)

    db_session.add_all(
        [
            SplitItem(
                bill_id=bill.id,
                name="肥牛",
                quantity=2,
                price_cents=5000,
                participants_json='["alice", "bob"]',
            ),
            SplitSettlement(
                user_id=user.id,
                group_id=group.id,
                from_member="bob",
                to_member="alice",
                amount_cents=3000,
            ),
        ]
    )
    db_session.commit()

    for model in CASCADE_MODELS:
        count = db_session.scalar(select(func.count()).select_from(model))
        assert count is not None and count >= 1

    db_session.execute(delete(User).where(User.id == user.id))
    db_session.commit()

    for model in CASCADE_MODELS:
        count = db_session.scalar(select(func.count()).select_from(model))
        assert count == 0
