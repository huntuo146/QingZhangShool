package com.campusledger.app.core

import java.math.BigDecimal

/**
 * 金额换算与展示（全程 BigDecimal / Long，严禁 Double 参与运算）。
 *
 * - [parseYuanToCents]：字符串元 -> 分，只接受正数、至多两位小数
 * - [formatCents]：分 -> 展示字符串，用 Long 运算，`Int.MIN_VALUE` 也不溢出
 */
object MoneyFormat {

    private val AMOUNT_PATTERN = Regex("^\\d+(?:\\.\\d{1,2})?$")

    private const val YUAN_SYMBOLS = "¥￥"
    private const val THOUSAND_SEPARATORS = ",，"

    /**
     * 把用户输入的"元"金额精确转换成分。
     *
     * 返回 `null` 表示输入非法：空串、负数、`0`、超过两位小数、含非法字符、超出 Int 范围。
     *
     * @return 分（保证 `> 0` 且 `<= Int.MAX_VALUE`）
     */
    fun parseYuanToCents(raw: String): Int? {
        var text = raw.trim()

        // 去掉前导货币符号（允许 "¥ 12.00" 这种符号后带空格的写法）
        while (text.isNotEmpty() && YUAN_SYMBOLS.indexOf(text[0]) >= 0) {
            text = text.substring(1).trim()
        }
        text = text.filterNot { THOUSAND_SEPARATORS.indexOf(it) >= 0 }.trim()

        if (text.isEmpty()) return null
        if (text.startsWith("-") || text.startsWith("+")) return null
        if (!AMOUNT_PATTERN.matches(text)) return null

        return try {
            val cents = BigDecimal(text).movePointRight(2).intValueExact()
            if (cents > 0) cents else null
        } catch (e: ArithmeticException) {
            // 非整数分（理论上被正则挡住）或溢出 Int 范围
            null
        } catch (e: NumberFormatException) {
            null
        }
    }

    /**
     * 把分格式化成展示金额。
     *
     * `1999` -> `"¥19.99"`，`-50` -> `"-¥0.50"`，`withSymbol = false` -> `"19.99"` / `"-0.50"`
     */
    fun formatCents(cents: Int, withSymbol: Boolean = true): String {
        val negative = cents < 0
        // 先升到 Long，Int.MIN_VALUE 取绝对值不会溢出
        val absolute = kotlin.math.abs(cents.toLong())

        val yuanPart = absolute / 100
        val fenPart = absolute % 100
        val body = "$yuanPart.${fenPart.toString().padStart(2, '0')}"

        return when {
            negative && withSymbol -> "-¥$body"
            negative -> "-$body"
            withSymbol -> "¥$body"
            else -> body
        }
    }
}
