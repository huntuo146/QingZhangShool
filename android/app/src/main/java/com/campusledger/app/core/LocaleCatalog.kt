package com.campusledger.app.core

import java.util.Locale

/**
 * 轻账校园支持的 8 个语言/地区入口（对应 6 套核心语言，港澳台繁中独立区分用词与默认币种）。
 * 纯 JVM 实现，不依赖 Android Framework，便于单元测试。
 */
data class AppLanguageOption(
    val tag: String,
    val nativeName: String,
    val regionSubtitle: String,
    val defaultCurrencyCode: String,
    val shortBadge: String
)

object LocaleCatalog {

    const val TAG_ZH_CN = "zh-CN"
    const val TAG_ZH_HK = "zh-HK"
    const val TAG_ZH_MO = "zh-MO"
    const val TAG_ZH_TW = "zh-TW"
    const val TAG_EN = "en"
    const val TAG_JA = "ja"
    const val TAG_ES = "es"
    const val TAG_DE = "de"

    const val DEFAULT_TAG = TAG_ZH_CN

    val options: List<AppLanguageOption> = listOf(
        AppLanguageOption(
            tag = TAG_ZH_CN,
            nativeName = "简体中文",
            regionSubtitle = "中国大陆",
            defaultCurrencyCode = "CNY",
            shortBadge = "简中"
        ),
        AppLanguageOption(
            tag = TAG_ZH_HK,
            nativeName = "繁體中文",
            regionSubtitle = "中國香港",
            defaultCurrencyCode = "HKD",
            shortBadge = "香港"
        ),
        AppLanguageOption(
            tag = TAG_ZH_MO,
            nativeName = "繁體中文",
            regionSubtitle = "中國澳門",
            defaultCurrencyCode = "MOP",
            shortBadge = "澳門"
        ),
        AppLanguageOption(
            tag = TAG_ZH_TW,
            nativeName = "繁體中文",
            regionSubtitle = "中國台灣",
            defaultCurrencyCode = "TWD",
            shortBadge = "台灣"
        ),
        AppLanguageOption(
            tag = TAG_EN,
            nativeName = "English",
            regionSubtitle = "International",
            defaultCurrencyCode = "USD",
            shortBadge = "EN"
        ),
        AppLanguageOption(
            tag = TAG_JA,
            nativeName = "日本語",
            regionSubtitle = "日本",
            defaultCurrencyCode = "JPY",
            shortBadge = "日本語"
        ),
        AppLanguageOption(
            tag = TAG_ES,
            nativeName = "Español",
            regionSubtitle = "España / LatAm",
            defaultCurrencyCode = "EUR",
            shortBadge = "ES"
        ),
        AppLanguageOption(
            tag = TAG_DE,
            nativeName = "Deutsch",
            regionSubtitle = "DACH",
            defaultCurrencyCode = "EUR",
            shortBadge = "DE"
        )
    )

    private val byTag: Map<String, AppLanguageOption> = options.associateBy { it.tag }

    val validTags: Set<String> = byTag.keys

    fun findByTag(tag: String?): AppLanguageOption =
        byTag[normalizeTag(tag)] ?: options.first()

    fun normalizeTag(raw: String?): String {
        val cleaned = raw?.trim()?.replace('_', '-')?.lowercase(Locale.ROOT).orEmpty()
        if (cleaned.isEmpty()) return DEFAULT_TAG
        return when {
            cleaned == "zh-hk" || cleaned == "zh-hant-hk" -> TAG_ZH_HK
            cleaned == "zh-mo" || cleaned == "zh-hant-mo" -> TAG_ZH_MO
            cleaned == "zh-tw" || cleaned == "zh-hant-tw" || cleaned == "zh-hant" -> TAG_ZH_TW
            cleaned.startsWith("zh") -> TAG_ZH_CN
            cleaned.startsWith("en") -> TAG_EN
            cleaned.startsWith("ja") -> TAG_JA
            cleaned.startsWith("es") -> TAG_ES
            cleaned.startsWith("de") -> TAG_DE
            else -> DEFAULT_TAG
        }
    }

    /** 根据设备系统 Locale 预选最匹配的语言项，匹配不到默认简体中文。 */
    fun resolveBestMatch(systemLocale: Locale = Locale.getDefault()): AppLanguageOption {
        val lang = systemLocale.language.lowercase(Locale.ROOT)
        val country = systemLocale.country.uppercase(Locale.ROOT)
        val script = systemLocale.script.lowercase(Locale.ROOT)
        val tag = when (lang) {
            "zh" -> when {
                country == "HK" -> TAG_ZH_HK
                country == "MO" -> TAG_ZH_MO
                country == "TW" || script == "hant" -> TAG_ZH_TW
                else -> TAG_ZH_CN
            }
            "en" -> TAG_EN
            "ja" -> TAG_JA
            "es" -> TAG_ES
            "de" -> TAG_DE
            else -> DEFAULT_TAG
        }
        return findByTag(tag)
    }

    fun defaultCurrencyFor(tag: String?): String = findByTag(tag).defaultCurrencyCode

    fun toJavaLocale(tag: String?): Locale = when (normalizeTag(tag)) {
        TAG_ZH_CN -> Locale.SIMPLIFIED_CHINESE
        TAG_ZH_HK -> Locale("zh", "HK")
        TAG_ZH_MO -> Locale("zh", "MO")
        TAG_ZH_TW -> Locale.TRADITIONAL_CHINESE
        TAG_EN -> Locale.ENGLISH
        TAG_JA -> Locale.JAPANESE
        TAG_ES -> Locale("es")
        TAG_DE -> Locale.GERMAN
        else -> Locale.SIMPLIFIED_CHINESE
    }
}
