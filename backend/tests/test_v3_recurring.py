"""v3 周期账单验收测试：CRUD、自动推算、幂等入账与 12 期上限。"""

from __future__ import annotations

import hashlib
from datetime import datetime, timedelta, timezone

from fastapi.testclient import TestClient
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.db.models import RecurringRule, Transaction


def _utc_today():
    return datetime.now(timezone.utc).date()


def test_recurring_endpoints_require_auth(client: TestClient) -> None:
    assert client.get("/api/v1/recurring").status_code == 401
    assert (
        client.post(
            "/api/v1/recurring",
            json={
                "direction": "expense",
                "amount_cents": 1500,
                "category": "食堂正餐",
                "frequency": "monthly",
                "day_of_period": 1,
            },
        ).status_code
        == 401
    )
    assert client.post("/api/v1/recurring/apply-due").status_code == 401
    assert client.post("/api/v1/recurring/1/trigger").status_code == 401
    assert client.delete("/api/v1/recurring/1").status_code == 401


def test_recurring_crud_next_run_apply_trigger_and_patch(
    client: TestClient,
    db_session: Session,
    auth_headers: dict[str, str],
    second_user_headers: dict[str, str],
) -> None:
    today = _utc_today()

    invalid_monthly = client.post(
        "/api/v1/recurring",
        headers=auth_headers,
        json={
            "direction": "expense",
            "amount_cents": 1000,
            "category": "食堂正餐",
            "frequency": "monthly",
            "day_of_period": 29,
        },
    )
    assert invalid_monthly.status_code == 422
    invalid_weekly = client.post(
        "/api/v1/recurring",
        headers=auth_headers,
        json={
            "direction": "expense",
            "amount_cents": 1000,
            "category": "食堂正餐",
            "frequency": "weekly",
            "day_of_period": 8,
        },
    )
    assert invalid_weekly.status_code == 422

    weekly = client.post(
        "/api/v1/recurring",
        headers=auth_headers,
        json={
            "direction": "expense",
            "amount_cents": 1500,
            "category": "食堂正餐",
            "merchant": "学校食堂",
            "item_desc": "工作日午饭",
            "note": "",
            "frequency": "weekly",
            "day_of_period": today.isoweekday(),
        },
    )
    assert weekly.status_code == 201, weekly.text
    weekly_body = weekly.json()
    weekly_rule_id = int(weekly_body["id"])
    assert weekly_body["next_run_date"] == today.isoformat()
    assert weekly_body["is_active"] is True
    assert weekly_body["last_generated_date"] is None

    monthly_day = today.day if today.day <= 28 else 28
    monthly = client.post(
        "/api/v1/recurring",
        headers=auth_headers,
        json={
            "direction": "income",
            "amount_cents": 150000,
            "category": "生活费",
            "merchant": "父母",
            "item_desc": "每月生活费",
            "frequency": "monthly",
            "day_of_period": monthly_day,
            "next_run_date": today.isoformat(),
        },
    )
    assert monthly.status_code == 201, monthly.text
    monthly_rule_id = int(monthly.json()["id"])
    assert monthly.json()["next_run_date"] == today.isoformat()

    future = client.post(
        "/api/v1/recurring",
        headers=auth_headers,
        json={
            "direction": "expense",
            "amount_cents": 2500,
            "category": "奶茶零食",
            "merchant": "瑞幸咖啡",
            "item_desc": "拿铁",
            "frequency": "monthly",
            "day_of_period": 15,
            "next_run_date": "2030-01-15",
        },
    )
    assert future.status_code == 201, future.text
    future_rule_id = int(future.json()["id"])

    listed = client.get("/api/v1/recurring", headers=auth_headers)
    assert listed.status_code == 200
    list_body = listed.json()
    assert list_body["due_count"] == 2
    assert {item["id"] for item in list_body["items"]} == {
        weekly_rule_id,
        monthly_rule_id,
        future_rule_id,
    }

    applied = client.post("/api/v1/recurring/apply-due", headers=auth_headers)
    assert applied.status_code == 200, applied.text
    applied_body = applied.json()
    assert applied_body["created_count"] == 2
    assert len(applied_body["created_bill_ids"]) == 2

    user_id = int(
        db_session.scalar(
            select(Transaction.user_id).where(
                Transaction.id == applied_body["created_bill_ids"][0]
            )
        )
    )
    created_rows = db_session.scalars(
        select(Transaction).where(
            Transaction.id.in_(applied_body["created_bill_ids"])
        )
    ).all()
    assert len(created_rows) == 2
    assert all(row.source == "recurring" for row in created_rows)
    assert all(row.tags_json == "[]" for row in created_rows)
    assert all(row.is_demo is False for row in created_rows)
    assert all(
        (row.occurred_at.year, row.occurred_at.month, row.occurred_at.day)
        == (today.year, today.month, today.day)
        for row in created_rows
    )
    monthly_tx = next(
        row for row in created_rows if row.direction == "income"
    )
    assert monthly_tx.amount_cents == 150000
    assert monthly_tx.dedup_hash == hashlib.sha256(
        f"recurring:{monthly_rule_id}:{today.isoformat()}".encode("utf-8")
    ).hexdigest()
    weekly_tx = next(
        row for row in created_rows if row.direction == "expense"
    )
    assert weekly_tx.dedup_hash == hashlib.sha256(
        f"recurring:{weekly_rule_id}:{today.isoformat()}".encode("utf-8")
    ).hexdigest()

    second_apply = client.post(
        "/api/v1/recurring/apply-due", headers=auth_headers
    )
    assert second_apply.status_code == 200
    assert second_apply.json()["created_count"] == 0

    listed_after = client.get("/api/v1/recurring", headers=auth_headers)
    assert listed_after.json()["due_count"] == 0
    by_id = {item["id"]: item for item in listed_after.json()["items"]}
    assert by_id[weekly_rule_id]["last_generated_date"] == today.isoformat()
    assert by_id[weekly_rule_id]["next_run_date"] > today.isoformat()
    assert by_id[monthly_rule_id]["last_generated_date"] == today.isoformat()

    triggered = client.post(
        f"/api/v1/recurring/{weekly_rule_id}/trigger", headers=auth_headers
    )
    assert triggered.status_code == 200, triggered.text
    triggered_body = triggered.json()
    assert triggered_body["source"] == "recurring"
    assert triggered_body["direction"] == "expense"
    assert triggered_body["amount_cents"] == 1500
    assert triggered_body["category"] == "食堂正餐"
    assert triggered_body["merchant"] == "学校食堂"
    assert triggered_body["tags"] == []

    patched = client.patch(
        f"/api/v1/recurring/{weekly_rule_id}",
        headers=auth_headers,
        json={
            "amount_cents": 1800,
            "category": "外卖聚餐",
            "merchant": "美团",
            "item_desc": "周五晚餐",
            "note": "已更新",
            "frequency": "weekly",
            "day_of_period": 1,
            "next_run_date": "2030-01-07",
        },
    )
    assert patched.status_code == 200, patched.text
    patched_body = patched.json()
    assert patched_body["amount_cents"] == 1800
    assert patched_body["category"] == "外卖聚餐"
    assert patched_body["merchant"] == "美团"
    assert patched_body["item_desc"] == "周五晚餐"
    assert patched_body["note"] == "已更新"
    assert patched_body["next_run_date"] == "2030-01-07"

    bad_patch_day = client.patch(
        f"/api/v1/recurring/{weekly_rule_id}",
        headers=auth_headers,
        json={"day_of_period": 8},
    )
    assert bad_patch_day.status_code == 400
    bad_patch_month = client.patch(
        f"/api/v1/recurring/{weekly_rule_id}",
        headers=auth_headers,
        json={"frequency": "monthly", "day_of_period": 29},
    )
    assert bad_patch_month.status_code == 400

    paused = client.patch(
        f"/api/v1/recurring/{weekly_rule_id}",
        headers=auth_headers,
        json={"is_active": False},
    )
    assert paused.status_code == 200
    assert paused.json()["is_active"] is False

    cross_patch = client.patch(
        f"/api/v1/recurring/{weekly_rule_id}",
        headers=second_user_headers,
        json={"amount_cents": 9999},
    )
    assert cross_patch.status_code == 404
    cross_trigger = client.post(
        f"/api/v1/recurring/{weekly_rule_id}/trigger",
        headers=second_user_headers,
    )
    assert cross_trigger.status_code == 404
    cross_delete = client.delete(
        f"/api/v1/recurring/{weekly_rule_id}",
        headers=second_user_headers,
    )
    assert cross_delete.status_code == 404

    deleted = client.delete(
        f"/api/v1/recurring/{weekly_rule_id}", headers=auth_headers
    )
    assert deleted.status_code == 204
    assert deleted.content == b""
    missing = client.delete(
        f"/api/v1/recurring/{weekly_rule_id}", headers=auth_headers
    )
    assert missing.status_code == 404
    assert user_id > 0


def test_recurring_apply_due_caps_at_twelve_per_rule(
    client: TestClient,
    db_session: Session,
    auth_headers: dict[str, str],
) -> None:
    today = _utc_today()
    old_due = today - timedelta(days=400)
    created = client.post(
        "/api/v1/recurring",
        headers=auth_headers,
        json={
            "direction": "expense",
            "amount_cents": 990,
            "category": "其他支出",
            "merchant": "测试商户",
            "item_desc": "长期补记",
            "frequency": "monthly",
            "day_of_period": 1,
            "next_run_date": old_due.isoformat(),
        },
    )
    assert created.status_code == 201, created.text
    rule_id = int(created.json()["id"])

    applied = client.post("/api/v1/recurring/apply-due", headers=auth_headers)
    assert applied.status_code == 200, applied.text
    body = applied.json()
    assert body["created_count"] == 12
    assert len(body["created_bill_ids"]) == 12

    rows = db_session.scalars(
        select(Transaction).where(
            Transaction.source == "recurring"
        )
    ).all()
    assert len(rows) == 12
    assert len({row.dedup_hash for row in rows}) == 12

    rule = db_session.scalar(
        select(RecurringRule).where(RecurringRule.id == rule_id)
    )
    assert rule is not None
    assert rule.next_run_date <= today
    assert rule.last_generated_date is not None
    assert rule.last_generated_date <= today
