package com.campusledger.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campusledger.app.ui.navigation.AppNavHost
import com.campusledger.app.ui.theme.CampusLedgerTheme
import com.campusledger.app.widget.CampusLedgerWidgetProvider
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * 唯一 Activity：挂载 [AppNavHost]，支持跟随系统 / 浅色 / 深色实时主题切换、
 * 动态系统栏图标明暗适配与全局金额隐私遮挡透传。
 */
class MainActivity : ComponentActivity() {

    private lateinit var appContainer: AppContainer
    private val pendingQuickAction = MutableStateFlow<String?>(null)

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

            LaunchedEffect(darkTheme) {
                val style = if (darkTheme) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }

            CampusLedgerTheme(darkTheme = darkTheme, privacyMode = hideAmounts) {
                AppNavHost(
                    container = appContainer,
                    quickAction = quickAction,
                    onConsumeQuickAction = { pendingQuickAction.value = null }
                )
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
