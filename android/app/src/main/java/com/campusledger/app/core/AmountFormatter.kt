package com.campusledger.app.core

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs

/** Hero 三段式金额拆解，供基线对齐渲染（0 位小数币种 `decimalPart` 为空串） */
data class HeroAmountParts(
    val sign: String,
    val integerPart: String,
    val decimalPart: String
)

/**
 * 2.0 金融金额格式化器（纯 JVM，支持 24 国/地区货币与 0/2 位小数，全整型运算）：
 * - 千分位分隔：`3,284.50` / `JP¥12,800`
 * - 统一使用 Unicode 减号 `−`（U+2212），与 `+` 等宽对齐
 * - 支持整数省略小数位、0 位小数货币 HALF_UP 展示与全币种隐私遮挡
 */
object AmountFormatter {

    const val MINUS = "\u2212"
    const val PLUS = "+"
    const val CURRENCY = "¥"
    const val MASK = "****"

    private val intGrouping = ThreadLocal.withInitial {
        DecimalFormat("#,##0", DecimalFormatSymbols(Locale.US))
    }

    /** 格式化绝对金额（不含符号），支持 `Long` 与任意 [CurrencySpec] */
    fun formatAbsolute(
        cents: Long,
        withSymbol: Boolean = true,
        omitZeroDecimals: Boolean = false,
        currency: CurrencySpec = CurrencyCatalog.CNY
    ): String {
        val absVal = if (cents == Long.MIN_VALUE) Long.MAX_VALUE else abs(cents)
        val body = if (currency.isZeroDecimal) {
            val major = (absVal + 50L) / 100L
            intGrouping.get()?.format(major) ?: major.toString()
        } else {
            val yuan = absVal / 100L
            val fen = (absVal % 100L).toInt()
            val groupedInt = intGrouping.get()?.format(yuan) ?: yuan.toString()
            if (omitZeroDecimals && fen == 0) {
                groupedInt
            } else {
                "$groupedInt.${fen.toString().padStart(2, '0')}"
            }
        }
        return if (withSymbol) "${currency.symbol}$body" else body
    }

    fun formatAbsolute(
        cents: Int,
        withSymbol: Boolean = true,
        omitZeroDecimals: Boolean = false,
        currency: CurrencySpec = CurrencyCatalog.CNY
    ): String = formatAbsolute(cents.toLong(), withSymbol, omitZeroDecimals, currency)

    /** 格式化带正负号的金额 */
    fun formatSigned(
        cents: Long,
        withSymbol: Boolean = true,
        showPlus: Boolean = false,
        omitZeroDecimals: Boolean = false,
        privacyMode: Boolean = false,
        currency: CurrencySpec = CurrencyCatalog.CNY
    ): String {
        val sign = when {
            cents < 0L -> MINUS
            cents > 0L && showPlus -> PLUS
            else -> ""
        }
        if (privacyMode) {
            val sym = if (withSymbol) currency.symbol else ""
            return "$sign$sym$MASK"
        }
        return "$sign${formatAbsolute(cents, withSymbol = withSymbol, omitZeroDecimals = omitZeroDecimals, currency = currency)}"
    }

    fun formatSigned(
        cents: Int,
        withSymbol: Boolean = true,
        showPlus: Boolean = false,
        omitZeroDecimals: Boolean = false,
        privacyMode: Boolean = false,
        currency: CurrencySpec = CurrencyCatalog.CNY
    ): String = formatSigned(
        cents = cents.toLong(),
        withSymbol = withSymbol,
        showPlus = showPlus,
        omitZeroDecimals = omitZeroDecimals,
        privacyMode = privacyMode,
        currency = currency
    )

    /** 格式化单笔账单金额 */
    fun formatTransaction(
        cents: Long,
        direction: String,
        withSymbol: Boolean = false,
        privacyMode: Boolean = false,
        currency: CurrencySpec = CurrencyCatalog.CNY
    ): String {
        val sign = if (direction == "income") PLUS else MINUS
        if (privacyMode) {
            val sym = if (withSymbol) currency.symbol else ""
            return "$sign$sym$MASK"
        }
        return "$sign${formatAbsolute(cents, withSymbol = withSymbol, currency = currency)}"
    }

    fun formatTransaction(
        cents: Int,
        direction: String,
        withSymbol: Boolean = false,
        privacyMode: Boolean = false,
        currency: CurrencySpec = CurrencyCatalog.CNY
    ): String = formatTransaction(
        cents = cents.toLong(),
        direction = direction,
        withSymbol = withSymbol,
        privacyMode = privacyMode,
        currency = currency
    )

    /** 拆分 Hero 金额为三段（0 位小数币种 `decimalPart` 为空串） */
    fun splitHeroParts(
        cents: Long,
        currency: CurrencySpec = CurrencyCatalog.CNY
    ): HeroAmountParts {
        val sign = if (cents < 0L) MINUS else ""
        val absVal = if (cents == Long.MIN_VALUE) Long.MAX_VALUE else abs(cents)
        return if (currency.isZeroDecimal) {
            val major = (absVal + 50L) / 100L
            val groupedInt = intGrouping.get()?.format(major) ?: major.toString()
            HeroAmountParts(sign = sign, integerPart = groupedInt, decimalPart = "")
        } else {
            val yuan = absVal / 100L
            val fen = (absVal % 100L).toInt()
            val groupedInt = intGrouping.get()?.format(yuan) ?: yuan.toString()
            HeroAmountParts(
                sign = sign,
                integerPart = groupedInt,
                decimalPart = ".${fen.toString().padStart(2, '0')}"
            )
        }
    }

    fun splitHeroParts(
        cents: Int,
        currency: CurrencySpec = CurrencyCatalog.CNY
    ): HeroAmountParts = splitHeroParts(cents.toLong(), currency)

    /** 遮罩辅助：隐私模式下替换 AI 报告正文中的任意货币金额为 `<symbol>****` */
    fun maskAmountsInText(
        text: String,
        privacyMode: Boolean,
        fallbackSymbol: String = CURRENCY
    ): String {
        if (!privacyMode) return text
        return ANY_CURRENCY_PATTERN.replace(text) { match ->
            val rawSym = match.groupValues.getOrNull(1)?.takeIf { it.isNotEmpty() } ?: fallbackSymbol
            val sym = if (rawSym == "￥") CURRENCY else rawSym
            "$sym$MASK"
        }
    }

    /** 兼容旧调用名称 */
    fun maskYuanInText(text: String, privacyMode: Boolean): String =
        maskAmountsInText(text, privacyMode, CURRENCY)

    private val ANY_CURRENCY_PATTERN = Regex(
        "(MOP\\$|HK\\$|NT\\$|JP¥|MX\\$|NZ\\$|CHF\\s|A\\$|C\\$|S\\$|R\\$|RM|Rp|kr\\s|[¥￥$€£₩฿₫₱₹₽])\\s*[0-9]+(?:,[0-9]+)*(?:\\.[0-9]{1,2})?"
    )
}
