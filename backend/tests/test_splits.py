"""Task 6 验收测试：整数分分账、最少转账、还款核销与整组结清。"""

from __future__ import annotations

from fastapi.testclient import TestClient

from app.schemas.splits import SplitItemInput
from app.services.split_service import calculate_bill_shares, compute_min_transfers


def _create_group(
    client: TestClient,
    headers: dict[str, str],
    name: str = "测试宿舍",
    members: tuple[str, ...] = ("我", "张三", "李四", "王五"),
) -> dict[str, object]:
    response = client.post(
        "/api/v1/splits/groups",
        headers=headers,
        json={"name": name, "members": list(members)},
    )
    assert response.status_code == 201, response.text
    return response.json()


def _create_bill(
    client: TestClient,
    headers: dict[str, str],
    group_id: int,
    payer: str,
    items: list[dict[str, object]],
    extra_fee_cents: int = 0,
    title: str = "测试账单",
    bill_date: str = "2026-12-01",
) -> dict[str, object]:
    response = client.post(
        f"/api/v1/splits/groups/{group_id}/bills",
        headers=headers,
        json={
            "title": title,
            "bill_date": bill_date,
            "payer_name": payer,
            "extra_fee_cents": extra_fee_cents,
            "items": items,
        },
    )
    assert response.status_code == 201, response.text
    return response.json()


def _get_settlement(
    client: TestClient, headers: dict[str, str], group_id: int
) -> dict[str, object]:
    response = client.get(
        f"/api/v1/splits/groups/{group_id}/settlement", headers=headers
    )
    assert response.status_code == 200, response.text
    return response.json()


def _apply_transfers(
    balances: dict[str, int], transfers: list[dict[str, object]]
) -> dict[str, int]:
    result = dict(balances)
    for transfer in transfers:
        result[transfer["from_member"]] += int(transfer["amount_cents"])
        result[transfer["to_member"]] -= int(transfer["amount_cents"])
    return result


def test_split_auth_and_cross_user_isolation(
    client: TestClient,
    auth_headers: dict[str, str],
    second_user_headers: dict[str, str],
) -> None:
    assert client.get("/api/v1/splits/groups").status_code == 401
    assert (
        client.post(
            "/api/v1/splits/groups",
            json={"name": "x", "members": ["a", "b"]},
        ).status_code
        == 401
    )
    assert client.get("/api/v1/splits/groups/1/bills").status_code == 401
    assert client.get("/api/v1/splits/groups/1/settlement").status_code == 401
    assert (
        client.post(
            "/api/v1/splits/groups/1/settlements",
            json={"from_member": "a", "to_member": "b", "amount_cents": 100},
        ).status_code
        == 401
    )
    assert client.delete("/api/v1/splits/settlements/1").status_code == 401
    assert client.delete("/api/v1/splits/bills/1").status_code == 401
    assert client.post("/api/v1/splits/groups/1/settle-all").status_code == 401
    assert client.delete("/api/v1/splits/groups/1").status_code == 401

    group = _create_group(client, auth_headers, members=("我", "张三"))
    group_id = int(group["id"])
    bill = _create_bill(
        client,
        auth_headers,
        group_id,
        "我",
        [{"name": "套餐", "quantity": 1, "price_cents": 1000, "participants": ["我", "张三"]}],
    )
    bill_id = int(bill["id"])
    settlement = client.post(
        f"/api/v1/splits/groups/{group_id}/settlements",
        headers=auth_headers,
        json={"from_member": "张三", "to_member": "我", "amount_cents": 100},
    )
    assert settlement.status_code == 201, settlement.text
    settlement_id = int(settlement.json()["id"])

    bob_bill_payload = {
        "title": "越权账单",
        "payer_name": "我",
        "extra_fee_cents": 0,
        "items": [
            {"name": "套餐", "quantity": 1, "price_cents": 1000, "participants": ["我", "张三"]}
        ],
    }
    assert (
        client.post(
            f"/api/v1/splits/groups/{group_id}/bills",
            headers=second_user_headers,
            json=bob_bill_payload,
        ).status_code
        == 404
    )
    assert (
        client.post(
            f"/api/v1/splits/groups/{group_id}/settlements",
            headers=second_user_headers,
            json={"from_member": "张三", "to_member": "我", "amount_cents": 100},
        ).status_code
        == 404
    )
    assert (
        client.get(
            f"/api/v1/splits/groups/{group_id}/bills",
            headers=second_user_headers,
        ).status_code
        == 404
    )
    assert (
        client.get(
            f"/api/v1/splits/groups/{group_id}/settlement",
            headers=second_user_headers,
        ).status_code
        == 404
    )
    assert (
        client.delete(
            f"/api/v1/splits/groups/{group_id}",
            headers=second_user_headers,
        ).status_code
        == 404
    )
    assert (
        client.delete(
            f"/api/v1/splits/bills/{bill_id}",
            headers=second_user_headers,
        ).status_code
        == 404
    )
    assert (
        client.delete(
            f"/api/v1/splits/settlements/{settlement_id}",
            headers=second_user_headers,
        ).status_code
        == 404
    )
    assert (
        client.post(
            f"/api/v1/splits/groups/{group_id}/settle-all",
            headers=second_user_headers,
        ).status_code
        == 404
    )

    assert client.get("/api/v1/splits/groups", headers=second_user_headers).json() == []

    alice_bills = client.get(
        f"/api/v1/splits/groups/{group_id}/bills", headers=auth_headers
    )
    assert alice_bills.status_code == 200
    assert len(alice_bills.json()) == 1

    deleted = client.delete(
        f"/api/v1/splits/groups/{group_id}", headers=auth_headers
    )
    assert deleted.status_code == 204
    assert (
        client.get(
            f"/api/v1/splits/groups/{group_id}/bills", headers=auth_headers
        ).status_code
        == 404
    )


def test_integer_share_conservation_and_api_validation(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    members = ["我", "张三", "李四"]
    total_cents, shares = calculate_bill_shares(
        [SplitItemInput(name="套餐", price_cents=1000, participants=members)],
        -200,
        members,
    )
    assert total_cents == 800
    assert sum(shares.values()) == 800
    assert max(shares.values()) - min(shares.values()) <= 1
    assert all(value >= 0 for value in shares.values())

    mixed_total, mixed_shares = calculate_bill_shares(
        [
            SplitItemInput(name="火锅", price_cents=8800, participants=members),
            SplitItemInput(name="饮料", price_cents=1200, participants=["我", "张三"]),
            SplitItemInput(name="打车", price_cents=3000, participants=["我", "李四"]),
        ],
        500,
        members,
    )
    assert mixed_total == 13500
    assert sum(mixed_shares.values()) == 13500
    assert all(value >= 0 for value in mixed_shares.values())

    discount_total, discount_shares = calculate_bill_shares(
        [
            SplitItemInput(name="火锅", price_cents=8800, participants=members),
            SplitItemInput(name="饮料", price_cents=1200, participants=["我", "张三"]),
            SplitItemInput(name="打车", price_cents=3000, participants=["我", "李四"]),
        ],
        -2500,
        members,
    )
    assert discount_total == 10500
    assert sum(discount_shares.values()) == 10500
    assert all(value >= 0 for value in discount_shares.values())

    try:
        calculate_bill_shares(
            [SplitItemInput(name="套餐", price_cents=1000, participants=members)],
            -1000,
            members,
        )
    except ValueError as exc:
        assert "实付总金额必须大于 0" in str(exc)
    else:
        raise AssertionError("实付金额为 0 时应抛出 ValueError")

    try:
        calculate_bill_shares(
            [SplitItemInput(name="套餐", price_cents=1000, participants=["我", "王五"])],
            0,
            members,
        )
    except ValueError as exc:
        assert "不在分账组成员中" in str(exc)
    else:
        raise AssertionError("非组成员参与时应抛出 ValueError")

    try:
        compute_min_transfers({"我": 100, "张三": -50})
    except ValueError as exc:
        assert "净额之和必须为 0" in str(exc)
    else:
        raise AssertionError("净额不平时应抛出 ValueError")

    exact = compute_min_transfers(
        {"我": 500, "张三": 500, "李四": -500, "王五": -500},
        member_order=["我", "张三", "李四", "王五"],
    )
    assert len(exact) == 2
    assert _apply_transfers(
        {"我": 500, "张三": 500, "李四": -500, "王五": -500},
        [transfer.model_dump() for transfer in exact],
    ) == {"我": 0, "张三": 0, "李四": 0, "王五": 0}

    group = _create_group(client, auth_headers, members=tuple(members))
    group_id = int(group["id"])

    zero_total = client.post(
        f"/api/v1/splits/groups/{group_id}/bills",
        headers=auth_headers,
        json={
            "title": "优惠过度",
            "bill_date": "2026-12-01",
            "payer_name": "我",
            "extra_fee_cents": -1000,
            "items": [
                {"name": "套餐", "quantity": 1, "price_cents": 1000, "participants": members}
            ],
        },
    )
    assert zero_total.status_code == 400
    assert "实付总金额必须大于 0" in zero_total.json()["detail"]

    wrong_payer = client.post(
        f"/api/v1/splits/groups/{group_id}/bills",
        headers=auth_headers,
        json={
            "title": "非组成员垫付",
            "bill_date": "2026-12-02",
            "payer_name": "王五",
            "extra_fee_cents": 0,
            "items": [
                {"name": "套餐", "quantity": 1, "price_cents": 1000, "participants": members}
            ],
        },
    )
    assert wrong_payer.status_code == 400

    wrong_participant = client.post(
        f"/api/v1/splits/groups/{group_id}/bills",
        headers=auth_headers,
        json={
            "title": "非组成员参与",
            "bill_date": "2026-12-03",
            "payer_name": "我",
            "extra_fee_cents": 0,
            "items": [
                {"name": "套餐", "quantity": 1, "price_cents": 1000, "participants": ["我", "王五"]}
            ],
        },
    )
    assert wrong_participant.status_code == 400

    bills = client.get(
        f"/api/v1/splits/groups/{group_id}/bills", headers=auth_headers
    )
    assert bills.status_code == 200
    assert bills.json() == []


def test_settlement_flow_with_repayment_and_settle_all(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    group = _create_group(client, auth_headers)
    group_id = int(group["id"])
    members = ["我", "张三", "李四", "王五"]

    _create_bill(
        client,
        auth_headers,
        group_id,
        "我",
        [{"name": "火锅套餐", "quantity": 1, "price_cents": 9000, "participants": members}],
        title="火锅",
        bill_date="2026-12-01",
    )
    _create_bill(
        client,
        auth_headers,
        group_id,
        "张三",
        [{"name": "超市采购", "quantity": 1, "price_cents": 6000, "participants": members}],
        title="超市",
        bill_date="2026-12-02",
    )
    _create_bill(
        client,
        auth_headers,
        group_id,
        "李四",
        [{"name": "外卖拼单", "quantity": 1, "price_cents": 4800, "participants": members}],
        extra_fee_cents=-300,
        title="外卖",
        bill_date="2026-12-03",
    )

    first = _get_settlement(client, auth_headers, group_id)
    assert first["unsettled_bill_count"] == 3
    assert first["unsettled_total_cents"] == 19500
    assert first["naive_transfer_count"] == 9
    assert first["optimized_transfer_count"] == 3
    assert first["optimized_transfer_count"] < first["naive_transfer_count"]
    assert first["net_balances"] == {
        "我": 4125,
        "张三": 1125,
        "李四": -375,
        "王五": -4875,
    }
    assert sum(first["net_balances"].values()) == 0
    assert "测试宿舍" in first["share_text"]
    assert "9" in first["share_text"] and "3" in first["share_text"]
    assert "→" in first["share_text"]
    assert _apply_transfers(
        first["net_balances"], first["transfers"]
    ) == {"我": 0, "张三": 0, "李四": 0, "王五": 0}
    assert first["recorded_settlements"] == []

    transfer = first["transfers"][0]
    repayment = client.post(
        f"/api/v1/splits/groups/{group_id}/settlements",
        headers=auth_headers,
        json={
            "from_member": transfer["from_member"],
            "to_member": transfer["to_member"],
            "amount_cents": transfer["amount_cents"],
        },
    )
    assert repayment.status_code == 201, repayment.text
    repayment_id = int(repayment.json()["id"])

    _create_bill(
        client,
        auth_headers,
        group_id,
        "王五",
        [{"name": "日用品", "quantity": 1, "price_cents": 2000, "participants": members}],
        title="日用品",
        bill_date="2026-12-04",
    )

    after_repayment = _get_settlement(client, auth_headers, group_id)
    assert after_repayment["net_balances"] == {
        "我": -500,
        "张三": 625,
        "李四": -875,
        "王五": 750,
    }
    assert sum(after_repayment["net_balances"].values()) == 0
    assert len(after_repayment["recorded_settlements"]) == 1
    assert _apply_transfers(
        after_repayment["net_balances"], after_repayment["transfers"]
    ) == {"我": 0, "张三": 0, "李四": 0, "王五": 0}

    cancelled = client.delete(
        f"/api/v1/splits/settlements/{repayment_id}", headers=auth_headers
    )
    assert cancelled.status_code == 204

    after_cancel = _get_settlement(client, auth_headers, group_id)
    assert after_cancel["net_balances"] == {
        "我": 3625,
        "张三": 625,
        "李四": -875,
        "王五": -3375,
    }
    assert sum(after_cancel["net_balances"].values()) == 0
    assert after_cancel["recorded_settlements"] == []

    second_repayment = client.post(
        f"/api/v1/splits/groups/{group_id}/settlements",
        headers=auth_headers,
        json={"from_member": "王五", "to_member": "我", "amount_cents": 1000},
    )
    assert second_repayment.status_code == 201, second_repayment.text

    settled = client.post(
        f"/api/v1/splits/groups/{group_id}/settle-all",
        headers=auth_headers,
    )
    assert settled.status_code == 200, settled.text
    assert settled.json() == {"bills_settled": 4, "settlements_archived": 1}

    final = _get_settlement(client, auth_headers, group_id)
    assert final["unsettled_bill_count"] == 0
    assert final["unsettled_total_cents"] == 0
    assert final["transfers"] == []
    assert final["net_balances"] == {"我": 0, "张三": 0, "李四": 0, "王五": 0}
    assert final["recorded_settlements"] == []
    assert "本期已全部结清" in final["share_text"]

    groups = client.get("/api/v1/splits/groups", headers=auth_headers)
    assert groups.status_code == 200
    group_item = next(item for item in groups.json() if item["id"] == group_id)
    assert group_item["unsettled_bill_count"] == 0
    assert group_item["unsettled_total_cents"] == 0


def test_demo_group_settlement_integration(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    loaded = client.post("/api/v1/demo/load", headers=auth_headers)
    assert loaded.status_code == 200, loaded.text

    groups = client.get("/api/v1/splits/groups", headers=auth_headers)
    assert groups.status_code == 200
    group = next(
        item for item in groups.json() if item["name"] == "308 宿舍合买"
    )
    assert group["unsettled_bill_count"] == 3
    assert group["unsettled_total_cents"] > 0

    settlement = _get_settlement(client, auth_headers, int(group["id"]))
    assert settlement["unsettled_bill_count"] == 3
    assert settlement["naive_transfer_count"] == 9
    assert settlement["optimized_transfer_count"] <= 3
    assert settlement["optimized_transfer_count"] == len(settlement["transfers"])
    assert sum(settlement["net_balances"].values()) == 0
    assert "308 宿舍合买" in settlement["share_text"]
    assert "→" in settlement["share_text"]
    assert _apply_transfers(
        settlement["net_balances"], settlement["transfers"]
    ) == {member: 0 for member in settlement["net_balances"]}
