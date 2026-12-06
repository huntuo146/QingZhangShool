"""分账 / OCR 相关 Pydantic v2 模型（Task 6 将继续补充分账模型）。"""

from __future__ import annotations

from typing import Literal

from pydantic import BaseModel, Field


class OcrItemOut(BaseModel):
    """OCR 识别出的一行商品。"""

    name: str
    quantity: int = 1
    price_cents: int = Field(gt=0)
    confidence: float


class OcrFeeOut(BaseModel):
    """附加费或优惠项（优惠也以正数金额表示）。"""

    name: str
    amount_cents: int = Field(gt=0)


class OcrResponse(BaseModel):
    """账单图片 OCR 解析结果。"""

    detected_mode: Literal["receipt", "takeout"]
    items: list[OcrItemOut]
    detected_fees: list[OcrFeeOut]
    detected_discounts: list[OcrFeeOut]
    detected_extra_fee_cents: int
    detected_total_cents: int | None
    diff_cents: int | None
    raw_lines: list[str]
