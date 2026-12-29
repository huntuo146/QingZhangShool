package com.campusledger.app.ui.navigation

import androidx.annotation.StringRes
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DonutSmall
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.DonutSmall
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.campusledger.app.AppContainer
import com.campusledger.app.R
import com.campusledger.app.core.AppPermissionSpec
import com.campusledger.app.core.AppPermissions
import com.campusledger.app.core.AppPermissions.findActivity
import com.campusledger.app.ui.ai.AiAdvisorScreen
import com.campusledger.app.ui.ai.AiViewModel
import com.campusledger.app.ui.auth.AuthScreen
import com.campusledger.app.ui.auth.AuthViewModel
import com.campusledger.app.ui.bills.BillsScreen
import com.campusledger.app.ui.bills.BillsViewModel
import com.campusledger.app.ui.components.LanguageOnboardingDialog
import com.campusledger.app.ui.components.LanguagePickerSheet
import com.campusledger.app.ui.components.LedgerHairlineDivider
import com.campusledger.app.widget.CampusLedgerWidgetProvider
import com.campusledger.app.ui.dashboard.DashboardScreen
import com.campusledger.app.ui.dashboard.DashboardViewModel
import com.campusledger.app.ui.legal.PermissionDeniedNoticeDialog
import com.campusledger.app.ui.legal.UserAgreementGateDialog
import com.campusledger.app.ui.planning.RecurringBillsViewModel
import com.campusledger.app.ui.planning.SavingsGoalsViewModel
import com.campusledger.app.ui.settings.SettingsScreen
import com.campusledger.app.ui.settings.SettingsViewModel
import com.campusledger.app.ui.splits.SplitsScreen
import com.campusledger.app.ui.splits.SplitsViewModel
import com.campusledger.app.ui.theme.LedgerMotion
import com.campusledger.app.ui.theme.LedgerShapes
import com.campusledger.app.ui.theme.LedgerTheme
import kotlinx.coroutines.launch

private const val DEST_DASHBOARD = "dashboard"
private const val DEST_BILLS = "bills"
private const val DEST_SPLITS = "splits"
private const val DEST_AI = "ai"
private const val DEST_SETTINGS = "settings"

private data class MainTab(
    val route: String,
    @StringRes val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private val MAIN_TABS = listOf(
    MainTab(DEST_DASHBOARD, R.string.tab_dashboard, Icons.Rounded.DonutSmall, Icons.Outlined.DonutSmall),
    MainTab(DEST_BILLS, R.string.tab_bills, Icons.Rounded.ReceiptLong, Icons.Outlined.ReceiptLong),
    MainTab(DEST_SPLITS, R.string.tab_splits, Icons.Rounded.Groups, Icons.Outlined.Groups),
    MainTab(DEST_SETTINGS, R.string.tab_settings, Icons.Rounded.Settings, Icons.Outlined.Settings)
)

private val MAIN_ROUTES: Set<String> = MAIN_TABS.map { it.route }.toSet()

/**
 * 2.0 顶层导航框架（Spec 3.1 / 3.2 / 3.4）：
 * - 去掉实心彩色 TopAppBar，各页面自主渲染与画布一体的收起式大标题顶栏 / 居中小标题二级顶栏
 * - 底部 4 Tab 导航去掉 M3 药丸指示器，仅用 Outlined/Rounded 图标切换 + 砚青蓝 + 字重 + 顶部分割线
 * - Tab 切换使用 180ms 淡入淡出
 */
@Composable
fun AppNavHost(
    container: AppContainer,
    modifier: Modifier = Modifier,
    quickAction: String? = null,
    onConsumeQuickAction: () -> Unit = {}
) {
    val colors = LedgerTheme.colors
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var agreementAccepted by remember { mutableStateOf(container.prefs.userAgreementAccepted) }
    var languageOnboardingDone by remember {
        mutableStateOf(
            container.prefs.languageOnboardingCompleted || container.prefs.userAgreementAccepted
        )
    }
    var showPreAuthLanguagePicker by remember { mutableStateOf(false) }
    var deniedPermissionSpecs by remember { mutableStateOf<List<AppPermissionSpec>>(emptyList()) }
    var deniedPermanently by remember { mutableStateOf(false) }
    var billsPendingAction by remember { mutableStateOf<String?>(null) }

    // v1.3 升级老用户已同意协议：免打扰自动跳过首次选语言，直接沿用原配置
    LaunchedEffect(agreementAccepted) {
        if (agreementAccepted && !container.prefs.languageOnboardingCompleted) {
            container.prefs.languageOnboardingCompleted = true
            languageOnboardingDone = true
        }
    }

    val initialPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grantResults ->
        container.prefs.initialPermissionsRequested = true
        val denied = AppPermissions.resolveDeniedSpecs(context, grantResults)
        if (denied.isNotEmpty()) {
            deniedPermissionSpecs = denied
            deniedPermanently = AppPermissions.isPermanentlyDenied(
                activity = activity,
                deniedPermissions = denied.map { it.manifestPermission },
                hasRequestedBefore = true
            )
        } else {
            deniedPermissionSpecs = emptyList()
            scope.launch {
                snackbarHostState.showSnackbar(context.getString(R.string.nav_all_permissions_granted))
            }
        }
    }

    // 1) 新安装首次启动：先弹出语言与地区选择弹窗，自动匹配当地默认货币
    if (!languageOnboardingDone && !agreementAccepted) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(colors.canvas)
        ) {
            LanguageOnboardingDialog(
                onConfirm = { option ->
                    container.prefs.appLanguage = option.tag
                    container.prefs.defaultCurrencyCode = option.defaultCurrencyCode
                    container.prefs.currencyManuallyOverridden = false
                    container.prefs.languageOnboardingCompleted = true
                    languageOnboardingDone = true
                    CampusLedgerWidgetProvider.updateAll(context)
                }
            )
        }
        return
    }

    // 2) 未同意用户协议前，先展示 2.0 风格协议与隐私声明弹窗（支持右上角随时切换语言）
    if (!agreementAccepted) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(colors.canvas)
        ) {
            UserAgreementGateDialog(
                onAgree = {
                    container.prefs.userAgreementAccepted = true
                    agreementAccepted = true
                    val missing = AppPermissions.missingPermissions(context)
                    if (missing.isNotEmpty() && !container.prefs.initialPermissionsRequested) {
                        container.prefs.initialPermissionsRequested = true
                        initialPermissionLauncher.launch(missing)
                    }
                },
                onDeclineExit = {
                    activity?.finish()
                },
                onChangeLanguage = { showPreAuthLanguagePicker = true }
            )
            if (showPreAuthLanguagePicker) {
                LanguagePickerSheet(
                    selectedTag = LedgerTheme.languageTag,
                    onSelect = { option ->
                        container.prefs.appLanguage = option.tag
                        container.prefs.defaultCurrencyCode = option.defaultCurrencyCode
                        container.prefs.currencyManuallyOverridden = false
                        showPreAuthLanguagePicker = false
                        CampusLedgerWidgetProvider.updateAll(context)
                    },
                    onDismiss = { showPreAuthLanguagePicker = false }
                )
            }
        }
        return
    }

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
                snackbarHostState.showSnackbar(context.getString(R.string.nav_session_expired))
            }
        }
    }

    val customSnackbarHost: @Composable () -> Unit = {
        SnackbarHost(hostState = snackbarHostState) { data ->
            Snackbar(
                snackbarData = data,
                shape = LedgerShapes.md,
                containerColor = colors.inverseSurface,
                contentColor = colors.onInverseSurface,
                actionColor = colors.brand
            )
        }
    }

    // 首次授权被拒后的功能受限提醒弹窗（无论当前在登录页还是主页均可正确展示）
    if (deniedPermissionSpecs.isNotEmpty()) {
        PermissionDeniedNoticeDialog(
            deniedSpecs = deniedPermissionSpecs,
            permanentlyDenied = deniedPermanently,
            onRetryRequest = {
                val missing = AppPermissions.missingPermissions(context)
                deniedPermissionSpecs = emptyList()
                if (missing.isNotEmpty()) {
                    initialPermissionLauncher.launch(missing)
                }
            },
            onOpenSystemSettings = {
                deniedPermissionSpecs = emptyList()
                AppPermissions.openAppSettings(context)
            },
            onDismiss = {
                deniedPermissionSpecs = emptyList()
            }
        )
    }

    if (!isLoggedIn) {
        Scaffold(
            modifier = modifier.fillMaxSize(),
            containerColor = colors.canvas,
            contentWindowInsets = WindowInsets(0),
            snackbarHost = customSnackbarHost
        ) { innerPadding ->
            AuthScreen(
                viewModel = viewModel<AuthViewModel>(
                    factory = AuthViewModel.Factory(container.authRepository)
                ),
                onAuthSuccess = { isLoggedIn = true },
                onChangeLanguage = { showPreAuthLanguagePicker = true },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            )
            if (showPreAuthLanguagePicker) {
                LanguagePickerSheet(
                    selectedTag = LedgerTheme.languageTag,
                    onSelect = { option ->
                        container.prefs.appLanguage = option.tag
                        if (!container.prefs.currencyManuallyOverridden) {
                            container.prefs.defaultCurrencyCode = option.defaultCurrencyCode
                        }
                        showPreAuthLanguagePicker = false
                        CampusLedgerWidgetProvider.updateAll(context)
                    },
                    onDismiss = { showPreAuthLanguagePicker = false }
                )
            }
        }
        return
    }

    // 桌面小组件快捷动作：登录后跳到账单页并打开对应弹层
    LaunchedEffect(quickAction) {
        val action = quickAction ?: return@LaunchedEffect
        navigateToTab(navController, DEST_BILLS)
        billsPendingAction = action
        onConsumeQuickAction()
    }

    val layout = LedgerTheme.layout
    val showMainNavigation = currentRoute in MAIN_ROUTES
    val showSideRail = showMainNavigation && layout.useNavigationRail

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.canvas,
        contentWindowInsets = WindowInsets(0),
        snackbarHost = customSnackbarHost,
        bottomBar = {
            if (showMainNavigation && !layout.useNavigationRail) {
                LedgerNavBar(
                    currentRoute = currentRoute,
                    onSelectTab = { route -> navigateToTab(navController, route) }
                )
            }
        }
    ) { innerPadding ->
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = innerPadding.calculateBottomPadding())
        ) {
            if (showSideRail) {
                LedgerSideRail(
                    currentRoute = currentRoute,
                    expanded = layout.useExpandedRail,
                    onSelectTab = { route -> navigateToTab(navController, route) }
                )
            }

            NavHost(
                navController = navController,
                startDestination = DEST_DASHBOARD,
                enterTransition = { fadeIn(tween(180)) },
                exitTransition = { fadeOut(tween(180)) },
                popEnterTransition = { fadeIn(tween(180)) },
                popExitTransition = { fadeOut(tween(180)) },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
            composable(DEST_DASHBOARD) {
                DashboardScreen(
                    viewModel = viewModel<DashboardViewModel>(
                        factory = DashboardViewModel.Factory(
                            container.billRepository,
                            container.authRepository,
                            container.prefs,
                            context.applicationContext,
                            container.planningRepository,
                            container.aiRepository
                        )
                    ),
                    savingsGoalsViewModel = viewModel<SavingsGoalsViewModel>(
                        factory = SavingsGoalsViewModel.Factory(container.planningRepository)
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
                        factory = BillsViewModel.Factory(
                            container.billRepository,
                            container.splitRepository,
                            container.prefs,
                            container.aiRepository
                        )
                    ),
                    recurringBillsViewModel = viewModel<RecurringBillsViewModel>(
                        factory = RecurringBillsViewModel.Factory(container.planningRepository)
                    ),
                    pendingAction = billsPendingAction,
                    onPendingActionConsumed = { billsPendingAction = null },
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
                            container.billRepository,
                            container.prefs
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
                    onNavigateBack = { navController.popBackStack() },
                    onNavigateToSettings = { navController.popBackStack() },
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
                    recurringBillsViewModel = viewModel<RecurringBillsViewModel>(
                        factory = RecurringBillsViewModel.Factory(container.planningRepository)
                    ),
                    onOpenAiAdvisor = { navController.navigate(DEST_AI) },
                    onLoggedOut = {
                        runCatching { navController.popBackStack(DEST_DASHBOARD, inclusive = false) }
                        isLoggedIn = false
                        scope.launch {
                            snackbarHostState.showSnackbar(context.getString(R.string.nav_logged_out))
                        }
                    },
                    onShowSnackbar = { message ->
                        scope.launch { snackbarHostState.showSnackbar(message) }
                    },
                    onShowActionSnackbar = { message, actionLabel, onAction ->
                        scope.launch {
                            snackbarHostState.currentSnackbarData?.dismiss()
                            val result = snackbarHostState.showSnackbar(
                                message = message,
                                actionLabel = actionLabel,
                                duration = SnackbarDuration.Long
                            )
                            if (result == SnackbarResult.ActionPerformed) {
                                onAction()
                            }
                        }
                    }
                )
            }
            }
        }
    }
}

/**
 * 平板 / 大屏左侧常驻导航栏：
 * - 中屏（600..1039dp）：84dp 精简垂直 NavigationRail（品牌徽标 + 居中图标与文字）
 * - 宽屏平板（>= 1040dp）：216dp 展开式侧边导航（品牌标识 + 横排圆角导航项，清爽高效）
 */
@Composable
private fun LedgerSideRail(
    currentRoute: String,
    expanded: Boolean,
    onSelectTab: (String) -> Unit
) {
    val colors = LedgerTheme.colors
    val railBg = if (colors.isDark) colors.canvas else colors.card
    val railWidth = if (expanded) 216.dp else 84.dp

    Row(
        modifier = Modifier
            .fillMaxHeight()
            .background(railBg)
    ) {
        Column(
            modifier = Modifier
                .width(railWidth)
                .fillMaxHeight()
                .windowInsetsPadding(WindowInsets.displayCutout)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(
                    horizontal = if (expanded) 14.dp else 8.dp,
                    vertical = 20.dp
                ),
            horizontalAlignment = if (expanded) Alignment.Start else Alignment.CenterHorizontally
        ) {
            // 顶部品牌徽标
            if (expanded) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_brand_logo),
                        contentDescription = stringResource(R.string.app_name),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                    Column {
                        val brandName = stringResource(R.string.app_name)
                        val brandSub = stringResource(R.string.app_name_en)
                        Text(
                            text = brandName,
                            style = LedgerTheme.typography.cardTitle,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (brandSub != brandName) {
                            Text(
                                text = brandSub,
                                style = LedgerTheme.typography.caption,
                                color = colors.textTertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            } else {
                Image(
                    painter = painterResource(id = R.drawable.ic_brand_logo),
                    contentDescription = stringResource(R.string.app_name),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                )
            }

            Spacer(modifier = Modifier.height(24.dp))

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = if (expanded) Alignment.Start else Alignment.CenterHorizontally
            ) {
                MAIN_TABS.forEach { tab ->
                    val tabLabel = stringResource(tab.labelRes)
                    val selected = currentRoute == tab.route
                    val iconScale by animateFloatAsState(
                        targetValue = if (selected) 1.0f else 0.94f,
                        animationSpec = tween(LedgerMotion.SHORT_MS),
                        label = "railTabScale"
                    )
                    val itemBg = if (selected) colors.brandContainer else Color.Transparent
                    val contentColor = if (selected) colors.brand else colors.textSecondary

                    if (expanded) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(LedgerShapes.md)
                                .background(itemBg)
                                .clickable { onSelectTab(tab.route) }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tabLabel,
                                tint = contentColor,
                                modifier = Modifier
                                    .size(22.dp)
                                    .scale(iconScale)
                            )
                            Text(
                                text = tabLabel,
                                style = LedgerTheme.typography.listTitle.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = contentColor,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(LedgerShapes.md)
                                .background(itemBg)
                                .clickable { onSelectTab(tab.route) }
                                .padding(vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                contentDescription = tabLabel,
                                tint = contentColor,
                                modifier = Modifier
                                    .size(22.dp)
                                    .scale(iconScale)
                            )
                            Text(
                                text = tabLabel,
                                style = LedgerTheme.typography.tabLabel.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                                ),
                                color = contentColor,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // 右侧极细垂直分割线
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(0.5.dp)
                .background(colors.hairline)
        )
    }
}

@Composable
private fun LedgerNavBar(
    currentRoute: String,
    onSelectTab: (String) -> Unit
) {
    val colors = LedgerTheme.colors
    val navBg = if (colors.isDark) colors.canvas else colors.card

    Column {
        LedgerHairlineDivider()
        NavigationBar(
            containerColor = navBg,
            tonalElevation = 0.dp,
            windowInsets = WindowInsets.navigationBars
        ) {
            MAIN_TABS.forEach { tab ->
                val tabLabel = stringResource(tab.labelRes)
                val selected = currentRoute == tab.route
                val iconScale by animateFloatAsState(
                    targetValue = if (selected) 1.0f else 0.94f,
                    animationSpec = tween(LedgerMotion.SHORT_MS),
                    label = "tabScale"
                )
                NavigationBarItem(
                    selected = selected,
                    onClick = { onSelectTab(tab.route) },
                    icon = {
                        Icon(
                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                            contentDescription = tabLabel,
                            modifier = Modifier
                                .size(24.dp)
                                .scale(iconScale)
                        )
                    },
                    label = {
                        Text(
                            text = tabLabel,
                            style = LedgerTheme.typography.tabLabel.copy(
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = colors.brand,
                        selectedTextColor = colors.brand,
                        unselectedIconColor = colors.textTertiary,
                        unselectedTextColor = colors.textTertiary,
                        indicatorColor = Color.Transparent
                    )
                )
            }
        }
    }
}

private fun navigateToTab(navController: NavController, route: String) {
    navController.navigate(route) {
        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
