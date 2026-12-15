"""v3 一句话 AI 速记验收测试：本地中文规则与 AI 回退链路。"""

from __future__ import annotations

import json

import httpx
from fastapi.testclient import TestClient

PRIVATE_BASE = "http://127.0.0.1:11434/v1"
SECRET_KEY = "sk-quick-secret-888"


def test_quick_parse_requires_auth_and_validates_input(client: TestClient) -> None:
    assert (
        client.post(
            "/api/v1/ai/quick-parse", json={"text": "午饭15块"}
        ).status_code
        == 401
    )


def test_quick_parse_local_rule_multi_items_amounts_dates_and_income(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    response = client.post(
        "/api/v1/ai/quick-parse",
        headers=auth_headers,
        json={
            "text": "食堂午饭15块，顺手买瑞幸咖啡18.5，又打车3块",
            "reference_date": "2026-12-10",
        },
    )
    assert response.status_code == 200, response.text
    body = response.json()
    assert body["engine_used"] == "local_rule"
    assert body["fallback_reason"] is None
    items = body["items"]
    assert len(items) == 3
    assert [item["amount_cents"] for item in items] == [1500, 1850, 300]
    assert all(item["direction"] == "expense" for item in items)
    assert [item["category"] for item in items] == [
        "食堂正餐",
        "奶茶零食",
        "交通出行",
    ]
    assert all(item["occurred_date"] == "2026-12-10" for item in items)
    assert items[0]["merchant"] == "食堂"
    assert items[1]["merchant"] == "瑞幸咖啡"

    income_response = client.post(
        "/api/v1/ai/quick-parse",
        headers=auth_headers,
        json={
            "text": "今天生活费1500元；昨天兼职200；前天奖学金¥500；红包50；报销120块",
            "reference_date": "2026-12-10",
        },
    )
    assert income_response.status_code == 200, income_response.text
    income_items = income_response.json()["items"]
    assert len(income_items) == 5
    assert [item["amount_cents"] for item in income_items] == [
        150000,
        20000,
        50000,
        5000,
        12000,
    ]
    assert all(item["direction"] == "income" for item in income_items)
    assert [item["category"] for item in income_items] == [
        "生活费",
        "兼职收入",
        "奖学金",
        "其他收入",
        "其他收入",
    ]
    assert income_items[0]["occurred_date"] == "2026-12-10"
    assert income_items[1]["occurred_date"] == "2026-12-09"
    assert income_items[2]["occurred_date"] == "2026-12-08"

    special_amounts = client.post(
        "/api/v1/ai/quick-parse",
        headers=auth_headers,
        json={
            "text": "18块5；3块5毛；火锅¥25；12块5",
            "reference_date": "2026-12-10",
        },
    )
    assert special_amounts.status_code == 200, special_amounts.text
    amounts = [
        item["amount_cents"] for item in special_amounts.json()["items"]
    ]
    assert amounts == [1850, 350, 2500, 1250]

    split_words = client.post(
        "/api/v1/ai/quick-parse",
        headers=auth_headers,
        json={
            "text": "早饭5块，又买奶茶12块，还买了水果3块",
            "reference_date": "2026-12-10",
        },
    )
    assert split_words.status_code == 200, split_words.text
    split_items = split_words.json()["items"]
    assert [item["amount_cents"] for item in split_items] == [500, 1200, 300]
    assert len(split_items) == 3

    hashtag_response = client.post(
        "/api/v1/ai/quick-parse",
        headers=auth_headers,
        json={
            "text": "买教材#学习 #开学 32.5元",
            "reference_date": "2026-12-10",
        },
    )
    assert hashtag_response.status_code == 200, hashtag_response.text
    tag_item = hashtag_response.json()["items"][0]
    assert tag_item["amount_cents"] == 3250
    assert tag_item["tags"] == ["学习", "开学"]
    assert tag_item["category"] == "学习资料"

    no_amount = client.post(
        "/api/v1/ai/quick-parse",
        headers=auth_headers,
        json={"text": "今天很开心", "reference_date": "2026-12-10"},
    )
    assert no_amount.status_code == 400
    assert "金额" in no_amount.json()["detail"]

    blank = client.post(
        "/api/v1/ai/quick-parse",
        headers=auth_headers,
        json={"text": "   "},
    )
    assert blank.status_code == 422

    bad_date = client.post(
        "/api/v1/ai/quick-parse",
        headers=auth_headers,
        json={"text": "午饭12块", "reference_date": "2026-02-30"},
    )
    assert bad_date.status_code == 422


def test_quick_parse_ai_success_and_fallback(
    client: TestClient,
    auth_headers: dict[str, str],
    monkeypatch,
) -> None:
    monkeypatch.setenv("ALLOW_PRIVATE_AI_ENDPOINTS", "true")
    captured: dict[str, object] = {}

    ai_items = [
        {
            "direction": "expense",
            "amount_cents": 1850,
            "category": "奶茶零食",
            "merchant": "瑞幸",
            "item_desc": "生椰拿铁",
            "occurred_date": "2026-12-10",
            "note": "",
            "tags": ["咖啡"],
        }
    ]

    async def fake_success(self, url, **kwargs):
        captured["url"] = url
        captured["payload"] = kwargs.get("json")
        return httpx.Response(
            200,
            json={
                "choices": [
                    {
                        "message": {
                            "content": "```json\n"
                            + json.dumps(ai_items, ensure_ascii=False)
                            + "\n```"
                        }
                    }
                ]
            },
        )

    monkeypatch.setattr(httpx.AsyncClient, "post", fake_success)
    ai_response = client.post(
        "/api/v1/ai/quick-parse",
        headers=auth_headers,
        json={
            "text": "瑞幸拿铁18块5",
            "reference_date": "2026-12-10",
            "base_url": PRIVATE_BASE,
            "api_key": SECRET_KEY,
            "model_name": "test-model",
        },
    )
    assert ai_response.status_code == 200, ai_response.text
    assert SECRET_KEY not in ai_response.text
    ai_body = ai_response.json()
    assert ai_body["engine_used"] == "ai"
    assert ai_body["fallback_reason"] is None
    assert ai_body["items"][0]["amount_cents"] == 1850
    assert ai_body["items"][0]["merchant"] == "瑞幸"
    payload_text = json.dumps(captured["payload"], ensure_ascii=False)
    assert "瑞幸拿铁18块5" in payload_text
    assert "2026-12-10" in payload_text

    async def fake_failure(self, url, **kwargs):
        raise httpx.ConnectError(f"connection failed {SECRET_KEY}")

    monkeypatch.setattr(httpx.AsyncClient, "post", fake_failure)
    fallback_response = client.post(
        "/api/v1/ai/quick-parse",
        headers=auth_headers,
        json={
            "text": "食堂午饭15块",
            "reference_date": "2026-12-10",
            "base_url": PRIVATE_BASE,
            "api_key": SECRET_KEY,
            "model_name": "test-model",
        },
    )
    assert fallback_response.status_code == 200, fallback_response.text
    assert SECRET_KEY not in fallback_response.text
    fallback_body = fallback_response.json()
    assert fallback_body["engine_used"] == "local_rule"
    assert fallback_body["fallback_reason"]
    assert SECRET_KEY not in fallback_body["fallback_reason"]
    assert fallback_body["items"][0]["amount_cents"] == 1500

    async def fake_invalid_json(self, url, **kwargs):
        return httpx.Response(
            200,
            json={"choices": [{"message": {"content": "这不是 JSON"}}]},
        )

    monkeypatch.setattr(httpx.AsyncClient, "post", fake_invalid_json)
    invalid_response = client.post(
        "/api/v1/ai/quick-parse",
        headers=auth_headers,
        json={
            "text": "奶茶12块",
            "reference_date": "2026-12-10",
            "base_url": PRIVATE_BASE,
            "api_key": SECRET_KEY,
            "model_name": "test-model",
        },
    )
    assert invalid_response.status_code == 200, invalid_response.text
    assert invalid_response.json()["engine_used"] == "local_rule"
    assert "格式" in invalid_response.json()["fallback_reason"]


def test_quick_parse_blocks_private_ai_endpoint(
    client: TestClient, auth_headers: dict[str, str], monkeypatch
) -> None:
    monkeypatch.delenv("ALLOW_PRIVATE_AI_ENDPOINTS", raising=False)
    response = client.post(
        "/api/v1/ai/quick-parse",
        headers=auth_headers,
        json={
            "text": "午饭15块",
            "reference_date": "2026-12-10",
            "base_url": PRIVATE_BASE,
            "api_key": SECRET_KEY,
            "model_name": "test-model",
        },
    )
    assert response.status_code == 400
    assert SECRET_KEY not in response.text
