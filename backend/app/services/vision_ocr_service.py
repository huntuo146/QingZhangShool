"""AI 视觉识图服务：多模态大模型直读小票/外卖截图，金额严格整数分。"""

from __future__ import annotations

import base64
import io
import json
import re
from decimal import Decimal, InvalidOperation
from typing import Any, Literal

import httpx
from PIL import Image, UnidentifiedImageError

from app.schemas.splits import OcrFeeOut, OcrItemOut, OcrResponse
from app.services.ai_service import (
    _extract_choice_payload,
    _sanitize_secret,
    validate_ai_base_url,
)

MAX_VISION_IMAGE_EDGE = 1280
VISION_TIMEOUT_SEC = 45.0
VISION_MAX_TOKENS = 2048
NULL_LIKE = {"", "null", "none", "无", "/", "-", "n/a"}

_JSON_OBJECT_RE = re.compile(r"\{.*\}", re.DOTALL)
_CODE_FENCE_RE = re.compile(r"```(?:json)?", re.IGNORECASE)
_THINK_RE = re.compile(r"<think[^>]*>.*?</think\s*>", re.DOTALL | re.IGNORECASE)

SYSTEM_PROMPT = (
    "你是严谨的校园小票/外卖账单视觉识别器。"
    "只读取图片中真实出现的文字与金额，不猜测、不补全、不编造。"
    "只输出一个严格 JSON 对象，禁止输出解释、Markdown 或代码块。"
)

USER_PROMPT = (
    "请识别这张账单图片，严格按如下 JSON 结构输出（不要输出任何其它内容）：\n"
    '{"detected_mode":"receipt|takeout","merchant":"店铺名或空串",'
    '"items":[{"name":"商品名","quantity":1,"price_yuan":18.50}],'
    '"fees":[{"name":"配送费","amount_yuan":3.00}],'
    '"discounts":[{"name":"满减","amount_yuan":5.00}],'
    '"total_yuan":16.50,"raw_lines":["关键原始行"]}\n'
    "规则：金额单位为元，可带小数；识别不到总价时 total_yuan 填 null；"
    "识别不到的数组填空数组 []；不要编造任何条目。"
)


def _to_cents(value: Any) -> int | None:
    """把元金额严格转成整数分（Decimal，避免浮点误差）。"""
    if value is None:
        return None
    if isinstance(value, bool):
        return None
    if isinstance(value, str):
        text = value.strip().replace("¥", "").replace("￥", "").replace(",", "")
        text = text.replace("元", "").strip()
        if text.lower() in NULL_LIKE:
            return None
        value = text
    try:
        decimal_value = Decimal(str(value))
    except (InvalidOperation, ValueError):
        return None
    if not decimal_value.is_finite():
        return None
    return int((decimal_value * 100).quantize(Decimal("1")))


def _as_dict_list(value: Any) -> list[dict[str, Any]]:
    if not isinstance(value, list):
        return []
    return [item for item in value if isinstance(item, dict)]


def _clean_name(value: Any, fallback: str) -> str:
    text = str(value or "").strip()
    return text[:128] if text else fallback


def _prepare_image_data_url(image_bytes: bytes) -> str:
    """校验图片可读性，转 RGB、按最大边缩放并编码为 JPEG data URL。"""
    if not image_bytes:
        raise ValueError("图片内容不能为空")
    try:
        with Image.open(io.BytesIO(image_bytes)) as raw:
            raw.load()
            image = raw.convert("RGB")
    except (UnidentifiedImageError, OSError, ValueError) as exc:
        raise ValueError("无效或损坏的图片文件") from exc

    width, height = image.size
    if width <= 0 or height <= 0:
        raise ValueError("无效或损坏的图片文件")
    longest = max(width, height)
    if longest > MAX_VISION_IMAGE_EDGE:
        scale = MAX_VISION_IMAGE_EDGE / float(longest)
        image = image.resize(
            (max(1, int(round(width * scale))), max(1, int(round(height * scale)))),
            Image.LANCZOS,
        )

    buffer = io.BytesIO()
    image.save(buffer, format="JPEG", quality=85)
    encoded = base64.b64encode(buffer.getvalue()).decode("ascii")
    return f"data:image/jpeg;base64,{encoded}"


def _extract_json_object(text: str) -> dict[str, Any]:
    """从模型正文中剥离思考段/代码块并提取首个 JSON 对象。"""
    candidate = _THINK_RE.sub("", text or "")
    candidate = _CODE_FENCE_RE.sub("", candidate).strip()
    if candidate.startswith("{") and candidate.endswith("}"):
        try:
            payload = json.loads(candidate)
        except json.JSONDecodeError:
            payload = None
        if isinstance(payload, dict):
            return payload
    match = _JSON_OBJECT_RE.search(candidate)
    if match is None:
        raise RuntimeError("AI 视觉模型未返回有效 JSON")
    try:
        payload = json.loads(match.group(0))
    except json.JSONDecodeError as exc:
        raise RuntimeError("AI 视觉模型未返回有效 JSON") from exc
    if not isinstance(payload, dict):
        raise RuntimeError("AI 视觉模型未返回有效 JSON")
    return payload


def _build_ocr_response(
    payload: dict[str, Any], mode: Literal["auto", "receipt", "takeout"]
) -> OcrResponse:
    """把模型 JSON 转成严格的整数分 OcrResponse。"""
    items: list[OcrItemOut] = []
    for raw in _as_dict_list(payload.get("items")):
        cents = _to_cents(raw.get("price_yuan"))
        if cents is None or cents <= 0:
            continue
        try:
            quantity = int(raw.get("quantity") or 1)
        except (TypeError, ValueError):
            quantity = 1
        items.append(
            OcrItemOut(
                name=_clean_name(raw.get("name"), "未命名商品"),
                quantity=quantity if quantity > 0 else 1,
                price_cents=cents,
                confidence=0.9,
            )
        )

    fees: list[OcrFeeOut] = []
    for raw in _as_dict_list(payload.get("fees")):
        cents = _to_cents(raw.get("amount_yuan"))
        if cents is None or cents <= 0:
            continue
        fees.append(
            OcrFeeOut(name=_clean_name(raw.get("name"), "附加费用"), amount_cents=cents)
        )

    discounts: list[OcrFeeOut] = []
    for raw in _as_dict_list(payload.get("discounts")):
        cents = _to_cents(raw.get("amount_yuan"))
        if cents is None or cents <= 0:
            continue
        discounts.append(
            OcrFeeOut(name=_clean_name(raw.get("name"), "优惠"), amount_cents=cents)
        )

    detected_total_cents = _to_cents(payload.get("total_yuan"))
    if detected_total_cents is not None and detected_total_cents <= 0:
        detected_total_cents = None

    if not items and detected_total_cents is None:
        raise RuntimeError("AI 视觉模型未识别出有效金额或商品明细")

    extra_fee_cents = sum(fee.amount_cents for fee in fees) - sum(
        discount.amount_cents for discount in discounts
    )
    diff_cents: int | None = None
    if detected_total_cents is not None and items:
        items_total = sum(item.price_cents * item.quantity for item in items)
        diff_cents = detected_total_cents - (items_total + extra_fee_cents)

    detected_mode: Literal["receipt", "takeout"]
    if mode in ("receipt", "takeout"):
        detected_mode = mode
    else:
        raw_mode = str(payload.get("detected_mode") or "").strip().lower()
        detected_mode = "takeout" if raw_mode == "takeout" else "receipt"

    raw_lines: list[str] = []
    for line in payload.get("raw_lines") or []:
        text = str(line or "").strip()
        if text:
            raw_lines.append(text[:256])

    merchant = str(payload.get("merchant") or "").strip()

    return OcrResponse(
        detected_mode=detected_mode,
        items=items,
        detected_fees=fees,
        detected_discounts=discounts,
        detected_extra_fee_cents=extra_fee_cents,
        detected_total_cents=detected_total_cents,
        diff_cents=diff_cents,
        raw_lines=raw_lines,
        merchant=merchant[:128] or None,
        engine_used="ai_vision",
        fallback_reason=None,
    )


async def run_ai_vision_ocr(
    image_bytes: bytes,
    filename: str,
    mode: Literal["auto", "receipt", "takeout"] = "auto",
    *,
    base_url: str,
    api_key: str,
    model_name: str,
    allow_private: bool,
) -> OcrResponse:
    """调用 OpenAI 兼容多模态接口直接识图，失败抛 ValueError/RuntimeError。"""
    del filename
    key = (api_key or "").strip()
    model = (model_name or "").strip()
    if not key or not model:
        raise ValueError("AI 视觉识别需要 api_key 与 model_name")

    chat_url = validate_ai_base_url(base_url, allow_private)
    data_url = _prepare_image_data_url(image_bytes)

    messages = [
        {"role": "system", "content": SYSTEM_PROMPT},
        {
            "role": "user",
            "content": [
                {"type": "text", "text": USER_PROMPT},
                {"type": "image_url", "image_url": {"url": data_url}},
            ],
        },
    ]
    request_body = {
        "model": model,
        "messages": messages,
        "max_tokens": VISION_MAX_TOKENS,
        "temperature": 0.1,
        "stream": False,
    }

    try:
        async with httpx.AsyncClient(
            timeout=VISION_TIMEOUT_SEC, follow_redirects=False
        ) as client:
            response = await client.post(
                chat_url,
                json=request_body,
                headers={
                    "Authorization": f"Bearer {key}",
                    "Content-Type": "application/json",
                },
            )
    except httpx.TimeoutException as exc:
        raise TimeoutError(
            _sanitize_secret("AI 视觉识别请求超时", key)
        ) from exc
    except httpx.HTTPError as exc:
        raise RuntimeError(
            _sanitize_secret(f"AI 视觉识别请求失败：{exc}", key)
        ) from exc

    if response.status_code != 200:
        detail = _sanitize_secret(response.text or "", key).strip()[:300]
        raise RuntimeError(
            _sanitize_secret(
                f"AI 视觉识别上游返回 HTTP {response.status_code}：{detail}", key
            )
        )

    try:
        data = response.json()
    except ValueError as exc:
        raise RuntimeError("AI 视觉识别上游响应不是合法 JSON") from exc

    try:
        content, _reasoning, _finish = _extract_choice_payload(data)
    except RuntimeError as exc:
        raise RuntimeError(_sanitize_secret(str(exc), key)) from exc
    if not (content or "").strip():
        raise RuntimeError("AI 视觉模型未返回正文内容")

    payload = _extract_json_object(_sanitize_secret(content, key))
    return _build_ocr_response(payload, mode)
