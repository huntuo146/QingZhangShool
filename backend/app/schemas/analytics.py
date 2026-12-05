"""月度消费洞察相关 Pydantic v2 输出模型。"""

from __future__ import annotations

from datetime import datetime
from typing import Literal

from pydantic import BaseModel


class CategoryShareOut(BaseModel):
    """单个支出分类的金额、占比与笔数。"""

    category: str
    amount_cents: int
    ratio: float
    count: int


class DailySpendPoint(BaseModel):
    """每日支出趋势点（已按规则补齐零支出日）。"""

    date: str
    amount_cents: int


class LatteFactorOut(BaseModel):
    """拿铁因子：外卖与奶茶零食的频次和金额。"""

    takeout_count: int
    takeout_cents: int
    drink_snack_count: int
    drink_snack_cents: int
    combined_cents: int
    combined_ratio: float


class AnomalyItemOut(BaseModel):
    """IQR 大额异常消费条目。"""

    bill_id: int
    occurred_at: datetime
    merchant: str
    item_desc: str
    category: str
    amount_cents: int
    reason: str


class ForecastOut(BaseModel):
    """月底结余预测。"""

    projected_expense_cents: int
    projected_remaining_cents: int
    confidence: Literal["high", "medium", "low"]
    note: str


class MonthlyAnalyticsOut(BaseModel):
    """月度消费洞察完整响应。"""

    year_month: str
    total_expense_cents: int
    total_income_cents: int
    net_balance_cents: int
    budget_limit_cents: int
    budget_used_ratio: float
    budget_status: Literal["ok", "warning", "exceeded"]
    mom_expense_delta_ratio: float | None
    category_breakdown: list[CategoryShareOut]
    daily_trend: list[DailySpendPoint]
    latte_factor: LatteFactorOut
    anomalies: list[AnomalyItemOut]
    forecast: ForecastOut
