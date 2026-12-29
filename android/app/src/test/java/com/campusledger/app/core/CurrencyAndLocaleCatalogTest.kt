package com.campusledger.app.core

import com.campusledger.app.data.remote.LocaleAndCurrencyInterceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class CurrencyAndLocaleCatalogTest {

    @Test
    fun localeCatalogMapsAll8RegionsToLocalCurrencies() {
        assertEquals(8, LocaleCatalog.options.size)
        assertEquals("CNY", LocaleCatalog.defaultCurrencyFor("zh-CN"))
        assertEquals("HKD", LocaleCatalog.defaultCurrencyFor("zh-HK"))
        assertEquals("MOP", LocaleCatalog.defaultCurrencyFor("zh-MO"))
        assertEquals("TWD", LocaleCatalog.defaultCurrencyFor("zh-TW"))
        assertEquals("USD", LocaleCatalog.defaultCurrencyFor("en"))
        assertEquals("JPY", LocaleCatalog.defaultCurrencyFor("ja"))
        assertEquals("EUR", LocaleCatalog.defaultCurrencyFor("es"))
        assertEquals("EUR", LocaleCatalog.defaultCurrencyFor("de"))
        assertEquals("zh-HK", LocaleCatalog.resolveBestMatch(Locale("zh", "HK")).tag)
        assertEquals("zh-MO", LocaleCatalog.resolveBestMatch(Locale("zh", "MO")).tag)
        assertEquals("zh-TW", LocaleCatalog.resolveBestMatch(Locale("zh", "TW")).tag)
        assertEquals("ja", LocaleCatalog.resolveBestMatch(Locale.JAPAN).tag)
        assertEquals("de", LocaleCatalog.resolveBestMatch(Locale.GERMANY).tag)
        assertEquals("es", LocaleCatalog.resolveBestMatch(Locale("es", "ES")).tag)
    }

    @Test
    fun currencyCatalogCovers24CountriesAndSupportsSearch() {
        assertTrue(CurrencyCatalog.all.size >= 24)
        assertTrue(CurrencyCatalog.JPY.isZeroDecimal)
        assertTrue(CurrencyCatalog.KRW.isZeroDecimal)
        assertTrue(CurrencyCatalog.VND.isZeroDecimal)
        assertEquals("JP¥", CurrencyCatalog.JPY.symbol)
        assertEquals("¥", CurrencyCatalog.CNY.symbol)
        assertTrue(CurrencyCatalog.filter("vnd").any { it.code == "VND" })
        assertTrue(CurrencyCatalog.filter("澳").any { it.code == "MOP" })
    }

    @Test
    fun fixedScale100PreventsDriftBetween2DecimalAnd0DecimalCurrencies() {
        // 5000 分在 CNY 显示 ¥50.00，切 JPY 显示 JP¥50，切回 CNY 仍是 ¥50.00
        assertEquals("¥50.00", AmountFormatter.formatAbsolute(5000L, currency = CurrencyCatalog.CNY))
        assertEquals("JP¥50", AmountFormatter.formatAbsolute(5000L, currency = CurrencyCatalog.JPY))
        assertEquals("¥50.00", AmountFormatter.formatAbsolute(5000L, currency = CurrencyCatalog.CNY))

        // 零小数货币严格拒绝小数点，整数按 ×100 定标入库
        assertNull(MoneyFormat.parseAmountToCents("800.5", CurrencyCatalog.JPY))
        assertEquals(80_000L, MoneyFormat.parseAmountToCents("800", CurrencyCatalog.JPY))
        assertEquals(80_000L, MoneyFormat.parseAmountToCents("JP¥ 800", CurrencyCatalog.JPY))
        assertEquals(500_000_000L, MoneyFormat.parseAmountToCents("5,000,000", CurrencyCatalog.VND))

        // Hero 金额在零小数币种不输出 .00
        val jpyParts = AmountFormatter.splitHeroParts(1280000L, CurrencyCatalog.JPY)
        assertEquals("12,800", jpyParts.integerPart)
        assertEquals("", jpyParts.decimalPart)

        // 隐私遮罩覆盖多币种符号
        val masked = AmountFormatter.maskAmountsInText(
            "Spent €12.50, HK$88.00, JP¥800, $10.00",
            privacyMode = true
        )
        assertEquals("Spent €****, HK$****, JP¥****, $****", masked)
    }

    @Test
    fun localeAndCurrencyInterceptorAttachesHeadersFromPrefs() {
        val prefs = object : AppPreferences {
            override var token: String? = null
            override var username: String? = null
            override var serverBaseUrl: String = "http://localhost/"
            override var aiProviderPreset: String = "deepseek"
            override var aiBaseUrl: String = "https://api.deepseek.com/v1"
            override var aiApiKey: String = ""
            override var aiModelName: String = "deepseek-chat"
            override var aiPersona: String = "rational"
            override var aiDesensitized: Boolean = true
            override var appLanguage: String = "ja"
            override var defaultCurrencyCode: String = "JPY"
            override fun clearSession() {}
        }

        val server = MockWebServer()
        server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
        server.start()
        try {
            val client = OkHttpClient.Builder()
                .addInterceptor(LocaleAndCurrencyInterceptor(prefs))
                .build()
            val req = Request.Builder().url(server.url("/api/v1/analytics/monthly")).build()
            client.newCall(req).execute().use { resp ->
                assertEquals(200, resp.code)
            }
            val recorded = server.takeRequest()
            assertEquals("ja", recorded.getHeader("Accept-Language"))
            assertEquals("JPY", recorded.getHeader("X-Default-Currency"))
        } finally {
            server.shutdown()
        }
    }
}
