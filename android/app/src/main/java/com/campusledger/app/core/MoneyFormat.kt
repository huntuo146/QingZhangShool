package com.campusledger.app.core

import java.math.BigDecimal

/**
 * 金额换算与展示（全程 BigDecimal / Long，严禁 Double 参与运算；统一按 主单位 × 100 固定定标）。
 *
 * - [parseAmountToCents]：按币种精度（0 或 2 位小数）将字符串精确转为 `Long` 整数分
 * - [parseYuanToCents]：兼容既有调用与单测，默认人民币（2 位小数，返回 `Int?`）
 * - [formatCents]：支持 `Int` / `Long` 与任意 [CurrencySpec]
 */
object MoneyFormat {

    private val DECIMAL_2_PATTERN = Regex("^\\d+(?:\\.\\d{1,2})?$")
    private val DECIMAL_0_PATTERN = Regex("^\\d+$")

    private val LEADING_SYMBOL_PREFIXES = listOf(
        "MOP$", "HK$", "NT$", "JP¥", "MX$", "NZ$", "CHF", "A$", "C$", "S$", "R$", "RM", "Rp", "kr",
        "¥", "￥", "$", "€", "£", "₩", "฿", "₫", "₱", "₹", "₽"
    )
    private const val THOUSAND_SEPARATORS = ",，"
    const val MAX_AMOUNT_CENTS = 999_999_999_999L

    /**
     * 按指定货币解析输入金额为 `主单位 × 100` 整数分（`Long`）。
     * - 0 位小数货币（如 JPY / KRW / VND / IDR）严格拒绝小数点输入
     * - 2 位小数货币允许至多两位小数
     */
    fun parseAmountToCents(raw: String, currency: CurrencySpec = CurrencyCatalog.CNY): Long? {
        var text = raw.trim()
        var stripped = true
        while (stripped && text.isNotEmpty()) {
            stripped = false
            for (prefix in LEADING_SYMBOL_PREFIXES) {
                if (text.startsWith(prefix, ignoreCase = true)) {
                    text = text.substring(prefix.length).trim()
                    stripped = true
                    break
                }
            }
        }
        text = text.filterNot { THOUSAND_SEPARATORS.indexOf(it) >= 0 }.trim()

        if (text.isEmpty()) return null
        if (text.startsWith("-") || text.startsWith("+")) return null

        val pattern = if (currency.isZeroDecimal) DECIMAL_0_PATTERN else DECIMAL_2_PATTERN
        if (!pattern.matches(text)) return null

        return try {
            val cents = BigDecimal(text).movePointRight(2).longValueExact()
            if (cents in 1L..MAX_AMOUNT_CENTS) cents else null
        } catch (_: ArithmeticException) {
            null
        } catch (_: NumberFormatException) {
            null
        }
    }

    /** 解析为可安全写入 `Int` 字段的整数分（超出 Int.MAX_VALUE 返回 null）。 */
    fun parseAmountToIntCents(raw: String, currency: CurrencySpec = CurrencyCatalog.CNY): Int? {
        val cents = parseAmountToCents(raw, currency) ?: return null
        return if (cents <= Int.MAX_VALUE.toLong()) cents.toInt() else null
    }

    /**
     * 把用户输入的"元"金额精确转换成分（兼容旧接口，默认 2 位小数）。
     */
    fun parseYuanToCents(raw: String): Int? = parseAmountToIntCents(raw, CurrencyCatalog.CNY)

    /** 把整数分格式化成指定货币展示字符串。 */
    fun formatCents(
        cents: Long,
        currency: CurrencySpec = CurrencyCatalog.CNY,
        withSymbol: Boolean = true
    ): String {
        val negative = cents < 0L
        val absolute = if (cents == Long.MIN_VALUE) Long.MAX_VALUE else kotlin.math.abs(cents)
        val body = if (currency.isZeroDecimal) {
            val major = (absolute + 50L) / 100L
            major.toString()
        } else {
            val yuanPart = absolute / 100L
            val fenPart = absolute % 100L
            "$yuanPart.${fenPart.toString().padStart(2, '0')}"
        }
        return when {
            negative && withSymbol -> "-${currency.symbol}$body"
            negative -> "-$body"
            withSymbol -> "${currency.symbol}$body"
            else -> body
        }
    }

    /** 兼容既有 `Int` 调用签名。 */
    fun formatCents(cents: Int, withSymbol: Boolean = true): String =
        formatCents(cents.toLong(), CurrencyCatalog.CNY, withSymbol)

    fun formatCents(cents: Int, currency: CurrencySpec, withSymbol: Boolean = true): String =
        formatCents(cents.toLong(), currency, withSymbol)
}
