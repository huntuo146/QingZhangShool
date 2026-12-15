"""v3 分类子预算验收测试：CRUD 幂等与月度进度统计。"""

from __future__ import annotations

from fastapi.testclient import TestClient


def test_category_budget_crud_upsert_and_isolation(
    client: TestClient,
    auth_headers: dict[str, str],
    second_user_headers: dict[str, str],
) -> None:
    assert client.get("/api/v1/budgets/categories").status_code == 401
    assert (
        client.put(
            "/api/v1/budgets/categories",
            json={
                "year_month": "2026-12",
                "category": "食堂正餐",
                "limit_cents": 1000,
            },
        ).status_code
        == 401
    )
    assert client.delete("/api/v1/budgets/categories/1").status_code == 401

    created = client.put(
        "/api/v1/budgets/categories",
        headers=auth_headers,
        json={
            "year_month": "2026-12",
            "category": " 食堂正餐 ",
            "limit_cents": 2000,
        },
    )
    assert created.status_code == 200, created.text
    created_body = created.json()
    budget_id = created_body["id"]
    assert created_body == {
        "id": budget_id,
        "year_month": "2026-12",
        "category": "食堂正餐",
        "limit_cents": 2000,
    }

    updated = client.put(
        "/api/v1/budgets/categories",
        headers=auth_headers,
        json={
            "year_month": "2026-12",
            "category": "食堂正餐",
            "limit_cents": 3000,
        },
    )
    assert updated.status_code == 200, updated.text
    assert updated.json()["id"] == budget_id
    assert updated.json()["limit_cents"] == 3000

    listed = client.get(
        "/api/v1/budgets/categories",
        headers=auth_headers,
        params={"month": "2026-12"},
    )
    assert listed.status_code == 200
    assert listed.json() == [
        {
            "id": budget_id,
            "year_month": "2026-12",
            "category": "食堂正餐",
            "limit_cents": 3000,
        }
    ]

    other_month = client.get(
        "/api/v1/budgets/categories",
        headers=auth_headers,
        params={"month": "2026-11"},
    )
    assert other_month.status_code == 200
    assert other_month.json() == []

    invalid_limit = client.put(
        "/api/v1/budgets/categories",
        headers=auth_headers,
        json={
            "year_month": "2026-12",
            "category": "食堂正餐",
            "limit_cents": 0,
        },
    )
    assert invalid_limit.status_code == 422

    blank_category = client.put(
        "/api/v1/budgets/categories",
        headers=auth_headers,
        json={
            "year_month": "2026-12",
            "category": "   ",
            "limit_cents": 1000,
        },
    )
    assert blank_category.status_code == 422

    invalid_month = client.get(
        "/api/v1/budgets/categories",
        headers=auth_headers,
        params={"month": "2026-13"},
    )
    assert invalid_month.status_code == 422

    bob_list = client.get(
        "/api/v1/budgets/categories",
        headers=second_user_headers,
        params={"month": "2026-12"},
    )
    assert bob_list.status_code == 200
    assert bob_list.json() == []

    cross_delete = client.delete(
        f"/api/v1/budgets/categories/{budget_id}",
        headers=second_user_headers,
    )
    assert cross_delete.status_code == 404

    deleted = client.delete(
        f"/api/v1/budgets/categories/{budget_id}", headers=auth_headers
    )
    assert deleted.status_code == 204
    assert deleted.content == b""
    missing = client.delete(
        f"/api/v1/budgets/categories/{budget_id}", headers=auth_headers
    )
    assert missing.status_code == 404


def test_monthly_analytics_includes_category_budget_progress(
    client: TestClient,
    auth_headers: dict[str, str],
) -> None:
    for category, limit_cents in (
        ("食堂正餐", 2000),
        ("外卖聚餐", 2000),
        ("奶茶零食", 2000),
    ):
        response = client.put(
            "/api/v1/budgets/categories",
            headers=auth_headers,
            json={
                "year_month": "2026-12",
                "category": category,
                "limit_cents": limit_cents,
            },
        )
        assert response.status_code == 200, response.text

    for category, amount_cents in (
        ("食堂正餐", 1000),
        ("外卖聚餐", 1600),
        ("奶茶零食", 2500),
    ):
        bill = client.post(
            "/api/v1/bills",
            headers=auth_headers,
            json={
                "direction": "expense",
                "amount_cents": amount_cents,
                "merchant": "测试商户",
                "item_desc": category,
                "category": category,
                "occurred_at": "2026-12-10T12:00:00+00:00",
            },
        )
        assert bill.status_code == 201, bill.text

    analytics = client.get(
        "/api/v1/analytics/monthly",
        headers=auth_headers,
        params={"month": "2026-12"},
    )
    assert analytics.status_code == 200, analytics.text
    budgets = {
        item["category"]: item
        for item in analytics.json()["category_budgets"]
    }
    assert set(budgets) == {"食堂正餐", "外卖聚餐", "奶茶零食"}

    assert budgets["食堂正餐"]["spent_cents"] == 1000
    assert budgets["食堂正餐"]["limit_cents"] == 2000
    assert budgets["食堂正餐"]["used_ratio"] == 0.5
    assert budgets["食堂正餐"]["status"] == "ok"

    assert budgets["外卖聚餐"]["spent_cents"] == 1600
    assert budgets["外卖聚餐"]["used_ratio"] == 0.8
    assert budgets["外卖聚餐"]["status"] == "warning"

    assert budgets["奶茶零食"]["spent_cents"] == 2500
    assert budgets["奶茶零食"]["used_ratio"] == 1.25
    assert budgets["奶茶零食"]["status"] == "exceeded"

    empty = client.get(
        "/api/v1/analytics/monthly",
        headers=auth_headers,
        params={"month": "2026-11"},
    )
    assert empty.status_code == 200
    assert empty.json()["category_budgets"] == []
