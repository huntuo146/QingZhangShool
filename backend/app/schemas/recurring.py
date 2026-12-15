"""周期账单 / 固定收支模板相关 Pydantic v2 模型。"""

from __future__ import annotations

from datetime import date, datetime
from typing import Literal

from pydantic import BaseModel, ConfigDict, Field, field_validator, model_validator


def _strip_text(value: object) -> object:
    if isinstance(value, str):
        return value.strip()
    return value


class RecurringRuleCreate(BaseModel):
    """新建周期规则请求。"""

    direction: Literal["expense", "income"]
    amount_cents: int = Field(gt=0)
    category: str = Field(min_length=1, max_length=64)
    merchant: str = Field(default="", max_length=128)
    item_desc: str = Field(default="", max_length=256)
    note: str = Field(default="", max_length=512)
    frequency: Literal["monthly", "weekly"]
    day_of_period: int
    next_run_date: date | None = None

    @field_validator(
        "category", "merchant", "item_desc", "note", mode="before"
    )
    @classmethod
    def _strip_fields(cls, value: object) -> object:
        return _strip_text(value)

    @field_validator("category")
    @classmethod
    def _require_category(cls, value: str) -> str:
        if not value:
            raise ValueError("分类不能为空白")
        return value

    @model_validator(mode="after")
    def _validate_day_of_period(self) -> "RecurringRuleCreate":
        max_day = 28 if self.frequency == "monthly" else 7
        if not 1 <= self.day_of_period <= max_day:
            raise ValueError(
                f"{self.frequency} 频率下 day_of_period 必须在 1-{max_day} 之间"
            )
        return self


class RecurringRuleUpdate(BaseModel):
    """局部更新周期规则请求；None 表示不修改该字段。"""

    amount_cents: int | None = Field(default=None, gt=0)
    category: str | None = Field(default=None, min_length=1, max_length=64)
    merchant: str | None = Field(default=None, max_length=128)
    item_desc: str | None = Field(default=None, max_length=256)
    note: str | None = Field(default=None, max_length=512)
    frequency: Literal["monthly", "weekly"] | None = None
    day_of_period: int | None = None
    next_run_date: date | None = None
    is_active: bool | None = None

    @field_validator(
        "category", "merchant", "item_desc", "note", mode="before"
    )
    @classmethod
    def _strip_optional_fields(cls, value: object) -> object:
        return _strip_text(value)

    @field_validator("category")
    @classmethod
    def _require_optional_category(cls, value: str | None) -> str | None:
        if value is not None and not value:
            raise ValueError("分类不能为空白")
        return value


class RecurringRuleOut(BaseModel):
    """周期规则输出。"""

    model_config = ConfigDict(from_attributes=True)

    id: int
    direction: str
    amount_cents: int
    category: str
    merchant: str
    item_desc: str
    note: str
    frequency: str
    day_of_period: int
    next_run_date: date
    is_active: bool
    last_generated_date: date | None = None
    created_at: datetime


class RecurringListResponse(BaseModel):
    """周期规则列表与到期数量。"""

    items: list[RecurringRuleOut]
    due_count: int


class ApplyDueResponse(BaseModel):
    """到期周期规则批量入账结果。"""

    created_count: int
    created_bill_ids: list[int]
