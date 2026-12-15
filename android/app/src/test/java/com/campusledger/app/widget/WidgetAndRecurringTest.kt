package com.campusledger.app.widget

import com.campusledger.app.ui.planning.RecurringFormatters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wave 2B 纯 JVM 单测：
 * - 桌面小组件快照格式化（正常预算 / 超支 / 未设预算 / 隐私遮挡）
 * - 周期账单频率文案与周期日范围校验
 */
class WidgetAndRecurringTest {

    // ---------------- WidgetSnapshotFormatter ----------------

    @Test
    fun widgetSummaryWithBudgetShowsExpenseRemainingAndDaily() {
        val model = WidgetSnapshotFormatter.buildSummary(
            monthLabel = "2026年12月",
            expenseCents = 100_000L,
            remainingCents = 50_000L,
            dailyAvailableCents = 2_000L,
            budgetLimitCents = 150_000L,
            hideAmounts = false
        )
        assertEquals("12月消费概览", model.monthTitle)
        assertEquals("¥1000.00", model.expenseText)
        assertEquals("预算剩余", model.remainingLabel)
        assertEquals("¥500.00", model.remainingText)
        assertEquals("¥20.00", model.dailyAvailableText)
        assertEquals("月预算 ¥1500.00", model.budgetText)
        assertTrue(model.hasBudget)
        assertFalse(model.overspent)
        assertFalse(model.hideAmounts)
    }

    @Test
    fun widgetSummaryOverspentShowsOverspentLabelAndAbsoluteAmount() {
        val model = WidgetSnapshotFormatter.buildSummary(
            monthLabel = "12月",
            expenseCents = 120_000L,
            remainingCents = -20_000L,
            dailyAvailableCents = 0L,
            budgetLimitCents = 100_000L,
            hideAmounts = false
        )
        assertEquals("12月消费概览", model.monthTitle)
        assertEquals("¥1200.00", model.expenseText)
        assertEquals("预算超支", model.remainingLabel)
        assertEquals("¥200.00", model.remainingText)
        assertEquals("¥0.00", model.dailyAvailableText)
        assertEquals("月预算 ¥1000.00", model.budgetText)
        assertTrue(model.hasBudget)
        assertTrue(model.overspent)
    }

    @Test
    fun widgetSummaryWithoutBudgetShowsNoBudgetPlaceholder() {
        val model = WidgetSnapshotFormatter.buildSummary(
            monthLabel = "",
            expenseCents = 3_500L,
            remainingCents = 0L,
            dailyAvailableCents = 0L,
            budgetLimitCents = 0L,
            hideAmounts = false
        )
        assertEquals(WidgetSnapshotFormatter.DEFAULT_MONTH_TITLE, model.monthTitle)
        assertEquals("¥35.00", model.expenseText)
        assertEquals("未设月预算", model.remainingText)
        assertEquals("未设月预算", model.dailyAvailableText)
        assertEquals("未设月预算", model.budgetText)
        assertFalse(model.hasBudget)
        assertFalse(model.overspent)
    }

    @Test
    fun widgetSummaryPrivacyModeMasksAllAmounts() {
        val model = WidgetSnapshotFormatter.buildSummary(
            monthLabel = "2026年03月",
            expenseCents = 100_000L,
            remainingCents = 50_000L,
            dailyAvailableCents = 2_000L,
            budgetLimitCents = 150_000L,
            hideAmounts = true
        )
        assertEquals("3月消费概览", model.monthTitle)
        assertEquals("¥****", model.expenseText)
        assertEquals("预算剩余", model.remainingLabel)
        assertEquals("¥****", model.remainingText)
        assertEquals("¥****", model.dailyAvailableText)
        assertEquals("月预算 ¥****", model.budgetText)
        assertTrue(model.hideAmounts)
        assertTrue(model.hasBudget)
    }

    @Test
    fun widgetSummaryPrivacyModeKeepsNoBudgetPlaceholder() {
        val model = WidgetSnapshotFormatter.buildSummary(
            monthLabel = "2026年12月",
            expenseCents = 0L,
            remainingCents = 0L,
            dailyAvailableCents = 0L,
            budgetLimitCents = 0L,
            hideAmounts = true
        )
        assertEquals("¥****", model.expenseText)
        assertEquals("未设月预算", model.remainingText)
        assertEquals("未设月预算", model.dailyAvailableText)
        assertEquals("未设月预算", model.budgetText)
        assertFalse(model.hasBudget)
    }

    // ---------------- 周期账单格式化与校验 ----------------

    @Test
    fun recurringFrequencyLabelFormatsMonthlyAndWeekly() {
        assertEquals("每月 5 日", RecurringFormatters.frequencyLabel("monthly", 5))
        assertEquals("每月 28 日", RecurringFormatters.frequencyLabel("monthly", 28))
        assertEquals("每周一", RecurringFormatters.frequencyLabel("weekly", 1))
        assertEquals("每周三", RecurringFormatters.frequencyLabel("weekly", 3))
        assertEquals("每周日", RecurringFormatters.frequencyLabel("weekly", 7))
    }

    @Test
    fun recurringFrequencyNormalizationAndWeekdayLabels() {
        assertEquals("weekly", RecurringFormatters.normalizeFrequency(" WEEKLY "))
        assertEquals("monthly", RecurringFormatters.normalizeFrequency("monthly"))
        assertEquals("monthly", RecurringFormatters.normalizeFrequency("yearly"))
        assertEquals("monthly", RecurringFormatters.normalizeFrequency(null))
        assertEquals(28, RecurringFormatters.maxDayForFrequency("monthly"))
        assertEquals(7, RecurringFormatters.maxDayForFrequency("weekly"))
        assertEquals(listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日"), RecurringFormatters.WEEKDAY_LABELS)
        assertEquals("支出", RecurringFormatters.directionLabel("expense"))
        assertEquals("收入", RecurringFormatters.directionLabel("income"))
    }

    @Test
    fun recurringDayOfPeriodRangeValidation() {
        assertTrue(RecurringFormatters.isValidDayOfPeriod("monthly", 1))
        assertTrue(RecurringFormatters.isValidDayOfPeriod("monthly", 28))
        assertFalse(RecurringFormatters.isValidDayOfPeriod("monthly", 0))
        assertFalse(RecurringFormatters.isValidDayOfPeriod("monthly", 29))

        assertTrue(RecurringFormatters.isValidDayOfPeriod("weekly", 1))
        assertTrue(RecurringFormatters.isValidDayOfPeriod("weekly", 7))
        assertFalse(RecurringFormatters.isValidDayOfPeriod("weekly", 0))
        assertFalse(RecurringFormatters.isValidDayOfPeriod("weekly", 8))

        // 越界周期日自动裁剪到合法范围
        assertEquals(28, RecurringFormatters.clampDayOfPeriod("monthly", 31))
        assertEquals(1, RecurringFormatters.clampDayOfPeriod("monthly", 0))
        assertEquals(7, RecurringFormatters.clampDayOfPeriod("weekly", 9))
    }

    @Test
    fun recurringRuleInputValidation() {
        assertNull(
            RecurringFormatters.validateRuleInput(
                amountCents = 150_000L,
                category = "房租",
                frequency = "monthly",
                dayOfPeriod = 5,
                nextRunDate = "2026-12-05"
            )
        )
        // 执行日期留空允许由后端计算
        assertNull(
            RecurringFormatters.validateRuleInput(
                amountCents = 1_000L,
                category = "餐饮",
                frequency = "weekly",
                dayOfPeriod = 1,
                nextRunDate = null
            )
        )
        assertEquals(
            "金额必须大于 0",
            RecurringFormatters.validateRuleInput(0L, "房租", "monthly", 5, null)
        )
        assertEquals(
            "请选择分类",
            RecurringFormatters.validateRuleInput(1_000L, "  ", "monthly", 5, null)
        )
        assertEquals(
            "按月周期日需在 1-28 之间",
            RecurringFormatters.validateRuleInput(1_000L, "房租", "monthly", 29, null)
        )
        assertEquals(
            "按周周期日需在 1-7 之间（周一到周日）",
            RecurringFormatters.validateRuleInput(1_000L, "餐饮", "weekly", 8, null)
        )
        assertEquals(
            "执行日期格式应为 YYYY-MM-DD",
            RecurringFormatters.validateRuleInput(1_000L, "餐饮", "monthly", 1, "2026/12/01")
        )
    }
}
