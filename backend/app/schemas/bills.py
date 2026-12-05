"""账单、自定义分类与预算相关 Pydantic v2 模型。"""

from __future__ import annotations

from datetime import datetime
from typing import Literal

from pydantic import BaseModel, ConfigDict, Field, field_validator


def _strip_text(value: object) -> object:
    if isinstance(value, str):
        return value.strip()
    return value


class BillOut(BaseModel):
    """账单对外输出。"""

    model_config = ConfigDict(from_attributes=True)

    id: int
    occurred_at: datetime
    direction: str
    amount_cents: int
    merchant: str
    item_desc: str
    category: str
    note: str
    source: str
    is_demo: bool
    created_at: datetime


class BillListResponse(BaseModel):
    """分页账单列表。"""

    total: int
    items: list[BillOut]


class ImportResult(BaseModel):
    """账单文件导入结果。"""

    detected_source: str
    imported_count: int
    duplicate_count: int
    skipped_count: int
    skipped_reasons: dict[str, int]


class BillCreateRequest(BaseModel):
    """手写自定义收支。"""

    occurred_at: datetime | None = None
    direction: Literal["expense", "income"]
    amount_cents: int = Field(gt=0)
    item_desc: str = Field(min_length=1, max_length=256)
    merchant: str = Field(default="", max_length=128)
    category: str = Field(min_length=1, max_length=64)
    note: str = Field(default="", max_length=512)

    @field_validator("item_desc", "merchant", "category", "note", mode="before")
    @classmethod
    def _strip_values(cls, value: object) -> object:
        return _strip_text(value)


class BillPatchRequest(BaseModel):
    """账单局部更新请求；None 表示不修改该字段。"""

    occurred_at: datetime | None = None
    direction: Literal["expense", "income"] | None = None
    amount_cents: int | None = Field(default=None, gt=0)
    merchant: str | None = Field(default=None, max_length=128)
    item_desc: str | None = Field(default=None, min_length=1, max_length=256)
    category: str | None = Field(default=None, min_length=1, max_length=64)
    note: str | None = Field(default=None, max_length=512)
    remember_rule: bool = False
    apply_to_history: bool = False

    @field_validator("merchant", "item_desc", "category", "note", mode="before")
    @classmethod
    def _strip_optional_values(cls, value: object) -> object:
        return _strip_text(value)

    @field_validator("item_desc", "category")
    @classmethod
    def _require_non_blank(cls, value: str | None) -> str | None:
        if value is not None and not value:
            raise ValueError("不能为空白")
        return value


class BillPatchResponse(BaseModel):
    """账单更新结果，含历史回刷笔数。"""

    bill: BillOut
    retroactively_updated_count: int


class CustomCategoryCreate(BaseModel):
    """新建自定义分类。"""

    direction: Literal["expense", "income"]
    name: str = Field(min_length=1, max_length=20)

    @field_validator("name", mode="before")
    @classmethod
    def _strip_name(cls, value: object) -> object:
        return _strip_text(value)


class CustomCategoryOut(BaseModel):
    """自定义分类输出。"""

    model_config = ConfigDict(from_attributes=True)

    id: int
    direction: str
    name: str
    created_at: datetime


class CategoriesResponse(BaseModel):
    """预设分类与用户自定义分类。"""

    expense_presets: list[str]
    income_presets: list[str]
    custom_categories: list[CustomCategoryOut]


class BudgetUpsertRequest(BaseModel):
    """预算新增/更新请求。"""

    year_month: str = Field(pattern=r"^\d{4}-(0[1-9]|1[0-2])$")
    limit_cents: int = Field(gt=0)


class BudgetOut(BaseModel):
    """月度预算输出。"""

    year_month: str
    limit_cents: int
    is_default: bool
