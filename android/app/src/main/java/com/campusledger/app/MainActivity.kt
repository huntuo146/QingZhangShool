package com.campusledger.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campusledger.app.ui.navigation.AppNavHost
import com.campusledger.app.ui.theme.CampusLedgerTheme

/**
 * 唯一 Activity：挂载 [AppNavHost]，支持跟随系统 / 浅色 / 深色实时主题切换。
 */
class MainActivity : ComponentActivity() {

    private lateinit var appContainer: AppContainer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appContainer = (application as CampusLedgerApp).container

        enableEdgeToEdge()
        setContent {
            // 订阅本地偏好版本号，设置页切换主题时无需重启立即生效
            val prefsVersion by appContainer.prefs.preferencesVersion.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val darkTheme = when (prefsVersion.let { appContainer.prefs.themeMode }) {
                "dark" -> true
                "light" -> false
                else -> systemDark
            }
            CampusLedgerTheme(darkTheme = darkTheme) {
                AppNavHost(container = appContainer)
            }
        }
    }
}
