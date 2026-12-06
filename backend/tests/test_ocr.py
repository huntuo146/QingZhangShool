"""Task 5 验收测试：OCR 版面解析、临时文件清理、并发串行与子进程烟雾。"""

from __future__ import annotations

import asyncio
import os

import cv2
import numpy as np
from fastapi.testclient import TestClient

from app.schemas.splits import OcrResponse
from app.services import ocr_service
from app.services.ocr_parser import OcrTextBox, parse_ocr_boxes


def _box(
    text: str,
    x1: float,
    y1: float,
    x2: float,
    y2: float,
    score: float = 0.95,
) -> OcrTextBox:
    return OcrTextBox(
        text=text,
        box=[[x1, y1], [x2, y1], [x2, y2], [x1, y2]],
        score=score,
    )


def _image_bytes(width: int = 160, height: int = 120) -> bytes:
    image = np.full((height, width, 3), 255, dtype=np.uint8)
    success, buffer = cv2.imencode(".png", image)
    assert success
    return buffer.tobytes()


def test_ocr_requires_auth_and_valid_mode(
    client: TestClient, auth_headers: dict[str, str]
) -> None:
    files = {"file": ("bill.png", b"fake-image-bytes", "image/png")}
    assert client.post("/api/v1/splits/ocr", files=files).status_code == 401

    invalid = client.post(
        "/api/v1/splits/ocr",
        headers=auth_headers,
        params={"mode": "invalid"},
        files=files,
    )
    assert invalid.status_code == 422


def test_receipt_layout_parsing() -> None:
    boxes = [
        _box("校园超市", 100, 20, 260, 44),
        _box("地址：大学城 1 号", 30, 50, 320, 70),
        _box("电话：12345678", 30, 75, 260, 95),
        _box("可乐", 30, 140, 100, 160),
        _box("x2", 140, 140, 175, 160),
        _box("¥5.00", 300, 140, 380, 160),
        _box("薯片", 30, 175, 100, 195),
        _box("¥8.50", 300, 175, 380, 195),
        _box("洗衣液", 30, 210, 130, 230),
        _box("¥43.00", 290, 210, 380, 230),
        _box("合计", 30, 260, 100, 280),
        _box("¥56.50", 290, 260, 380, 280),
        _box("支付方式：微信支付", 30, 295, 300, 315),
        _box("欢迎光临", 120, 330, 240, 350),
    ]

    result = parse_ocr_boxes(boxes, 400, 800, mode="auto")

    assert result.detected_mode == "receipt"
    assert len(result.items) == 3
    assert {item.name for item in result.items} == {"可乐", "薯片", "洗衣液"}
    assert next(item for item in result.items if item.name == "可乐").quantity == 2
    assert sum(item.price_cents for item in result.items) == 5650
    assert result.detected_total_cents == 5650
    assert result.detected_extra_fee_cents == 0
    assert result.detected_fees == []
    assert result.detected_discounts == []
    assert result.diff_cents == 0
    assert result.raw_lines


def test_takeout_layout_parsing() -> None:
    boxes = [
        _box("12:30", 20, 20, 80, 40, 0.9),
        _box("美团外卖", 30, 60, 150, 84),
        _box("订单详情", 600, 60, 720, 84),
        _box("老坛酸菜鱼", 60, 180, 240, 204),
        _box("（微辣加金针菇）", 60, 210, 320, 234),
        _box("x2", 60, 240, 100, 260),
        _box("¥38.00", 620, 238, 720, 262),
        _box("米饭", 60, 320, 120, 344),
        _box("¥4.00", 630, 320, 720, 344),
        _box("包装费", 60, 390, 140, 414),
        _box("¥3.00", 630, 390, 720, 414),
        _box("配送费", 60, 430, 140, 454),
        _box("¥4.50", 630, 430, 720, 454),
        _box("美团神券", 60, 470, 170, 494),
        _box("-¥12.00", 610, 470, 720, 494),
        _box("已优惠", 60, 510, 130, 534),
        _box("¥12.00", 630, 510, 720, 534),
        _box("实付", 60, 590, 120, 614),
        _box("¥37.50", 630, 590, 720, 614),
    ]

    result = parse_ocr_boxes(boxes, 750, 1400, mode="auto")

    assert result.detected_mode == "takeout"
    assert len(result.items) == 2
    multi_line = result.items[0]
    assert multi_line.name == "老坛酸菜鱼（微辣加金针菇）"
    assert multi_line.quantity == 2
    assert multi_line.price_cents == 3800
    assert result.items[1].name == "米饭"
    assert result.items[1].quantity == 1
    assert result.items[1].price_cents == 400

    assert {fee.name: fee.amount_cents for fee in result.detected_fees} == {
        "包装费": 300,
        "配送费": 450,
    }
    assert [(item.name, item.amount_cents) for item in result.detected_discounts] == [
        ("神券", 1200)
    ]
    assert result.detected_extra_fee_cents == -450
    assert result.detected_total_cents == 3750
    assert result.diff_cents == 0


def test_takeout_top_aligned_price_layout() -> None:
    """真实美团/饿了么截图常见版式：价格与商品首行顶对齐，规格和 xN 在下方。"""
    boxes = [
        _box("美团外卖", 30, 60, 150, 84),
        _box("老坛酸菜鱼", 60, 180, 240, 204),
        _box("¥38.00", 620, 180, 720, 204),
        _box("（微辣加金针菇）", 60, 210, 320, 234),
        _box("x2", 60, 240, 100, 260),
        _box("米饭", 60, 320, 120, 344),
        _box("¥4.00", 630, 320, 720, 344),
        _box("x3", 60, 352, 100, 372),
        _box("配送费", 60, 420, 140, 444),
        _box("¥4.00", 630, 420, 720, 444),
        _box("美团神券", 60, 460, 170, 484),
        _box("-¥6.00", 610, 460, 720, 484),
        _box("实付", 60, 520, 120, 544),
        _box("¥40.00", 630, 520, 720, 544),
    ]

    result = parse_ocr_boxes(boxes, 750, 1400, mode="auto")

    assert result.detected_mode == "takeout"
    assert len(result.items) == 2
    assert result.items[0].name == "老坛酸菜鱼（微辣加金针菇）"
    assert result.items[0].quantity == 2
    assert result.items[0].price_cents == 3800
    assert result.items[1].name == "米饭"
    assert result.items[1].quantity == 3
    assert result.items[1].price_cents == 400
    assert result.detected_extra_fee_cents == -200
    assert result.detected_total_cents == 4000
    assert result.diff_cents == 0


def test_invalid_image_and_temp_file_cleanup(
    client: TestClient,
    auth_headers: dict[str, str],
    monkeypatch,
) -> None:
    invalid = client.post(
        "/api/v1/splits/ocr",
        headers=auth_headers,
        files={"file": ("broken.png", b"this-is-not-an-image", "image/png")},
    )
    assert invalid.status_code == 400

    captured: dict[str, object] = {}

    async def fake_worker(
        image_path: str, mode: str, timeout_sec: int
    ) -> dict[str, object]:
        captured["path"] = image_path
        captured["exists_during_call"] = os.path.exists(image_path)
        raise RuntimeError("worker failed")

    monkeypatch.setattr(ocr_service, "_invoke_ocr_worker", fake_worker)

    response = client.post(
        "/api/v1/splits/ocr",
        headers=auth_headers,
        files={"file": ("valid.png", _image_bytes(), "image/png")},
    )
    assert response.status_code == 502
    assert captured["exists_during_call"] is True
    assert isinstance(captured["path"], str)
    assert not os.path.exists(captured["path"])


def test_concurrent_ocr_calls_are_serialized(monkeypatch) -> None:
    state = {"in_flight": 0, "max_in_flight": 0}

    async def fake_worker(
        image_path: str, mode: str, timeout_sec: int
    ) -> dict[str, object]:
        state["in_flight"] += 1
        state["max_in_flight"] = max(
            state["max_in_flight"], state["in_flight"]
        )
        try:
            await asyncio.sleep(0.05)
        finally:
            state["in_flight"] -= 1
        return {"width": 10, "height": 10, "boxes": []}

    monkeypatch.setattr(ocr_service, "_invoke_ocr_worker", fake_worker)
    content = _image_bytes()

    async def run_both() -> list[OcrResponse]:
        return await asyncio.gather(
            ocr_service.run_ocr_on_image(content, "a.png"),
            ocr_service.run_ocr_on_image(content, "b.png"),
        )

    results = asyncio.run(run_both())
    assert state["max_in_flight"] == 1
    assert len(results) == 2
    assert all(isinstance(result, OcrResponse) for result in results)
    assert all(result.detected_mode in {"receipt", "takeout"} for result in results)


def test_ocr_worker_real_smoke(tmp_path) -> None:
    image = np.full((160, 520, 3), 255, dtype=np.uint8)
    cv2.putText(
        image,
        "HELLO 123",
        (20, 100),
        cv2.FONT_HERSHEY_SIMPLEX,
        2.0,
        (0, 0, 0),
        4,
    )
    success, buffer = cv2.imencode(".png", image)
    assert success
    image_path = tmp_path / "ocr_smoke.png"
    image_path.write_bytes(buffer.tobytes())

    payload = asyncio.run(
        ocr_service._invoke_ocr_worker(str(image_path), "takeout", 90)
    )

    assert isinstance(payload, dict)
    assert {"width", "height", "boxes"} <= set(payload)
    assert int(payload["width"]) > 0
    assert int(payload["height"]) > 0
    assert isinstance(payload["boxes"], list)
