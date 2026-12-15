"""v3 期间 AI 复盘验收测试：离线简报、脱敏、在线调用与密钥安全。"""

from __future__ import annotations

import json

import httpx
from fastapi.testclient import TestClient
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.db.models import AIReport

PRIVATE_BASE = "http://127.0.0.1:11434/v1"
SECRET_KEY = "sk-period-secret-777"
REPORT_MARKDOWN = (
    "## 消费画像一句话总结\n年度测试\n"
    "## 本月亮点与消费隐患\n测试\n"
    "## 下周可执行省钱行动清单\n1. 测试"
)
REQUIRED_HEADINGS = (
    "## 消费画像一句话总结",
    "## 本月亮点与消费隐患",
    "## 下周可执行省钱行动清单",
)


def test_analyze_period_requires_auth(client: TestClient) -> None:
    assert (
        client.post(
            "/api/v1/ai/analyze-period", json={"period_type": "year", "year": 2026}
        ).status_code
        == 401
    )


def test_analyze_period_offline_fallback_and_report_storage(
    client: TestClient,
    db_session: Session,
    auth_headers: dict[str, str],
) -> None:
    offline = client.post(
        "/api/v1/ai/analyze-period",
        headers=auth_headers,
        json={"period_type": "year", "year": 2026, "persona": "gentle"},
    )
    assert offline.status_code == 200, offline.text
    body = offline.json()
    assert body["source_type"] == "period_db"
    assert body["title"] == "2026年度 消费复盘"
    assert body["year_month"] == "2026年度"
    assert body["model_name"] == "offline-rule-engine"
    assert body["persona"] == "gentle"
    for heading in REQUIRED_HEADINGS:
        assert heading in body["report_markdown"]

    report = db_session.scalar(
        select(AIReport)
        .where(AIReport.user_id > 0)
        .order_by(AIReport.id.desc())
    )
    assert report is not None
    assert report.source_type == "period_db"
    assert report.year_month == "2026年度"

    explicit_offline = client.post(
        "/api/v1/ai/analyze-period",
        headers=auth_headers,
        json={
            "period_type": "semester",
            "year": 2026,
            "semester": "spring",
            "use_offline_fallback": True,
            "persona": "roast",
        },
    )
    assert explicit_offline.status_code == 200, explicit_offline.text
    assert explicit_offline.json()["title"] == "2026年春季学期 消费复盘"
    assert explicit_offline.json()["source_type"] == "period_db"

    reports = client.get("/api/v1/ai/reports", headers=auth_headers)
    assert reports.status_code == 200
    assert any(item["source_type"] == "period_db" for item in reports.json())

    incomplete = client.post(
        "/api/v1/ai/analyze-period",
        headers=auth_headers,
        json={
            "period_type": "year",
            "year": 2026,
            "api_key": SECRET_KEY,
            "persona": "rational",
        },
    )
    assert incomplete.status_code == 400
    assert SECRET_KEY not in incomplete.text


def test_analyze_period_online_payload_desensitization_and_ssrf(
    client: TestClient,
    auth_headers: dict[str, str],
    monkeypatch,
) -> None:
    bill = client.post(
        "/api/v1/bills",
        headers=auth_headers,
        json={
            "direction": "expense",
            "amount_cents": 5000,
            "merchant": "张亮麻辣烫(大学城店)",
            "item_desc": "麻辣烫套餐",
            "category": "外卖聚餐",
            "occurred_at": "2026-03-15T12:00:00+00:00",
        },
    )
    assert bill.status_code == 201, bill.text

    monkeypatch.delenv("ALLOW_PRIVATE_AI_ENDPOINTS", raising=False)
    blocked = client.post(
        "/api/v1/ai/analyze-period",
        headers=auth_headers,
        json={
            "period_type": "year",
            "year": 2026,
            "base_url": PRIVATE_BASE,
            "api_key": SECRET_KEY,
            "model_name": "test-model",
        },
    )
    assert blocked.status_code == 400
    assert SECRET_KEY not in blocked.text

    monkeypatch.setenv("ALLOW_PRIVATE_AI_ENDPOINTS", "true")
    captured: dict[str, object] = {}

    async def fake_post(self, url, **kwargs):
        captured["url"] = url
        captured["payload"] = kwargs.get("json")
        return httpx.Response(
            200,
            json={
                "choices": [
                    {
                        "message": {
                            "content": f"{REPORT_MARKDOWN}\n{SECRET_KEY}"
                        }
                    }
                ]
            },
        )

    monkeypatch.setattr(httpx.AsyncClient, "post", fake_post)

    desensitized = client.post(
        "/api/v1/ai/analyze-period",
        headers=auth_headers,
        json={
            "period_type": "year",
            "year": 2026,
            "persona": "rational",
            "desensitized": True,
            "base_url": PRIVATE_BASE,
            "api_key": SECRET_KEY,
            "model_name": "test-model",
            "enable_thinking": False,
            "reasoning_effort": "low",
            "max_tokens": 2048,
            "temperature": 0.3,
        },
    )
    assert desensitized.status_code == 200, desensitized.text
    assert SECRET_KEY not in desensitized.text
    body = desensitized.json()
    assert body["source_type"] == "period_db"
    assert body["title"] == "2026年度 消费复盘"
    payload_text = json.dumps(captured["payload"], ensure_ascii=False)
    assert "张亮麻辣烫" not in payload_text
    assert "period_db" in payload_text
    assert "2026年度" in payload_text
    assert "total_expense_cents" in payload_text
    payload = captured["payload"]
    assert isinstance(payload, dict)
    assert payload["max_tokens"] == 2048
    assert payload["temperature"] == 0.3

    plain = client.post(
        "/api/v1/ai/analyze-period",
        headers=auth_headers,
        json={
            "period_type": "year",
            "year": 2026,
            "persona": "rational",
            "desensitized": False,
            "base_url": PRIVATE_BASE,
            "api_key": SECRET_KEY,
            "model_name": "test-model",
        },
    )
    assert plain.status_code == 200, plain.text
    plain_payload = json.dumps(captured["payload"], ensure_ascii=False)
    assert "张亮麻辣烫" in plain_payload
    assert "top_merchants" in plain_payload
