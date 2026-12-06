package com.campusledger.app.core

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Phase 1 验收单测：覆盖 0、负数、千万级千分位、整元省略与隐私遮挡。
 */
class AmountFormatterTest {

    @Test
    fun formatAbsolute_handlesZeroDecimalsGroupingAndMillions() {
        assertEquals("¥0.00", AmountFormatter.formatAbsolute(0))
        assertEquals("¥2,000", AmountFormatter.formatAbsolute(200_000, omitZeroDecimals = true))
        assertEquals("¥3,284.50", AmountFormatter.formatAbsolute(328_450))
        assertEquals("12,345,678.90", AmountFormatter.formatAbsolute(1_234_567_890, withSymbol = false))
    }

    @Test
    fun formatSigned_usesUnicodeMinusAndOptionalPlus() {
        assertEquals("−¥1,784.50", AmountFormatter.formatSigned(-178_450))
        assertEquals("+¥1,500.00", AmountFormatter.formatSigned(150_000, showPlus = true))
        assertEquals("¥0.00", AmountFormatter.formatSigned(0, showPlus = true))
    }

    @Test
    fun formatTransaction_andPrivacyMode() {
        assertEquals("−32.50", AmountFormatter.formatTransaction(3_250, "expense"))
        assertEquals("+1,500.00", AmountFormatter.formatTransaction(150_000, "income"))
        assertEquals("−****", AmountFormatter.formatTransaction(3_250, "expense", privacyMode = true))
        assertEquals("+****", AmountFormatter.formatTransaction(150_000, "income", privacyMode = true))
        assertEquals("−¥****", AmountFormatter.formatSigned(-178_450, privacyMode = true))
    }

    @Test
    fun splitHeroParts_splitsSignIntegerAndTwoDigitDecimal() {
        val parts = AmountFormatter.splitHeroParts(-328_450)
        assertEquals(AmountFormatter.MINUS, parts.sign)
        assertEquals("3,284", parts.integerPart)
        assertEquals(".50", parts.decimalPart)
    }

    @Test
    fun maskYuanInText_masksAmountsOnlyWhenPrivacyEnabled() {
        val sample = "本月支出 ¥3,284.50，剩余 ￥120"
        assertEquals(sample, AmountFormatter.maskYuanInText(sample, privacyMode = false))
        assertEquals("本月支出 ¥****，剩余 ¥****", AmountFormatter.maskYuanInText(sample, privacyMode = true))
    }
}
