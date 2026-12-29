package com.campusledger.app.widget

import com.campusledger.app.core.AmountFormatter
import com.campusledger.app.core.CurrencyCatalog
import com.campusledger.app.core.CurrencySpec
import com.campusledger.app.core.MoneyFormat

/** 桌面小组件多语言文案包（纯 JVM，方便单测注入） */
data class WidgetLabels(
    val defaultMonthTitle: String = WidgetSnapshotFormatter.DEFAULT_MONTH_TITLE,
    val monthTitlePattern: String = "%1\$d月消费概览",
    val noBudget: String = WidgetSnapshotFormatter.NO_BUDGET,
    val remainingLabel: String = WidgetSnapshotFormatter.REMAINING_LABEL,
    val overspentLabel: String = WidgetSnapshotFormatter.OVERSPENT_LABEL,
    val budgetPrefix: String = "月预算"
)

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
 * 月度快照转换成 RemoteViews 可直接展示的文案，并严格尊重金额隐私遮挡、当前语言与默认货币。
 */
object WidgetSnapshotFormatter {

    const val DEFAULT_MONTH_TITLE = "本月消费概览"
    const val MASKED_AMOUNT = "¥****"
    const val NO_BUDGET = "未设月预算"
    const val REMAINING_LABEL = "预算剩余"
    const val OVERSPENT_LABEL = "预算超支"

    private val MONTH_REGEX = Regex("(\\d{1,2})\\s*月")
    private val ISO_MONTH_REGEX = Regex("^\\d{4}-(\\d{1,2})$")

    fun resolveMonthTitle(
        monthLabel: String,
        labels: WidgetLabels = WidgetLabels()
    ): String {
        val trimmed = monthLabel.trim()
        val month = MONTH_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: ISO_MONTH_REGEX.find(trimmed)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?: return labels.defaultMonthTitle
        return if (month in 1..12) {
            runCatching { String.format(labels.monthTitlePattern, month) }
                .getOrDefault(labels.defaultMonthTitle)
        } else {
            labels.defaultMonthTitle
        }
    }

    fun buildSummary(
        monthLabel: String,
        expenseCents: Long,
        remainingCents: Long,
        dailyAvailableCents: Long,
        budgetLimitCents: Long,
        hideAmounts: Boolean,
        currency: CurrencySpec = CurrencyCatalog.CNY,
        labels: WidgetLabels = WidgetLabels()
    ): WidgetDisplayModel {
        val hasBudget = budgetLimitCents > 0L
        val overspent = hasBudget && remainingCents < 0L
        val masked = "${currency.symbol}${AmountFormatter.MASK}"

        val expenseText = if (hideAmounts) {
            masked
        } else {
            formatCents(expenseCents.coerceAtLeast(0L), currency)
        }

        val remainingLabel = if (overspent) labels.overspentLabel else labels.remainingLabel
        val remainingText = when {
            !hasBudget -> labels.noBudget
            hideAmounts -> masked
            overspent -> formatCents(-remainingCents, currency)
            else -> formatCents(remainingCents.coerceAtLeast(0L), currency)
        }

        val dailyAvailableText = when {
            !hasBudget -> labels.noBudget
            hideAmounts -> masked
            else -> formatCents(dailyAvailableCents.coerceAtLeast(0L), currency)
        }

        val budgetText = when {
            !hasBudget -> labels.noBudget
            hideAmounts -> "${labels.budgetPrefix} $masked"
            else -> "${labels.budgetPrefix} ${formatCents(budgetLimitCents, currency)}"
        }

        return WidgetDisplayModel(
            monthTitle = resolveMonthTitle(monthLabel, labels),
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

    private fun formatCents(cents: Long, currency: CurrencySpec): String =
        MoneyFormat.formatCents(cents, currency, withSymbol = true)
}
