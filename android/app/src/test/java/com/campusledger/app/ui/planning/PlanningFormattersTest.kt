package com.campusledger.app.ui.planning

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/**
 * Wave 2A 纯 JVM 单测：心愿单进度 / 预计达成天数文案、学期推导与月份范围、分类子预算状态文案。
 */
class PlanningFormattersTest {

    // ---------------- 攒钱心愿单 ----------------

    @Test
    fun goalProgressPercentComputesAndClamps() {
        assertEquals(42, PlanningFormatters.goalProgressPercent(42_000L, 100_000L))
        assertEquals(0, PlanningFormatters.goalProgressPercent(0L, 100_000L))
        assertEquals(100, PlanningFormatters.goalProgressPercent(120_000L, 100_000L))
        assertEquals(0, PlanningFormatters.goalProgressPercent(50_000L, 0L))
        assertEquals(0, PlanningFormatters.goalProgressPercent(50_000L, -1L))
        assertEquals(0, PlanningFormatters.goalProgressPercent(-500L, 100_000L))
        assertEquals(33, PlanningFormatters.goalProgressPercent(333L, 1000L))
    }

    @Test
    fun goalProgressRatioClampsBetweenZeroAndOne() {
        assertEquals(0.42f, PlanningFormatters.goalProgressRatio(42_000L, 100_000L), 0.0001f)
        assertEquals(0f, PlanningFormatters.goalProgressRatio(0L, 100_000L), 0.0001f)
        assertEquals(1f, PlanningFormatters.goalProgressRatio(120_000L, 100_000L), 0.0001f)
        assertEquals(0f, PlanningFormatters.goalProgressRatio(1000L, 0L), 0.0001f)
    }

    @Test
    fun goalEtaTextCoversCompletedEstimatedAndUnknown() {
        assertEquals("已达成 🎉", PlanningFormatters.goalEtaText(true, null))
        assertEquals("已达成 🎉", PlanningFormatters.goalEtaText(true, 42))
        assertEquals("预计 42 天达成", PlanningFormatters.goalEtaText(false, 42))
        assertEquals("即将达成 🎉", PlanningFormatters.goalEtaText(false, 0))
        assertEquals("暂无净结余参考", PlanningFormatters.goalEtaText(false, null))
    }

    // ---------------- 年度 / 学期周期 ----------------

    @Test
    fun semesterDefaultsFollowBackendMonthRules() {
        // 2-7 月为春季学期
        for (month in 2..7) {
            assertEquals(
                "month=$month 应推导为春季学期",
                PlanningFormatters.SEMESTER_SPRING,
                PlanningFormatters.defaultSemesterForMonth(month)
            )
        }
        // 8-12 月与 1 月为秋季学期
        for (month in listOf(1, 8, 9, 10, 11, 12)) {
            assertEquals(
                "month=$month 应推导为秋季学期",
                PlanningFormatters.SEMESTER_FALL,
                PlanningFormatters.defaultSemesterForMonth(month)
            )
        }
        assertEquals(
            PlanningFormatters.SEMESTER_SPRING,
            PlanningFormatters.defaultSemesterForDate(LocalDate.of(2026, 3, 1))
        )
        assertEquals(
            PlanningFormatters.SEMESTER_FALL,
            PlanningFormatters.defaultSemesterForDate(LocalDate.of(2026, 9, 1))
        )
        assertEquals(
            PlanningFormatters.SEMESTER_FALL,
            PlanningFormatters.defaultSemesterForDate(LocalDate.of(2026, 1, 15))
        )
    }

    @Test
    fun semesterMonthRangesMatchLabels() {
        assertEquals(listOf(2, 3, 4, 5, 6, 7), PlanningFormatters.semesterMonths("spring"))
        assertEquals(listOf(8, 9, 10, 11, 12, 1), PlanningFormatters.semesterMonths("fall"))
        // 大小写 / 空白 / 非法值做归一化
        assertEquals("spring", PlanningFormatters.normalizeSemester("  SPRING "))
        assertEquals("fall", PlanningFormatters.normalizeSemester("summer"))
        assertEquals("fall", PlanningFormatters.normalizeSemester(null))
        assertEquals("春季学期（2-7月）", PlanningFormatters.semesterLabel("spring"))
        assertEquals("秋季学期（8-1月）", PlanningFormatters.semesterLabel("fall"))
        assertEquals("2026年春季学期", PlanningFormatters.semesterPeriodLabel(2026, "spring"))
        assertEquals("2026年秋季学期", PlanningFormatters.semesterPeriodLabel(2026, "fall"))
        assertEquals("2026年度", PlanningFormatters.yearPeriodLabel(2026))
    }

    @Test
    fun periodYearClampedToSupportedRange() {
        assertEquals(2020, PlanningFormatters.clampPeriodYear(1999))
        assertEquals(2099, PlanningFormatters.clampPeriodYear(2100))
        assertEquals(2026, PlanningFormatters.clampPeriodYear(2026))
        assertEquals(2020, PlanningFormatters.MIN_PERIOD_YEAR)
        assertEquals(2099, PlanningFormatters.MAX_PERIOD_YEAR)
    }

    @Test
    fun shortMonthLabelFormatsYearMonth() {
        assertEquals("3月", PlanningFormatters.shortMonthLabel("2026-03"))
        assertEquals("12月", PlanningFormatters.shortMonthLabel("2026-12"))
        assertEquals("1月", PlanningFormatters.shortMonthLabel("2026-01"))
        // 异常输入原样返回，不抛异常
        assertEquals("", PlanningFormatters.shortMonthLabel(""))
        assertEquals("bad", PlanningFormatters.shortMonthLabel("bad"))
        assertEquals("2026-13", PlanningFormatters.shortMonthLabel("2026-13"))
    }

    // ---------------- 分类子预算 ----------------

    @Test
    fun categoryBudgetStatusLabelMatchesStatusAndPercent() {
        assertEquals(
            "85% · 接近上限",
            PlanningFormatters.categoryBudgetStatusLabel(0.85, "warning")
        )
        assertEquals(
            "112% · 已超支",
            PlanningFormatters.categoryBudgetStatusLabel(1.12, "exceeded")
        )
        assertEquals(
            "40% · 正常",
            PlanningFormatters.categoryBudgetStatusLabel(0.4, "normal")
        )
        assertEquals(
            "100% · 已超支",
            PlanningFormatters.categoryBudgetStatusLabel(1.0, "over")
        )
        assertEquals(
            "0% · 正常",
            PlanningFormatters.categoryBudgetStatusLabel(0.0, "unknown")
        )
        assertEquals(
            "0% · 正常",
            PlanningFormatters.categoryBudgetStatusLabel(Double.NaN, "normal")
        )
    }

    @Test
    fun categoryBudgetStatusLabelFromCents() {
        assertEquals(
            "80% · 接近上限",
            PlanningFormatters.categoryBudgetStatusLabel(80_000L, 100_000L, "warning")
        )
        assertEquals(
            "150% · 已超支",
            PlanningFormatters.categoryBudgetStatusLabel(150_000L, 100_000L, "exceeded")
        )
        assertEquals(
            "0% · 正常",
            PlanningFormatters.categoryBudgetStatusLabel(10_000L, 0L, "normal")
        )
    }

    @Test
    fun categoryBudgetLevelAndRatio() {
        assertEquals(CategoryBudgetLevel.NORMAL, PlanningFormatters.categoryBudgetLevel("normal"))
        assertEquals(CategoryBudgetLevel.WARNING, PlanningFormatters.categoryBudgetLevel("warning"))
        assertEquals(CategoryBudgetLevel.EXCEEDED, PlanningFormatters.categoryBudgetLevel("exceeded"))
        assertEquals(CategoryBudgetLevel.WARNING, PlanningFormatters.categoryBudgetLevel(" WARN "))
        assertEquals(CategoryBudgetLevel.NORMAL, PlanningFormatters.categoryBudgetLevel(""))
        assertEquals(CategoryBudgetLevel.EXCEEDED, PlanningFormatters.categoryBudgetLevel("over"))
        assertEquals(CategoryBudgetLevel.WARNING, PlanningFormatters.categoryBudgetLevel("near_limit"))

        // 进度不裁剪，超支时大于 1f 供状态展示
        assertEquals(1.12f, PlanningFormatters.categoryBudgetRatio(112_000L, 100_000L), 0.0001f)
        assertEquals(0f, PlanningFormatters.categoryBudgetRatio(1000L, 0L), 0.0001f)
        assertEquals(0f, PlanningFormatters.categoryBudgetRatio(-100L, 10_000L), 0.0001f)
    }

    @Test
    fun longCentsConvertedSafelyToInt() {
        assertEquals(123_456, PlanningFormatters.toIntCents(123_456L))
        assertEquals(-50, PlanningFormatters.toIntCents(-50L))
        assertEquals(Int.MAX_VALUE, PlanningFormatters.toIntCents(Long.MAX_VALUE))
        assertEquals(Int.MIN_VALUE, PlanningFormatters.toIntCents(Long.MIN_VALUE))
    }
}
