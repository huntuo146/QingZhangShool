"""月度消费洞察相关 Pydantic v2 输出模型。"""

from __future__ import annotations

from datetime import datetime
from typing import Literal

from pydantic import BaseModel, Field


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


class CategoryBudgetProgressOut(BaseModel):
    """单个分类子预算的支出进度。"""

    id: int
    category: str
    limit_cents: int
    spent_cents: int
    used_ratio: float
    status: Literal["ok", "warning", "exceeded"]


class MonthlySeriesPoint(BaseModel):
    """期间复盘中的单月收支序列点。"""

    year_month: str
    expense_cents: int
    income_cents: int


class PeriodMerchantOut(BaseModel):
    """期间高频商户消费统计。"""

    merchant: str
    amount_cents: int
    count: int


class PeriodHighlightBillOut(BaseModel):
    """期间最大单笔支出。"""

    bill_id: int
    occurred_at: datetime
    merchant: str
    item_desc: str
    category: str
    amount_cents: int


class OtherCurrencyTotalOut(BaseModel):
    """未计入主币种预算的异币种小计。"""

    currency: str
    expense_cents: int
    income_cents: int
    count: int


class PeriodAnalyticsOut(BaseModel):
    """年度 / 学期账单总结完整响应。"""

    period_type: Literal["year", "semester"]
    period_label: str
    start_month: str
    end_month: str
    default_currency: str = "CNY"
    total_expense_cents: int
    total_income_cents: int
    net_balance_cents: int
    transaction_count: int
    monthly_series: list[MonthlySeriesPoint] = Field(default_factory=list)
    category_breakdown: list[CategoryShareOut] = Field(default_factory=list)
    latte_factor: LatteFactorOut
    top_merchants: list[PeriodMerchantOut] = Field(default_factory=list)
    max_expense_bill: PeriodHighlightBillOut | None = None
    most_expensive_day: DailySpendPoint | None = None
    other_currency_totals: list[OtherCurrencyTotalOut] = Field(default_factory=list)


class MonthlyAnalyticsOut(BaseModel):
    """月度消费洞察完整响应。"""

    year_month: str
    default_currency: str = "CNY"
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
    category_budgets: list[CategoryBudgetProgressOut] = Field(default_factory=list)
    other_currency_totals: list[OtherCurrencyTotalOut] = Field(default_factory=list)
