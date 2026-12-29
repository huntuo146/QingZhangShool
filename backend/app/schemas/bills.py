"""账单、自定义分类与预算相关 Pydantic v2 模型。"""

from __future__ import annotations

from datetime import datetime
from typing import Literal

from pydantic import BaseModel, ConfigDict, Field, field_validator, model_validator

from app.core.i18n import normalize_currency


def _strip_text(value: object) -> object:
    if isinstance(value, str):
        return value.strip()
    return value


MAX_TAG_LENGTH = 24
MAX_TAGS_PER_BILL = 10


def clean_tag(value: object) -> str:
    """清洗单个标签：去空白、去开头 #、限长 24 字符。"""
    if not isinstance(value, str):
        return ""
    cleaned = value.strip()
    while cleaned.startswith("#"):
        cleaned = cleaned[1:].strip()
    return cleaned[:MAX_TAG_LENGTH].strip()


def normalize_tags(values: object) -> list[str]:
    """清洗标签列表：过滤空串、去重保序、单标签 <= 24 字符、最多 10 个。"""
    if not isinstance(values, list):
        return []
    result: list[str] = []
    for item in values:
        tag = clean_tag(item)
        if not tag or tag in result:
            continue
        result.append(tag)
        if len(result) >= MAX_TAGS_PER_BILL:
            break
    return result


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
    currency: str | None = None
    tags: list[str] = Field(default_factory=list)
    is_demo: bool
    created_at: datetime

    @model_validator(mode="before")
    @classmethod
    def _fill_tags_from_tags_json(cls, data: object) -> object:
        """兼容直接从带 tags_json 列的 ORM 对象或字典构造 BillOut。"""
        if isinstance(data, dict):
            if (
                ("tags" not in data or data.get("tags") is None)
                and "tags_json" in data
            ):
                raw = data.get("tags_json")
                try:
                    import json

                    parsed = json.loads(raw or "[]")
                except (TypeError, ValueError):
                    parsed = []
                data = dict(data)
                data["tags"] = normalize_tags(parsed)
            elif "tags" not in data:
                data = dict(data)
                data["tags"] = []
            return data
        if getattr(data, "tags", None) is None and hasattr(data, "tags_json"):
            raw = getattr(data, "tags_json", None)
            try:
                import json

                parsed = json.loads(raw or "[]")
            except (TypeError, ValueError):
                parsed = []
            return {
                "id": getattr(data, "id"),
                "occurred_at": getattr(data, "occurred_at"),
                "direction": getattr(data, "direction"),
                "amount_cents": getattr(data, "amount_cents"),
                "merchant": getattr(data, "merchant"),
                "item_desc": getattr(data, "item_desc"),
                "category": getattr(data, "category"),
                "note": getattr(data, "note"),
                "source": getattr(data, "source"),
                "currency": getattr(data, "currency", None),
                "tags": normalize_tags(parsed),
                "is_demo": getattr(data, "is_demo"),
                "created_at": getattr(data, "created_at"),
            }
        return data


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
    currency: str | None = Field(default=None, max_length=8)
    tags: list[str] = Field(default_factory=list)

    @field_validator("item_desc", "merchant", "category", "note", mode="before")
    @classmethod
    def _strip_values(cls, value: object) -> object:
        return _strip_text(value)

    @field_validator("currency", mode="before")
    @classmethod
    def _clean_currency(cls, value: object) -> str | None:
        if value is None:
            return None
        return normalize_currency(str(value), allow_none=True)

    @field_validator("tags", mode="before")
    @classmethod
    def _clean_tags(cls, value: object) -> list[str]:
        return normalize_tags(value)


class BillPatchRequest(BaseModel):
    """账单局部更新请求；None 表示不修改该字段。"""

    occurred_at: datetime | None = None
    direction: Literal["expense", "income"] | None = None
    amount_cents: int | None = Field(default=None, gt=0)
    merchant: str | None = Field(default=None, max_length=128)
    item_desc: str | None = Field(default=None, min_length=1, max_length=256)
    category: str | None = Field(default=None, min_length=1, max_length=64)
    note: str | None = Field(default=None, max_length=512)
    currency: str | None = Field(default=None, max_length=8)
    clear_currency: bool = False
    tags: list[str] | None = None
    remember_rule: bool = False
    apply_to_history: bool = False

    @field_validator("merchant", "item_desc", "category", "note", mode="before")
    @classmethod
    def _strip_optional_values(cls, value: object) -> object:
        return _strip_text(value)

    @field_validator("currency", mode="before")
    @classmethod
    def _clean_optional_currency(cls, value: object) -> str | None:
        if value is None:
            return None
        return normalize_currency(str(value), allow_none=True)

    @field_validator("item_desc", "category")
    @classmethod
    def _require_non_blank(cls, value: str | None) -> str | None:
        if value is not None and not value:
            raise ValueError("不能为空白")
        return value

    @field_validator("tags", mode="before")
    @classmethod
    def _clean_optional_tags(cls, value: object) -> list[str] | None:
        if value is None:
            return None
        return normalize_tags(value)


class BillPatchResponse(BaseModel):
    """账单更新结果，含历史回刷笔数。"""

    bill: BillOut
    retroactively_updated_count: int


class BatchUpdateRequest(BaseModel):
    """批量更新账单请求：至少提供 category / add_tags / replace_tags 之一。"""

    bill_ids: list[int] = Field(min_length=1, max_length=200)
    category: str | None = Field(default=None, min_length=1, max_length=64)
    add_tags: list[str] | None = None
    replace_tags: list[str] | None = None

    @field_validator("category", mode="before")
    @classmethod
    def _strip_category(cls, value: object) -> object:
        return _strip_text(value)

    @field_validator("add_tags", "replace_tags", mode="before")
    @classmethod
    def _clean_tag_fields(cls, value: object) -> list[str] | None:
        if value is None:
            return None
        return normalize_tags(value)


class BatchUpdateResponse(BaseModel):
    """批量更新结果。"""

    updated_count: int


class BatchDeleteRequest(BaseModel):
    """批量删除账单请求。"""

    bill_ids: list[int] = Field(min_length=1, max_length=200)


class BatchDeleteResponse(BaseModel):
    """批量删除结果。"""

    deleted_count: int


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


class CategoryBudgetUpsertRequest(BaseModel):
    """分类子预算新增/更新请求。"""

    year_month: str = Field(pattern=r"^\d{4}-(0[1-9]|1[0-2])$")
    category: str = Field(min_length=1, max_length=64)
    limit_cents: int = Field(gt=0)

    @field_validator("category", mode="before")
    @classmethod
    def _strip_category(cls, value: object) -> object:
        return _strip_text(value)

    @field_validator("category")
    @classmethod
    def _require_non_blank_category(cls, value: str) -> str:
        if not value:
            raise ValueError("不能为空白")
        return value


class CategoryBudgetOut(BaseModel):
    """分类子预算输出。"""

    model_config = ConfigDict(from_attributes=True)

    id: int
    year_month: str
    category: str
    limit_cents: int
