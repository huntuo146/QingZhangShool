package com.campusledger.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * [MoneyFormat] 纯 JVM 单元测试（零 Android SDK 依赖）。
 */
class MoneyFormatTest {

    // ---------------- parseYuanToCents ----------------

    @Test
    fun parsesSimpleAmounts() {
        assertCents(1999, "19.99")
        assertCents(1, "0.01")
        assertCents(10000, "100")
        assertCents(10050, "100.5")
        assertCents(5, "0.05")
    }

    @Test
    fun parsesWithCurrencySymbolAndSeparators() {
        assertCents(123450, "¥1,234.50")
        assertCents(10000, "￥100")
        assertCents(8800, " ￥ 88 ")
        assertCents(123450, "¥ 1，234.50")
        assertCents(1999, "  19.99  ")
    }

    /** Double * 100 会在这类数值上暴露精度误差（1.15 * 100 = 114.999…） */
    @Test
    fun avoidsFloatingPointRoundingErrors() {
        assertCents(115, "1.15")
        assertCents(813, "8.13")
        assertCents(1029, "10.29")
        assertCents(700, "7.00")
    }

    @Test
    fun rejectsInvalidAmounts() {
        assertCentsRejected("-19.99")
        assertCentsRejected("0")
        assertCentsRejected("0.00")
        assertCentsRejected("1.234")
        assertCentsRejected("12.3.4")
        assertCentsRejected("abc")
        assertCentsRejected("")
        assertCentsRejected("   ")
        assertCentsRejected("¥")
        assertCentsRejected("1.2.3")
        assertCentsRejected("1e5")
    }

    @Test
    fun rejectsIntOverflow() {
        // 21474836.48 元 = 2147483648 分，刚好超出 Int.MAX_VALUE (2147483647)
        assertCentsRejected("21474836.48")
        assertCentsRejected("99999999999.99")
    }

    // ---------------- formatCents ----------------

    @Test
    fun formatsPositiveCents() {
        assertEquals("¥19.99", MoneyFormat.formatCents(1999))
        assertEquals("¥0.01", MoneyFormat.formatCents(1))
        assertEquals("¥1.00", MoneyFormat.formatCents(100))
        assertEquals("¥100.00", MoneyFormat.formatCents(10000))
    }

    @Test
    fun formatsZero() {
        assertEquals("¥0.00", MoneyFormat.formatCents(0))
        assertEquals("0.00", MoneyFormat.formatCents(0, withSymbol = false))
    }

    @Test
    fun formatsNegativeCents() {
        assertEquals("-¥0.50", MoneyFormat.formatCents(-50))
        assertEquals("-¥19.99", MoneyFormat.formatCents(-1999))
        assertEquals("-0.50", MoneyFormat.formatCents(-50, withSymbol = false))
    }

    @Test
    fun formatsWithoutSymbol() {
        assertEquals("19.99", MoneyFormat.formatCents(1999, withSymbol = false))
        assertEquals("0.01", MoneyFormat.formatCents(1, withSymbol = false))
        assertEquals("100.00", MoneyFormat.formatCents(10000, withSymbol = false))
    }

    @Test
    fun formatsIntMinValueWithoutOverflow() {
        assertEquals("-¥21474836.48", MoneyFormat.formatCents(Int.MIN_VALUE))
        assertEquals("-21474836.48", MoneyFormat.formatCents(Int.MIN_VALUE, withSymbol = false))
    }

    // ---------------- 辅助断言 ----------------

    private fun assertCents(expected: Int, raw: String) {
        val actual = MoneyFormat.parseYuanToCents(raw)
        assertNotNull("期望解析成功: <$raw>", actual)
        assertEquals("解析结果不符: <$raw>", expected, actual!!.toInt())
    }

    private fun assertCentsRejected(raw: String) {
        assertNull("期望被拒绝: <$raw>，实际得到: ${MoneyFormat.parseYuanToCents(raw)}", MoneyFormat.parseYuanToCents(raw))
    }
}
