"""攒钱心愿单相关 Pydantic v2 模型。"""

from __future__ import annotations

from datetime import date, datetime

from pydantic import BaseModel, ConfigDict, Field, field_validator


def _strip_text(value: object) -> object:
    if isinstance(value, str):
        return value.strip()
    return value


class SavingsGoalCreate(BaseModel):
    """新建攒钱目标请求。"""

    name: str = Field(min_length=1, max_length=64)
    target_cents: int = Field(gt=0)
    saved_cents: int = Field(default=0, ge=0)
    deadline_date: date | None = None
    note: str = Field(default="", max_length=256)

    @field_validator("name", "note", mode="before")
    @classmethod
    def _strip_fields(cls, value: object) -> object:
        return _strip_text(value)

    @field_validator("name")
    @classmethod
    def _require_name(cls, value: str) -> str:
        if not value:
            raise ValueError("目标名称不能为空白")
        return value


class SavingsGoalUpdate(BaseModel):
    """局部更新攒钱目标请求；None 表示不修改该字段。"""

    name: str | None = Field(default=None, min_length=1, max_length=64)
    target_cents: int | None = Field(default=None, gt=0)
    deadline_date: date | None = None
    note: str | None = Field(default=None, max_length=256)

    @field_validator("name", "note", mode="before")
    @classmethod
    def _strip_optional_fields(cls, value: object) -> object:
        return _strip_text(value)

    @field_validator("name")
    @classmethod
    def _require_optional_name(cls, value: str | None) -> str | None:
        if value is not None and not value:
            raise ValueError("目标名称不能为空白")
        return value


class GoalContributeRequest(BaseModel):
    """向攒钱目标存入或取出金额（整数分，非 0）。"""

    delta_cents: int

    @field_validator("delta_cents")
    @classmethod
    def _require_non_zero(cls, value: int) -> int:
        if value == 0:
            raise ValueError("delta_cents 不能为 0")
        return value


class SavingsGoalOut(BaseModel):
    """攒钱目标输出（含进度与预计达成天数）。"""

    model_config = ConfigDict(from_attributes=True)

    id: int
    name: str
    target_cents: int
    saved_cents: int
    progress_ratio: float
    deadline_date: date | None = None
    note: str
    is_completed: bool
    estimated_days_to_reach: int | None = None
    created_at: datetime
    updated_at: datetime
