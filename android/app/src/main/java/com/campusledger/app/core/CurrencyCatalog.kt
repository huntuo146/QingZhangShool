package com.campusledger.app.core

import java.util.Locale

/**
 * 全球 24 国/地区货币目录（纯 JVM，与后端 `backend/app/core/i18n.py` 严格对齐）。
 * 所有金额在底层均按 `主单位 × 100` 固定定标存储，避免 2 位小数与 0 位小数互切时发生 100 倍漂移。
 */
data class CurrencySpec(
    val code: String,
    val symbol: String,
    val decimals: Int,
    val isCommon: Boolean,
    val englishName: String,
    val defaultBudgetCents: Long,
    val quickFilterLowCents: Long,
    val quickFilterHighCents: Long,
    val searchKeywords: String
) {
    val isZeroDecimal: Boolean get() = decimals == 0
}

object CurrencyCatalog {

    const val DEFAULT_CODE: String = "CNY"

    val CNY = CurrencySpec("CNY", "¥", 2, true, "Chinese Yuan", 150_000L, 5_000L, 10_000L, "cny rmb yuan 人民币 人民幣 元")
    val HKD = CurrencySpec("HKD", "HK$", 2, true, "Hong Kong Dollar", 300_000L, 10_000L, 20_000L, "hkd hong kong 港币 港幣 港元 香港")
    val MOP = CurrencySpec("MOP", "MOP$", 2, true, "Macanese Pataca", 300_000L, 10_000L, 20_000L, "mop macau macao pataca 澳门元 澳門元 澳门币 澳門幣")
    val TWD = CurrencySpec("TWD", "NT$", 2, true, "New Taiwan Dollar", 1_000_000L, 30_000L, 50_000L, "twd ntd taiwan 新台币 新台幣 台币 台幣 台湾 台灣")
    val USD = CurrencySpec("USD", "$", 2, true, "US Dollar", 50_000L, 1_500L, 3_000L, "usd dollar usa 美元 美金")
    val EUR = CurrencySpec("EUR", "€", 2, true, "Euro", 50_000L, 1_500L, 3_000L, "eur euro 欧元 歐元 德国 西班牙")
    val JPY = CurrencySpec("JPY", "JP¥", 0, true, "Japanese Yen", 5_000_000L, 100_000L, 300_000L, "jpy yen japan 日元 日圓 日币 円")
    val GBP = CurrencySpec("GBP", "£", 2, true, "British Pound", 40_000L, 1_500L, 3_000L, "gbp pound uk 英镑 英鎊")
    val KRW = CurrencySpec("KRW", "₩", 0, true, "South Korean Won", 50_000_000L, 1_000_000L, 3_000_000L, "krw won korea 韩元 韓元 韩币")
    val SGD = CurrencySpec("SGD", "S$", 2, true, "Singapore Dollar", 60_000L, 1_500L, 3_000L, "sgd singapore 新加坡元 新币 新幣")

    val AUD = CurrencySpec("AUD", "A$", 2, false, "Australian Dollar", 70_000L, 2_000L, 4_000L, "aud australia 澳元 澳币 澳幣")
    val CAD = CurrencySpec("CAD", "C$", 2, false, "Canadian Dollar", 70_000L, 2_000L, 4_000L, "cad canada 加元 加币 加幣 加拿大")
    val CHF = CurrencySpec("CHF", "CHF ", 2, false, "Swiss Franc", 50_000L, 1_500L, 3_000L, "chf franc swiss 瑞士法郎 瑞郎")
    val NZD = CurrencySpec("NZD", "NZ$", 2, false, "New Zealand Dollar", 75_000L, 2_000L, 4_500L, "nzd new zealand 新西兰元 紐西蘭元 纽元")
    val MYR = CurrencySpec("MYR", "RM", 2, false, "Malaysian Ringgit", 150_000L, 5_000L, 10_000L, "myr ringgit malaysia 马来西亚林吉特 馬來西亞令吉 马币")
    val THB = CurrencySpec("THB", "฿", 2, false, "Thai Baht", 1_000_000L, 30_000L, 60_000L, "thb baht thailand 泰铢 泰銖")
    val VND = CurrencySpec("VND", "₫", 0, false, "Vietnamese Dong", 500_000_000L, 10_000_000L, 30_000_000L, "vnd dong vietnam 越南盾")
    val IDR = CurrencySpec("IDR", "Rp", 0, false, "Indonesian Rupiah", 300_000_000L, 5_000_000L, 20_000_000L, "idr rupiah indonesia 印尼盾 印尼盧比")
    val PHP = CurrencySpec("PHP", "₱", 2, false, "Philippine Peso", 1_500_000L, 50_000L, 100_000L, "php peso philippines 菲律宾比索 菲律賓披索")
    val INR = CurrencySpec("INR", "₹", 2, false, "Indian Rupee", 1_500_000L, 50_000L, 100_000L, "inr rupee india 印度卢比 印度盧比")
    val RUB = CurrencySpec("RUB", "₽", 2, false, "Russian Ruble", 2_500_000L, 100_000L, 200_000L, "rub ruble russia 俄罗斯卢布 俄羅斯盧布")
    val MXN = CurrencySpec("MXN", "MX$", 2, false, "Mexican Peso", 800_000L, 25_000L, 50_000L, "mxn peso mexico 墨西哥比索")
    val BRL = CurrencySpec("BRL", "R$", 2, false, "Brazilian Real", 200_000L, 5_000L, 15_000L, "brl real brazil 巴西雷亚尔 巴西雷亞爾")
    val SEK = CurrencySpec("SEK", "kr ", 2, false, "Swedish Krona", 500_000L, 15_000L, 30_000L, "sek krona sweden 瑞典克朗")

    val all: List<CurrencySpec> = listOf(
        CNY, HKD, MOP, TWD, USD, EUR, JPY, GBP, KRW, SGD,
        AUD, CAD, CHF, NZD, MYR, THB, VND, IDR, PHP, INR, RUB, MXN, BRL, SEK
    )

    val common: List<CurrencySpec> = all.filter { it.isCommon }
    val more: List<CurrencySpec> = all.filterNot { it.isCommon }

    private val byCode: Map<String, CurrencySpec> = all.associateBy { it.code }
    private val isoRegex = Regex("^[A-Z]{3}$")

    /**
     * 解析币种代码；`code` 为空时回退到 [fallback]；
     * 若为目录外但合法的 3 位 ISO 代码，安全生成兜底配置（2 位小数）。
     */
    fun resolve(code: String?, fallback: CurrencySpec = CNY): CurrencySpec {
        val cleaned = code?.trim()?.uppercase(Locale.ROOT).orEmpty()
        if (cleaned.isEmpty()) return fallback
        byCode[cleaned]?.let { return it }
        if (isoRegex.matches(cleaned)) {
            return CurrencySpec(
                code = cleaned,
                symbol = "$cleaned ",
                decimals = 2,
                isCommon = false,
                englishName = cleaned,
                defaultBudgetCents = 150_000L,
                quickFilterLowCents = 5_000L,
                quickFilterHighCents = 10_000L,
                searchKeywords = cleaned.lowercase(Locale.ROOT)
            )
        }
        return fallback
    }

    fun isValidCode(code: String?): Boolean {
        val cleaned = code?.trim()?.uppercase(Locale.ROOT).orEmpty()
        return isoRegex.matches(cleaned)
    }

    /** 按代码、符号、英文名、搜索关键词或外部本地化名称过滤货币列表。 */
    fun filter(
        query: String,
        localizedNameProvider: (CurrencySpec) -> String = { it.englishName }
    ): List<CurrencySpec> {
        val q = query.trim().lowercase(Locale.ROOT)
        if (q.isEmpty()) return all
        return all.filter { spec ->
            spec.code.lowercase(Locale.ROOT).contains(q) ||
                spec.symbol.trim().lowercase(Locale.ROOT).contains(q) ||
                spec.englishName.lowercase(Locale.ROOT).contains(q) ||
                spec.searchKeywords.contains(q) ||
                localizedNameProvider(spec).lowercase(Locale.ROOT).contains(q)
        }
    }
}
