package com.campusledger.app.ui.planning

import java.time.LocalDate

/**
 * 周期账单 / 固定收支模板的纯 Kotlin 展示与校验逻辑（无 Android 依赖，可直接纯 JVM 单测）。
 */
object RecurringFormatters {

    const val FREQUENCY_MONTHLY = "monthly"
    const val FREQUENCY_WEEKLY = "weekly"
    const val MAX_MONTH_DAY = 28
    const val MAX_WEEK_DAY = 7

    /** 1 = 周一 … 7 = 周日，与后端 `date.isoweekday()` 一致 */
    val WEEKDAY_LABELS: List<String> = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

    /** 非 weekly 一律回退 monthly，避免把非法值传给后端 */
    fun normalizeFrequency(raw: String?): String =
        if (raw?.trim()?.lowercase() == FREQUENCY_WEEKLY) FREQUENCY_WEEKLY else FREQUENCY_MONTHLY

    fun normalizeDirection(raw: String?): String =
        if (raw?.trim()?.lowercase() == "income") "income" else "expense"

    fun directionLabel(direction: String): String =
        if (normalizeDirection(direction) == "income") "收入" else "支出"

    fun maxDayForFrequency(frequency: String): Int =
        if (normalizeFrequency(frequency) == FREQUENCY_WEEKLY) MAX_WEEK_DAY else MAX_MONTH_DAY

    /** 按月周期日 1..28、按周周期日 1..7 */
    fun isValidDayOfPeriod(frequency: String, dayOfPeriod: Int): Boolean =
        dayOfPeriod in 1..maxDayForFrequency(frequency)

    fun clampDayOfPeriod(frequency: String, dayOfPeriod: Int): Int =
        dayOfPeriod.coerceIn(1, maxDayForFrequency(frequency))

    /**
     * 频率文案：`monthly` -> `每月 5 日`，`weekly` -> `每周一`（越界周期日自动裁剪）。
     */
    fun frequencyLabel(frequency: String, dayOfPeriod: Int): String {
        val normalized = normalizeFrequency(frequency)
        val day = clampDayOfPeriod(normalized, dayOfPeriod)
        return if (normalized == FREQUENCY_WEEKLY) {
            "每${WEEKDAY_LABELS[day - 1]}"
        } else {
            "每月 $day 日"
        }
    }

    fun defaultNextRunDate(): String = LocalDate.now().toString()

    /**
     * 统一校验周期规则表单：金额 > 0、分类非空、周期日范围合法、执行日期为 YYYY-MM-DD 或留空。
     * 返回 null 表示校验通过，否则返回用户可读错误文案。
     */
    fun validateRuleInput(
        amountCents: Long,
        category: String,
        frequency: String,
        dayOfPeriod: Int,
        nextRunDate: String?
    ): String? {
        if (amountCents <= 0L) return "金额必须大于 0"
        if (category.trim().isEmpty()) return "请选择分类"
        if (!isValidDayOfPeriod(frequency, dayOfPeriod)) {
            return if (normalizeFrequency(frequency) == FREQUENCY_WEEKLY) {
                "按周周期日需在 1-7 之间（周一到周日）"
            } else {
                "按月周期日需在 1-28 之间"
            }
        }
        val dateText = nextRunDate?.trim().orEmpty()
        if (dateText.isNotEmpty()) {
            val parsed = runCatching { LocalDate.parse(dateText) }.getOrNull()
            if (parsed == null) return "执行日期格式应为 YYYY-MM-DD"
        }
        return null
    }
}
