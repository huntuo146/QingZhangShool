package com.campusledger.app.core

import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import android.os.LocaleList

/**
 * 轻量本地化 Context 包装器（不依赖 AppCompat）：
 * - [wrapForAttachBase] 供 MainActivity.attachBaseContext() 使用
 * - [wrapPreservingBase] 保留原 Activity 链（确保 `findActivity()` 仍可解出 Activity），
 *   同时将 `resources` 指向目标语言配置，供 Compose `LocalContext` 实时响应语言切换
 * - [wrapWithPrefs] 供桌面小组件、通知、AppUpdateManager 等非 Compose 场景读取最新语言资源
 */
object LocaleContextHelper {

    fun wrap(base: Context, languageTag: String?): Context {
        val normalized = LocaleCatalog.normalizeTag(languageTag)
        val locale = LocaleCatalog.toJavaLocale(normalized)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLocales(LocaleList(locale))
        return base.createConfigurationContext(config)
    }

    fun wrapPreservingBase(base: Context, languageTag: String?): Context {
        val localized = wrap(base, languageTag)
        return LocalizedResourcesContextWrapper(base, localized)
    }

    fun wrapWithPrefs(base: Context, prefs: AppPreferences): Context {
        val tag = prefs.appLanguage.ifBlank { LocaleCatalog.DEFAULT_TAG }
        return wrap(base, tag)
    }

    fun wrapWithPrefs(base: Context): Context {
        val tag = runCatching { SecurePrefs(base).appLanguage }
            .getOrDefault(LocaleCatalog.DEFAULT_TAG)
            .ifBlank { LocaleCatalog.DEFAULT_TAG }
        return wrap(base, tag)
    }

    private class LocalizedResourcesContextWrapper(
        base: Context,
        private val localizedContext: Context
    ) : ContextWrapper(base) {
        override fun getResources(): Resources = localizedContext.resources
        override fun getAssets(): AssetManager = localizedContext.assets
    }
}
