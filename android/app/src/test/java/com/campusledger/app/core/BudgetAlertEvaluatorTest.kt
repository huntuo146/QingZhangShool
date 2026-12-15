package com.campusledger.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * [LedgerNotifier.evaluateBudgetAlertKey] 的纯 JVM 单元测试（不依赖 Android Runtime）。
 *
 * 覆盖：正常未达阈值 / 刚好达到预警线 / 预警 / 超支 / 同月同级去重 /
 * 预警升级超支 / 超支后降级不重复 / 跨月重置 / 非法输入。
 */
class BudgetAlertEvaluatorTest {

    @Test
    fun normalUsageBelowThresholdReturnsNull() {
        assertNull(
            LedgerNotifier.evaluateBudgetAlertKey(
                yearMonth = "2026-12",
                usedRatio = 0.42,
                warningPercent = 80,
                lastAlertKey = ""
            )
        )
    }

    @Test
    fun exactWarningThresholdTriggersWarning() {
        val decision = LedgerNotifier.evaluateBudgetAlertKey(
            yearMonth = "2026-12",
            usedRatio = 0.80,
            warningPercent = 80,
            lastAlertKey = ""
        )
        assertEquals("2026-12:warning" to "warning", decision)
    }

    @Test
    fun usageAboveWarningBelowFullTriggersWarning() {
        val decision = LedgerNotifier.evaluateBudgetAlertKey(
            yearMonth = "2026-12",
            usedRatio = 0.86,
            warningPercent = 80,
            lastAlertKey = ""
        )
        assertEquals("2026-12:warning" to "warning", decision)
    }

    @Test
    fun usageAtOrAboveFullTriggersExceeded() {
        assertEquals(
            "2026-12:exceeded" to "exceeded",
            LedgerNotifier.evaluateBudgetAlertKey(
                yearMonth = "2026-12",
                usedRatio = 1.0,
                warningPercent = 80,
                lastAlertKey = ""
            )
        )
        assertEquals(
            "2026-12:exceeded" to "exceeded",
            LedgerNotifier.evaluateBudgetAlertKey(
                yearMonth = "2026-12",
                usedRatio = 1.35,
                warningPercent = 80,
                lastAlertKey = ""
            )
        )
    }

    @Test
    fun sameMonthSameLevelIsDeduplicated() {
        assertNull(
            LedgerNotifier.evaluateBudgetAlertKey(
                yearMonth = "2026-12",
                usedRatio = 0.90,
                warningPercent = 80,
                lastAlertKey = "2026-12:warning"
            )
        )
        assertNull(
            LedgerNotifier.evaluateBudgetAlertKey(
                yearMonth = "2026-12",
                usedRatio = 1.40,
                warningPercent = 80,
                lastAlertKey = "2026-12:exceeded"
            )
        )
    }

    @Test
    fun warningUpgradesToExceededWithinSameMonth() {
        assertEquals(
            "2026-12:exceeded" to "exceeded",
            LedgerNotifier.evaluateBudgetAlertKey(
                yearMonth = "2026-12",
                usedRatio = 1.05,
                warningPercent = 80,
                lastAlertKey = "2026-12:warning"
            )
        )
    }

    @Test
    fun exceededDoesNotDowngradeToWarningInSameMonth() {
        assertNull(
            LedgerNotifier.evaluateBudgetAlertKey(
                yearMonth = "2026-12",
                usedRatio = 0.85,
                warningPercent = 80,
                lastAlertKey = "2026-12:exceeded"
            )
        )
    }

    @Test
    fun crossMonthResetsDedup() {
        assertEquals(
            "2027-01:warning" to "warning",
            LedgerNotifier.evaluateBudgetAlertKey(
                yearMonth = "2027-01",
                usedRatio = 0.82,
                warningPercent = 80,
                lastAlertKey = "2026-12:exceeded"
            )
        )
        assertEquals(
            "2027-01:exceeded" to "exceeded",
            LedgerNotifier.evaluateBudgetAlertKey(
                yearMonth = "2027-01",
                usedRatio = 1.1,
                warningPercent = 80,
                lastAlertKey = "2026-12:warning"
            )
        )
    }

    @Test
    fun customWarningPercentIsRespected() {
        // 阈值 90% 时 85% 不触发预警
        assertNull(
            LedgerNotifier.evaluateBudgetAlertKey(
                yearMonth = "2026-12",
                usedRatio = 0.85,
                warningPercent = 90,
                lastAlertKey = ""
            )
        )
        // 阈值 70% 时 75% 触发预警
        assertEquals(
            "2026-12:warning" to "warning",
            LedgerNotifier.evaluateBudgetAlertKey(
                yearMonth = "2026-12",
                usedRatio = 0.75,
                warningPercent = 70,
                lastAlertKey = ""
            )
        )
    }

    @Test
    fun invalidInputsReturnNullSafely() {
        assertNull(
            LedgerNotifier.evaluateBudgetAlertKey(
                yearMonth = "  ",
                usedRatio = 1.2,
                warningPercent = 80,
                lastAlertKey = ""
            )
        )
        assertNull(
            LedgerNotifier.evaluateBudgetAlertKey(
                yearMonth = "2026-12",
                usedRatio = 0.0,
                warningPercent = 80,
                lastAlertKey = ""
            )
        )
        assertNull(
            LedgerNotifier.evaluateBudgetAlertKey(
                yearMonth = "2026-12",
                usedRatio = Double.NaN,
                warningPercent = 80,
                lastAlertKey = ""
            )
        )
    }

    @Test
    fun dailyReminderNextTriggerRollsToTomorrowWhenTimePassed() {
        val calendar = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.DECEMBER, 1, 8, 0, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val now = calendar.timeInMillis

        val sameDay = DailyReminderScheduler.nextTriggerMillis(21, 30, now)
        val expectedSameDay = java.util.Calendar.getInstance().apply {
            timeInMillis = now
            set(java.util.Calendar.HOUR_OF_DAY, 21)
            set(java.util.Calendar.MINUTE, 30)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        assertEquals(expectedSameDay, sameDay)

        // 目标时间早于当前时间时顺延到明天
        val nextDay = DailyReminderScheduler.nextTriggerMillis(7, 0, now)
        val expected = java.util.Calendar.getInstance().apply {
            timeInMillis = now
            add(java.util.Calendar.DAY_OF_YEAR, 1)
            set(java.util.Calendar.HOUR_OF_DAY, 7)
            set(java.util.Calendar.MINUTE, 0)
            set(java.util.Calendar.SECOND, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        assertEquals(expected, nextDay)
    }
}
