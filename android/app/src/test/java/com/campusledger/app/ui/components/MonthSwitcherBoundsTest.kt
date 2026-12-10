package com.campusledger.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

/**
 * 月份选择器边界单测：验证年份上限放开至 2099 年 12 月，跨入 2027 年及以后可正常切换。
 */
class MonthSwitcherBoundsTest {

    @Test
    fun defaultMaxYearAllowsAdvancingInto2027AndUpTo2099() {
        assertEquals(2099, MAX_SELECTABLE_YEAR)
        assertEquals(YearMonth.of(2099, 12), MAX_SELECTABLE_MONTH)

        assertTrue(canStepToNextMonth(YearMonth.of(2026, 12)))
        assertTrue(canStepToNextMonth(YearMonth.of(2027, 1)))
        assertTrue(canStepToNextMonth(YearMonth.of(2099, 11)))
        assertFalse(canStepToNextMonth(YearMonth.of(2099, 12)))
    }

    @Test
    fun clampSelectableMonthRespectsLowerAndUpperBounds() {
        assertEquals(
            YearMonth.of(2027, 1),
            clampSelectableMonth(YearMonth.of(2027, 1))
        )
        assertEquals(
            YearMonth.of(2099, 12),
            clampSelectableMonth(YearMonth.of(2099, 12))
        )
        assertEquals(
            YearMonth.of(2099, 12),
            clampSelectableMonth(YearMonth.of(2100, 1))
        )
        assertEquals(
            YearMonth.of(1970, 1),
            clampSelectableMonth(YearMonth.of(1969, 12))
        )
        assertFalse(canStepToPrevMonth(YearMonth.of(1970, 1)))
        assertTrue(canStepToPrevMonth(YearMonth.of(1970, 2)))
    }
}
