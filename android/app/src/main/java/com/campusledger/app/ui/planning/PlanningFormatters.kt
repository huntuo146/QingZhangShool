package com.campusledger.app.ui.planning

import com.campusledger.app.R
import com.campusledger.app.core.AppStrings
import com.campusledger.app.core.LocaleCatalog
import java.time.LocalDate
import java.time.Month
import java.time.format.TextStyle
import kotlin.math.roundToInt

/** 分类子预算进度级别，对应后端 `status` 字段（normal / warning / exceeded） */
enum class CategoryBudgetLevel {
    NORMAL,
    WARNING,
    EXCEEDED
}

/**
 * Wave 2A 洞察进阶能力的纯 Kotlin 展示逻辑（无 Android / Compose 依赖，可直接纯 JVM 单测）：
 * - 攒钱心愿单进度百分比与预计达成天数文案
 * - 年度 / 学期期间总结的年份范围、默认学期与月份范围推导
 * - 分类子预算状态文案与进度
 * - Long 分 -> Int 分的安全转换（供金额组件复用）
 */
object PlanningFormatters {

    const val SEMESTER_SPRING = "spring"
    const val SEMESTER_FALL = "fall"
    const val MIN_PERIOD_YEAR = 2020
    const val MAX_PERIOD_YEAR = 2099

    // ---------------- 攒钱心愿单 ----------------

    /** 心愿进度比例，自动裁剪到 0f..1f；目标金额非正数时返回 0f */
    fun goalProgressRatio(savedCents: Long, targetCents: Long): Float {
        if (targetCents <= 0L) return 0f
        if (savedCents <= 0L) return 0f
        return (savedCents.toDouble() / targetCents.toDouble())
            .coerceIn(0.0, 1.0)
            .toFloat()
    }

    /** 心愿进度百分比，自动裁剪到 0..100；目标金额非正数时返回 0 */
    fun goalProgressPercent(savedCents: Long, targetCents: Long): Int {
        if (targetCents <= 0L) return 0
        if (savedCents <= 0L) return 0
        val raw = savedCents.toDouble() / targetCents.toDouble() * 100.0
        return raw.coerceIn(0.0, 100.0).roundToInt()
    }

    /**
     * 心愿预计达成天数徽章文案：
     * - 已达成：`已达成 🎉`
     * - 无净结余参考（后端 estimated_days_to_reach 为 null）：`暂无净结余参考`
     * - 其余：`预计 N 天达成`
     */
    fun goalEtaText(isCompleted: Boolean, estimatedDaysToReach: Int?): String = when {
        isCompleted -> AppStrings.get(R.string.planning_goal_completed, "已达成 🎉")
        estimatedDaysToReach == null -> AppStrings.get(R.string.planning_goal_no_net, "暂无净结余参考")
        estimatedDaysToReach <= 0 -> AppStrings.get(R.string.planning_goal_soon, "即将达成 🎉")
        else -> AppStrings.get(
            R.string.planning_goal_eta_days_fmt,
            "预计 %1\$d 天达成",
            estimatedDaysToReach
        )
    }

    // ---------------- 年度 / 学期周期 ----------------

    /** 期间年份裁剪到 2020..2099，与后端校验范围保持一致 */
    fun clampPeriodYear(
        year: Int,
        minYear: Int = MIN_PERIOD_YEAR,
        maxYear: Int = MAX_PERIOD_YEAR
    ): Int = year.coerceIn(minYear, maxYear)

    /** 2–7 月为春季学期，8–12 月与次年 1 月为秋季学期（与后端 resolve_period_months 一致） */
    fun defaultSemesterForMonth(month: Int): String =
        if (month in 2..7) SEMESTER_SPRING else SEMESTER_FALL

    fun defaultSemesterForDate(date: LocalDate): String =
        defaultSemesterForMonth(date.monthValue)

    /** 统一归一化：除 spring 外一律回退 fall，避免把非法值传给后端 */
    fun normalizeSemester(semester: String?): String =
        if (semester?.trim()?.lowercase() == SEMESTER_SPRING) SEMESTER_SPRING else SEMESTER_FALL

    fun semesterLabel(semester: String): String =
        if (normalizeSemester(semester) == SEMESTER_SPRING) {
            AppStrings.get(R.string.planning_semester_spring, "春季学期（2-7月）")
        } else {
            AppStrings.get(R.string.planning_semester_fall, "秋季学期（8-1月）")
        }

    /** 学期覆盖的月份序号：春季 2..7，秋季 8..12 与次年 1 月 */
    fun semesterMonths(semester: String): List<Int> =
        if (normalizeSemester(semester) == SEMESTER_SPRING) {
            listOf(2, 3, 4, 5, 6, 7)
        } else {
            listOf(8, 9, 10, 11, 12, 1)
        }

    fun semesterPeriodLabel(year: Int, semester: String): String =
        if (normalizeSemester(semester) == SEMESTER_SPRING) {
            AppStrings.get(R.string.planning_spring_period_fmt, "%1\$d年春季学期", year)
        } else {
            AppStrings.get(R.string.planning_fall_period_fmt, "%1\$d年秋季学期", year)
        }

    fun yearPeriodLabel(year: Int): String =
        AppStrings.get(R.string.planning_year_period_fmt, "%1\$d年度", year)

    /** `2026-03` -> CJK `3月` / 非 CJK `Mar`；格式异常时原样返回 */
    fun shortMonthLabel(yearMonth: String): String {
        val raw = yearMonth.trim()
        val month = raw.split("-").getOrNull(1)?.toIntOrNull() ?: return raw
        if (month !in 1..12) return raw
        if (!AppStrings.isInitialized()) return "${month}月"
        val tag = AppStrings.currentLanguageTag()
        return if (tag.startsWith("zh") || tag.startsWith("ja")) {
            "${month}月"
        } else {
            Month.of(month).getDisplayName(TextStyle.SHORT, LocaleCatalog.toJavaLocale(tag))
        }
    }

    // ---------------- 分类子预算 ----------------

    fun categoryBudgetLevel(status: String): CategoryBudgetLevel = when (status.trim().lowercase()) {
        "exceeded", "over", "danger" -> CategoryBudgetLevel.EXCEEDED
        "warning", "warn", "near_limit" -> CategoryBudgetLevel.WARNING
        else -> CategoryBudgetLevel.NORMAL
    }

    fun categoryBudgetPercent(usedRatio: Double): Int {
        if (usedRatio.isNaN() || usedRatio <= 0.0) return 0
        return (usedRatio * 100.0).roundToInt()
    }

    /** 由已用/上限（分）计算进度，不做上限裁剪，便于展示超支状态 */
    fun categoryBudgetRatio(spentCents: Long, limitCents: Long): Float {
        if (limitCents <= 0L || spentCents <= 0L) return 0f
        return (spentCents.toDouble() / limitCents.toDouble()).toFloat()
    }

    /** 分类子预算状态徽章文案，例如 `85% · 接近上限` / `112% · 已超支` / `40% · 正常` */
    fun categoryBudgetStatusLabel(usedRatio: Double, status: String): String {
        val percent = categoryBudgetPercent(usedRatio)
        val suffix = when (categoryBudgetLevel(status)) {
            CategoryBudgetLevel.EXCEEDED -> AppStrings.get(R.string.planning_cat_status_exceeded, "已超支")
            CategoryBudgetLevel.WARNING -> AppStrings.get(R.string.planning_cat_status_warning, "接近上限")
            CategoryBudgetLevel.NORMAL -> AppStrings.get(R.string.planning_cat_status_normal, "正常")
        }
        return "$percent% · $suffix"
    }

    fun categoryBudgetStatusLabel(spentCents: Long, limitCents: Long, status: String): String {
        val ratio = if (limitCents > 0L) {
            spentCents.toDouble() / limitCents.toDouble()
        } else {
            0.0
        }
        return categoryBudgetStatusLabel(ratio, status)
    }

    // ---------------- 金额安全转换 ----------------

    /** Long 分 -> Int 分：超出范围时裁剪到 Int 边界，避免溢出成负数 */
    fun toIntCents(cents: Long): Int =
        cents.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
}
