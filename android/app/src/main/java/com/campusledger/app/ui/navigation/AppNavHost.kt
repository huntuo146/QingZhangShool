package com.campusledger.app.ui.navigation

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.campusledger.app.AppContainer
import com.campusledger.app.ui.ai.AiAdvisorScreen
import com.campusledger.app.ui.ai.AiViewModel
import com.campusledger.app.ui.auth.AuthScreen
import com.campusledger.app.ui.auth.AuthViewModel
import com.campusledger.app.ui.bills.BillsScreen
import com.campusledger.app.ui.bills.BillsViewModel
import com.campusledger.app.ui.dashboard.DashboardScreen
import com.campusledger.app.ui.dashboard.DashboardViewModel
import com.campusledger.app.ui.settings.SettingsScreen
import com.campusledger.app.ui.settings.SettingsViewModel
import com.campusledger.app.ui.splits.SplitsScreen
import com.campusledger.app.ui.splits.SplitsViewModel
import kotlinx.coroutines.launch

private const val DEST_DASHBOARD = "dashboard"
private const val DEST_BILLS = "bills"
private const val DEST_SPLITS = "splits"
private const val DEST_AI = "ai"
private const val DEST_SETTINGS = "settings"

private data class MainTab(
    val route: String,
    val label: String,
    val icon: ImageVector
)

private val MAIN_TABS = listOf(
    MainTab(DEST_DASHBOARD, "洞察", Icons.Filled.PieChart),
    MainTab(DEST_BILLS, "账单", Icons.Filled.ReceiptLong),
    MainTab(DEST_SPLITS, "分账", Icons.Filled.Groups),
    MainTab(DEST_AI, "AI 顾问", Icons.Filled.AutoAwesome)
)

private val MAIN_ROUTES: Set<String> = MAIN_TABS.map { it.route }.toSet()

/**
 * 顶层导航：未登录渲染认证页，已登录渲染 4 Tab 主框架。
 *
 * 401 由 [NetworkClient.unauthorizedEvents] 广播，这里统一处理为"退回登录页 + 全局 Snackbar"，
 * 无论当前处于登录页还是主框架都能看到提示。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppNavHost(
    container: AppContainer,
    modifier: Modifier = Modifier
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var isLoggedIn by remember { mutableStateOf(container.authRepository.isLoggedIn()) }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: DEST_DASHBOARD

    // 全局 401 监听：会话失效立即退回登录页（并发 401 只提示一次）
    LaunchedEffect(container.networkClient) {
        container.networkClient.unauthorizedEvents.collect {
            val wasLoggedIn = isLoggedIn
            isLoggedIn = false
            runCatching { navController.popBackStack(DEST_DASHBOARD, inclusive = false) }
            if (wasLoggedIn) {
                snackbarHostState.showSnackbar("登录已过期，请重新登录")
            }
        }
    }

    if (!isLoggedIn) {
        Scaffold(
            modifier = modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) }
        ) { innerPadding ->
            AuthScreen(
                viewModel = viewModel<AuthViewModel>(
                    factory = AuthViewModel.Factory(container.authRepository)
                ),
                onAuthSuccess = { isLoggedIn = true },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )
        }
        return
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = titleFor(currentRoute),
                        fontWeight = FontWeight.SemiBold
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    titleContentColor = MaterialTheme.colorScheme.onPrimary,
                    navigationIconContentColor = MaterialTheme.colorScheme.onPrimary,
                    actionIconContentColor = MaterialTheme.colorScheme.onPrimary
                ),
                navigationIcon = {
                    if (currentRoute == DEST_SETTINGS) {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "返回"
                            )
                        }
                    }
                },
                actions = {
                    if (currentRoute != DEST_SETTINGS) {
                        IconButton(onClick = { navController.navigate(DEST_SETTINGS) }) {
                            Icon(
                                imageVector = Icons.Filled.Settings,
                                contentDescription = "设置"
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (currentRoute in MAIN_ROUTES) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    MAIN_TABS.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = { navigateToTab(navController, tab.route) },
                            icon = { Icon(imageVector = tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = DEST_DASHBOARD,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(DEST_DASHBOARD) {
                DashboardScreen(
                    viewModel = viewModel<DashboardViewModel>(
                        factory = DashboardViewModel.Factory(
                            container.billRepository,
                            container.authRepository
                        )
                    ),
                    onNavigateToBills = { navigateToTab(navController, DEST_BILLS) },
                    onShowSnackbar = { message ->
                        scope.launch { snackbarHostState.showSnackbar(message) }
                    }
                )
            }
            composable(DEST_BILLS) {
                BillsScreen(
                    viewModel = viewModel<BillsViewModel>(
                        factory = BillsViewModel.Factory(container.billRepository)
                    ),
                    onShowSnackbar = { message ->
                        scope.launch { snackbarHostState.showSnackbar(message) }
                    }
                )
            }
            composable(DEST_SPLITS) {
                SplitsScreen(
                    viewModel = viewModel<SplitsViewModel>(
                        factory = SplitsViewModel.Factory(
                            container.splitRepository,
                            container.billRepository
                        )
                    ),
                    onShowSnackbar = { message ->
                        scope.launch { snackbarHostState.showSnackbar(message) }
                    }
                )
            }
            composable(DEST_AI) {
                AiAdvisorScreen(
                    viewModel = viewModel<AiViewModel>(
                        factory = AiViewModel.Factory(container.aiRepository, container.prefs)
                    ),
                    onNavigateToSettings = { navController.navigate(DEST_SETTINGS) },
                    onShowSnackbar = { message ->
                        scope.launch { snackbarHostState.showSnackbar(message) }
                    }
                )
            }
            composable(DEST_SETTINGS) {
                SettingsScreen(
                    viewModel = viewModel<SettingsViewModel>(
                        factory = SettingsViewModel.Factory(
                            container.prefs,
                            container.authRepository,
                            container.aiRepository,
                            container.billRepository
                        )
                    ),
                    onLoggedOut = {
                        runCatching { navController.popBackStack(DEST_DASHBOARD, inclusive = false) }
                        isLoggedIn = false
                        scope.launch { snackbarHostState.showSnackbar("已退出登录") }
                    },
                    onShowSnackbar = { message ->
                        scope.launch { snackbarHostState.showSnackbar(message) }
                    }
                )
            }
        }
    }
}

private fun titleFor(route: String?): String = when (route) {
    DEST_DASHBOARD -> "洞察"
    DEST_BILLS -> "账单"
    DEST_SPLITS -> "分账"
    DEST_AI -> "AI 顾问"
    DEST_SETTINGS -> "设置"
    else -> "轻账校园 CampusLedger"
}

private fun navigateToTab(navController: NavController, route: String) {
    navController.navigate(route) {
        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
