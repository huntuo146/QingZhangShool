"""v3 账单增强验收测试：标签、搜索筛选、批量编辑与 CSV 导出。"""

from __future__ import annotations

import csv
import io
from datetime import datetime, timezone
from uuid import uuid4

from fastapi.testclient import TestClient
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.db.models import Transaction, User
from app.schemas.bills import BillOut


def _create_bill(
    client: TestClient,
    headers: dict[str, str],
    *,
    direction: str = "expense",
    amount_cents: int = 1500,
    merchant: str = "测试商户",
    item_desc: str = "测试商品",
    category: str = "其他支出",
    note: str = "",
    tags: list[str] | None = None,
    occurred_at: str | None = None,
) -> dict[str, object]:
    payload: dict[str, object] = {
        "direction": direction,
        "amount_cents": amount_cents,
        "merchant": merchant,
        "item_desc": item_desc,
        "category": category,
        "note": note,
    }
    if tags is not None:
        payload["tags"] = tags
    if occurred_at is not None:
        payload["occurred_at"] = occurred_at
    response = client.post("/api/v1/bills", headers=headers, json=payload)
    assert response.status_code == 201, response.text
    return response.json()


def test_bill_tags_cleaning_patch_and_tags_endpoint(
    client: TestClient,
    db_session: Session,
    auth_headers: dict[str, str],
) -> None:
    long_tag = "x" * 30
    created = _create_bill(
        client,
        auth_headers,
        tags=[
            " #Food ",
            "#Food",
            "",
            "   ",
            "#",
            "#" + long_tag,
            "咖啡",
            "咖啡",
        ],
    )
    assert created["tags"] == ["Food", long_tag[:24], "咖啡"]

    user = db_session.scalar(select(User).where(User.username == "alice"))
    assert user is not None
    stored = db_session.scalar(
        select(Transaction).where(Transaction.id == created["id"])
    )
    assert stored is not None
    assert '"Food"' in stored.tags_json
    assert "咖啡" in stored.tags_json
    assert BillOut.model_validate(stored).tags == ["Food", long_tag[:24], "咖啡"]

    many_tags = [f"tag{i}" for i in range(12)]
    many = _create_bill(client, auth_headers, tags=many_tags)
    assert len(many["tags"]) == 10
    assert many["tags"] == many_tags[:10]

    patched = client.patch(
        f"/api/v1/bills/{created['id']}",
        headers=auth_headers,
        json={"tags": ["#新标签", "新标签", " ", "#咖啡"]},
    )
    assert patched.status_code == 200, patched.text
    assert patched.json()["bill"]["tags"] == ["新标签", "咖啡"]

    second = _create_bill(
        client, auth_headers, tags=["咖啡", "学习"], item_desc="拿铁"
    )
    assert second["tags"] == ["咖啡", "学习"]
    _create_bill(client, auth_headers, tags=["咖啡"], item_desc="美式")
    _create_bill(client, auth_headers, tags=["学习"], item_desc="教材")
    _create_bill(client, auth_headers, tags=["食堂"], item_desc="午饭")

    tags = client.get("/api/v1/bills/tags", headers=auth_headers)
    assert tags.status_code == 200, tags.text
    body = tags.json()
    # 咖啡=3、学习=2；其余频次 1 按字典序：tag0..tag9、新标签、食堂
    assert body == [
        "咖啡",
        "学习",
        *[f"tag{index}" for index in range(10)],
        "新标签",
        "食堂",
    ]


def test_bill_search_filters_tag_keyword_amount_and_month(
    client: TestClient,
    auth_headers: dict[str, str],
) -> None:
    cafe = _create_bill(
        client,
        auth_headers,
        merchant="Campus Cafe",
        item_desc="Latte Donut",
        note="study night",
        category="奶茶零食",
        amount_cents=2500,
        tags=["咖啡", "学习"],
        occurred_at="2026-12-10T12:00:00+00:00",
    )
    canteen = _create_bill(
        client,
        auth_headers,
        merchant="学校食堂",
        item_desc="牛肉面",
        note="午餐",
        category="食堂正餐",
        amount_cents=1500,
        tags=["食堂"],
        occurred_at="2026-12-11T12:00:00+00:00",
    )
    income = _create_bill(
        client,
        auth_headers,
        direction="income",
        merchant="兼职平台",
        item_desc="周末家教",
        note="两小时",
        category="兼职收入",
        amount_cents=20000,
        tags=["兼职"],
        occurred_at="2026-12-12T12:00:00+00:00",
    )

    by_tag = client.get(
        "/api/v1/bills",
        headers=auth_headers,
        params={"month": "2026-12", "tag": "#咖啡"},
    )
    assert by_tag.status_code == 200
    assert by_tag.json()["total"] == 1
    assert by_tag.json()["items"][0]["id"] == cafe["id"]

    by_keyword = client.get(
        "/api/v1/bills",
        headers=auth_headers,
        params={"keyword": "CAFE"},
    )
    assert by_keyword.status_code == 200
    assert [item["id"] for item in by_keyword.json()["items"]] == [cafe["id"]]

    by_note = client.get(
        "/api/v1/bills",
        headers=auth_headers,
        params={"keyword": "午"},
    )
    assert by_note.json()["total"] == 1
    assert by_note.json()["items"][0]["id"] == canteen["id"]

    by_category_keyword = client.get(
        "/api/v1/bills",
        headers=auth_headers,
        params={"keyword": "兼职收入"},
    )
    assert by_category_keyword.json()["total"] == 1
    assert by_category_keyword.json()["items"][0]["id"] == income["id"]

    by_amount = client.get(
        "/api/v1/bills",
        headers=auth_headers,
        params={"min_amount_cents": 2000, "max_amount_cents": 3000},
    )
    assert by_amount.status_code == 200
    assert [item["id"] for item in by_amount.json()["items"]] == [cafe["id"]]

    combined = client.get(
        "/api/v1/bills",
        headers=auth_headers,
        params={
            "month": "2026-12",
            "direction": "expense",
            "min_amount_cents": 0,
            "max_amount_cents": 2000,
        },
    )
    assert combined.status_code == 200
    assert combined.json()["total"] == 1
    assert combined.json()["items"][0]["id"] == canteen["id"]

    invalid = client.get(
        "/api/v1/bills",
        headers=auth_headers,
        params={"min_amount_cents": -1},
    )
    assert invalid.status_code == 422


def test_bill_batch_update_and_delete_isolation(
    client: TestClient,
    auth_headers: dict[str, str],
    second_user_headers: dict[str, str],
) -> None:
    first = _create_bill(
        client, auth_headers, item_desc="第1笔", tags=["旧标签"]
    )
    second = _create_bill(
        client, auth_headers, item_desc="第2笔", tags=["保留"]
    )
    bob_bill = _create_bill(
        client, second_user_headers, item_desc="Bob 的账单"
    )

    empty_update = client.post(
        "/api/v1/bills/batch-update",
        headers=auth_headers,
        json={"bill_ids": [first["id"], second["id"]]},
    )
    assert empty_update.status_code == 400

    updated = client.post(
        "/api/v1/bills/batch-update",
        headers=auth_headers,
        json={
            "bill_ids": [first["id"], second["id"], bob_bill["id"]],
            "category": "学习资料",
            "add_tags": ["#新标签", "旧标签"],
        },
    )
    assert updated.status_code == 200, updated.text
    assert updated.json() == {"updated_count": 2}

    items = client.get(
        "/api/v1/bills", headers=auth_headers, params={"limit": 200}
    ).json()["items"]
    by_id = {item["id"]: item for item in items}
    assert by_id[first["id"]]["category"] == "学习资料"
    assert by_id[first["id"]]["tags"] == ["旧标签", "新标签"]
    assert by_id[second["id"]]["tags"] == ["保留", "新标签", "旧标签"]

    bob_items = client.get(
        "/api/v1/bills", headers=second_user_headers
    ).json()["items"]
    assert bob_items[0]["category"] == "其他支出"
    assert bob_items[0]["tags"] == []

    replace = client.post(
        "/api/v1/bills/batch-update",
        headers=auth_headers,
        json={
            "bill_ids": [first["id"]],
            "replace_tags": ["#替换", " 替换 ", "  "],
        },
    )
    assert replace.status_code == 200
    assert replace.json() == {"updated_count": 1}
    after_replace = client.get(
        "/api/v1/bills", headers=auth_headers, params={"limit": 200}
    ).json()["items"]
    replaced = next(item for item in after_replace if item["id"] == first["id"])
    assert replaced["tags"] == ["替换"]

    deleted = client.post(
        "/api/v1/bills/batch-delete",
        headers=auth_headers,
        json={"bill_ids": [first["id"], bob_bill["id"]]},
    )
    assert deleted.status_code == 200
    assert deleted.json() == {"deleted_count": 1}
    still = client.get("/api/v1/bills", headers=auth_headers).json()["items"]
    assert all(item["id"] != first["id"] for item in still)
    bob_after = client.get(
        "/api/v1/bills", headers=second_user_headers
    ).json()["items"]
    assert any(item["id"] == bob_bill["id"] for item in bob_after)

    empty_delete = client.post(
        "/api/v1/bills/batch-delete",
        headers=auth_headers,
        json={"bill_ids": []},
    )
    assert empty_delete.status_code == 422


def test_bill_csv_export_bom_formula_guard_and_demo_switch(
    client: TestClient,
    db_session: Session,
    auth_headers: dict[str, str],
) -> None:
    dangerous = _create_bill(
        client,
        auth_headers,
        merchant="=SUM(A1)",
        item_desc="+cmd",
        category="@cat",
        note="-note",
        amount_cents=1200,
        tags=["#food", "tag"],
        occurred_at="2026-12-05T12:00:00+00:00",
    )
    assert dangerous["tags"] == ["food", "tag"]
    _create_bill(
        client,
        auth_headers,
        direction="income",
        merchant="学校财务处",
        item_desc="生活费",
        category="生活费",
        amount_cents=150000,
        note="",
        occurred_at="2026-12-06T08:00:00+00:00",
    )

    user = db_session.scalar(select(User).where(User.username == "alice"))
    assert user is not None
    demo_tx = Transaction(
        user_id=user.id,
        occurred_at=datetime(2026, 12, 7, 12, 0, tzinfo=timezone.utc),
        direction="expense",
        amount_cents=999,
        merchant="演示商户",
        item_desc="演示商品",
        category="日用百货",
        note="",
        source="demo",
        dedup_hash=uuid4().hex,
        tags_json='["演示"]',
        is_demo=True,
    )
    db_session.add(demo_tx)
    db_session.commit()

    exported = client.get(
        "/api/v1/bills/export",
        headers=auth_headers,
        params={"month": "2026-12"},
    )
    assert exported.status_code == 200, exported.text
    assert exported.content.startswith(b"\xef\xbb\xbf")
    assert "text/csv" in exported.headers["content-type"]
    assert (
        exported.headers["content-disposition"]
        == 'attachment; filename="campus-ledger-bills-2026-12.csv"'
    )
    text_content = exported.content.decode("utf-8-sig")
    rows = list(csv.reader(io.StringIO(text_content)))
    assert rows[0] == [
        "日期",
        "收支方向",
        "金额(元)",
        "分类",
        "商户",
        "商品说明",
        "标签",
        "备注",
        "来源",
        "币种",
    ]
    assert len(rows) == 3
    dangerous_row = next(row for row in rows[1:] if row[4] == "'=SUM(A1)")
    assert dangerous_row[0] == "2026-12-05 12:00:00"
    assert dangerous_row[1] == "支出"
    assert dangerous_row[2] == "12.00"
    assert dangerous_row[3] == "'@cat"
    assert dangerous_row[5] == "'+cmd"
    assert dangerous_row[6] == "food;tag"
    assert dangerous_row[7] == "'-note"
    assert dangerous_row[8] == "manual"
    assert dangerous_row[9] == ""
    assert all("演示商户" not in row[4] for row in rows[1:])

    with_demo = client.get(
        "/api/v1/bills/export",
        headers=auth_headers,
        params={"month": "2026-12", "include_demo": True},
    )
    assert with_demo.status_code == 200
    demo_rows = list(
        csv.reader(io.StringIO(with_demo.content.decode("utf-8-sig")))
    )
    assert len(demo_rows) == 4
    assert any(row[4] == "演示商户" for row in demo_rows[1:])

    all_export = client.get("/api/v1/bills/export", headers=auth_headers)
    assert all_export.status_code == 200
    assert (
        all_export.headers["content-disposition"]
        == 'attachment; filename="campus-ledger-bills.csv"'
    )

    invalid_month = client.get(
        "/api/v1/bills/export",
        headers=auth_headers,
        params={"month": "2026-13"},
    )
    assert invalid_month.status_code == 422
    assert client.get("/api/v1/bills/export").status_code == 401
