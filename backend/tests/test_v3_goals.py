"""v3 攒钱心愿单验收测试：进度、日均结余估算、存取与隔离。"""

from __future__ import annotations

from fastapi.testclient import TestClient


def _add_bill(
    client: TestClient,
    headers: dict[str, str],
    *,
    direction: str,
    amount_cents: int,
) -> None:
    response = client.post(
        "/api/v1/bills",
        headers=headers,
        json={
            "direction": direction,
            "amount_cents": amount_cents,
            "merchant": "测试",
            "item_desc": "测试收支",
            "category": "生活费" if direction == "income" else "其他支出",
        },
    )
    assert response.status_code == 201, response.text


def test_goals_endpoints_require_auth(client: TestClient) -> None:
    assert client.get("/api/v1/goals").status_code == 401
    assert (
        client.post(
            "/api/v1/goals",
            json={"name": "相机", "target_cents": 10000},
        ).status_code
        == 401
    )
    assert (
        client.patch(
            "/api/v1/goals/1", json={"name": "改名"}
        ).status_code
        == 401
    )
    assert (
        client.post(
            "/api/v1/goals/1/contribute", json={"delta_cents": 100}
        ).status_code
        == 401
    )
    assert client.delete("/api/v1/goals/1").status_code == 401


def test_goal_crud_contribute_and_estimated_days(
    client: TestClient,
    auth_headers: dict[str, str],
    second_user_headers: dict[str, str],
) -> None:
    _add_bill(client, auth_headers, direction="income", amount_cents=3000)
    _add_bill(client, auth_headers, direction="expense", amount_cents=600)

    created = client.post(
        "/api/v1/goals",
        headers=auth_headers,
        json={
            "name": " 相机镜头 ",
            "target_cents": 1000,
            "saved_cents": 200,
            "deadline_date": "2027-06-30",
            "note": "攒钱买镜头",
        },
    )
    assert created.status_code == 201, created.text
    goal = created.json()
    goal_id = int(goal["id"])
    assert goal["name"] == "相机镜头"
    assert goal["target_cents"] == 1000
    assert goal["saved_cents"] == 200
    assert goal["progress_ratio"] == 0.2
    assert goal["deadline_date"] == "2027-06-30"
    assert goal["is_completed"] is False
    assert goal["estimated_days_to_reach"] == 10
    assert goal["created_at"]
    assert goal["updated_at"]

    listed = client.get("/api/v1/goals", headers=auth_headers)
    assert listed.status_code == 200
    assert [item["id"] for item in listed.json()] == [goal_id]

    contributed = client.post(
        f"/api/v1/goals/{goal_id}/contribute",
        headers=auth_headers,
        json={"delta_cents": 800},
    )
    assert contributed.status_code == 200, contributed.text
    completed = contributed.json()
    assert completed["saved_cents"] == 1000
    assert completed["is_completed"] is True
    assert completed["progress_ratio"] == 1.0
    assert completed["estimated_days_to_reach"] is None

    withdrawn = client.post(
        f"/api/v1/goals/{goal_id}/contribute",
        headers=auth_headers,
        json={"delta_cents": -200},
    )
    assert withdrawn.status_code == 200
    assert withdrawn.json()["saved_cents"] == 800
    assert withdrawn.json()["is_completed"] is False
    assert withdrawn.json()["estimated_days_to_reach"] == 3

    clamped = client.post(
        f"/api/v1/goals/{goal_id}/contribute",
        headers=auth_headers,
        json={"delta_cents": -99999},
    )
    assert clamped.status_code == 200
    assert clamped.json()["saved_cents"] == 0
    assert clamped.json()["progress_ratio"] == 0.0
    assert clamped.json()["estimated_days_to_reach"] == 13

    zero_delta = client.post(
        f"/api/v1/goals/{goal_id}/contribute",
        headers=auth_headers,
        json={"delta_cents": 0},
    )
    assert zero_delta.status_code == 422

    client.post(
        f"/api/v1/goals/{goal_id}/contribute",
        headers=auth_headers,
        json={"delta_cents": 800},
    )
    patched_lower = client.patch(
        f"/api/v1/goals/{goal_id}",
        headers=auth_headers,
        json={"target_cents": 500},
    )
    assert patched_lower.status_code == 200, patched_lower.text
    assert patched_lower.json()["is_completed"] is True
    assert patched_lower.json()["progress_ratio"] == 1.0
    assert patched_lower.json()["estimated_days_to_reach"] is None

    patched_fields = client.patch(
        f"/api/v1/goals/{goal_id}",
        headers=auth_headers,
        json={
            "name": "新镜头",
            "deadline_date": "2027-12-31",
            "note": "更新备注",
        },
    )
    assert patched_fields.status_code == 200
    body = patched_fields.json()
    assert body["name"] == "新镜头"
    assert body["deadline_date"] == "2027-12-31"
    assert body["note"] == "更新备注"

    patched_higher = client.patch(
        f"/api/v1/goals/{goal_id}",
        headers=auth_headers,
        json={"target_cents": 2000},
    )
    assert patched_higher.status_code == 200
    assert patched_higher.json()["is_completed"] is False
    assert patched_higher.json()["estimated_days_to_reach"] == 15

    cleared_deadline = client.patch(
        f"/api/v1/goals/{goal_id}",
        headers=auth_headers,
        json={"deadline_date": None},
    )
    assert cleared_deadline.status_code == 200
    assert cleared_deadline.json()["deadline_date"] is None

    bob_list = client.get("/api/v1/goals", headers=second_user_headers)
    assert bob_list.status_code == 200
    assert bob_list.json() == []
    assert (
        client.patch(
            f"/api/v1/goals/{goal_id}",
            headers=second_user_headers,
            json={"name": "越权"},
        ).status_code
        == 404
    )
    assert (
        client.post(
            f"/api/v1/goals/{goal_id}/contribute",
            headers=second_user_headers,
            json={"delta_cents": 100},
        ).status_code
        == 404
    )
    assert (
        client.delete(
            f"/api/v1/goals/{goal_id}", headers=second_user_headers
        ).status_code
        == 404
    )

    deleted = client.delete(
        f"/api/v1/goals/{goal_id}", headers=auth_headers
    )
    assert deleted.status_code == 204
    assert deleted.content == b""
    after = client.get("/api/v1/goals", headers=auth_headers)
    assert after.json() == []
    missing = client.delete(
        f"/api/v1/goals/{goal_id}", headers=auth_headers
    )
    assert missing.status_code == 404


def test_goal_estimated_days_none_without_positive_net_and_validation(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    no_history = client.post(
        "/api/v1/goals",
        headers=auth_headers,
        json={"name": "无历史目标", "target_cents": 5000},
    )
    assert no_history.status_code == 201, no_history.text
    assert no_history.json()["estimated_days_to_reach"] is None

    _add_bill(client, auth_headers, direction="expense", amount_cents=1000)
    negative_net = client.get("/api/v1/goals", headers=auth_headers)
    assert negative_net.status_code == 200
    assert negative_net.json()[0]["estimated_days_to_reach"] is None

    already_done = client.post(
        "/api/v1/goals",
        headers=auth_headers,
        json={"name": "已完成", "target_cents": 100, "saved_cents": 100},
    )
    assert already_done.status_code == 201
    assert already_done.json()["is_completed"] is True
    assert already_done.json()["progress_ratio"] == 1.0
    assert already_done.json()["estimated_days_to_reach"] is None

    assert (
        client.post(
            "/api/v1/goals",
            headers=auth_headers,
            json={"name": "零目标", "target_cents": 0},
        ).status_code
        == 422
    )
    assert (
        client.post(
            "/api/v1/goals",
            headers=auth_headers,
            json={"name": "负存款", "target_cents": 100, "saved_cents": -1},
        ).status_code
        == 422
    )
    assert (
        client.post(
            "/api/v1/goals",
            headers=auth_headers,
            json={"name": "   ", "target_cents": 100},
        ).status_code
        == 422
    )
