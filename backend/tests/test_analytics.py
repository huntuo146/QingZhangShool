"""Task 4 验收测试：月度洞察、拿铁因子、异常检测、预测与预算预警。"""

from __future__ import annotations

from datetime import date, datetime, timezone
from uuid import uuid4

from fastapi.testclient import TestClient
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.db.models import Budget, Transaction, User
from app.services.analytics_service import compute_monthly_analytics


def _utc(year: int, month: int, day: int, hour: int = 12) -> datetime:
    return datetime(year, month, day, hour, tzinfo=timezone.utc)


def _user(db_session: Session, username: str = "alice") -> User:
    user = db_session.scalar(select(User).where(User.username == username))
    assert user is not None
    return user


def _add_transaction(
    db_session: Session,
    user_id: int,
    occurred_at: datetime,
    direction: str,
    amount_cents: int,
    category: str,
    merchant: str = "测试商户",
    item_desc: str = "测试商品",
) -> Transaction:
    transaction = Transaction(
        user_id=user_id,
        occurred_at=occurred_at,
        direction=direction,
        amount_cents=amount_cents,
        merchant=merchant,
        item_desc=item_desc,
        category=category,
        note="",
        source="manual",
        dedup_hash=uuid4().hex,
        is_demo=False,
    )
    db_session.add(transaction)
    return transaction


def test_analytics_requires_auth_and_valid_month(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    assert client.get("/api/v1/analytics/monthly").status_code == 401
    invalid = client.get(
        "/api/v1/analytics/monthly",
        headers=auth_headers,
        params={"month": "2026-13"},
    )
    assert invalid.status_code == 422


def test_empty_month_analytics(client: TestClient, auth_headers: dict[str, str]) -> None:
    response = client.get("/api/v1/analytics/monthly", headers=auth_headers)
    assert response.status_code == 200, response.text
    body = response.json()

    assert body["total_expense_cents"] == 0
    assert body["total_income_cents"] == 0
    assert body["net_balance_cents"] == 0
    assert body["budget_limit_cents"] == 150000
    assert body["budget_used_ratio"] == 0.0
    assert body["budget_status"] == "ok"
    assert body["latte_factor"]["combined_ratio"] == 0.0
    assert body["latte_factor"]["combined_cents"] == 0
    assert body["anomalies"] == []
    assert body["forecast"]["confidence"] == "low"
    assert body["forecast"]["projected_expense_cents"] == 0
    assert body["forecast"]["projected_remaining_cents"] == 150000
    assert body["category_breakdown"] == []
    assert body["mom_expense_delta_ratio"] is None


def test_early_month_conservative_forecast(
    db_session: Session, auth_headers: dict[str, str]
) -> None:
    alice = _user(db_session, "alice")
    _add_transaction(db_session, alice.id, _utc(2026, 12, 1), "expense", 1500, "食堂正餐")
    _add_transaction(db_session, alice.id, _utc(2026, 12, 2), "expense", 2500, "食堂正餐")
    db_session.commit()

    result = compute_monthly_analytics(
        db_session, alice.id, "2026-12", today=date(2026, 12, 2)
    )
    assert result.total_expense_cents == 4000
    assert len(result.daily_trend) == 2
    assert [point.amount_cents for point in result.daily_trend] == [1500, 2500]
    assert result.forecast.confidence == "low"
    assert result.forecast.projected_expense_cents >= result.total_expense_cents
    assert result.forecast.projected_expense_cents <= 500_000
    assert "月初样本较少" in result.forecast.note
    assert result.category_breakdown[0].category == "食堂正餐"
    assert result.category_breakdown[0].amount_cents == 4000


def test_full_month_analytics_anomalies_forecast_and_budget(
    db_session: Session, auth_headers: dict[str, str]
) -> None:
    alice = _user(db_session, "alice")

    for day, amount, category in (
        (5, 20000, "食堂正餐"),
        (12, 15000, "日用百货"),
        (20, 25000, "休闲娱乐"),
    ):
        _add_transaction(db_session, alice.id, _utc(2026, 11, day), "expense", amount, category)

    for day, amount, category in (
        (1, 2000, "食堂正餐"),
        (2, 3500, "外卖聚餐"),
        (3, 1500, "奶茶零食"),
        (4, 4000, "日用百货"),
        (5, 1200, "交通出行"),
        (6, 4200, "外卖聚餐"),
        (7, 1800, "奶茶零食"),
        (8, 3000, "学习资料"),
        (9, 2500, "休闲娱乐"),
        (10, 3800, "外卖聚餐"),
        (11, 1200, "奶茶零食"),
        (12, 2200, "食堂正餐"),
        (13, 900, "其他支出"),
        (14, 4500, "外卖聚餐"),
        (15, 1600, "奶茶零食"),
    ):
        _add_transaction(db_session, alice.id, _utc(2026, 12, day), "expense", amount, category)

    earphone = _add_transaction(
        db_session,
        alice.id,
        _utc(2026, 12, 16),
        "expense",
        89900,
        "休闲娱乐",
        merchant="京东",
        item_desc="索尼降噪蓝牙耳机",
    )
    _add_transaction(db_session, alice.id, _utc(2026, 12, 1, 8), "income", 150000, "生活费")
    db_session.commit()

    result = compute_monthly_analytics(db_session, alice.id, "2026-12", today=date(2026, 12, 16))

    assert result.total_expense_cents == 127800
    assert result.total_income_cents == 150000
    assert result.net_balance_cents == 22200
    assert result.budget_limit_cents == 150000
    assert result.budget_status == "warning"
    assert result.budget_used_ratio == round(127800 / 150000, 4)
    assert result.mom_expense_delta_ratio == round((127800 - 60000) / 60000, 4)

    assert sum(
        item.amount_cents for item in result.category_breakdown
    ) == result.total_expense_cents
    assert result.category_breakdown[0].category == "休闲娱乐"
    assert result.category_breakdown[0].amount_cents == 92400

    assert len(result.daily_trend) == 16
    assert result.daily_trend[0].date == "2026-12-01"
    assert result.daily_trend[-1].date == "2026-12-16"
    assert result.daily_trend[-1].amount_cents == 89900

    latte = result.latte_factor
    assert latte.takeout_count == 4
    assert latte.takeout_cents == 16000
    assert latte.drink_snack_count == 4
    assert latte.drink_snack_cents == 6100
    assert latte.combined_cents == 22100
    assert latte.combined_ratio == round(22100 / 127800, 4)

    assert len(result.anomalies) == 1
    anomaly = result.anomalies[0]
    assert anomaly.bill_id == earphone.id
    assert anomaly.amount_cents == 89900
    assert anomaly.category == "休闲娱乐"
    assert "IQR" in anomaly.reason
    assert "¥100.00" in anomaly.reason

    forecast = result.forecast
    assert forecast.projected_expense_cents >= result.total_expense_cents
    assert forecast.confidence == "high"
    assert "Ridge" in forecast.note
    assert forecast.projected_remaining_cents == (
        result.budget_limit_cents - forecast.projected_expense_cents
    )

    budget = Budget(user_id=alice.id, year_month="2026-12", limit_cents=255600)
    db_session.add(budget)
    db_session.commit()
    ok_result = compute_monthly_analytics(
        db_session, alice.id, "2026-12", today=date(2026, 12, 16)
    )
    assert ok_result.budget_used_ratio == 0.5
    assert ok_result.budget_status == "ok"

    budget.limit_cents = 127800
    db_session.commit()
    warning_result = compute_monthly_analytics(
        db_session, alice.id, "2026-12", today=date(2026, 12, 16)
    )
    assert warning_result.budget_used_ratio == 1.0
    assert warning_result.budget_status == "warning"

    budget.limit_cents = 63900
    db_session.commit()
    exceeded_result = compute_monthly_analytics(
        db_session, alice.id, "2026-12", today=date(2026, 12, 16)
    )
    assert exceeded_result.budget_used_ratio == 2.0
    assert exceeded_result.budget_status == "exceeded"


def test_demo_analytics_and_cross_user_isolation(
    client: TestClient,
    auth_headers: dict[str, str],
    second_user_headers: dict[str, str],
) -> None:
    loaded = client.post("/api/v1/demo/load", headers=auth_headers)
    assert loaded.status_code == 200, loaded.text

    alice_response = client.get("/api/v1/analytics/monthly", headers=auth_headers)
    assert alice_response.status_code == 200, alice_response.text
    alice_body = alice_response.json()
    assert alice_body["total_expense_cents"] > 0
    assert alice_body["category_breakdown"]
    assert alice_body["daily_trend"]
    assert alice_body["anomalies"]
    assert alice_body["latte_factor"]["combined_cents"] > 0

    bob_response = client.get("/api/v1/analytics/monthly", headers=second_user_headers)
    assert bob_response.status_code == 200, bob_response.text
    bob_body = bob_response.json()
    assert bob_body["total_expense_cents"] == 0
    assert bob_body["anomalies"] == []
    assert bob_body["category_breakdown"] == []
