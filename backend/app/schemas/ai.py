"""AI 消费顾问相关 Pydantic v2 模型。"""

from __future__ import annotations

from datetime import datetime
from typing import Any, Literal

from pydantic import BaseModel, Field, field_validator


class AiTestRequest(BaseModel):
    """自定义 AI 连接测试请求。"""

    base_url: str = Field(min_length=1, max_length=512)
    api_key: str = Field(min_length=1, max_length=512)
    model_name: str = Field(min_length=1, max_length=128)


class AiTestResponse(BaseModel):
    """自定义 AI 连接测试结果。"""

    ok: bool
    latency_ms: int
    message: str


class AiModelsRequest(BaseModel):
    """自动拉取上游模型列表请求。"""

    base_url: str = Field(min_length=1, max_length=512)
    api_key: str = Field(default="", max_length=512)


class AiModelsResponse(BaseModel):
    """上游可用模型列表响应。"""

    ok: bool
    models: list[str]
    message: str


class AiAnalyzeRequest(BaseModel):
    """月度 AI 分析请求。"""

    year_month: str | None = Field(default=None, pattern=r"^\d{4}-(0[1-9]|1[0-2])$")
    persona: Literal["gentle", "rational", "roast", "custom"] = "rational"
    custom_persona_prompt: str | None = Field(default=None, max_length=500)
    desensitized: bool = True
    use_offline_fallback: bool = False
    base_url: str | None = Field(default=None, max_length=512)
    api_key: str | None = Field(default=None, max_length=512)
    model_name: str | None = Field(default=None, max_length=128)
    enable_thinking: bool = True
    reasoning_effort: Literal["low", "medium", "high", "max"] = "medium"
    max_tokens: int = Field(default=8192, ge=512, le=65536)
    temperature: float = Field(default=0.7, ge=0.0, le=2.0)


class RedactionStatsOut(BaseModel):
    """账单导出文件脱敏统计。"""

    header_stripped: bool
    header_lines_removed: int
    phone_count: int
    id_card_count: int
    long_number_count: int
    email_count: int
    address_count: int
    personal_transfer_count: int
    total_redacted: int


class DesensitizedBillRowOut(BaseModel):
    """脱敏后的单条账单预览。"""

    date: str
    direction: Literal["expense", "income"]
    category: str
    redacted_desc: str
    amount_cents: int


class FileDesensitizePreviewOut(BaseModel):
    """账单文件脱敏预览响应。"""

    detected_source: str
    date_range: str
    total_rows: int
    skipped_count: int
    summary_stats: dict[str, Any]
    redaction_stats: RedactionStatsOut
    preview_rows: list[DesensitizedBillRowOut]


class AIReportOut(BaseModel):
    """AI 分析报告输出。"""

    id: int
    year_month: str
    title: str = ""
    source_type: Literal["monthly_db", "exported_file"]
    model_name: str
    persona: str
    desensitized: bool
    redaction_stats: RedactionStatsOut | None
    summary: dict[str, Any]
    report_markdown: str
    created_at: datetime


class AiReportRenameRequest(BaseModel):
    """AI 报告重命名请求。"""

    title: str = Field(min_length=1, max_length=64)

    @field_validator("title", mode="before")
    @classmethod
    def _strip_title(cls, value: object) -> object:
        if isinstance(value, str):
            stripped = value.strip()
            if not stripped:
                raise ValueError("报告标题不能为空白字符")
            return stripped
        return value
