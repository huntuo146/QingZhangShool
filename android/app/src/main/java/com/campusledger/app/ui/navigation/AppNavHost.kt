package com.campusledger.app.ui.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.campusledger.app.AppContainer
import com.campusledger.app.ui.auth.AuthScreen
import com.campusledger.app.ui.auth.AuthViewModel
import com.campusledger.app.ui.bills.BillsScreen
import com.campusledger.app.ui.bills.BillsViewModel
import com.campusledger.app.ui.dashboard.DashboardScreen
import com.campusledger.app.ui.dashboard.DashboardViewModel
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

    val username = container.authRepository.currentUsername().orEmpty().ifBlank { "未登录" }
    val serverUrl = container.authRepository.getServerBaseUrl()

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
                PlaceholderTabScreen(
                    title = "AI 顾问",
                    subtitle = "基于账单数据的消费分析与省钱建议（支持多服务商 API Key）。",
                    username = username,
                    serverUrl = serverUrl,
                    upcoming = listOf(
                        "月度消费诊断与建议",
                        "自然语言记账",
                        "AI 服务商 / 人设 / 脱敏配置"
                    )
                )
            }
            composable(DEST_SETTINGS) {
                SettingsScreen(
                    username = username,
                    serverUrl = serverUrl,
                    onLogout = {
                        container.authRepository.logout()
                        runCatching { navController.popBackStack(DEST_DASHBOARD, inclusive = false) }
                        isLoggedIn = false
                        scope.launch { snackbarHostState.showSnackbar("已退出登录") }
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

@Composable
private fun PlaceholderTabScreen(
    title: String,
    subtitle: String,
    username: String,
    serverUrl: String,
    upcoming: List<String>
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "当前账号",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = username,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    text = "服务器地址：$serverUrl",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "即将上线",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                upcoming.forEach { item ->
                    Text(
                        text = "• $item",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsScreen(
    username: String,
    serverUrl: String,
    onLogout: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "账号",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(text = username, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "服务器地址",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = serverUrl,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
        ) {
            Text(
                text = "AI 服务商配置、人设与演示数据管理将在 Task 5 接入。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp)
            )
        }

        Button(
            onClick = onLogout,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError
            )
        ) {
            Text(text = "退出登录", fontWeight = FontWeight.SemiBold)
        }
    }
}
