"""v3 分账同步个人账本验收测试。"""

from __future__ import annotations

import hashlib

from fastapi.testclient import TestClient
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.db.models import Transaction, User


def _create_group(
    client: TestClient,
    headers: dict[str, str],
    members: tuple[str, ...] = ("我", "张三"),
) -> dict[str, object]:
    response = client.post(
        "/api/v1/splits/groups",
        headers=headers,
        json={"name": "308 宿舍", "members": list(members)},
    )
    assert response.status_code == 201, response.text
    return response.json()


def test_split_bill_sync_to_personal_bill_default_category(
    client: TestClient,
    db_session: Session,
    auth_headers: dict[str, str],
) -> None:
    group = _create_group(client, auth_headers)
    group_id = int(group["id"])
    response = client.post(
        f"/api/v1/splits/groups/{group_id}/bills",
        headers=auth_headers,
        json={
            "title": "周五火锅",
            "bill_date": "2026-12-04",
            "payer_name": "张三",
            "extra_fee_cents": 0,
            "items": [
                {
                    "name": "火锅套餐",
                    "quantity": 1,
                    "price_cents": 1000,
                    "participants": ["我", "张三"],
                }
            ],
            "sync_to_personal_bill": True,
            "self_member_name": "我",
        },
    )
    assert response.status_code == 201, response.text
    body = response.json()
    assert body["per_person_cents"] == {"我": 500, "张三": 500}
    synced_id = body["synced_transaction_id"]
    assert synced_id is not None

    user = db_session.scalar(select(User).where(User.username == "alice"))
    assert user is not None
    tx = db_session.scalar(
        select(Transaction).where(Transaction.id == synced_id)
    )
    assert tx is not None
    assert tx.user_id == user.id
    assert tx.direction == "expense"
    assert tx.amount_cents == 500
    assert tx.category == "外卖聚餐"
    assert tx.merchant == "308 宿舍"
    assert tx.item_desc == "分账：周五火锅"
    assert tx.note == "分账组「308 宿舍」本人应付份额（垫付人：张三）"
    assert tx.source == "split_sync"
    assert tx.tags_json == '["分账"]'
    assert tx.is_demo is False
    assert tx.dedup_hash == hashlib.sha256(
        f"split:{user.id}:{body['id']}".encode("utf-8")
    ).hexdigest()
    assert (tx.occurred_at.year, tx.occurred_at.month, tx.occurred_at.day) == (
        2026,
        12,
        4,
    )
    assert tx.occurred_at.hour == 12

    listed = client.get(
        f"/api/v1/splits/groups/{group_id}/bills", headers=auth_headers
    )
    assert listed.status_code == 200
    assert listed.json()[0]["synced_transaction_id"] == synced_id

    bills = client.get(
        "/api/v1/bills",
        headers=auth_headers,
        params={"keyword": "分账：周五火锅"},
    )
    assert bills.status_code == 200
    assert bills.json()["total"] == 1
    item = bills.json()["items"][0]
    assert item["id"] == synced_id
    assert item["tags"] == ["分账"]
    assert item["source"] == "split_sync"


def test_split_bill_sync_custom_category_and_validation(
    client: TestClient,
    db_session: Session,
    auth_headers: dict[str, str],
) -> None:
    group = _create_group(client, auth_headers)
    group_id = int(group["id"])
    base_payload = {
        "title": "打印资料",
        "bill_date": "2026-12-06",
        "payer_name": "我",
        "extra_fee_cents": 0,
        "items": [
            {
                "name": "讲义",
                "quantity": 1,
                "price_cents": 600,
                "participants": ["我", "张三"],
            }
        ],
    }

    missing_self = client.post(
        f"/api/v1/splits/groups/{group_id}/bills",
        headers=auth_headers,
        json={**base_payload, "sync_to_personal_bill": True},
    )
    assert missing_self.status_code == 400

    invalid_self = client.post(
        f"/api/v1/splits/groups/{group_id}/bills",
        headers=auth_headers,
        json={
            **base_payload,
            "sync_to_personal_bill": True,
            "self_member_name": "王五",
        },
    )
    assert invalid_self.status_code == 400

    custom = client.post(
        f"/api/v1/splits/groups/{group_id}/bills",
        headers=auth_headers,
        json={
            **base_payload,
            "sync_to_personal_bill": True,
            "self_member_name": "我",
            "personal_category": " 学习资料 ",
        },
    )
    assert custom.status_code == 201, custom.text
    synced_id = custom.json()["synced_transaction_id"]
    assert synced_id is not None
    tx = db_session.scalar(select(Transaction).where(Transaction.id == synced_id))
    assert tx is not None
    assert tx.amount_cents == 300
    assert tx.category == "学习资料"
    assert tx.merchant == "308 宿舍"

    before_count = len(db_session.scalars(select(Transaction)).all())
    no_sync = client.post(
        f"/api/v1/splits/groups/{group_id}/bills",
        headers=auth_headers,
        json={**base_payload, "title": "不同步账单"},
    )
    assert no_sync.status_code == 201
    assert no_sync.json()["synced_transaction_id"] is None
    db_session.expire_all()
    assert len(db_session.scalars(select(Transaction)).all()) == before_count

    zero_share = client.post(
        f"/api/v1/splits/groups/{group_id}/bills",
        headers=auth_headers,
        json={
            "title": "仅张三消费",
            "bill_date": "2026-12-07",
            "payer_name": "张三",
            "extra_fee_cents": 0,
            "items": [
                {
                    "name": "单人套餐",
                    "quantity": 1,
                    "price_cents": 800,
                    "participants": ["张三"],
                }
            ],
            "sync_to_personal_bill": True,
            "self_member_name": "我",
        },
    )
    assert zero_share.status_code == 201, zero_share.text
    assert zero_share.json()["synced_transaction_id"] is None
    db_session.expire_all()
    assert len(db_session.scalars(select(Transaction)).all()) == before_count
