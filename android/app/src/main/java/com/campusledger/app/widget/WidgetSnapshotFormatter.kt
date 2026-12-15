package com.campusledger.app.widget

import com.campusledger.app.core.MoneyFormat
import com.campusledger.app.ui.planning.PlanningFormatters

/** 桌面小组件展示模型（纯 Kotlin，可直接纯 JVM 单测） */
data class WidgetDisplayModel(
    val monthTitle: String,
    val expenseText: String,
    val remainingLabel: String,
    val remainingText: String,
    val dailyAvailableText: String,
    val budgetText: String,
    val hideAmounts: Boolean,
    val hasBudget: Boolean,
    val overspent: Boolean
)

/**
 * 小组件快照格式化：把 [com.campusledger.app.core.AppPreferences] 中缓存的
 * 月度快照转换成 RemoteViews 可直接展示的文案，并严格尊重金额隐私遮挡开关。
 */
object WidgetSnapshotFormatter {

    const val DEFAULT_MONTH_TITLE = "本月消费概览"
    const val MASKED_AMOUNT = "¥****"
    const val NO_BUDGET = "未设月预算"
    const val REMAINING_LABEL = "预算剩余"
    const val OVERSPENT_LABEL = "预算超支"

    private val MONTH_REGEX = Regex("(\\d{1,2})\\s*月")

    fun resolveMonthTitle(monthLabel: String): String {
        val month = MONTH_REGEX.find(monthLabel.trim())
            ?.groupValues
            ?.getOrNull(1)
            ?.toIntOrNull()
            ?: return DEFAULT_MONTH_TITLE
        return if (month in 1..12) "${month}月消费概览" else DEFAULT_MONTH_TITLE
    }

    fun buildSummary(
        monthLabel: String,
        expenseCents: Long,
        remainingCents: Long,
        dailyAvailableCents: Long,
        budgetLimitCents: Long,
        hideAmounts: Boolean
    ): WidgetDisplayModel {
        val hasBudget = budgetLimitCents > 0L
        val overspent = hasBudget && remainingCents < 0L

        val expenseText = if (hideAmounts) {
            MASKED_AMOUNT
        } else {
            formatCents(expenseCents.coerceAtLeast(0L))
        }

        val remainingLabel = if (overspent) OVERSPENT_LABEL else REMAINING_LABEL
        val remainingText = when {
            !hasBudget -> NO_BUDGET
            hideAmounts -> MASKED_AMOUNT
            overspent -> formatCents(-remainingCents)
            else -> formatCents(remainingCents.coerceAtLeast(0L))
        }

        val dailyAvailableText = when {
            !hasBudget -> NO_BUDGET
            hideAmounts -> MASKED_AMOUNT
            else -> formatCents(dailyAvailableCents.coerceAtLeast(0L))
        }

        val budgetText = when {
            !hasBudget -> NO_BUDGET
            hideAmounts -> "月预算 $MASKED_AMOUNT"
            else -> "月预算 ${formatCents(budgetLimitCents)}"
        }

        return WidgetDisplayModel(
            monthTitle = resolveMonthTitle(monthLabel),
            expenseText = expenseText,
            remainingLabel = remainingLabel,
            remainingText = remainingText,
            dailyAvailableText = dailyAvailableText,
            budgetText = budgetText,
            hideAmounts = hideAmounts,
            hasBudget = hasBudget,
            overspent = overspent
        )
    }

    private fun formatCents(cents: Long): String =
        MoneyFormat.formatCents(PlanningFormatters.toIntCents(cents))
}
