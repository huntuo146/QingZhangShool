"""Task 7 验收测试：AI 顾问、SSRF、密钥零泄漏、强脱敏与离线兜底。"""

from __future__ import annotations

import csv
import io
import json
from datetime import datetime, timezone

import httpx
from fastapi.testclient import TestClient
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.db.models import AIReport, User
from app.services.ai_service import validate_ai_base_url

SECRET_KEY = "sk-secret-test-key-999"
PRIVATE_BASE = "http://127.0.0.1:11434/v1"
REPORT_MARKDOWN = "## 消费画像一句话总结\n测试\n## 本月亮点与消费隐患\n测试\n## 下周可执行省钱行动清单\n1. 测试"
REQUIRED_HEADINGS = (
    "## 消费画像一句话总结",
    "## 本月亮点与消费隐患",
    "## 下周可执行省钱行动清单",
)
SENSITIVE_VALUES = (
    "张三真名",
    "420000219820261201998877",
    "13812345678",
    "440106200401011234",
    "stu@campus.edu.cn",
    "南区3栋308室",
    "李四",
    "王小明",
)


def _enable_private_ai(monkeypatch) -> None:
    monkeypatch.setenv("ALLOW_PRIVATE_AI_ENDPOINTS", "true")


def _mock_ai_success(monkeypatch, captured: dict[str, object]) -> None:
    async def fake_post(self, url, **kwargs):
        captured["url"] = url
        captured["payload"] = kwargs.get("json")
        return httpx.Response(
            200,
            json={"choices": [{"message": {"content": REPORT_MARKDOWN}}]},
        )

    monkeypatch.setattr(httpx.AsyncClient, "post", fake_post)


def _mock_status(monkeypatch, status_code: int, text: str) -> None:
    async def fake_post(self, url, **kwargs):
        return httpx.Response(status_code, text=text)

    monkeypatch.setattr(httpx.AsyncClient, "post", fake_post)


def _mock_exception(monkeypatch, exception: Exception) -> None:
    async def fake_post(self, url, **kwargs):
        raise exception

    monkeypatch.setattr(httpx.AsyncClient, "post", fake_post)


def _wechat_csv_bytes() -> bytes:
    rows = [
        ["微信支付账单明细"],
        ["微信昵称：张三真名"],
        ["起始时间：[2026-12-01 00:00:00]"],
        ["终止时间：[2026-12-31 23:59:59]"],
        ["导出类型：[全部]"],
        ["----------------------微信支付账单明细列表--------------------"],
        [
            "交易时间",
            "交易类型",
            "交易对方",
            "商品",
            "收/支",
            "金额(元)",
            "支付方式",
            "当前状态",
            "交易单号",
            "商户单号",
            "备注",
        ],
        [
            "2026-12-01 12:00:00",
            "转账",
            "微信转账-李四",
            "手机号13812345678 身份证440106200401011234 邮箱stu@campus.edu.cn 地址南区3栋308室",
            "支出",
            "¥88.88",
            "零钱",
            "支付成功",
            "420000219820261201998877",
            "",
            "转账给李四 单号420000219820261201998877",
        ],
        [
            "2026-12-01 18:00:00",
            "转账",
            "王小明",
            "/",
            "支出",
            "¥50.00",
            "零钱",
            "支付成功",
            "420000219820261201998888",
            "",
            "",
        ],
        [
            "2026-12-02 09:00:00",
            "商户消费",
            "学校食堂",
            "午餐",
            "支出",
            "¥15.00",
            "零钱",
            "支付成功",
            "TXN-2",
            "",
            "",
        ],
    ]
    buffer = io.StringIO()
    csv.writer(buffer).writerows(rows)
    return buffer.getvalue().encode("utf-8-sig")


def _simple_csv_bytes() -> bytes:
    rows = [
        ["时间", "收/支", "金额", "交易对方", "商品", "交易单号"],
        ["2026-12-01 12:00:00", "支出", "25.00", "学校食堂", "午餐", "T-1"],
    ]
    buffer = io.StringIO()
    csv.writer(buffer).writerows(rows)
    return buffer.getvalue().encode("utf-8-sig")


def test_ai_endpoints_require_authentication(client: TestClient) -> None:
    files = {"file": ("bill.csv", b"not-a-bill", "text/csv")}
    assert (
        client.post(
            "/api/v1/ai/test",
            json={
                "base_url": PRIVATE_BASE,
                "api_key": SECRET_KEY,
                "model_name": "test-model",
            },
        ).status_code
        == 401
    )
    assert client.post("/api/v1/ai/analyze", json={}).status_code == 401
    assert (
        client.post("/api/v1/ai/desensitize-file", files=files).status_code
        == 401
    )
    assert (
        client.post(
            "/api/v1/ai/analyze-file",
            files=files,
            data={"persona": "rational"},
        ).status_code
        == 401
    )
    assert client.get("/api/v1/ai/reports").status_code == 401


def test_ssrf_blocks_private_and_metadata_endpoints(
    client: TestClient, auth_headers: dict[str, str], monkeypatch
) -> None:
    private_urls = [
        PRIVATE_BASE,
        "http://169.254.169.254/latest/meta-data/",
        "http://192.168.1.10:11434/v1",
    ]
    for url in private_urls:
        test_response = client.post(
            "/api/v1/ai/test",
            headers=auth_headers,
            json={
                "base_url": url,
                "api_key": SECRET_KEY,
                "model_name": "test-model",
            },
        )
        assert test_response.status_code == 400
        assert "安全策略" in test_response.json()["detail"]

        analyze_response = client.post(
            "/api/v1/ai/analyze",
            headers=auth_headers,
            json={
                "year_month": "2026-12",
                "persona": "rational",
                "desensitized": True,
                "base_url": url,
                "api_key": SECRET_KEY,
                "model_name": "test-model",
            },
        )
        assert analyze_response.status_code == 400

    monkeypatch.setenv("ALLOW_PRIVATE_AI_ENDPOINTS", "true")
    allowed = validate_ai_base_url(PRIVATE_BASE, True)
    assert allowed == PRIVATE_BASE + "/chat/completions"


def test_key_not_leaked_in_errors_or_logs(
    client: TestClient, auth_headers: dict[str, str], monkeypatch, caplog
) -> None:
    _enable_private_ai(monkeypatch)
    _mock_status(monkeypatch, 401, f"invalid key {SECRET_KEY}")

    test_response = client.post(
        "/api/v1/ai/test",
        headers=auth_headers,
        json={
            "base_url": PRIVATE_BASE,
            "api_key": SECRET_KEY,
            "model_name": "test-model",
        },
    )
    assert test_response.status_code == 200
    assert test_response.json()["ok"] is False
    assert SECRET_KEY not in test_response.text

    analyze_response = client.post(
        "/api/v1/ai/analyze",
        headers=auth_headers,
        json={
            "persona": "rational",
            "desensitized": True,
            "base_url": PRIVATE_BASE,
            "api_key": SECRET_KEY,
            "model_name": "test-model",
        },
    )
    assert analyze_response.status_code == 502
    assert SECRET_KEY not in analyze_response.text

    file_response = client.post(
        "/api/v1/ai/analyze-file",
        headers=auth_headers,
        files={"file": ("wechat.csv", _wechat_csv_bytes(), "text/csv")},
        data={
            "persona": "rational",
            "use_offline_fallback": "false",
            "base_url": PRIVATE_BASE,
            "api_key": SECRET_KEY,
            "model_name": "test-model",
        },
    )
    assert file_response.status_code == 502
    assert SECRET_KEY not in file_response.text

    _mock_exception(
        monkeypatch,
        httpx.ConnectError(f"connection failed {SECRET_KEY}"),
    )
    error_response = client.post(
        "/api/v1/ai/test",
        headers=auth_headers,
        json={
            "base_url": PRIVATE_BASE,
            "api_key": SECRET_KEY,
            "model_name": "test-model",
        },
    )
    assert error_response.status_code == 200
    assert SECRET_KEY not in error_response.text
    assert SECRET_KEY not in caplog.text


def test_key_scrubbed_from_successful_report_and_database(
    client: TestClient,
    db_session: Session,
    auth_headers: dict[str, str],
    monkeypatch,
) -> None:
    _enable_private_ai(monkeypatch)

    async def fake_post(self, url, **kwargs):
        return httpx.Response(
            200,
            json={
                "choices": [
                    {"message": {"content": f"报告内容包含 {SECRET_KEY}"}}
                ]
            },
        )

    monkeypatch.setattr(httpx.AsyncClient, "post", fake_post)
    response = client.post(
        "/api/v1/ai/analyze",
        headers=auth_headers,
        json={
            "persona": "rational",
            "desensitized": True,
            "base_url": PRIVATE_BASE,
            "api_key": SECRET_KEY,
            "model_name": "test-model",
        },
    )
    assert response.status_code == 200
    assert SECRET_KEY not in response.text

    user = db_session.scalar(select(User).where(User.username == "alice"))
    assert user is not None
    report = db_session.scalar(
        select(AIReport)
        .where(AIReport.user_id == user.id)
        .order_by(AIReport.id.desc())
    )
    assert report is not None
    fields = [
        str(getattr(report, column.name))
        for column in AIReport.__table__.columns
    ]
    assert SECRET_KEY not in " ".join(fields)


def test_monthly_desensitized_switch(
    client: TestClient, auth_headers: dict[str, str], monkeypatch
) -> None:
    _enable_private_ai(monkeypatch)
    merchant = "张亮麻辣烫(大学城店)"
    bill = client.post(
        "/api/v1/bills",
        headers=auth_headers,
        json={
            "direction": "expense",
            "amount_cents": 50000,
            "merchant": merchant,
            "item_desc": "麻辣烫套餐",
            "category": "外卖聚餐",
            "note": "",
        },
    )
    assert bill.status_code == 201, bill.text

    current_month = datetime.now(timezone.utc).strftime("%Y-%m")
    captured: dict[str, object] = {}
    _mock_ai_success(monkeypatch, captured)

    desensitized_response = client.post(
        "/api/v1/ai/analyze",
        headers=auth_headers,
        json={
            "year_month": current_month,
            "persona": "rational",
            "desensitized": True,
            "base_url": PRIVATE_BASE,
            "api_key": SECRET_KEY,
            "model_name": "test-model",
        },
    )
    assert desensitized_response.status_code == 200, desensitized_response.text
    desensitized_payload = json.dumps(captured["payload"], ensure_ascii=False)
    assert merchant not in desensitized_payload

    plain_response = client.post(
        "/api/v1/ai/analyze",
        headers=auth_headers,
        json={
            "year_month": current_month,
            "persona": "rational",
            "desensitized": False,
            "base_url": PRIVATE_BASE,
            "api_key": SECRET_KEY,
            "model_name": "test-model",
        },
    )
    assert plain_response.status_code == 200, plain_response.text
    plain_payload = json.dumps(captured["payload"], ensure_ascii=False)
    assert merchant in plain_payload


def test_file_desensitization_preview_and_llm_payload(
    client: TestClient,
    db_session: Session,
    auth_headers: dict[str, str],
    monkeypatch,
) -> None:
    _enable_private_ai(monkeypatch)
    content = _wechat_csv_bytes()

    preview = client.post(
        "/api/v1/ai/desensitize-file",
        headers=auth_headers,
        files={"file": ("wechat.csv", content, "text/csv")},
    )
    assert preview.status_code == 200, preview.text
    preview_body = preview.json()
    assert preview_body["redaction_stats"]["header_stripped"] is True
    assert preview_body["redaction_stats"]["total_redacted"] >= 6
    preview_text = json.dumps(preview_body, ensure_ascii=False)
    for secret in SENSITIVE_VALUES:
        assert secret not in preview_text

    captured: dict[str, object] = {}
    _mock_ai_success(monkeypatch, captured)
    response = client.post(
        "/api/v1/ai/analyze-file",
        headers=auth_headers,
        files={"file": ("wechat.csv", content, "text/csv")},
        data={
            "persona": "rational",
            "use_offline_fallback": "false",
            "base_url": PRIVATE_BASE,
            "api_key": SECRET_KEY,
            "model_name": "test-model",
        },
    )
    assert response.status_code == 200, response.text
    payload_text = json.dumps(captured["payload"], ensure_ascii=False)
    for secret in SENSITIVE_VALUES:
        assert secret not in payload_text
    assert "summary_stats" in payload_text
    assert "total_expense_cents" in payload_text

    report_body = response.json()
    assert report_body["source_type"] == "exported_file"
    assert report_body["redaction_stats"] is not None

    user = db_session.scalar(select(User).where(User.username == "alice"))
    assert user is not None
    report = db_session.scalar(
        select(AIReport)
        .where(
            AIReport.user_id == user.id,
            AIReport.source_type == "exported_file",
        )
        .order_by(AIReport.id.desc())
    )
    assert report is not None
    fields = [
        str(getattr(report, column.name))
        for column in AIReport.__table__.columns
    ]
    stored_text = " ".join(fields)
    for secret in SENSITIVE_VALUES:
        assert secret not in stored_text
    assert SECRET_KEY not in stored_text


def test_offline_fallback_and_report_history(
    client: TestClient,
    auth_headers: dict[str, str],
    second_user_headers: dict[str, str],
) -> None:
    monthly = client.post(
        "/api/v1/ai/analyze",
        headers=auth_headers,
        json={"use_offline_fallback": True, "persona": "gentle"},
    )
    assert monthly.status_code == 200, monthly.text
    monthly_body = monthly.json()
    for heading in REQUIRED_HEADINGS:
        assert heading in monthly_body["report_markdown"]
    assert monthly_body["source_type"] == "monthly_db"
    assert monthly_body["model_name"] == "offline-rule-engine"
    assert monthly_body["redaction_stats"] is None

    file_response = client.post(
        "/api/v1/ai/analyze-file",
        headers=auth_headers,
        files={"file": ("simple.csv", _simple_csv_bytes(), "text/csv")},
        data={"persona": "roast", "use_offline_fallback": "true"},
    )
    assert file_response.status_code == 200, file_response.text
    file_body = file_response.json()
    for heading in REQUIRED_HEADINGS:
        assert heading in file_body["report_markdown"]
    assert file_body["source_type"] == "exported_file"
    assert file_body["model_name"] == "offline-rule-engine"
    assert file_body["redaction_stats"] is not None

    reports = client.get("/api/v1/ai/reports", headers=auth_headers)
    assert reports.status_code == 200
    items = reports.json()
    assert len(items) == 2
    assert {item["source_type"] for item in items} == {
        "monthly_db",
        "exported_file",
    }
    ids = [item["id"] for item in items]
    assert ids == sorted(ids, reverse=True)

    bob_reports = client.get(
        "/api/v1/ai/reports", headers=second_user_headers
    )
    assert bob_reports.status_code == 200
    assert bob_reports.json() == []


def test_ai_report_rename_and_delete(
    client: TestClient,
    auth_headers: dict[str, str],
    second_user_headers: dict[str, str],
) -> None:
    """AI 报告重命名/删除：默认标题、422 校验、越权 404 与 204 删除。"""
    created = client.post(
        "/api/v1/ai/analyze",
        headers=auth_headers,
        json={"use_offline_fallback": True, "persona": "rational"},
    )
    assert created.status_code == 200, created.text
    report = created.json()
    report_id = int(report["id"])
    assert isinstance(report["title"], str) and report["title"].strip()
    assert report["title"].endswith("消费复盘")

    renamed = client.patch(
        f"/api/v1/ai/reports/{report_id}",
        headers=auth_headers,
        json={"title": "  12 月食堂复盘  "},
    )
    assert renamed.status_code == 200, renamed.text
    assert renamed.json()["title"] == "12 月食堂复盘"

    blank = client.patch(
        f"/api/v1/ai/reports/{report_id}",
        headers=auth_headers,
        json={"title": "   "},
    )
    assert blank.status_code == 422

    empty = client.patch(
        f"/api/v1/ai/reports/{report_id}",
        headers=auth_headers,
        json={"title": ""},
    )
    assert empty.status_code == 422

    cross_patch = client.patch(
        f"/api/v1/ai/reports/{report_id}",
        headers=second_user_headers,
        json={"title": "越权改名"},
    )
    assert cross_patch.status_code == 404

    cross_delete = client.delete(
        f"/api/v1/ai/reports/{report_id}", headers=second_user_headers
    )
    assert cross_delete.status_code == 404

    still_there = client.get("/api/v1/ai/reports", headers=auth_headers)
    assert still_there.status_code == 200
    assert any(item["id"] == report_id for item in still_there.json())

    deleted = client.delete(
        f"/api/v1/ai/reports/{report_id}", headers=auth_headers
    )
    assert deleted.status_code == 204

    after = client.get("/api/v1/ai/reports", headers=auth_headers)
    assert after.status_code == 200
    assert all(item["id"] != report_id for item in after.json())

    missing = client.delete(
        f"/api/v1/ai/reports/{report_id}", headers=auth_headers
    )
    assert missing.status_code == 404



def test_ai_models_fetch_and_ssrf_and_sanitization(
    client: TestClient,
    auth_headers: dict[str, str],
    monkeypatch,
) -> None:
    """校验 /api/v1/ai/models 的 SSRF 防护、URL 归一化、模型去重排序与密钥脱敏。"""
    # 1) 生产默认策略拦截私网地址
    blocked = client.post(
        "/api/v1/ai/models",
        headers=auth_headers,
        json={"base_url": PRIVATE_BASE, "api_key": SECRET_KEY},
    )
    assert blocked.status_code == 400

    # 2) 允许私网后验证 /chat/completions 自动归一化为 /models 并正确解析排序
    _enable_private_ai(monkeypatch)
    captured: dict[str, object] = {}

    async def fake_get_ok(self, url, **kwargs):
        captured["url"] = url
        captured["headers"] = kwargs.get("headers")
        return httpx.Response(
            200,
            json={
                "data": [
                    {"id": "deepseek-reasoner"},
                    {"id": "deepseek-chat"},
                    {"id": "deepseek-chat"},
                ]
            },
        )

    monkeypatch.setattr(httpx.AsyncClient, "get", fake_get_ok)
    ok_res = client.post(
        "/api/v1/ai/models",
        headers=auth_headers,
        json={
            "base_url": f"{PRIVATE_BASE}/chat/completions",
            "api_key": SECRET_KEY,
        },
    )
    assert ok_res.status_code == 200, ok_res.text
    body = ok_res.json()
    assert body["ok"] is True
    assert body["models"] == ["deepseek-chat", "deepseek-reasoner"]
    assert captured["url"] == f"{PRIVATE_BASE}/models"

    # 3) 上游异常含 api_key 原文时必须彻底脱敏
    async def fake_get_err(self, url, **kwargs):
        raise httpx.ConnectError(f"failed with {SECRET_KEY}")

    monkeypatch.setattr(httpx.AsyncClient, "get", fake_get_err)
    err_res = client.post(
        "/api/v1/ai/models",
        headers=auth_headers,
        json={"base_url": PRIVATE_BASE, "api_key": SECRET_KEY},
    )
    assert err_res.status_code == 200
    err_body = err_res.json()
    assert err_body["ok"] is False
    assert err_body["models"] == []
    assert SECRET_KEY not in err_body["message"]



def test_ai_custom_persona_prompt(
    client: TestClient,
    auth_headers: dict[str, str],
    monkeypatch,
) -> None:
    """校验自定义人设在月度分析与文件分析中注入 System Prompt 且离线兜底正常。"""
    _enable_private_ai(monkeypatch)
    captured: dict[str, object] = {}
    _mock_ai_success(monkeypatch, captured)

    custom_prompt = "像严厉的理财教练，每条建议都要给出每周省钱金额"
    res = client.post(
        "/api/v1/ai/analyze",
        headers=auth_headers,
        json={
            "year_month": "2026-12",
            "persona": "custom",
            "custom_persona_prompt": custom_prompt,
            "desensitized": True,
            "use_offline_fallback": False,
            "base_url": PRIVATE_BASE,
            "api_key": SECRET_KEY,
            "model_name": "deepseek-chat",
        },
    )
    assert res.status_code == 200, res.text
    assert res.json()["persona"] == "custom"
    payload = captured["payload"]
    assert isinstance(payload, dict)
    system_content = payload["messages"][0]["content"]
    assert custom_prompt in system_content

    offline_file = client.post(
        "/api/v1/ai/analyze-file",
        headers=auth_headers,
        files={"file": ("simple.csv", _simple_csv_bytes(), "text/csv")},
        data={
            "persona": "custom",
            "custom_persona_prompt": custom_prompt,
            "use_offline_fallback": "true",
        },
    )
    assert offline_file.status_code == 200, offline_file.text
    assert offline_file.json()["persona"] == "custom"
    assert custom_prompt[:10] in offline_file.json()["report_markdown"]


def test_ai_empty_content_retry_and_think_strip(
    client: TestClient,
    db_session: Session,
    auth_headers: dict[str, str],
    monkeypatch,
) -> None:
    """校验空 content 自动重试成功、<think> 剥离、多段列表解析，以及连续空内容绝不写入空报告。"""
    _enable_private_ai(monkeypatch)

    # 1) 第一次返回空 content（推理耗尽 length），自动重试第二次返回带 <think> 与多段 list content
    calls = {"count": 0}

    async def fake_post_retry_ok(self, url, **kwargs):
        calls["count"] += 1
        if calls["count"] == 1:
            return httpx.Response(
                200,
                json={
                    "choices": [
                        {
                            "finish_reason": "length",
                            "message": {
                                "content": "",
                                "reasoning_content": "先思考一下用户本月餐饮消费...",
                            },
                        }
                    ]
                },
            )
        return httpx.Response(
            200,
            json={
                "choices": [
                    {
                        "finish_reason": "stop",
                        "message": {
                            "content": [
                                {"type": "thinking", "text": "内部思考"},
                                {
                                    "type": "text",
                                    "text": "<think>隐藏推理</think>\n## 消费画像一句话总结\n测试成功",
                                },
                            ]
                        },
                    }
                ]
            },
        )

    monkeypatch.setattr(httpx.AsyncClient, "post", fake_post_retry_ok)
    res_ok = client.post(
        "/api/v1/ai/analyze",
        headers=auth_headers,
        json={
            "year_month": "2026-12",
            "persona": "rational",
            "desensitized": True,
            "base_url": PRIVATE_BASE,
            "api_key": SECRET_KEY,
            "model_name": "deepseek-reasoner",
        },
    )
    assert res_ok.status_code == 200, res_ok.text
    assert calls["count"] == 2
    md = res_ok.json()["report_markdown"]
    assert "## 消费画像一句话总结" in md
    assert "<think>" not in md
    assert "内部思考" not in md

    # 2) 两次均返回空 content：必须返回 502 且不能把空报告写进历史表
    before_count = len(db_session.scalars(select(AIReport)).all())

    async def fake_post_always_empty(self, url, **kwargs):
        return httpx.Response(
            200,
            json={
                "choices": [
                    {
                        "finish_reason": "length",
                        "message": {
                            "content": None,
                            "reasoning_content": "思考太长没有输出正文",
                        },
                    }
                ]
            },
        )

    monkeypatch.setattr(httpx.AsyncClient, "post", fake_post_always_empty)
    res_fail = client.post(
        "/api/v1/ai/analyze",
        headers=auth_headers,
        json={
            "year_month": "2026-12",
            "persona": "rational",
            "desensitized": True,
            "base_url": PRIVATE_BASE,
            "api_key": SECRET_KEY,
            "model_name": "deepseek-reasoner",
        },
    )
    assert res_fail.status_code == 502
    assert "思考过程过长" in res_fail.json()["detail"]
    after_count = len(db_session.scalars(select(AIReport)).all())
    assert after_count == before_count


def test_ai_thinking_effort_max_tokens_and_400_fallback(
    client: TestClient,
    auth_headers: dict[str, str],
    monkeypatch,
) -> None:
    """校验思考开关、思考强度（含极限 max 自动降级）、自定义 max_tokens/temperature 与截断提醒。"""
    _enable_private_ai(monkeypatch)
    seen_payloads: list[dict[str, object]] = []

    # 1) 上游拒绝 reasoning_effort="max" (400)，自动平滑降级为 "high"，并返回 length 截断标记
    async def fake_post_downgrade(self, url, **kwargs):
        payload = kwargs.get("json") or {}
        seen_payloads.append(dict(payload))
        if payload.get("reasoning_effort") == "max":
            return httpx.Response(400, json={"error": {"message": "invalid reasoning_effort: max"}})
        return httpx.Response(
            200,
            json={
                "choices": [
                    {
                        "finish_reason": "length",
                        "message": {"content": "## 消费画像一句话总结\n自定义长报告正文"},
                    }
                ]
            },
        )

    monkeypatch.setattr(httpx.AsyncClient, "post", fake_post_downgrade)
    res = client.post(
        "/api/v1/ai/analyze",
        headers=auth_headers,
        json={
            "year_month": "2026-12",
            "persona": "rational",
            "desensitized": True,
            "base_url": PRIVATE_BASE,
            "api_key": SECRET_KEY,
            "model_name": "custom-thinker",
            "enable_thinking": True,
            "reasoning_effort": "max",
            "max_tokens": 16384,
            "temperature": 0.4,
        },
    )
    assert res.status_code == 200, res.text
    assert len(seen_payloads) == 2
    assert seen_payloads[0]["reasoning_effort"] == "max"
    assert seen_payloads[0]["max_tokens"] == 16384
    assert seen_payloads[0]["temperature"] == 0.4
    assert seen_payloads[1]["reasoning_effort"] == "high"
    md = res.json()["report_markdown"]
    assert "自定义长报告正文" in md
    assert "16384 tokens" in md

    # 2) 文件分析接口同样透传自定义生成参数（关闭思考 + 自定义长度）
    file_payloads: list[dict[str, object]] = []

    async def fake_post_file(self, url, **kwargs):
        file_payloads.append(dict(kwargs.get("json") or {}))
        return httpx.Response(
            200,
            json={
                "choices": [
                    {
                        "finish_reason": "stop",
                        "message": {"content": "## 消费画像一句话总结\n文件分析完成"},
                    }
                ]
            },
        )

    monkeypatch.setattr(httpx.AsyncClient, "post", fake_post_file)
    file_res = client.post(
        "/api/v1/ai/analyze-file",
        headers=auth_headers,
        files={"file": ("simple.csv", _simple_csv_bytes(), "text/csv")},
        data={
            "persona": "rational",
            "use_offline_fallback": "false",
            "base_url": PRIVATE_BASE,
            "api_key": SECRET_KEY,
            "model_name": "qwen3-32b",
            "enable_thinking": "false",
            "reasoning_effort": "low",
            "max_tokens": "12288",
            "temperature": "0.3",
        },
    )
    assert file_res.status_code == 200, file_res.text
    assert file_payloads[0]["enable_thinking"] is False
    assert file_payloads[0]["max_tokens"] == 12288
    assert file_payloads[0]["temperature"] == 0.3


