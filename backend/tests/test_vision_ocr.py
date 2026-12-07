"""切片 1 验收测试：AI 视觉识图、引擎切换与本地 RapidOCR 兜底。"""

from __future__ import annotations

import io

import httpx
import pytest
from fastapi.testclient import TestClient
from PIL import Image

from app.schemas.splits import OcrFeeOut, OcrItemOut, OcrResponse

SECRET_KEY = "sk-vision-secret-key-777"
PRIVATE_BASE = "http://127.0.0.1:11434/v1"
VISION_MODEL = "qwen-vl-max"

VISION_PAYLOAD = (
    "```json\n"
    '{"detected_mode":"takeout","merchant":"川味小厨",'
    '"items":[{"name":"黄焖鸡米饭","quantity":2,"price_yuan":18.50}],'
    '"fees":[{"name":"配送费","amount_yuan":3.00}],'
    '"discounts":[{"name":"满减","amount_yuan":5.00}],'
    '"total_yuan":35.00,"raw_lines":["川味小厨","黄焖鸡米饭 x2 18.50"]}\n'
    "```"
)


def _receipt_png_bytes(width: int = 480, height: int = 640) -> bytes:
    """用 Pillow 画一张白底小票 PNG，作为视觉识别输入。"""
    image = Image.new("RGB", (width, height), "white")
    buffer = io.BytesIO()
    image.save(buffer, format="PNG")
    return buffer.getvalue()


def _enable_private_ai(monkeypatch: pytest.MonkeyPatch) -> None:
    monkeypatch.setenv("ALLOW_PRIVATE_AI_ENDPOINTS", "true")


def _mock_vision_success(
    monkeypatch: pytest.MonkeyPatch, captured: dict[str, object] | None = None
) -> None:
    sink = captured if captured is not None else {}

    async def fake_post(self, url, **kwargs):  # noqa: ANN001
        sink["url"] = url
        sink["payload"] = kwargs.get("json")
        return httpx.Response(
            200, json={"choices": [{"message": {"content": VISION_PAYLOAD}}]}
        )

    monkeypatch.setattr(httpx.AsyncClient, "post", fake_post)


def _mock_vision_failure(monkeypatch: pytest.MonkeyPatch, message: str) -> None:
    async def fake_post(self, url, **kwargs):  # noqa: ANN001
        raise httpx.ConnectError(message)

    monkeypatch.setattr(httpx.AsyncClient, "post", fake_post)


def _local_ocr_result() -> OcrResponse:
    return OcrResponse(
        detected_mode="receipt",
        items=[
            OcrItemOut(
                name="食堂套餐", quantity=1, price_cents=1500, confidence=0.95
            )
        ],
        detected_fees=[],
        detected_discounts=[],
        detected_extra_fee_cents=0,
        detected_total_cents=1500,
        diff_cents=0,
        raw_lines=["食堂套餐 15.00"],
        merchant="学校食堂",
        engine_used="local_ocr",
        fallback_reason=None,
    )


def _mock_local_ocr(monkeypatch: pytest.MonkeyPatch) -> None:
    async def fake_local(content, filename, mode="auto"):  # noqa: ANN001
        return _local_ocr_result()

    monkeypatch.setattr("app.api.splits.run_ocr_on_image", fake_local)


def _ai_form(**overrides: object) -> dict[str, str]:
    data = {
        "engine": "ai",
        "fallback_to_local": "true",
        "ai_base_url": PRIVATE_BASE,
        "ai_api_key": SECRET_KEY,
        "ai_model_name": VISION_MODEL,
    }
    for key, value in overrides.items():
        data[key] = value if isinstance(value, str) else str(value)
    return data


def test_ocr_ai_vision_success(
    client: TestClient,
    auth_headers: dict[str, str],
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    """engine=ai：代码块包裹的 JSON 也能解析，金额为整数分。"""
    _enable_private_ai(monkeypatch)
    captured: dict[str, object] = {}
    _mock_vision_success(monkeypatch, captured)

    response = client.post(
        "/api/v1/splits/ocr",
        headers=auth_headers,
        params={"mode": "takeout"},
        files={"file": ("receipt.png", _receipt_png_bytes(), "image/png")},
        data=_ai_form(),
    )
    assert response.status_code == 200, response.text
    body = response.json()
    assert body["engine_used"] == "ai_vision"
    assert body["merchant"] == "川味小厨"
    assert body["fallback_reason"] is None
    assert body["detected_mode"] == "takeout"
    assert body["items"][0]["price_cents"] == 1850
    assert body["items"][0]["quantity"] == 2
    assert body["detected_fees"][0]["amount_cents"] == 300
    assert body["detected_discounts"][0]["amount_cents"] == 500
    assert body["detected_extra_fee_cents"] == -200
    assert body["detected_total_cents"] == 3500
    assert body["diff_cents"] == 3500 - (3700 - 200)

    payload = captured.get("payload") or {}
    assert payload.get("max_tokens") == 2048
    assert payload.get("temperature") == 0.1
    content = payload["messages"][-1]["content"]
    assert content[0]["type"] == "text"
    assert content[1]["image_url"]["url"].startswith("data:image/jpeg;base64,")
    assert SECRET_KEY not in str(response.text)


def test_ocr_ai_failure_falls_back_to_local_ocr(
    client: TestClient,
    auth_headers: dict[str, str],
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    """engine=ai 上游失败且允许回退：返回本地结果且原因已脱敏。"""
    _enable_private_ai(monkeypatch)
    _mock_vision_failure(monkeypatch, f"upstream boom key={SECRET_KEY}")
    _mock_local_ocr(monkeypatch)

    response = client.post(
        "/api/v1/splits/ocr",
        headers=auth_headers,
        files={"file": ("receipt.png", _receipt_png_bytes(), "image/png")},
        data=_ai_form(),
    )
    assert response.status_code == 200, response.text
    body = response.json()
    assert body["engine_used"] == "local_ocr"
    assert body["merchant"] == "学校食堂"
    assert body["items"][0]["price_cents"] == 1500
    reason = body["fallback_reason"]
    assert isinstance(reason, str) and reason.strip()
    assert "已自动回退本地 OCR" in reason
    assert SECRET_KEY not in reason
    assert SECRET_KEY not in response.text


def test_ocr_ai_failure_without_fallback_returns_502(
    client: TestClient,
    auth_headers: dict[str, str],
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    """engine=ai 且 fallback_to_local=false：上游失败返 502 且报错脱敏。"""
    _enable_private_ai(monkeypatch)
    _mock_vision_failure(monkeypatch, f"upstream boom key={SECRET_KEY}")
    _mock_local_ocr(monkeypatch)

    response = client.post(
        "/api/v1/splits/ocr",
        headers=auth_headers,
        files={"file": ("receipt.png", _receipt_png_bytes(), "image/png")},
        data=_ai_form(fallback_to_local="false"),
    )
    assert response.status_code == 502, response.text
    assert SECRET_KEY not in response.text


def test_ocr_ai_missing_credentials(
    client: TestClient,
    auth_headers: dict[str, str],
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    """engine=ai 缺凭据：允许回退走本地，禁止回退返 400。"""
    _mock_local_ocr(monkeypatch)

    fallback = client.post(
        "/api/v1/splits/ocr",
        headers=auth_headers,
        files={"file": ("receipt.png", _receipt_png_bytes(), "image/png")},
        data={"engine": "ai", "fallback_to_local": "true"},
    )
    assert fallback.status_code == 200, fallback.text
    assert fallback.json()["engine_used"] == "local_ocr"
    assert fallback.json()["fallback_reason"]

    strict = client.post(
        "/api/v1/splits/ocr",
        headers=auth_headers,
        files={"file": ("receipt.png", _receipt_png_bytes(), "image/png")},
        data={"engine": "ai", "fallback_to_local": "false"},
    )
    assert strict.status_code == 400


def test_ocr_local_engine_default(
    client: TestClient,
    auth_headers: dict[str, str],
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    """engine=local：直接走本地 OCR，不触碰 AI 上游。"""
    _mock_local_ocr(monkeypatch)

    async def boom_post(self, url, **kwargs):  # noqa: ANN001
        raise AssertionError("engine=local 不应调用 AI 视觉接口")

    monkeypatch.setattr(httpx.AsyncClient, "post", boom_post)

    response = client.post(
        "/api/v1/splits/ocr",
        headers=auth_headers,
        files={"file": ("receipt.png", _receipt_png_bytes(), "image/png")},
        data={"engine": "local"},
    )
    assert response.status_code == 200, response.text
    body = response.json()
    assert body["engine_used"] == "local_ocr"
    assert body["fallback_reason"] is None
    assert body["merchant"] == "学校食堂"


def test_ocr_ai_rejects_private_endpoint(
    client: TestClient,
    auth_headers: dict[str, str],
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    """SSRF：默认禁止内网 AI 地址，直接 400。"""
    monkeypatch.delenv("ALLOW_PRIVATE_AI_ENDPOINTS", raising=False)

    response = client.post(
        "/api/v1/splits/ocr",
        headers=auth_headers,
        files={"file": ("receipt.png", _receipt_png_bytes(), "image/png")},
        data=_ai_form(),
    )
    assert response.status_code == 400
    assert SECRET_KEY not in response.text
