package com.campusledger.app.data.remote.dto

import com.google.gson.annotations.SerializedName

/**
 * 计划与期间洞察 DTO：
 * - 年度 / 学期期间总结（`backend/app/schemas/analytics.py` 的 Period* 模型）
 * - 周期账单 / 固定收支模板（`backend/app/schemas/recurring.py`）
 * - 攒钱心愿单（`backend/app/schemas/goals.py`）
 *
 * 全部字段显式标注 `@SerializedName` 并提供安全默认值，兼容旧响应与 R8 混淆。
 */

// ---------------- 期间总结 ----------------

/** 期间复盘中的单月收支序列点，对应 `MonthlySeriesPoint` */
data class PeriodMonthPoint(
    @SerializedName("year_month") val yearMonth: String = "",
    @SerializedName("expense_cents") val expenseCents: Long = 0L,
    @SerializedName("income_cents") val incomeCents: Long = 0L
)

/** 期间高频商户统计，对应 `PeriodMerchantOut` */
data class TopMerchantItem(
    @SerializedName("merchant") val merchant: String = "",
    @SerializedName("amount_cents") val amountCents: Long = 0L,
    @SerializedName("count") val count: Int = 0
)

/** 期间最大单笔支出，对应 `PeriodHighlightBillOut` */
data class PeriodMaxBill(
    @SerializedName("bill_id") val billId: Int = 0,
    @SerializedName("occurred_at") val occurredAt: String = "",
    @SerializedName("merchant") val merchant: String = "",
    @SerializedName("item_desc") val itemDesc: String = "",
    @SerializedName("category") val category: String = "",
    @SerializedName("amount_cents") val amountCents: Long = 0L
)

/** 期间单日最高支出，对应 `DailySpendPoint` */
data class PeriodMaxDay(
    @SerializedName("date") val date: String = "",
    @SerializedName("amount_cents") val amountCents: Long = 0L
)

/** 年度 / 学期账单总结完整响应，对应 `PeriodAnalyticsOut` */
data class PeriodAnalyticsOut(
    @SerializedName("period_type") val periodType: String = "year",
    @SerializedName("period_label") val periodLabel: String = "",
    @SerializedName("start_month") val startMonth: String = "",
    @SerializedName("end_month") val endMonth: String = "",
    @SerializedName("default_currency") val defaultCurrency: String = "CNY",
    @SerializedName("total_expense_cents") val totalExpenseCents: Long = 0L,
    @SerializedName("total_income_cents") val totalIncomeCents: Long = 0L,
    @SerializedName("net_balance_cents") val netBalanceCents: Long = 0L,
    @SerializedName("transaction_count") val transactionCount: Int = 0,
    @SerializedName("monthly_series") val monthlySeries: List<PeriodMonthPoint> = emptyList(),
    @SerializedName("category_breakdown") val categoryBreakdown: List<CategoryShareOut> = emptyList(),
    @SerializedName("latte_factor") val latteFactor: LatteFactorOut = LatteFactorOut(),
    @SerializedName("top_merchants") val topMerchants: List<TopMerchantItem> = emptyList(),
    @SerializedName("max_expense_bill") val maxExpenseBill: PeriodMaxBill? = null,
    @SerializedName("most_expensive_day") val mostExpensiveDay: PeriodMaxDay? = null,
    @SerializedName("other_currency_totals") val otherCurrencyTotals: List<OtherCurrencyTotalOut> = emptyList()
)

// ---------------- 周期账单 ----------------

/** 周期规则输出，对应 `RecurringRuleOut` */
data class RecurringRuleOut(
    @SerializedName("id") val id: Int = 0,
    @SerializedName("direction") val direction: String = "expense",
    @SerializedName("amount_cents") val amountCents: Long = 0L,
    @SerializedName("category") val category: String = "",
    @SerializedName("merchant") val merchant: String = "",
    @SerializedName("item_desc") val itemDesc: String = "",
    @SerializedName("note") val note: String = "",
    @SerializedName("frequency") val frequency: String = "monthly",
    @SerializedName("day_of_period") val dayOfPeriod: Int = 1,
    @SerializedName("next_run_date") val nextRunDate: String = "",
    @SerializedName("is_active") val isActive: Boolean = true,
    @SerializedName("last_generated_date") val lastGeneratedDate: String? = null,
    @SerializedName("created_at") val createdAt: String = ""
)

/** 周期规则列表与今日到期数量，对应 `RecurringListResponse` */
data class RecurringRuleListResponse(
    @SerializedName("items") val items: List<RecurringRuleOut> = emptyList(),
    @SerializedName("due_count") val dueCount: Int = 0
)

/** 新建周期规则请求，对应 `RecurringRuleCreate` */
data class RecurringRuleCreate(
    @SerializedName("direction") val direction: String = "expense",
    @SerializedName("amount_cents") val amountCents: Long = 0L,
    @SerializedName("category") val category: String = "",
    @SerializedName("merchant") val merchant: String = "",
    @SerializedName("item_desc") val itemDesc: String = "",
    @SerializedName("note") val note: String = "",
    @SerializedName("frequency") val frequency: String = "monthly",
    @SerializedName("day_of_period") val dayOfPeriod: Int = 1,
    @SerializedName("next_run_date") val nextRunDate: String? = null
)

/** 局部更新周期规则请求，对应 `RecurringRuleUpdate`；`null` 表示不修改该字段 */
data class RecurringRulePatch(
    @SerializedName("amount_cents") val amountCents: Long? = null,
    @SerializedName("category") val category: String? = null,
    @SerializedName("merchant") val merchant: String? = null,
    @SerializedName("item_desc") val itemDesc: String? = null,
    @SerializedName("note") val note: String? = null,
    @SerializedName("frequency") val frequency: String? = null,
    @SerializedName("day_of_period") val dayOfPeriod: Int? = null,
    @SerializedName("next_run_date") val nextRunDate: String? = null,
    @SerializedName("is_active") val isActive: Boolean? = null
)

/** 到期周期规则批量入账结果，对应 `ApplyDueResponse` */
data class RecurringApplyDueResponse(
    @SerializedName("created_count") val createdCount: Int = 0,
    @SerializedName("created_bill_ids") val createdBillIds: List<Int> = emptyList()
)

// ---------------- 攒钱心愿单 ----------------

/** 攒钱目标输出（含进度与预计达成天数），对应 `SavingsGoalOut` */
data class SavingsGoalOut(
    @SerializedName("id") val id: Int = 0,
    @SerializedName("name") val name: String = "",
    @SerializedName("target_cents") val targetCents: Long = 0L,
    @SerializedName("saved_cents") val savedCents: Long = 0L,
    @SerializedName("progress_ratio") val progressRatio: Double = 0.0,
    @SerializedName("deadline_date") val deadlineDate: String? = null,
    @SerializedName("note") val note: String = "",
    @SerializedName("is_completed") val isCompleted: Boolean = false,
    @SerializedName("estimated_days_to_reach") val estimatedDaysToReach: Int? = null,
    @SerializedName("created_at") val createdAt: String = "",
    @SerializedName("updated_at") val updatedAt: String = ""
)

/** 新建攒钱目标请求，对应 `SavingsGoalCreate` */
data class SavingsGoalCreate(
    @SerializedName("name") val name: String = "",
    @SerializedName("target_cents") val targetCents: Long = 0L,
    @SerializedName("saved_cents") val savedCents: Long = 0L,
    @SerializedName("deadline_date") val deadlineDate: String? = null,
    @SerializedName("note") val note: String = ""
)

/** 局部更新攒钱目标请求，对应 `SavingsGoalUpdate`；`null` 表示不修改该字段 */
data class SavingsGoalPatch(
    @SerializedName("name") val name: String? = null,
    @SerializedName("target_cents") val targetCents: Long? = null,
    @SerializedName("deadline_date") val deadlineDate: String? = null,
    @SerializedName("note") val note: String? = null
)

/** 攒钱目标存入 / 取出请求，对应 `GoalContributeRequest`（非 0 整数分） */
data class SavingsGoalContributeRequest(
    @SerializedName("delta_cents") val deltaCents: Long = 0L
)
