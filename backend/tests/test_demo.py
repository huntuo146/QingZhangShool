"""Task 2 验收测试：演示数据加载、幂等性、真实数据保护与跨用户隔离。"""

from __future__ import annotations

import json
from collections import Counter
from datetime import datetime, time, timezone

from fastapi.testclient import TestClient
from sqlalchemy import func, select
from sqlalchemy.orm import Session

from app.db.models import Budget, SplitBill, SplitGroup, SplitItem, Transaction, User

EXPECTED_EXPENSE_CATEGORIES = {
    "食堂正餐",
    "外卖聚餐",
    "奶茶零食",
    "学习资料",
    "日用百货",
    "交通出行",
    "休闲娱乐",
    "其他支出",
}


def _user_by_name(db_session: Session, username: str) -> User:
    user = db_session.scalar(select(User).where(User.username == username))
    assert user is not None
    return user


def _recent_months(reference_date) -> set[tuple[int, int]]:
    index = reference_date.year * 12 + reference_date.month - 1
    return {(value // 12, value % 12 + 1) for value in range(index - 2, index + 1)}


def test_demo_endpoints_require_authentication(client: TestClient) -> None:
    assert client.post("/api/v1/demo/load").status_code == 401
    assert client.delete("/api/v1/demo/clear").status_code == 401


def test_load_demo_creates_expected_data(
    client: TestClient, db_session: Session, auth_headers: dict[str, str]
) -> None:
    response = client.post("/api/v1/demo/load", headers=auth_headers)
    assert response.status_code == 200, response.text
    payload = response.json()

    assert 90 <= payload["transactions_created"] <= 120
    assert 95 <= payload["transactions_created"] <= 115
    assert payload["budgets_created"] == 3
    assert payload["split_groups_created"] == 1
    assert payload["split_bills_created"] == 3

    user = _user_by_name(db_session, "alice")
    transactions = db_session.scalars(
        select(Transaction).where(
            Transaction.user_id == user.id,
            Transaction.is_demo.is_(True),
        )
    ).all()
    assert len(transactions) == payload["transactions_created"]
    assert all(tx.source == "demo" and tx.is_demo for tx in transactions)
    assert len({tx.dedup_hash for tx in transactions}) == len(transactions)

    expense_categories = {
        tx.category for tx in transactions if tx.direction == "expense"
    }
    assert EXPECTED_EXPENSE_CATEGORIES <= expense_categories

    incomes = [tx for tx in transactions if tx.direction == "income"]
    assert incomes
    assert any(
        tx.category == "生活费" and tx.amount_cents == 150_000 for tx in incomes
    )

    category_counts = Counter(tx.category for tx in transactions)
    assert category_counts["外卖聚餐"] >= 5
    assert category_counts["奶茶零食"] >= 5

    today = datetime.now(timezone.utc).date()
    assert {(tx.occurred_at.year, tx.occurred_at.month) for tx in transactions} == _recent_months(today)
    assert max(tx.occurred_at for tx in transactions) <= datetime.combine(
        today, time(23, 59, 59)
    )

    groups = db_session.scalars(
        select(SplitGroup).where(
            SplitGroup.user_id == user.id,
            SplitGroup.is_demo.is_(True),
        )
    ).all()
    assert len(groups) == 1
    group = groups[0]
    assert group.name == "308 宿舍合买"
    assert json.loads(group.members_json) == ["我", "张三", "李四", "王五"]

    bills = db_session.scalars(
        select(SplitBill).where(SplitBill.group_id == group.id)
    ).all()
    assert len(bills) == 3
    assert {bill.payer_name for bill in bills} == {"我", "张三", "李四"}
    assert min(bill.extra_fee_cents for bill in bills) < 0

    for bill in bills:
        items = db_session.scalars(
            select(SplitItem).where(SplitItem.bill_id == bill.id)
        ).all()
        assert items
        assert bill.total_cents == sum(item.price_cents for item in items) + bill.extra_fee_cents
        assert bill.total_cents > 0
        assert bill.is_demo is True
        assert bill.is_settled is False


def test_load_demo_is_idempotent(
    client: TestClient, db_session: Session, auth_headers: dict[str, str]
) -> None:
    first = client.post("/api/v1/demo/load", headers=auth_headers)
    second = client.post("/api/v1/demo/load", headers=auth_headers)
    assert first.status_code == 200, first.text
    assert second.status_code == 200, second.text

    assert second.json()["transactions_created"] == first.json()["transactions_created"]
    assert first.json()["budgets_created"] == 3
    assert second.json()["budgets_created"] == 0
    assert second.json()["split_groups_created"] == 1
    assert second.json()["split_bills_created"] == 3

    user = _user_by_name(db_session, "alice")
    demo_transactions = db_session.scalar(
        select(func.count())
        .select_from(Transaction)
        .where(
            Transaction.user_id == user.id,
            Transaction.is_demo.is_(True),
        )
    )
    assert demo_transactions == first.json()["transactions_created"]

    demo_groups = db_session.scalar(
        select(func.count())
        .select_from(SplitGroup)
        .where(
            SplitGroup.user_id == user.id,
            SplitGroup.is_demo.is_(True),
        )
    )
    assert demo_groups == 1

    demo_bills = db_session.scalar(
        select(func.count())
        .select_from(SplitBill)
        .where(
            SplitBill.user_id == user.id,
            SplitBill.is_demo.is_(True),
        )
    )
    assert demo_bills == 3

    budgets = db_session.scalar(
        select(func.count())
        .select_from(Budget)
        .where(Budget.user_id == user.id)
    )
    assert budgets == 3


def test_clear_demo_preserves_real_data_and_other_users(
    client: TestClient,
    db_session: Session,
    auth_headers: dict[str, str],
    second_user_headers: dict[str, str],
) -> None:
    alice = _user_by_name(db_session, "alice")
    bob = _user_by_name(db_session, "bob")
    current_month = datetime.now(timezone.utc).strftime("%Y-%m")
    now = datetime.now(timezone.utc)

    real_transaction = Transaction(
        user_id=alice.id,
        occurred_at=now,
        direction="expense",
        amount_cents=888,
        merchant="真实商家",
        item_desc="真实消费",
        category="食堂正餐",
        note="",
        source="manual",
        dedup_hash="real-alice-transaction",
        is_demo=False,
    )
    real_budget = Budget(
        user_id=alice.id,
        year_month=current_month,
        limit_cents=200_000,
    )
    real_group = SplitGroup(
        user_id=alice.id,
        name="真实宿舍分账",
        members_json=json.dumps(["我", "室友"], ensure_ascii=False),
        is_demo=False,
    )
    db_session.add_all([real_transaction, real_budget, real_group])
    db_session.commit()

    bob_load = client.post("/api/v1/demo/load", headers=second_user_headers)
    assert bob_load.status_code == 200, bob_load.text
    alice_load = client.post("/api/v1/demo/load", headers=auth_headers)
    assert alice_load.status_code == 200, alice_load.text
    # alice 当月已配置自定义预算，演示数据只补齐另外两个月
    assert alice_load.json()["budgets_created"] == 2

    alice_clear = client.delete("/api/v1/demo/clear", headers=auth_headers)
    assert alice_clear.status_code == 200, alice_clear.text
    cleared = alice_clear.json()
    assert cleared["transactions_deleted"] == alice_load.json()["transactions_created"]
    assert cleared["split_groups_deleted"] == 1
    assert cleared["split_bills_deleted"] == 3

    alice_demo_transactions = db_session.scalar(
        select(func.count())
        .select_from(Transaction)
        .where(
            Transaction.user_id == alice.id,
            Transaction.is_demo.is_(True),
        )
    )
    assert alice_demo_transactions == 0
    alice_demo_groups = db_session.scalar(
        select(func.count())
        .select_from(SplitGroup)
        .where(
            SplitGroup.user_id == alice.id,
            SplitGroup.is_demo.is_(True),
        )
    )
    assert alice_demo_groups == 0
    alice_demo_bills = db_session.scalar(
        select(func.count())
        .select_from(SplitBill)
        .where(
            SplitBill.user_id == alice.id,
            SplitBill.is_demo.is_(True),
        )
    )
    assert alice_demo_bills == 0

    real_transaction_row = db_session.scalar(
        select(Transaction).where(
            Transaction.user_id == alice.id,
            Transaction.is_demo.is_(False),
        )
    )
    assert real_transaction_row is not None
    assert real_transaction_row.dedup_hash == "real-alice-transaction"

    budget_row = db_session.scalar(
        select(Budget).where(
            Budget.user_id == alice.id,
            Budget.year_month == current_month,
        )
    )
    assert budget_row is not None
    assert budget_row.limit_cents == 200_000

    real_group_row = db_session.scalar(
        select(SplitGroup).where(
            SplitGroup.user_id == alice.id,
            SplitGroup.is_demo.is_(False),
        )
    )
    assert real_group_row is not None
    assert real_group_row.name == "真实宿舍分账"

    bob_demo_transactions = db_session.scalar(
        select(func.count())
        .select_from(Transaction)
        .where(
            Transaction.user_id == bob.id,
            Transaction.is_demo.is_(True),
        )
    )
    assert bob_demo_transactions == bob_load.json()["transactions_created"]
    bob_demo_groups = db_session.scalar(
        select(func.count())
        .select_from(SplitGroup)
        .where(
            SplitGroup.user_id == bob.id,
            SplitGroup.is_demo.is_(True),
        )
    )
    assert bob_demo_groups == 1
    bob_demo_bills = db_session.scalar(
        select(func.count())
        .select_from(SplitBill)
        .where(
            SplitBill.user_id == bob.id,
            SplitBill.is_demo.is_(True),
        )
    )
    assert bob_demo_bills == 3
    bob_budgets = db_session.scalar(
        select(func.count()).select_from(Budget).where(Budget.user_id == bob.id)
    )
    assert bob_budgets == 3
