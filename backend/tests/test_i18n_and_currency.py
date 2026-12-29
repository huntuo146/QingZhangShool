"""多语言与多货币（规则 A）端到端测试。"""

from __future__ import annotations

from pathlib import Path

import pytest
from fastapi.testclient import TestClient

from app.core.i18n import (
    CURRENCY_CATALOG,
    SUPPORTED_LOCALES,
    currency_step_cents,
    format_money,
    normalize_currency,
    resolve_locale,
)
from app.db.database import create_engine_for_path, init_db
from app.schemas.splits import SplitItemInput
from app.services.ai_service import build_ai_messages, build_offline_fallback_report
from app.services.split_service import calculate_bill_shares
from tests.conftest import register_user_with_email


def _auth_headers(
    client: TestClient,
    username: str,
    email: str,
    *,
    lang: str | None = None,
    currency: str | None = None,
) -> dict[str, str]:
    resp = register_user_with_email(
        client, username=username, password="password123", email=email
    )
    assert resp.status_code == 201
    token = resp.json()["access_token"]
    headers = {"Authorization": f"Bearer {token}"}
    if lang:
        headers["Accept-Language"] = lang
    if currency:
        headers["X-Default-Currency"] = currency
    return headers


def test_i18n_locale_and_currency_helpers() -> None:
    assert len(SUPPORTED_LOCALES) == 8
    assert len(CURRENCY_CATALOG) >= 24

    assert resolve_locale("zh-HK,zh;q=0.9") == "zh-HK"
    assert resolve_locale("zh_MO") == "zh-MO"
    assert resolve_locale("zh-Hant-TW") == "zh-TW"
    assert resolve_locale("zh-CN") == "zh-CN"
    assert resolve_locale("en-US,en;q=0.8") == "en"
    assert resolve_locale("ja-JP") == "ja"
    assert resolve_locale("es-MX") == "es"
    assert resolve_locale("de-DE") == "de"
    assert resolve_locale("fr-FR") == "zh-CN"

    assert normalize_currency(" usd ") == "USD"
    assert normalize_currency("") is None
    assert normalize_currency(None) is None
    with pytest.raises(ValueError):
        normalize_currency("US$")

    # 2 位小数与 0 位小数固定 ×100 定标无 100 倍漂移
    assert format_money(5000, "CNY") == "¥50.00"
    assert format_money(5000, "USD") == "$50.00"
    assert format_money(5000, "JPY") == "JP¥50"
    assert format_money(80000, "JPY") == "JP¥800"
    assert format_money(1250, "JPY") == "JP¥13"
    assert format_money(-100000, "KRW") == "-₩1000"
    assert currency_step_cents("CNY") == 1
    assert currency_step_cents("JPY") == 100
    assert currency_step_cents("VND") == 100


def test_transactions_currency_migration_idempotent(tmp_path: Path) -> None:
    db_file = tmp_path / "legacy.db"
    engine = create_engine_for_path(str(db_file))
    with engine.begin() as conn:
        conn.exec_driver_sql(
            """
            CREATE TABLE users (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                username VARCHAR(32) UNIQUE NOT NULL,
                password_hash VARCHAR(256) NOT NULL,
                created_at DATETIME NOT NULL
            )
            """
        )
        conn.exec_driver_sql(
            """
            CREATE TABLE transactions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                user_id INTEGER NOT NULL,
                occurred_at DATETIME NOT NULL,
                direction VARCHAR(16) NOT NULL,
                amount_cents INTEGER NOT NULL,
                merchant VARCHAR(128) NOT NULL DEFAULT '',
                item_desc VARCHAR(256) NOT NULL DEFAULT '',
                category VARCHAR(64) NOT NULL,
                note VARCHAR(512) NOT NULL DEFAULT '',
                source VARCHAR(32) NOT NULL,
                dedup_hash VARCHAR(64) NOT NULL,
                is_demo BOOLEAN NOT NULL DEFAULT 0,
                created_at DATETIME NOT NULL
            )
            """
        )
    init_db(engine)
    init_db(engine)
    with engine.connect() as conn:
        cols = {
            row[1]
            for row in conn.exec_driver_sql("PRAGMA table_info(transactions)").fetchall()
        }
    assert "currency" in cols
    engine.dispose()


def test_bill_currency_crud_csv_roundtrip_and_default_budget(client: TestClient) -> None:
    headers = _auth_headers(client, "curr_user", "curr@example.com")

    # 按币种返回合理默认月预算
    budget_cny = client.get("/api/v1/budget?month=2026-12", headers=headers)
    assert budget_cny.status_code == 200
    assert budget_cny.json()["limit_cents"] == 150_000

    budget_jpy = client.get(
        "/api/v1/budget?month=2026-12",
        headers={**headers, "X-Default-Currency": "JPY"},
    )
    assert budget_jpy.status_code == 200
    assert budget_jpy.json()["limit_cents"] == 5_000_000

    # 创建跟随默认币种的账单（NULL）与显式锁定 USD 的账单
    r1 = client.post(
        "/api/v1/bills",
        headers=headers,
        json={
            "occurred_at": "2026-12-05T12:00:00Z",
            "direction": "expense",
            "amount_cents": 5000,
            "item_desc": "食堂午饭",
            "merchant": "一食堂",
            "category": "食堂正餐",
        },
    )
    assert r1.status_code == 201
    assert r1.json()["currency"] is None

    r2 = client.post(
        "/api/v1/bills",
        headers=headers,
        json={
            "occurred_at": "2026-12-06T12:00:00Z",
            "direction": "expense",
            "amount_cents": 1000,
            "item_desc": "AWS Book",
            "merchant": "Amazon",
            "category": "学习资料",
            "currency": "usd",
        },
    )
    assert r2.status_code == 201
    assert r2.json()["currency"] == "USD"
    bill2_id = r2.json()["id"]

    # 非法币种返回 422
    bad = client.post(
        "/api/v1/bills",
        headers=headers,
        json={
            "direction": "expense",
            "amount_cents": 1000,
            "item_desc": "Invalid",
            "category": "其他支出",
            "currency": "INVALID",
        },
    )
    assert bad.status_code == 422

    # 导出 CSV 包含币种列，且在任意语言头下回导不报 400 并还原 NULL vs USD
    exported = client.get(
        "/api/v1/bills/export?month=2026-12",
        headers={**headers, "Accept-Language": "de"},
    )
    assert exported.status_code == 200
    csv_bytes = exported.content
    csv_text = csv_bytes.decode("utf-8-sig")
    assert "币种" in csv_text.splitlines()[0]
    assert ",USD" in csv_text

    # 用第二个账号回导该 CSV，验证精准还原 currency=None 与 currency="USD"
    headers2 = _auth_headers(client, "curr_user2", "curr2@example.com")
    imported = client.post(
        "/api/v1/bills/import",
        headers={**headers2, "Accept-Language": "ja"},
        files={"file": ("campus-ledger-bills-2026-12.csv", csv_bytes, "text/csv")},
    )
    assert imported.status_code == 200
    assert imported.json()["imported_count"] == 2

    bills2 = client.get("/api/v1/bills?month=2026-12", headers=headers2).json()["items"]
    by_desc = {item["item_desc"]: item["currency"] for item in bills2}
    assert by_desc["食堂午饭"] is None
    assert by_desc["AWS Book"] == "USD"

    # PATCH clear_currency 清回跟随默认货币
    patched = client.patch(
        f"/api/v1/bills/{bill2_id}",
        headers=headers,
        json={"clear_currency": True},
    )
    assert patched.status_code == 200
    assert patched.json()["bill"]["currency"] is None


def test_analytics_isolates_foreign_currencies_and_rebuckets_on_switch(
    client: TestClient,
) -> None:
    headers = _auth_headers(client, "ana_curr", "anacurr@example.com")
    client.post(
        "/api/v1/bills",
        headers=headers,
        json={
            "occurred_at": "2026-12-03T10:00:00Z",
            "direction": "expense",
            "amount_cents": 5000,
            "item_desc": "Lunch",
            "merchant": "Canteen",
            "category": "食堂正餐",
        },
    )
    client.post(
        "/api/v1/bills",
        headers=headers,
        json={
            "occurred_at": "2026-12-04T10:00:00Z",
            "direction": "expense",
            "amount_cents": 1000,
            "item_desc": "Coffee",
            "merchant": "Cafe",
            "category": "奶茶零食",
            "currency": "USD",
        },
    )
    client.post(
        "/api/v1/bills",
        headers=headers,
        json={
            "occurred_at": "2026-12-05T10:00:00Z",
            "direction": "expense",
            "amount_cents": 80000,
            "item_desc": "Ramen",
            "merchant": "Ichiran",
            "category": "外卖聚餐",
            "currency": "JPY",
        },
    )

    # 默认 CNY：主支出=5000，USD/JPY 进入 other_currency_totals，绝不混加
    cny_view = client.get(
        "/api/v1/analytics/monthly?month=2026-12",
        headers={**headers, "X-Default-Currency": "CNY", "Accept-Language": "zh-CN"},
    )
    assert cny_view.status_code == 200
    body_cny = cny_view.json()
    assert body_cny["default_currency"] == "CNY"
    assert body_cny["total_expense_cents"] == 5000
    others_cny = {x["currency"]: x["expense_cents"] for x in body_cny["other_currency_totals"]}
    assert others_cny == {"JPY": 80000, "USD": 1000}

    # 切默认货币为 USD：NULL(5000) + USD(1000) 同入主支出=6000，仅剩 JPY 在 other_currency_totals
    usd_view = client.get(
        "/api/v1/analytics/monthly?month=2026-12",
        headers={**headers, "X-Default-Currency": "USD", "Accept-Language": "en"},
    )
    assert usd_view.status_code == 200
    body_usd = usd_view.json()
    assert body_usd["default_currency"] == "USD"
    assert body_usd["total_expense_cents"] == 6000
    assert body_usd["budget_limit_cents"] == 50_000
    others_usd = {x["currency"]: x["expense_cents"] for x in body_usd["other_currency_totals"]}
    assert others_usd == {"JPY": 80000}

    # 周期洞察也遵循币种隔离与本地化标签
    period_ja = client.get(
        "/api/v1/analytics/period?period_type=year&year=2026",
        headers={**headers, "X-Default-Currency": "JPY", "Accept-Language": "ja"},
    )
    assert period_ja.status_code == 200
    p_body = period_ja.json()
    assert p_body["period_label"] == "2026年"
    assert p_body["default_currency"] == "JPY"
    assert p_body["total_expense_cents"] == 85000
    assert len(p_body["other_currency_totals"]) == 1
    assert p_body["other_currency_totals"][0]["currency"] == "USD"


def test_zero_decimal_split_conservation_and_localized_share_text(
    client: TestClient,
) -> None:
    # JP¥1,000（100,000 分）3 人平摊：步长 100 分，结果 33400 / 33300 / 33300
    total, shares = calculate_bill_shares(
        [SplitItemInput(name="Ramen", quantity=1, price_cents=100_000, participants=["A", "B", "C"])],
        extra_fee_cents=0,
        member_order=["A", "B", "C"],
        step_cents=100,
    )
    assert total == 100_000
    assert shares == {"A": 33_400, "B": 33_300, "C": 33_300}
    assert all(v % 100 == 0 for v in shares.values())

    headers = _auth_headers(client, "split_jpy", "splitjpy@example.com")
    grp = client.post(
        "/api/v1/splits/groups",
        headers=headers,
        json={"name": "Tokyo Dorm", "members": ["A", "B", "C"]},
    ).json()

    created = client.post(
        f"/api/v1/splits/groups/{grp['id']}/bills",
        headers={**headers, "X-Default-Currency": "JPY"},
        json={
            "title": "Izakaya",
            "payer_name": "A",
            "extra_fee_cents": 0,
            "items": [
                {"name": "Set", "quantity": 1, "price_cents": 100_000, "participants": ["A", "B", "C"]}
            ],
            "sync_to_personal_bill": True,
            "self_member_name": "A",
        },
    )
    assert created.status_code == 201
    assert created.json()["per_person_cents"] == {"A": 33_400, "B": 33_300, "C": 33_300}

    settlement = client.get(
        f"/api/v1/splits/groups/{grp['id']}/settlement",
        headers={**headers, "X-Default-Currency": "JPY", "Accept-Language": "ja"},
    )
    assert settlement.status_code == 200
    share_text = settlement.json()["share_text"]
    assert "JP¥1000" in share_text
    assert "JP¥333" in share_text
    assert ".00" not in share_text
    assert "最小送金プラン" in share_text


def test_ai_prompt_and_offline_report_all_locales(client: TestClient) -> None:
    sample_context = {
        "year_month": "2026-12",
        "currency_code": "EUR",
        "total_expense_cents": 12345,
        "total_income_cents": 50000,
        "net_balance_cents": 37655,
        "budget_limit_cents": 50000,
        "budget_used_ratio": 0.2469,
        "budget_status": "ok",
        "category_breakdown": [{"category": "食堂正餐", "amount_cents": 12345, "ratio": 1.0, "count": 5}],
        "latte_factor": {"takeout_count": 0, "takeout_cents": 0, "drink_snack_count": 0, "drink_snack_cents": 0, "combined_cents": 0, "combined_ratio": 0.0},
        "anomalies": [],
        "other_currency_totals": [{"currency": "USD", "expense_cents": 2000, "income_cents": 0, "count": 1}],
    }
    for loc in SUPPORTED_LOCALES:
        msgs = build_ai_messages(sample_context, "rational", "monthly_db", locale=loc, currency_code="EUR")
        assert "EUR" in msgs[0]["content"]
        report = build_offline_fallback_report(sample_context, "rational", "monthly_db", locale=loc, currency_code="EUR")
        assert "€123.45" in report
        assert "## " in report

    # 接口级离线简报验证德语 + 欧元
    headers = _auth_headers(client, "ai_de", "aide@example.com")
    resp = client.post(
        "/api/v1/ai/analyze",
        headers={**headers, "Accept-Language": "de", "X-Default-Currency": "EUR"},
        json={"year_month": "2026-12", "use_offline_fallback": True},
    )
    assert resp.status_code == 200
    data = resp.json()
    assert "Ausgabenrückblick" in data["title"]
    assert "## Kurzprofil deiner Ausgaben" in data["report_markdown"]


def test_captcha_static_html_supports_all_locales(client: TestClient) -> None:
    resp = client.get("/static/captcha.html")
    assert resp.status_code == 200
    html = resp.text
    for loc in SUPPORTED_LOCALES:
        assert f'"{loc}"' in html
    assert "msgText.sdkLang" in html
