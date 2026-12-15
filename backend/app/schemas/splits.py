"""分账 / OCR 相关 Pydantic v2 模型（Task 6 将继续补充分账模型）。"""

from __future__ import annotations

from datetime import date, datetime
from typing import Literal

from pydantic import BaseModel, Field, field_validator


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
    merchant: str | None = None
    engine_used: Literal["ai_vision", "local_ocr"] = "local_ocr"
    fallback_reason: str | None = None

class SplitGroupCreate(BaseModel):
    """新建分账组请求。"""

    name: str = Field(min_length=1, max_length=64)
    members: list[str]

    @field_validator("name", mode="before")
    @classmethod
    def _strip_name(cls, value: object) -> object:
        if isinstance(value, str):
            return value.strip()
        return value

    @field_validator("members")
    @classmethod
    def _clean_members(cls, members: list[str]) -> list[str]:
        cleaned: list[str] = []
        for member in members:
            name = member.strip()
            if not name:
                continue
            if len(name) > 32:
                raise ValueError("成员名称长度必须为 1-32 字符")
            if name not in cleaned:
                cleaned.append(name)
        if not 2 <= len(cleaned) <= 20:
            raise ValueError("分账组成员数量必须为 2-20 人")
        return cleaned


class SplitGroupOut(BaseModel):
    """分账组输出。"""

    id: int
    name: str
    members: list[str]
    is_demo: bool
    unsettled_bill_count: int
    unsettled_total_cents: int
    created_at: datetime


class SplitItemInput(BaseModel):
    """分账单中的商品行输入。"""

    name: str = Field(min_length=1, max_length=128)
    quantity: int = Field(default=1, ge=1)
    price_cents: int = Field(gt=0)
    participants: list[str]

    @field_validator("name", mode="before")
    @classmethod
    def _strip_name(cls, value: object) -> object:
        if isinstance(value, str):
            return value.strip()
        return value

    @field_validator("participants")
    @classmethod
    def _clean_participants(cls, participants: list[str]) -> list[str]:
        cleaned: list[str] = []
        for participant in participants:
            name = participant.strip()
            if not name:
                continue
            if name not in cleaned:
                cleaned.append(name)
        if not cleaned:
            raise ValueError("每个商品至少需要 1 位参与者")
        return cleaned


class SplitItemOut(BaseModel):
    """分账单商品行输出。"""

    id: int
    name: str
    quantity: int
    price_cents: int
    participants: list[str]


class SplitBillCreate(BaseModel):
    """新建分账单请求。"""

    title: str = Field(min_length=1, max_length=128)
    bill_date: date | None = None
    payer_name: str = Field(min_length=1, max_length=64)
    extra_fee_cents: int = 0
    items: list[SplitItemInput] = Field(min_length=1)
    sync_to_personal_bill: bool = False
    self_member_name: str | None = Field(default=None, max_length=64)
    personal_category: str | None = Field(default=None, max_length=64)

    @field_validator(
        "title", "payer_name", "self_member_name", "personal_category", mode="before"
    )
    @classmethod
    def _strip_text_fields(cls, value: object) -> object:
        if isinstance(value, str):
            return value.strip()
        return value


class SplitBillOut(BaseModel):
    """分账单输出。"""

    id: int
    group_id: int
    title: str
    bill_date: date
    payer_name: str
    extra_fee_cents: int
    total_cents: int
    is_settled: bool
    is_demo: bool
    items: list[SplitItemOut]
    per_person_cents: dict[str, int]
    synced_transaction_id: int | None = None
    created_at: datetime


class TransferItemOut(BaseModel):
    """最少转账清账中的一笔建议转账。"""

    from_member: str
    to_member: str
    amount_cents: int


class SplitSettlementCreate(BaseModel):
    """单笔还款记录请求。"""

    from_member: str = Field(min_length=1, max_length=64)
    to_member: str = Field(min_length=1, max_length=64)
    amount_cents: int = Field(gt=0)

    @field_validator("from_member", "to_member", mode="before")
    @classmethod
    def _strip_members(cls, value: object) -> object:
        if isinstance(value, str):
            return value.strip()
        return value


class SplitSettlementOut(BaseModel):
    """单笔还款记录输出。"""

    id: int
    group_id: int
    from_member: str
    to_member: str
    amount_cents: int
    is_archived: bool
    settled_at: datetime


class GroupSettlementOut(BaseModel):
    """整组清账结算输出。"""

    group_id: int
    group_name: str
    unsettled_bill_count: int
    unsettled_total_cents: int
    net_balances: dict[str, int]
    transfers: list[TransferItemOut]
    naive_transfer_count: int
    optimized_transfer_count: int
    recorded_settlements: list[SplitSettlementOut]
    share_text: str


class SettleAllResponse(BaseModel):
    """整组一键结清结果。"""

    bills_settled: int
    settlements_archived: int
