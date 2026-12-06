package com.campusledger.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.campusledger.app.ui.navigation.AppNavHost
import com.campusledger.app.ui.theme.CampusLedgerTheme

/**
 * 唯一 Activity：挂载 [AppNavHost]，登录态切换与 4 Tab 导航全部在 Compose 层完成。
 */
class MainActivity : ComponentActivity() {

    private lateinit var appContainer: AppContainer

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appContainer = (application as CampusLedgerApp).container

        enableEdgeToEdge()
        setContent {
            CampusLedgerTheme {
                AppNavHost(container = appContainer)
            }
        }
    }
}
