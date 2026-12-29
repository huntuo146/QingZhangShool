package com.campusledger.app.core

import android.content.Context
import androidx.annotation.StringRes

/**
 * 全局多语言字符串解析器（供 ViewModel / Validator / Formatter / Core / Widget 等非 Composable 场景使用）：
 * - 在 [com.campusledger.app.CampusLedgerApp.onCreate] 中初始化，实时按 [AppPreferences.appLanguage] 解析 8 地区资源；
 * - 按语言 tag 缓存已包装的 localized [Context]，避免高频调用重复创建 ConfigurationContext；
 * - 在纯 JVM 单元测试（未初始化 Android Context）下自动回退到默认文案，保证全部纯函数单测零侵入通过。
 */
object AppStrings {

    private data class CachedContext(
        val tag: String,
        val context: Context
    )

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var prefs: AppPreferences? = null

    @Volatile
    private var cached: CachedContext? = null

    fun init(context: Context, preferences: AppPreferences) {
        appContext = context.applicationContext ?: context
        prefs = preferences
        cached = null
    }

    fun currentLanguageTag(): String {
        val raw = runCatching { prefs?.appLanguage }.getOrNull()
        return LocaleCatalog.normalizeTag(raw)
    }

    fun currentCurrency(): CurrencySpec {
        val raw = runCatching { prefs?.defaultCurrencyCode }.getOrNull()
        return CurrencyCatalog.resolve(raw)
    }

    fun localizedContext(): Context? {
        val base = appContext ?: return null
        val tag = currentLanguageTag()
        val existing = cached
        if (existing != null && existing.tag == tag) {
            return existing.context
        }
        val wrapped = runCatching { LocaleContextHelper.wrap(base, tag) }.getOrNull() ?: return null
        cached = CachedContext(tag, wrapped)
        return wrapped
    }

    fun get(@StringRes resId: Int, fallback: String, vararg args: Any): String {
        val ctx = localizedContext()
        if (ctx != null) {
            val resolved = runCatching {
                if (args.isEmpty()) ctx.getString(resId) else ctx.getString(resId, *args)
            }.getOrNull()
            if (!resolved.isNullOrBlank()) return resolved
        }
        return if (args.isEmpty()) {
            fallback
        } else {
            runCatching { String.format(fallback, *args) }.getOrDefault(fallback)
        }
    }

    fun displayCategory(rawCategory: String): String {
        val ctx = localizedContext() ?: return rawCategory
        return runCatching { CategoryLocalization.displayCategory(ctx, rawCategory) }
            .getOrDefault(rawCategory)
    }

    fun isInitialized(): Boolean = appContext != null
}
