"""v3 年度 / 学期账单总结验收测试。"""

from __future__ import annotations

from fastapi.testclient import TestClient


def _add_bill(
    client: TestClient,
    headers: dict[str, str],
    *,
    direction: str,
    amount_cents: int,
    category: str,
    merchant: str,
    item_desc: str,
    occurred_at: str,
) -> dict[str, object]:
    response = client.post(
        "/api/v1/bills",
        headers=headers,
        json={
            "direction": direction,
            "amount_cents": amount_cents,
            "merchant": merchant,
            "item_desc": item_desc,
            "category": category,
            "occurred_at": occurred_at,
        },
    )
    assert response.status_code == 201, response.text
    return response.json()


def test_period_analytics_year_and_semester(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    assert client.get(
        "/api/v1/analytics/period",
        headers=auth_headers,
        params={"period_type": "year", "year": 2026},
    ).status_code == 200
    assert client.get("/api/v1/analytics/period").status_code == 401

    _add_bill(
        client,
        auth_headers,
        direction="expense",
        amount_cents=1000,
        category="食堂正餐",
        merchant="学校食堂",
        item_desc="一月午饭",
        occurred_at="2026-01-15T12:00:00+00:00",
    )
    latte_bill = _add_bill(
        client,
        auth_headers,
        direction="expense",
        amount_cents=2500,
        category="奶茶零食",
        merchant="瑞幸咖啡",
        item_desc="生椰拿铁",
        occurred_at="2026-03-15T12:00:00+00:00",
    )
    _add_bill(
        client,
        auth_headers,
        direction="income",
        amount_cents=150000,
        category="生活费",
        merchant="父母",
        item_desc="生活费",
        occurred_at="2026-03-20T12:00:00+00:00",
    )
    takeout_bill = _add_bill(
        client,
        auth_headers,
        direction="expense",
        amount_cents=4000,
        category="外卖聚餐",
        merchant="美团",
        item_desc="火锅外卖",
        occurred_at="2026-08-10T12:00:00+00:00",
    )
    _add_bill(
        client,
        auth_headers,
        direction="expense",
        amount_cents=1200,
        category="交通出行",
        merchant="滴滴",
        item_desc="打车",
        occurred_at="2026-09-05T12:00:00+00:00",
    )
    _add_bill(
        client,
        auth_headers,
        direction="expense",
        amount_cents=800,
        category="学习资料",
        merchant="书店",
        item_desc="教材",
        occurred_at="2027-01-10T12:00:00+00:00",
    )
    _add_bill(
        client,
        auth_headers,
        direction="expense",
        amount_cents=999,
        category="其他支出",
        merchant="去年商户",
        item_desc="去年消费",
        occurred_at="2025-12-31T12:00:00+00:00",
    )

    year_response = client.get(
        "/api/v1/analytics/period",
        headers=auth_headers,
        params={"period_type": "year", "year": 2026},
    )
    assert year_response.status_code == 200, year_response.text
    year_body = year_response.json()
    assert year_body["period_type"] == "year"
    assert year_body["period_label"] == "2026年度"
    assert year_body["start_month"] == "2026-01"
    assert year_body["end_month"] == "2026-12"
    assert year_body["total_expense_cents"] == 8700
    assert year_body["total_income_cents"] == 150000
    assert year_body["net_balance_cents"] == 141300
    assert year_body["transaction_count"] == 5

    series = {point["year_month"]: point for point in year_body["monthly_series"]}
    assert len(year_body["monthly_series"]) == 12
    assert series["2026-01"]["expense_cents"] == 1000
    assert series["2026-03"]["expense_cents"] == 2500
    assert series["2026-03"]["income_cents"] == 150000
    assert series["2026-08"]["expense_cents"] == 4000
    assert series["2026-12"]["expense_cents"] == 0
    assert series["2026-12"]["income_cents"] == 0

    breakdown = year_body["category_breakdown"]
    assert [item["category"] for item in breakdown] == [
        "外卖聚餐",
        "奶茶零食",
        "交通出行",
        "食堂正餐",
    ]
    assert breakdown[0]["amount_cents"] == 4000
    assert sum(item["amount_cents"] for item in breakdown) == 8700

    latte = year_body["latte_factor"]
    assert latte["takeout_cents"] == 4000
    assert latte["drink_snack_cents"] == 2500
    assert latte["combined_cents"] == 6500
    assert latte["combined_ratio"] == round(6500 / 8700, 4)

    top_merchants = year_body["top_merchants"]
    assert top_merchants[0] == {
        "merchant": "美团",
        "amount_cents": 4000,
        "count": 1,
    }
    assert {item["merchant"] for item in top_merchants} == {
        "美团",
        "瑞幸咖啡",
        "滴滴",
        "学校食堂",
    }
    assert year_body["max_expense_bill"]["bill_id"] == takeout_bill["id"]
    assert year_body["max_expense_bill"]["merchant"] == "美团"
    assert year_body["max_expense_bill"]["amount_cents"] == 4000
    assert year_body["most_expensive_day"] == {
        "date": "2026-08-10",
        "amount_cents": 4000,
    }

    spring = client.get(
        "/api/v1/analytics/period",
        headers=auth_headers,
        params={
            "period_type": "semester",
            "year": 2026,
            "semester": "spring",
        },
    )
    assert spring.status_code == 200, spring.text
    spring_body = spring.json()
    assert spring_body["period_label"] == "2026年春季学期"
    assert spring_body["start_month"] == "2026-02"
    assert spring_body["end_month"] == "2026-07"
    assert spring_body["total_expense_cents"] == 2500
    assert spring_body["total_income_cents"] == 150000
    assert spring_body["transaction_count"] == 2
    assert len(spring_body["monthly_series"]) == 6
    assert spring_body["monthly_series"][0]["year_month"] == "2026-02"
    assert spring_body["monthly_series"][0]["expense_cents"] == 0
    assert spring_body["max_expense_bill"]["bill_id"] == latte_bill["id"]
    assert spring_body["most_expensive_day"]["date"] == "2026-03-15"

    fall = client.get(
        "/api/v1/analytics/period",
        headers=auth_headers,
        params={
            "period_type": "semester",
            "year": 2026,
            "semester": "fall",
        },
    )
    assert fall.status_code == 200, fall.text
    fall_body = fall.json()
    assert fall_body["period_label"] == "2026年秋季学期"
    assert fall_body["start_month"] == "2026-08"
    assert fall_body["end_month"] == "2027-01"
    assert fall_body["total_expense_cents"] == 6000
    assert fall_body["total_income_cents"] == 0
    assert fall_body["transaction_count"] == 3
    assert len(fall_body["monthly_series"]) == 6
    assert fall_body["monthly_series"][-1]["year_month"] == "2027-01"
    assert fall_body["monthly_series"][-1]["expense_cents"] == 800
    assert fall_body["most_expensive_day"]["date"] == "2026-08-10"

    default_semester = client.get(
        "/api/v1/analytics/period",
        headers=auth_headers,
        params={"period_type": "semester", "year": 2026},
    )
    assert default_semester.status_code == 200
    assert len(default_semester.json()["monthly_series"]) == 6


def test_period_analytics_empty_and_validation(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    empty = client.get(
        "/api/v1/analytics/period",
        headers=auth_headers,
        params={"period_type": "year", "year": 2026},
    )
    assert empty.status_code == 200
    body = empty.json()
    assert body["total_expense_cents"] == 0
    assert body["total_income_cents"] == 0
    assert body["transaction_count"] == 0
    assert len(body["monthly_series"]) == 12
    assert all(point["expense_cents"] == 0 for point in body["monthly_series"])
    assert body["category_breakdown"] == []
    assert body["top_merchants"] == []
    assert body["max_expense_bill"] is None
    assert body["most_expensive_day"] is None

    assert (
        client.get(
            "/api/v1/analytics/period",
            headers=auth_headers,
            params={"period_type": "quarter", "year": 2026},
        ).status_code
        == 422
    )
    assert (
        client.get(
            "/api/v1/analytics/period",
            headers=auth_headers,
            params={"period_type": "year", "year": 1969},
        ).status_code
        == 422
    )
    assert (
        client.get(
            "/api/v1/analytics/period",
            headers=auth_headers,
            params={"period_type": "year", "year": 2026, "semester": "summer"},
        ).status_code
        == 422
    )
