package com.campusledger.app

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Color
import android.os.Bundle
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campusledger.app.core.CurrencyCatalog
import com.campusledger.app.core.LocaleCatalog
import com.campusledger.app.core.LocaleContextHelper
import com.campusledger.app.core.SecurePrefs
import com.campusledger.app.ui.navigation.AppNavHost
import com.campusledger.app.ui.theme.CampusLedgerTheme
import com.campusledger.app.widget.CampusLedgerWidgetProvider
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.Locale

/**
 * 唯一 Activity：挂载 [AppNavHost]，支持跟随系统 / 浅色 / 深色实时主题切换、
 * 8 地区语言即时本地化 Context & Resources 透传（涵盖 Dialog / ModalBottomSheet 新窗口）、
 * 24 国默认货币透传、动态系统栏明暗与金额隐私遮挡。
 */
class MainActivity : ComponentActivity() {

    private data class CachedLocaleResources(
        val tag: String,
        val baseConfig: Configuration,
        val resources: Resources
    )

    private lateinit var appContainer: AppContainer
    private val pendingQuickAction = MutableStateFlow<String?>(null)

    @Volatile
    private var activeLanguageTag: String? = null

    @Volatile
    private var cachedLocaleResources: CachedLocaleResources? = null

    private fun syncActiveLocale(languageTag: String) {
        val normalized = LocaleCatalog.normalizeTag(languageTag)
        activeLanguageTag = normalized
        Locale.setDefault(LocaleCatalog.toJavaLocale(normalized))
    }

    override fun attachBaseContext(newBase: Context) {
        val savedTag = runCatching { SecurePrefs(newBase).appLanguage }.getOrDefault(LocaleCatalog.DEFAULT_TAG)
        Locale.setDefault(LocaleCatalog.toJavaLocale(savedTag))
        super.attachBaseContext(LocaleContextHelper.wrap(newBase, savedTag))
    }

    override fun getResources(): Resources {
        val superRes = super.getResources()
        val tag = activeLanguageTag ?: return superRes
        val base = baseContext ?: return superRes
        val baseConfig = superRes.configuration
        val cached = cachedLocaleResources
        if (cached != null && cached.tag == tag && cached.baseConfig == baseConfig) {
            return cached.resources
        }
        val locale = LocaleCatalog.toJavaLocale(tag)
        val merged = Configuration(baseConfig).apply {
            setLocale(locale)
            setLocales(LocaleList(locale))
        }
        val localizedRes = base.createConfigurationContext(merged).resources
        cachedLocaleResources = CachedLocaleResources(
            tag = tag,
            baseConfig = Configuration(baseConfig),
            resources = localizedRes
        )
        return localizedRes
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appContainer = (application as CampusLedgerApp).container
        pendingQuickAction.value = consumeQuickAction(intent)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
        )
        setContent {
            val prefsVersion by appContainer.prefs.preferencesVersion.collectAsStateWithLifecycle()
            val quickAction by pendingQuickAction.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (prefsVersion.let { appContainer.prefs.themeMode }) {
                "dark" -> true
                "light" -> false
                else -> systemDark
            }
            val hideAmounts = prefsVersion.let { appContainer.prefs.hideAmounts }
            val languageTag = prefsVersion.let { LocaleCatalog.normalizeTag(appContainer.prefs.appLanguage) }
            val activeCurrency = prefsVersion.let {
                CurrencyCatalog.resolve(appContainer.prefs.defaultCurrencyCode)
            }
            val currentConfig = LocalConfiguration.current
            val localizedContext = remember(languageTag, currentConfig) {
                syncActiveLocale(languageTag)
                LocaleContextHelper.wrapPreservingBase(this@MainActivity, languageTag)
            }
            val localizedConfiguration = remember(localizedContext) {
                Configuration(localizedContext.resources.configuration)
            }

            LaunchedEffect(darkTheme) {
                val style = if (darkTheme) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }

            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedConfiguration
            ) {
                CampusLedgerTheme(
                    darkTheme = darkTheme,
                    privacyMode = hideAmounts,
                    currency = activeCurrency,
                    languageTag = languageTag
                ) {
                    AppNavHost(
                        container = appContainer,
                        quickAction = quickAction,
                        onConsumeQuickAction = { pendingQuickAction.value = null }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeQuickAction(intent)?.let { pendingQuickAction.value = it }
    }

    private fun consumeQuickAction(intent: Intent?): String? {
        val data = intent ?: return null
        val action = data.getStringExtra(CampusLedgerWidgetProvider.EXTRA_QUICK_ACTION) ?: return null
        data.removeExtra(CampusLedgerWidgetProvider.EXTRA_QUICK_ACTION)
        return action.takeIf {
            it == CampusLedgerWidgetProvider.ACTION_ADD_BILL ||
                it == CampusLedgerWidgetProvider.ACTION_OCR_SPLIT
        }
    }
}
