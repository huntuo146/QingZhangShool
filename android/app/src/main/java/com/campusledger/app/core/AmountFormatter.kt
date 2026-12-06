package com.campusledger.app.core

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs

/** Hero 三段式金额拆解，供基线对齐渲染 */
data class HeroAmountParts(
    val sign: String,
    val integerPart: String,
    val decimalPart: String
)

/**
 * 2.0 金融金额格式化器（纯 JVM，无 Android 依赖，Spec 2.3）：
 * - 千分位分隔：`3,284.50`
 * - 统一使用 Unicode 减号 `−`（U+2212），与 `+` 等宽对齐
 * - 支持整数省略小数位（如 `¥2,000`）与隐私遮挡（保留方向符号）
 */
object AmountFormatter {

    const val MINUS = "\u2212"
    const val PLUS = "+"
    const val CURRENCY = "¥"
    const val MASK = "****"

    private val intGrouping = ThreadLocal.withInitial {
        DecimalFormat("#,##0", DecimalFormatSymbols(Locale.US))
    }

    /** 格式化绝对金额（不含符号），可选带 ¥、可选整元省略 .00 */
    fun formatAbsolute(
        cents: Int,
        withSymbol: Boolean = true,
        omitZeroDecimals: Boolean = false
    ): String {
        val absVal = abs(cents.toLong())
        val yuan = absVal / 100L
        val fen = (absVal % 100L).toInt()
        val groupedInt = intGrouping.get()?.format(yuan) ?: yuan.toString()
        val body = if (omitZeroDecimals && fen == 0) {
            groupedInt
        } else {
            "$groupedInt.${fen.toString().padStart(2, '0')}"
        }
        return if (withSymbol) "$CURRENCY$body" else body
    }

    /** 格式化带正负号的金额：负值输出 `−¥1,784.50` 或 `−32.50`；正值按 `showPlus` 决定是否带 `+` */
    fun formatSigned(
        cents: Int,
        withSymbol: Boolean = true,
        showPlus: Boolean = false,
        omitZeroDecimals: Boolean = false,
        privacyMode: Boolean = false
    ): String {
        val sign = when {
            cents < 0 -> MINUS
            cents > 0 && showPlus -> PLUS
            else -> ""
        }
        if (privacyMode) {
            val sym = if (withSymbol) CURRENCY else ""
            return "$sign$sym$MASK"
        }
        return "$sign${formatAbsolute(cents, withSymbol = withSymbol, omitZeroDecimals = omitZeroDecimals)}"
    }

    /** 格式化单笔账单金额：支出 `−32.50`（默认无 ¥），收入 `+1,500.00` */
    fun formatTransaction(
        cents: Int,
        direction: String,
        withSymbol: Boolean = false,
        privacyMode: Boolean = false
    ): String {
        val sign = if (direction == "income") PLUS else MINUS
        if (privacyMode) {
            val sym = if (withSymbol) CURRENCY else ""
            return "$sign$sym$MASK"
        }
        return "$sign${formatAbsolute(cents, withSymbol = withSymbol)}"
    }

    /** 拆分 Hero 金额为三段（符号、千分位整数、含小数点的两位小数） */
    fun splitHeroParts(cents: Int): HeroAmountParts {
        val sign = if (cents < 0) MINUS else ""
        val absVal = abs(cents.toLong())
        val yuan = absVal / 100L
        val fen = (absVal % 100L).toInt()
        val groupedInt = intGrouping.get()?.format(yuan) ?: yuan.toString()
        return HeroAmountParts(
            sign = sign,
            integerPart = groupedInt,
            decimalPart = ".${fen.toString().padStart(2, '0')}"
        )
    }

    /** 遮罩辅助：隐私模式下替换文本中的 `¥123.45` 为 `¥****`（供 AI 报告正文使用） */
    fun maskYuanInText(text: String, privacyMode: Boolean): String {
        if (!privacyMode) return text
        return YUAN_PATTERN.replace(text, "$CURRENCY$MASK")
    }

    private val YUAN_PATTERN = Regex("[¥￥]\\s*[0-9,]+(?:\\.[0-9]{1,2})?")
}
