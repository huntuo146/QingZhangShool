"""Task 3 验收测试：账单导入解析、手写收支、自定义分类与预算。"""

from __future__ import annotations

import csv
import io
from datetime import datetime, timezone

from fastapi.testclient import TestClient
from sqlalchemy import func, select
from sqlalchemy.orm import Session

from app.db.models import Transaction, User


def _csv_bytes(rows: list[list[str]]) -> bytes:
    buffer = io.StringIO()
    csv.writer(buffer).writerows(rows)
    return buffer.getvalue().encode("utf-8-sig")


def _gb18030_csv_bytes(rows: list[list[str]]) -> bytes:
    buffer = io.StringIO()
    csv.writer(buffer).writerows(rows)
    return buffer.getvalue().encode("gb18030")


def _xlsx_bytes(rows: list[list[object]]) -> bytes:
    from openpyxl import Workbook

    workbook = Workbook()
    worksheet = workbook.active
    for row in rows:
        worksheet.append(row)
    buffer = io.BytesIO()
    workbook.save(buffer)
    workbook.close()
    return buffer.getvalue()


WECHAT_PREAMBLE = [
    "微信支付账单明细",
    "微信昵称：测试同学",
    "起始时间：[2024-01-01 00:00:00]",
    "终止时间：[2024-01-31 23:59:59]",
    "导出类型：[全部]",
    "导出时间：[2024-02-01 10:00:00]",
    "账单类型：全部",
    "本账单共 5 笔记录",
    "收入合计：1 笔",
    "支出合计：2 笔",
    "退款：1 笔",
    "中性交易：1 笔",
    "温馨提示：本账单仅供个人对账使用",
    "备注：金额单位为元",
    "请勿泄露个人信息",
    "----------------------微信支付账单明细列表--------------------",
]

WECHAT_HEADER = [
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
]

WECHAT_ROWS = [
    [
        "2024-01-15 12:30:00",
        "商户消费",
        "校门口\t小吃店",
        "招牌套餐",
        "支出",
        "¥1,234.50",
        "零钱",
        "支付成功",
        "WX-TXN-001",
        "WX-M-001",
        "",
    ],
    [
        "2024-01-16 09:00:00",
        "商户消费",
        "瑞幸咖啡",
        "生椰拿铁",
        "支出",
        "¥25.50",
        "零钱",
        "支付成功",
        "WX-TXN-002",
        "WX-M-002",
        "",
    ],
    [
        "2024-01-20 08:00:00",
        "转账",
        "学校财务处",
        "生活费",
        "收入",
        "¥1,500.00",
        "零钱",
        "已存入零钱",
        "WX-TXN-003",
        "WX-M-003",
        "",
    ],
    [
        "2024-01-21 10:00:00",
        "转账",
        "好友",
        "红包",
        "不计收支",
        "¥50.00",
        "零钱",
        "已收钱",
        "WX-TXN-004",
        "WX-M-004",
        "",
    ],
    [
        "2024-01-22 11:00:00",
        "商户消费",
        "某电商",
        "耳机",
        "支出",
        "¥699.00",
        "零钱通",
        "已全额退款",
        "WX-TXN-005",
        "WX-M-005",
        "",
    ],
]


def _wechat_csv_bytes() -> bytes:
    rows: list[list[str]] = [[line] for line in WECHAT_PREAMBLE]
    rows.append(WECHAT_HEADER)
    rows.extend(WECHAT_ROWS)
    return _csv_bytes(rows)


def _alipay_csv_bytes() -> bytes:
    rows: list[list[str]] = [
        ["支付宝交易记录明细查询"],
        ["账号：[test@example.com]"],
        ["起始日期：[2024-01-01 00:00:00]    终止日期：[2024-01-31 23:59:59]"],
        ["---------------------------------交易记录明细列表------------------------------------"],
        [
            "交易号",
            "商家订单号",
            "交易创建时间",
            "付款时间",
            "最近修改时间",
            "交易来源地",
            "类型",
            "交易对方",
            "商品名称",
            "金额（元）",
            "收/支",
            "交易状态",
            "服务费（元）",
            "成功退款（元）",
            "备注",
            "资金状态",
        ],
        [
            "202401150001",
            "ALI-M-001",
            "2024-01-15 12:30:00",
            "2024-01-15 12:31:00",
            "2024-01-15 12:31:00",
            "其他（包括阿里巴巴和外部商家）",
            "即时到账交易",
            "校门口麻辣烫",
            "螺蛳粉",
            "25.80",
            "支出",
            "交易成功",
            "0.00",
            "0.00",
            "",
            "已支出",
        ],
        [
            "202401200001",
            "ALI-M-002",
            "2024-01-20 08:00:00",
            "",
            "",
            "",
            "转账",
            "父母",
            "生活费",
            "1500.00",
            "收入",
            "交易成功",
            "0.00",
            "0.00",
            "",
            "已收入",
        ],
    ]
    return _gb18030_csv_bytes(rows)


def _bills(client: TestClient, headers: dict[str, str]) -> list[dict[str, object]]:
    response = client.get("/api/v1/bills", headers=headers, params={"limit": 200})
    assert response.status_code == 200, response.text
    return response.json()["items"]


def _find_bill(items: list[dict[str, object]], merchant: str) -> dict[str, object]:
    return next(item for item in items if item["merchant"] == merchant)


def test_bill_endpoints_require_authentication(client: TestClient) -> None:
    assert client.get("/api/v1/bills").status_code == 401
    assert client.get("/api/v1/categories").status_code == 401
    assert client.get("/api/v1/budget").status_code == 401
    assert (
        client.post(
            "/api/v1/bills",
            json={
                "direction": "expense",
                "amount_cents": 100,
                "item_desc": "未登录测试",
                "category": "其他支出",
            },
        ).status_code
        == 401
    )


def test_wechat_csv_dirty_format_import_and_dedup(
    client: TestClient, db_session: Session, auth_headers: dict[str, str]
) -> None:
    content = _wechat_csv_bytes()
    first = client.post(
        "/api/v1/bills/import",
        headers=auth_headers,
        files={"file": ("wechat_bill.csv", content, "text/csv")},
    )
    assert first.status_code == 200, first.text
    payload = first.json()
    assert payload["detected_source"] == "wechat"
    assert payload["imported_count"] == 3
    assert payload["skipped_count"] == 2
    assert payload["skipped_reasons"]["neutral_or_non_cashflow"] == 1
    assert payload["skipped_reasons"]["refunded_or_closed"] == 1

    items = _bills(client, auth_headers)
    snack = _find_bill(items, "校门口小吃店")
    assert snack["amount_cents"] == 123450
    assert snack["direction"] == "expense"
    assert snack["source"] == "wechat"
    assert snack["is_demo"] is False
    coffee = _find_bill(items, "瑞幸咖啡")
    assert coffee["category"] == "奶茶零食"
    income = _find_bill(items, "学校财务处")
    assert income["direction"] == "income"
    assert income["amount_cents"] == 150000
    assert income["category"] == "生活费"

    second = client.post(
        "/api/v1/bills/import",
        headers=auth_headers,
        files={"file": ("wechat_bill.csv", content, "text/csv")},
    )
    assert second.status_code == 200, second.text
    assert second.json()["imported_count"] == 0
    assert second.json()["duplicate_count"] == 3

    user = db_session.scalar(select(User).where(User.username == "alice"))
    assert user is not None
    stored = db_session.scalar(
        select(func.count())
        .select_from(Transaction)
        .where(
            Transaction.user_id == user.id,
            Transaction.source == "wechat",
        )
    )
    assert stored == 3


def test_alipay_gb18030_and_xlsx_import(client: TestClient, auth_headers: dict[str, str]) -> None:
    alipay = client.post(
        "/api/v1/bills/import",
        headers=auth_headers,
        files={"file": ("alipay_bill.csv", _alipay_csv_bytes(), "text/csv")},
    )
    assert alipay.status_code == 200, alipay.text
    assert alipay.json()["detected_source"] == "alipay"
    assert alipay.json()["imported_count"] == 2

    items = _bills(client, auth_headers)
    spicy = _find_bill(items, "校门口麻辣烫")
    assert spicy["amount_cents"] == 2580
    assert spicy["source"] == "alipay"
    assert spicy["category"] == "外卖聚餐"
    stipend = _find_bill(items, "父母")
    assert stipend["amount_cents"] == 150000
    assert stipend["direction"] == "income"
    assert stipend["category"] == "生活费"

    xlsx_content = _xlsx_bytes(
        [
            ["时间", "收/支", "金额", "交易对方", "商品", "交易单号", "备注"],
            ["2024-02-10 12:00:00", "支出", 42.5, "校园超市", "洗衣液", "XLSX-001", ""],
            ["2024-02-11 09:30:00", "收入", 200, "兼职平台", "周末家教", "XLSX-002", ""],
        ]
    )
    xlsx = client.post(
        "/api/v1/bills/import",
        headers=auth_headers,
        files={
            "file": (
                "bills.xlsx",
                xlsx_content,
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            )
        },
    )
    assert xlsx.status_code == 200, xlsx.text
    assert xlsx.json()["detected_source"] == "standard"
    assert xlsx.json()["imported_count"] == 2

    items = _bills(client, auth_headers)
    market = _find_bill(items, "校园超市")
    assert market["amount_cents"] == 4250
    assert market["category"] == "日用百货"
    part_time = _find_bill(items, "兼职平台")
    assert part_time["amount_cents"] == 20000
    assert part_time["category"] == "兼职收入"

    wrong_extension = client.post(
        "/api/v1/bills/import",
        headers=auth_headers,
        files={"file": ("bills.txt", b"not a bill", "text/plain")},
    )
    assert wrong_extension.status_code == 400

    broken_xlsx = client.post(
        "/api/v1/bills/import",
        headers=auth_headers,
        files={"file": ("broken.xlsx", b"broken-bytes", "application/octet-stream")},
    )
    assert broken_xlsx.status_code == 400

    no_header = client.post(
        "/api/v1/bills/import",
        headers=auth_headers,
        files={"file": ("no_header.csv", b"foo,bar\n1,2\n", "text/csv")},
    )
    assert no_header.status_code == 400


def test_manual_bills_and_custom_categories_crud(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    expense_category = client.post(
        "/api/v1/categories",
        headers=auth_headers,
        json={"direction": "expense", "name": "手办模型"},
    )
    assert expense_category.status_code == 201, expense_category.text
    expense_category_id = expense_category.json()["id"]

    income_category = client.post(
        "/api/v1/categories",
        headers=auth_headers,
        json={"direction": "income", "name": "家教兼职"},
    )
    assert income_category.status_code == 201, income_category.text

    duplicate = client.post(
        "/api/v1/categories",
        headers=auth_headers,
        json={"direction": "expense", "name": "手办模型"},
    )
    assert duplicate.status_code == 409

    preset_conflict = client.post(
        "/api/v1/categories",
        headers=auth_headers,
        json={"direction": "expense", "name": "食堂正餐"},
    )
    assert preset_conflict.status_code == 409

    categories = client.get("/api/v1/categories", headers=auth_headers)
    assert categories.status_code == 200
    category_body = categories.json()
    assert len(category_body["expense_presets"]) == 8
    assert len(category_body["income_presets"]) == 4
    assert {"手办模型", "家教兼职"} <= {
        item["name"] for item in category_body["custom_categories"]
    }

    model_bill = client.post(
        "/api/v1/bills",
        headers=auth_headers,
        json={
            "direction": "expense",
            "amount_cents": 25900,
            "item_desc": "高达拼装模型",
            "merchant": "模型店",
            "category": "手办模型",
            "note": "宿舍拼单",
        },
    )
    assert model_bill.status_code == 201, model_bill.text
    model_bill_body = model_bill.json()
    bill_id = model_bill_body["id"]
    assert model_bill_body["source"] == "manual"
    assert model_bill_body["is_demo"] is False
    assert model_bill_body["category"] == "手办模型"

    income_bill = client.post(
        "/api/v1/bills",
        headers=auth_headers,
        json={
            "direction": "income",
            "amount_cents": 20000,
            "item_desc": "周末数学家教",
            "merchant": "家长",
            "category": "家教兼职",
            "note": "两小时",
        },
    )
    assert income_bill.status_code == 201, income_bill.text

    patched = client.patch(
        f"/api/v1/bills/{bill_id}",
        headers=auth_headers,
        json={"amount_cents": 26900, "note": "宿舍拼单（已付款）"},
    )
    assert patched.status_code == 200, patched.text
    assert patched.json()["bill"]["amount_cents"] == 26900
    assert patched.json()["bill"]["note"] == "宿舍拼单（已付款）"
    assert patched.json()["retroactively_updated_count"] == 0

    deleted = client.delete(
        f"/api/v1/categories/{expense_category_id}", headers=auth_headers
    )
    assert deleted.status_code == 204
    assert deleted.content == b""

    categories_after = client.get("/api/v1/categories", headers=auth_headers)
    names_after = {item["name"] for item in categories_after.json()["custom_categories"]}
    assert "手办模型" not in names_after

    bills_after = _bills(client, auth_headers)
    kept = next(item for item in bills_after if item["id"] == bill_id)
    assert kept["category"] == "手办模型"
    assert kept["amount_cents"] == 26900

    month = datetime.now(timezone.utc).strftime("%Y-%m")
    monthly = client.get(
        "/api/v1/bills",
        headers=auth_headers,
        params={"month": month, "direction": "expense", "category": "手办模型"},
    )
    assert monthly.status_code == 200
    assert monthly.json()["total"] == 1


def test_merchant_rule_learning_backfill_and_future_import(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    first = client.post(
        "/api/v1/bills",
        headers=auth_headers,
        json={
            "direction": "expense",
            "amount_cents": 1200,
            "item_desc": "神秘套餐A",
            "merchant": "校门口神秘小店",
            "category": "其他支出",
        },
    )
    assert first.status_code == 201, first.text
    first_id = first.json()["id"]

    second = client.post(
        "/api/v1/bills",
        headers=auth_headers,
        json={
            "direction": "expense",
            "amount_cents": 1500,
            "item_desc": "神秘套餐B",
            "merchant": "校门口神秘小店",
            "category": "其他支出",
        },
    )
    assert second.status_code == 201, second.text
    second_id = second.json()["id"]

    patched = client.patch(
        f"/api/v1/bills/{first_id}",
        headers=auth_headers,
        json={
            "category": "奶茶零食",
            "remember_rule": True,
            "apply_to_history": True,
        },
    )
    assert patched.status_code == 200, patched.text
    assert patched.json()["retroactively_updated_count"] == 1

    items = _bills(client, auth_headers)
    by_id = {item["id"]: item for item in items}
    assert by_id[second_id]["category"] == "奶茶零食"

    csv_content = _csv_bytes(
        [
            ["时间", "收/支", "金额", "交易对方", "商品", "交易单号"],
            ["2024-03-01 12:00:00", "支出", "18.00", "校门口神秘小店", "神秘套餐C", "RULE-001"],
        ]
    )
    imported = client.post(
        "/api/v1/bills/import",
        headers=auth_headers,
        files={"file": ("rule.csv", csv_content, "text/csv")},
    )
    assert imported.status_code == 200, imported.text
    assert imported.json()["imported_count"] == 1

    items_after = _bills(client, auth_headers)
    imported_bill = next(item for item in items_after if item["item_desc"] == "神秘套餐C")
    assert imported_bill["category"] == "奶茶零食"


def test_cross_user_isolation_and_budget(
    client: TestClient,
    auth_headers: dict[str, str],
    second_user_headers: dict[str, str],
) -> None:
    bill = client.post(
        "/api/v1/bills",
        headers=auth_headers,
        json={
            "direction": "expense",
            "amount_cents": 3000,
            "item_desc": "私有账单",
            "merchant": "私有商户",
            "category": "其他支出",
        },
    )
    assert bill.status_code == 201, bill.text
    bill_id = bill.json()["id"]

    category = client.post(
        "/api/v1/categories",
        headers=auth_headers,
        json={"direction": "expense", "name": "限定收藏"},
    )
    assert category.status_code == 201, category.text
    category_id = category.json()["id"]

    assert client.patch(
        f"/api/v1/bills/{bill_id}",
        headers=second_user_headers,
        json={"note": "越权修改"},
    ).status_code == 404
    assert client.delete(
        f"/api/v1/bills/{bill_id}", headers=second_user_headers
    ).status_code == 404
    assert client.delete(
        f"/api/v1/categories/{category_id}", headers=second_user_headers
    ).status_code == 404

    alice_items = _bills(client, auth_headers)
    assert any(item["id"] == bill_id for item in alice_items)
    bob_items = _bills(client, second_user_headers)
    assert bob_items == []

    default_budget = client.get("/api/v1/budget", headers=auth_headers)
    assert default_budget.status_code == 200
    assert default_budget.json()["limit_cents"] == 150000
    assert default_budget.json()["is_default"] is True

    updated = client.put(
        "/api/v1/budget",
        headers=auth_headers,
        json={"year_month": "2026-12", "limit_cents": 200000},
    )
    assert updated.status_code == 200, updated.text
    assert updated.json()["limit_cents"] == 200000
    assert updated.json()["is_default"] is False

    got = client.get(
        "/api/v1/budget",
        headers=auth_headers,
        params={"month": "2026-12"},
    )
    assert got.status_code == 200
    assert got.json()["limit_cents"] == 200000
    assert got.json()["is_default"] is False

    bob_budget = client.get(
        "/api/v1/budget",
        headers=second_user_headers,
        params={"month": "2026-12"},
    )
    assert bob_budget.status_code == 200
    assert bob_budget.json()["limit_cents"] == 150000
    assert bob_budget.json()["is_default"] is True

    invalid_month = client.get(
        "/api/v1/budget",
        headers=auth_headers,
        params={"month": "2026-13"},
    )
    assert invalid_month.status_code == 422
