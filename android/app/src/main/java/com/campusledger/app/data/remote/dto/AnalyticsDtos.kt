package com.campusledger.app.data.remote.dto

import com.google.gson.annotations.SerializedName

/**
 * 月度消费洞察 DTO，严格对齐 `backend/app/schemas/analytics.py`（蛇形命名）。
 *
 * 所有字段提供安全默认值，图表组件可放心读取。
 */

/** 单个支出分类的金额、占比与笔数，对应 `CategoryShareOut` */
data class CategoryShareOut(
    val category: String = "",
    @SerializedName("amount_cents") val amountCents: Int = 0,
    val ratio: Double = 0.0,
    val count: Int = 0
)

/** 每日支出趋势点（后端已补齐零支出日），对应 `DailySpendPoint` */
data class DailySpendPoint(
    val date: String = "",
    @SerializedName("amount_cents") val amountCents: Int = 0
)

/** 拿铁因子，对应 `LatteFactorOut` */
data class LatteFactorOut(
    @SerializedName("takeout_count") val takeoutCount: Int = 0,
    @SerializedName("takeout_cents") val takeoutCents: Int = 0,
    @SerializedName("drink_snack_count") val drinkSnackCount: Int = 0,
    @SerializedName("drink_snack_cents") val drinkSnackCents: Int = 0,
    @SerializedName("combined_cents") val combinedCents: Int = 0,
    @SerializedName("combined_ratio") val combinedRatio: Double = 0.0
)

/** 大额异常消费条目，对应 `AnomalyItemOut` */
data class AnomalyItemOut(
    @SerializedName("bill_id") val billId: Int = 0,
    @SerializedName("occurred_at") val occurredAt: String = "",
    val merchant: String = "",
    @SerializedName("item_desc") val itemDesc: String = "",
    val category: String = "",
    @SerializedName("amount_cents") val amountCents: Int = 0,
    val reason: String = ""
)

/** 月底结余预测，对应 `ForecastOut`（`confidence` 取值 `high` / `medium` / `low`） */
data class ForecastOut(
    @SerializedName("projected_expense_cents") val projectedExpenseCents: Int = 0,
    @SerializedName("projected_remaining_cents") val projectedRemainingCents: Int = 0,
    val confidence: String = "medium",
    val note: String = ""
)

/** 单个分类子预算的支出进度，对应 `CategoryBudgetProgressOut` */
data class CategoryBudgetProgressOut(
    @SerializedName("id") val id: Int = 0,
    @SerializedName("category") val category: String = "",
    @SerializedName("limit_cents") val limitCents: Long = 0L,
    @SerializedName("spent_cents") val spentCents: Long = 0L,
    @SerializedName("used_ratio") val usedRatio: Double = 0.0,
    @SerializedName("status") val status: String = "normal"
)

/** 未计入主币种预算的异币种小计，对应 `OtherCurrencyTotalOut` */
data class OtherCurrencyTotalOut(
    val currency: String = "",
    @SerializedName("expense_cents") val expenseCents: Long = 0L,
    @SerializedName("income_cents") val incomeCents: Long = 0L,
    val count: Int = 0
)

/** 月度消费洞察完整响应，对应 `MonthlyAnalyticsOut` */
data class MonthlyAnalyticsOut(
    @SerializedName("year_month") val yearMonth: String = "",
    @SerializedName("default_currency") val defaultCurrency: String = "CNY",
    @SerializedName("total_expense_cents") val totalExpenseCents: Int = 0,
    @SerializedName("total_income_cents") val totalIncomeCents: Int = 0,
    @SerializedName("net_balance_cents") val netBalanceCents: Int = 0,
    @SerializedName("budget_limit_cents") val budgetLimitCents: Int = 0,
    @SerializedName("budget_used_ratio") val budgetUsedRatio: Double = 0.0,
    @SerializedName("budget_status") val budgetStatus: String = "ok",
    @SerializedName("mom_expense_delta_ratio") val momExpenseDeltaRatio: Double? = null,
    @SerializedName("category_breakdown") val categoryBreakdown: List<CategoryShareOut> = emptyList(),
    @SerializedName("daily_trend") val dailyTrend: List<DailySpendPoint> = emptyList(),
    @SerializedName("latte_factor") val latteFactor: LatteFactorOut = LatteFactorOut(),
    val anomalies: List<AnomalyItemOut> = emptyList(),
    val forecast: ForecastOut = ForecastOut(),
    @SerializedName("category_budgets") val categoryBudgets: List<CategoryBudgetProgressOut> = emptyList(),
    @SerializedName("other_currency_totals") val otherCurrencyTotals: List<OtherCurrencyTotalOut> = emptyList()
)
