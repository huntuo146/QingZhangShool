package com.campusledger.app.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campusledger.app.R
import com.campusledger.app.core.AmountFormatter
import com.campusledger.app.core.CategoryLocalization
import com.campusledger.app.core.CurrencyCatalog
import com.campusledger.app.data.remote.dto.AnomalyItemOut
import com.campusledger.app.data.remote.dto.ForecastOut
import com.campusledger.app.data.remote.dto.LatteFactorOut
import com.campusledger.app.data.remote.dto.MonthlyAnalyticsOut
import com.campusledger.app.data.remote.dto.OtherCurrencyTotalOut
import com.campusledger.app.ui.bills.AddEditBillSheet
import com.campusledger.app.ui.components.AddBillFab
import com.campusledger.app.ui.components.BannerTone
import com.campusledger.app.ui.components.BudgetSettingSheet
import com.campusledger.app.ui.components.CategoryIcon
import com.campusledger.app.ui.components.FilterPill
import com.campusledger.app.ui.components.FormattedAmountText
import com.campusledger.app.ui.components.HeroAmountText
import com.campusledger.app.ui.components.LedgerBadge
import com.campusledger.app.ui.components.LedgerBanner
import com.campusledger.app.ui.components.LedgerCardContent
import com.campusledger.app.ui.components.LedgerCardInset
import com.campusledger.app.ui.components.LedgerEmptyState
import com.campusledger.app.ui.components.LedgerHairlineDivider
import com.campusledger.app.ui.components.LedgerLargeTopBar
import com.campusledger.app.ui.components.MonthSwitcherBar
import com.campusledger.app.ui.components.SegmentedControl
import com.campusledger.app.ui.components.SkeletonBox
import com.campusledger.app.ui.components.TopBarRefreshButton
import com.campusledger.app.ui.components.TransactionAmountText
import com.campusledger.app.ui.components.TrendBadge
import com.campusledger.app.ui.components.formatLocalizedYearMonth
import com.campusledger.app.ui.planning.SavingsGoalsEntryCard
import com.campusledger.app.ui.planning.SavingsGoalsSheet
import com.campusledger.app.ui.planning.SavingsGoalsViewModel
import com.campusledger.app.ui.theme.AdaptiveCenteredContainer
import com.campusledger.app.ui.theme.AdaptiveTwoColumnRow
import com.campusledger.app.ui.theme.LedgerSpacing
import com.campusledger.app.ui.theme.LedgerTheme
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 2.0 洞察首页（Spec 4.2）：
 * 1. 大标题「洞察」+ 月份切换
 * 2. [条件] 顶置超支强提醒 Banner
 * 3. Hero 本月支出（直接置于画布，无卡片）+ 隐私遮挡小眼睛 + 收入/结余
 * 4. 预算卡（节奏轨 Pace Rail）或未设预算快捷引导卡
 * 5. 月底预测卡 → 每日支出趋势卡 → 消费结构环图卡 → 拿铁因子卡 → 大额消费卡
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    savingsGoalsViewModel: SavingsGoalsViewModel,
    onNavigateToBills: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LedgerTheme.colors
    val layout = LedgerTheme.layout
    val activeCurrency = LedgerTheme.currency
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val goalsState by savingsGoalsViewModel.uiState.collectAsStateWithLifecycle()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val scrollState = rememberScrollState()
    val fabExpanded by remember { derivedStateOf { scrollState.value < 48 } }
    val pullState = rememberPullToRefreshState()

    var showAddSheet by remember { mutableStateOf(false) }
    var showBudgetSheet by remember { mutableStateOf(false) }
    var showCategoryBudgetSheet by remember { mutableStateOf(false) }
    var showSavingsGoalsSheet by remember { mutableStateOf(false) }

    val expenseCategories = remember(uiState.categories) {
        val categories = uiState.categories
        val merged = buildList {
            addAll(categories?.expensePresets.orEmpty())
            addAll(
                categories?.customCategories.orEmpty()
                    .filter { it.direction == "expense" }
                    .map { it.name }
            )
        }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
        merged.ifEmpty { listOf("餐饮", "外卖", "奶茶零食", "交通", "购物", "学习", "娱乐", "日用") }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage
        if (!message.isNullOrBlank()) {
            onShowSnackbar(message)
            viewModel.consumeSnackbar()
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = colors.canvas,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            LedgerLargeTopBar(
                title = stringResource(R.string.dashboard_title),
                scrollBehavior = scrollBehavior,
                actions = {
                    TopBarRefreshButton(
                        isRefreshing = uiState.isLoading,
                        onRefresh = viewModel::refresh
                    )
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val analytics = uiState.analytics
            val isInitialLoading = uiState.isLoading && analytics == null

            PullToRefreshBox(
                isRefreshing = uiState.isLoading && analytics != null,
                onRefresh = viewModel::refresh,
                state = pullState,
                indicator = {
                    PullToRefreshDefaults.Indicator(
                        state = pullState,
                        isRefreshing = uiState.isLoading && analytics != null,
                        containerColor = colors.card,
                        color = colors.brand,
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                },
                modifier = Modifier.fillMaxSize()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(horizontal = layout.horizontalPadding),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AdaptiveCenteredContainer(maxWidth = layout.dashboardMaxWidth) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)
                        ) {
                            val insightModeOptions = listOf(
                                InsightMode.MONTHLY to stringResource(R.string.dashboard_mode_month),
                                InsightMode.SEMESTER to stringResource(R.string.dashboard_mode_semester),
                                InsightMode.YEAR to stringResource(R.string.dashboard_mode_year)
                            )
                            // 顶部周期切换（大屏下与月份切换同行排布，紧凑干练）
                            if (layout.useTwoPane && uiState.insightMode == InsightMode.MONTHLY) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.s16),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SegmentedControl(
                                        options = insightModeOptions,
                                        selected = uiState.insightMode,
                                        onSelect = viewModel::setInsightMode,
                                        modifier = Modifier.width(300.dp)
                                    )
                                    Spacer(modifier = Modifier.weight(1f))
                                    MonthSwitcherBar(
                                        selectedMonth = uiState.selectedMonth,
                                        onPrevMonth = viewModel::prevMonth,
                                        onNextMonth = viewModel::nextMonth,
                                        onSelectMonth = viewModel::selectMonth,
                                        modifier = Modifier.width(260.dp)
                                    )
                                }
                            } else {
                                SegmentedControl(
                                    options = insightModeOptions,
                                    selected = uiState.insightMode,
                                    onSelect = viewModel::setInsightMode,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            when (uiState.insightMode) {
                                InsightMode.MONTHLY -> {
                                    if (!layout.useTwoPane) {
                                        MonthSwitcherBar(
                                            selectedMonth = uiState.selectedMonth,
                                            onPrevMonth = viewModel::prevMonth,
                                            onNextMonth = viewModel::nextMonth,
                                            onSelectMonth = viewModel::selectMonth
                                        )
                                    }

                                    uiState.errorMessage?.let { message ->
                                        LedgerBanner(
                                            title = message,
                                            tone = BannerTone.Danger,
                                            actionLabel = stringResource(R.string.retry),
                                            onAction = viewModel::refresh
                                        )
                                    }

                                    if (isInitialLoading) {
                                        DashboardSkeleton()
                                    } else if (analytics != null) {
                                        val isEmptyMonth =
                                            analytics.totalExpenseCents == 0 && analytics.totalIncomeCents == 0
                                        val isExceeded =
                                            analytics.budgetLimitCents > 0 && analytics.totalExpenseCents > analytics.budgetLimitCents

                                        // 1) 超支强提醒置顶
                                        if (isExceeded) {
                                            val overCents = (analytics.totalExpenseCents - analytics.budgetLimitCents).coerceAtLeast(0)
                                            val overText = if (uiState.hideAmounts) {
                                                "${activeCurrency.symbol}${AmountFormatter.MASK}"
                                            } else {
                                                AmountFormatter.formatAbsolute(overCents, currency = activeCurrency)
                                            }
                                            LedgerBanner(
                                                title = stringResource(R.string.dashboard_budget_overspent),
                                                subtitle = overText,
                                                tone = BannerTone.Danger,
                                                actionLabel = stringResource(R.string.common_edit),
                                                onAction = { showBudgetSheet = true }
                                            )
                                        }

                                        // 1.5) 多币种外币轻量提示（不跨币种硬加）
                                        if (analytics.otherCurrencyTotals.isNotEmpty()) {
                                            val otherText = formatOtherCurrenciesText(
                                                items = analytics.otherCurrencyTotals,
                                                hideAmounts = uiState.hideAmounts
                                            )
                                            if (otherText.isNotEmpty()) {
                                                LedgerBanner(
                                                    title = stringResource(R.string.dashboard_other_currencies_fmt, otherText),
                                                    tone = BannerTone.Info
                                                )
                                            }
                                        }

                                        // 2) Hero 本月支出 + 攒钱心愿单（平板横屏左右并排，手机上下排布）
                                        Spacer(modifier = Modifier.height(LedgerSpacing.s4))
                                        AdaptiveTwoColumnRow(
                                            spacing = LedgerSpacing.s20,
                                            verticalSpacing = LedgerSpacing.s16,
                                            leftWeight = 1.15f,
                                            rightWeight = 0.85f,
                                            left = {
                                                HeroSummarySection(
                                                    analytics = analytics,
                                                    isEmptyMonth = isEmptyMonth,
                                                    hideAmounts = uiState.hideAmounts,
                                                    onToggleHideAmounts = viewModel::toggleHideAmounts
                                                )
                                            },
                                            right = {
                                                SavingsGoalsEntryCard(
                                                    goals = goalsState.goals,
                                                    onClick = { showSavingsGoalsSheet = true }
                                                )
                                            }
                                        )

                                        if (isEmptyMonth) {
                                            LedgerCardContent {
                                                LedgerEmptyState(
                                                    icon = Icons.Rounded.ReceiptLong,
                                                    title = stringResource(R.string.dashboard_empty_title),
                                                    subtitle = stringResource(R.string.dashboard_empty_sub),
                                                    primaryActionText = stringResource(R.string.bills_import_btn),
                                                    onPrimaryAction = onNavigateToBills,
                                                    secondaryActionText = stringResource(R.string.settings_load_demo),
                                                    onSecondaryAction = viewModel::loadDemoData,
                                                    primaryLoading = uiState.isLoadingDemo
                                                )
                                            }
                                        } else {
                                            // 3) 预算节奏轨 + 月底预测（大屏双列并排）
                                            AdaptiveTwoColumnRow(
                                                left = {
                                                    BudgetPaceCard(
                                                        analytics = analytics,
                                                        selectedMonth = uiState.selectedMonth,
                                                        warningPercent = uiState.budgetWarningPercent,
                                                        onQuickSetBudget = { cents -> viewModel.saveBudget(cents) },
                                                        onOpenBudgetSheet = { showBudgetSheet = true }
                                                    )
                                                },
                                                right = {
                                                    ForecastSummaryCard(
                                                        forecast = analytics.forecast,
                                                        budgetLimitCents = analytics.budgetLimitCents
                                                    )
                                                }
                                            )

                                            // 4) 每日支出趋势 + 消费结构环图（大屏双列并排，图表比例自然不拉扁）
                                            AdaptiveTwoColumnRow(
                                                left = {
                                                    LedgerCardContent {
                                                        DailyTrendChart(
                                                            points = analytics.dailyTrend,
                                                            selectedMonth = uiState.selectedMonth,
                                                            budgetLimitCents = analytics.budgetLimitCents
                                                        )
                                                    }
                                                },
                                                right = {
                                                    LedgerCardContent {
                                                        Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s20)) {
                                                            Row(
                                                                modifier = Modifier.fillMaxWidth(),
                                                                verticalAlignment = Alignment.CenterVertically
                                                            ) {
                                                                Text(
                                                                    text = stringResource(R.string.dashboard_category_breakdown),
                                                                    style = LedgerTheme.typography.cardTitle,
                                                                    color = colors.textPrimary,
                                                                    modifier = Modifier.weight(1f)
                                                                )
                                                                Text(
                                                                    text = stringResource(R.string.dashboard_category_count_fmt, analytics.categoryBreakdown.size),
                                                                    style = LedgerTheme.typography.caption,
                                                                    color = colors.textTertiary
                                                                )
                                                            }
                                                            CategoryDonutChart(
                                                                items = analytics.categoryBreakdown,
                                                                totalExpenseCents = analytics.totalExpenseCents
                                                            )
                                                        }
                                                    }
                                                }
                                            )

                                            // 5) 分类子预算 + 拿铁因子（大屏双列并排）
                                            AdaptiveTwoColumnRow(
                                                left = {
                                                    CategoryBudgetCard(
                                                        budgets = analytics.categoryBudgets,
                                                        onOpenManagement = { showCategoryBudgetSheet = true }
                                                    )
                                                },
                                                right = {
                                                    LatteFactorSectionCard(
                                                        latte = analytics.latteFactor,
                                                        totalExpenseCents = analytics.totalExpenseCents,
                                                        budgetLimitCents = analytics.budgetLimitCents,
                                                        daysInMonth = uiState.selectedMonth.lengthOfMonth()
                                                    )
                                                }
                                            )

                                            // 6) 大额异常消费卡
                                            if (analytics.anomalies.isNotEmpty()) {
                                                LargeExpensesCard(anomalies = analytics.anomalies)
                                            }
                                        }
                                    }
                                }

                                InsightMode.SEMESTER, InsightMode.YEAR -> {
                                    PeriodSummaryContent(
                                        mode = uiState.insightMode,
                                        year = uiState.periodYear,
                                        semester = uiState.periodSemester,
                                        analytics = uiState.periodAnalytics,
                                        isLoading = uiState.isLoadingPeriod,
                                        errorMessage = uiState.periodErrorMessage,
                                        report = uiState.periodReport,
                                        isGeneratingReport = uiState.isGeneratingPeriodReport,
                                        reportError = uiState.periodReportError,
                                        hasApiKey = uiState.periodAiHasApiKey,
                                        onPrevYear = viewModel::prevPeriodYear,
                                        onNextYear = viewModel::nextPeriodYear,
                                        onSelectSemester = viewModel::selectPeriodSemester,
                                        onRetry = viewModel::refreshPeriod,
                                        onGenerateReport = viewModel::generatePeriodReport,
                                        onShowSnackbar = onShowSnackbar
                                    )
                                }
                            }

                            // 为右下角 FAB 留出充足底部空间
                            Spacer(modifier = Modifier.height(88.dp))
                        }
                    }
                }
            }

            AddBillFab(
                expanded = fabExpanded,
                onClick = { showAddSheet = true },
                onQuickImport = onNavigateToBills,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = LedgerSpacing.s20, bottom = LedgerSpacing.s16)
            )
        }
    }

    if (showAddSheet) {
        AddEditBillSheet(
            existingBill = null,
            defaultExpenseCategory = uiState.defaultExpenseCategory,
            categories = uiState.categories,
            isSaving = uiState.isSavingBill,
            onDismiss = { showAddSheet = false },
            onCreateBill = { request ->
                viewModel.createBill(request) { showAddSheet = false }
            },
            onPatchBill = null,
            onDeleteBill = null,
            onCreateCategory = { direction, name, onCreated ->
                viewModel.createCustomCategory(direction, name, onCreated)
            },
            onDeleteCategory = { categoryId ->
                viewModel.deleteCustomCategory(categoryId)
            },
            onQuickParse = { text, onResult -> viewModel.quickParse(text, onResult) },
            onBatchCreate = { requests, onDone -> viewModel.createBillsBatch(requests, onDone) }
        )
    }

    if (showBudgetSheet) {
        val localizedMonth = formatLocalizedYearMonth(uiState.selectedMonth, LedgerTheme.languageTag)
        BudgetSettingSheet(
            monthLabel = localizedMonth,
            initialBudgetCents = uiState.analytics?.budgetLimitCents ?: 0,
            initialWarningPercent = uiState.budgetWarningPercent,
            isSaving = uiState.isSavingBudget,
            onDismiss = { showBudgetSheet = false },
            onSave = { limitCents, warningPercent ->
                viewModel.saveBudget(limitCents, warningPercent)
                showBudgetSheet = false
            }
        )
    }

    if (showCategoryBudgetSheet) {
        val localizedMonth = formatLocalizedYearMonth(uiState.selectedMonth, LedgerTheme.languageTag)
        CategoryBudgetSheet(
            monthLabel = localizedMonth,
            budgets = uiState.categoryBudgetOuts,
            expenseCategories = expenseCategories,
            isLoading = uiState.isLoadingCategoryBudgets,
            isSaving = uiState.isSavingCategoryBudget,
            onDismiss = { showCategoryBudgetSheet = false },
            onSave = { category, limitCents ->
                viewModel.saveCategoryBudget(category, limitCents)
            },
            onDelete = { budgetId ->
                viewModel.deleteCategoryBudget(budgetId)
            }
        )
    }

    if (showSavingsGoalsSheet) {
        SavingsGoalsSheet(
            viewModel = savingsGoalsViewModel,
            onDismiss = { showSavingsGoalsSheet = false },
            onShowSnackbar = onShowSnackbar
        )
    }
}

// ---------------- Hero 本月支出（画布直排，无卡片） ----------------

@Composable
private fun HeroSummarySection(
    analytics: MonthlyAnalyticsOut,
    isEmptyMonth: Boolean,
    hideAmounts: Boolean,
    onToggleHideAmounts: () -> Unit
) {
    val colors = LedgerTheme.colors
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.dashboard_monthly_expense),
                style = LedgerTheme.typography.bodySmall,
                color = colors.textSecondary,
                modifier = Modifier.weight(1f)
            )
            IconButton(
                onClick = onToggleHideAmounts,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = if (hideAmounts) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = stringResource(
                        if (hideAmounts) R.string.dashboard_show_amounts else R.string.dashboard_hide_amounts
                    ),
                    tint = colors.textTertiary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        HeroAmountText(
            cents = analytics.totalExpenseCents,
            primaryColor = if (isEmptyMonth) colors.textTertiary else colors.textPrimary,
            secondaryColor = if (isEmptyMonth) colors.textTertiary else colors.textSecondary
        )

        if (analytics.momExpenseDeltaRatio != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TrendBadge(deltaRatio = analytics.momExpenseDeltaRatio)
                Text(
                    text = stringResource(R.string.dashboard_vs_last_month),
                    style = LedgerTheme.typography.caption,
                    color = colors.textTertiary
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Row(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.dashboard_monthly_income),
                    style = LedgerTheme.typography.caption,
                    color = colors.textSecondary
                )
                FormattedAmountText(
                    cents = analytics.totalIncomeCents,
                    style = LedgerTheme.typography.statAmount,
                    color = colors.income,
                    showPlus = analytics.totalIncomeCents > 0
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.dashboard_net_balance),
                    style = LedgerTheme.typography.caption,
                    color = colors.textSecondary
                )
                FormattedAmountText(
                    cents = analytics.netBalanceCents,
                    style = LedgerTheme.typography.statAmount,
                    color = if (analytics.netBalanceCents < 0) colors.danger else colors.textPrimary
                )
            }
        }
    }
}

// ---------------- 预算卡（节奏轨 Pace Rail） ----------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BudgetPaceCard(
    analytics: MonthlyAnalyticsOut,
    selectedMonth: YearMonth,
    warningPercent: Int,
    onQuickSetBudget: (Int) -> Unit,
    onOpenBudgetSheet: () -> Unit
) {
    val colors = LedgerTheme.colors
    val isPrivate = LedgerTheme.isPrivacyMode
    val activeCurrency = LedgerTheme.currency
    val limitCents = analytics.budgetLimitCents
    val spentCents = analytics.totalExpenseCents

    if (limitCents <= 0) {
        val quickAmounts = remember(activeCurrency.code) {
            val base = activeCurrency.defaultBudgetCents
                .coerceAtMost(Int.MAX_VALUE.toLong() / 2L)
                .toInt()
                .coerceAtLeast(10_000)
            listOf(base, (base * 4) / 3, base * 2).distinct()
        }
        LedgerCardContent {
            Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.settings_monthly_budget),
                        style = LedgerTheme.typography.cardTitle,
                        color = colors.textPrimary
                    )
                    Text(
                        text = stringResource(R.string.dashboard_budget_setup_desc),
                        style = LedgerTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    quickAmounts.forEach { cents ->
                        FilterPill(
                            label = AmountFormatter.formatAbsolute(
                                cents = cents,
                                currency = activeCurrency,
                                omitZeroDecimals = true
                            ),
                            selected = false,
                            height = 36.dp,
                            onClick = { onQuickSetBudget(cents) }
                        )
                    }
                    FilterPill(
                        label = stringResource(R.string.ai_persona_custom),
                        selected = true,
                        height = 36.dp,
                        onClick = onOpenBudgetSheet
                    )
                }
            }
        }
        return
    }

    val spendRatio = spentCents.toFloat() / limitCents.toFloat()
    val threshold = (warningPercent.coerceIn(50, 99)) / 100f
    val isExceeded = spentCents > limitCents
    val isWarning = !isExceeded && spendRatio >= threshold
    val remainingCents = limitCents - spentCents

    val today = remember { LocalDate.now() }
    val currentYm = remember { YearMonth.from(today) }
    val daysInMonth = selectedMonth.lengthOfMonth()
    val isCurrentMonth = selectedMonth == currentYm
    val dayOfMonth = if (isCurrentMonth) today.dayOfMonth else daysInMonth
    val remainingDays = if (isCurrentMonth) (daysInMonth - dayOfMonth + 1).coerceAtLeast(1) else 0
    val timeRatio: Float? = if (isCurrentMonth) dayOfMonth.toFloat() / daysInMonth.toFloat() else null

    val railColor = when {
        isExceeded -> colors.danger
        isWarning -> colors.warningFill
        else -> colors.budgetOk
    }
    val cardBorder = if (isExceeded) colors.danger.copy(alpha = 0.40f) else colors.hairline

    LedgerCardContent(
        borderColor = cardBorder,
        onClick = onOpenBudgetSheet
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.dashboard_budget_card_title),
                    style = LedgerTheme.typography.cardTitle,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                FormattedAmountText(
                    cents = limitCents,
                    style = LedgerTheme.typography.statAmount,
                    color = colors.textSecondary,
                    omitZeroDecimals = true
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(
                        if (isExceeded) R.string.dashboard_budget_overspent
                        else R.string.dashboard_budget_remaining
                    ),
                    style = LedgerTheme.typography.bodySmall,
                    color = if (isExceeded) colors.danger else colors.textSecondary
                )
                FormattedAmountText(
                    cents = abs(remainingCents),
                    style = LedgerTheme.typography.cardAmount,
                    color = if (isExceeded) colors.danger else colors.textPrimary
                )
                if (isCurrentMonth && !isExceeded) {
                    val dailyAvailable = (remainingCents / remainingDays).coerceAtLeast(0)
                    val dailyStr = if (isPrivate) {
                        "${activeCurrency.symbol}${AmountFormatter.MASK}"
                    } else {
                        AmountFormatter.formatAbsolute(dailyAvailable, currency = activeCurrency)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(
                            text = "${stringResource(R.string.widget_daily_label)} $dailyStr",
                            style = LedgerTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = colors.textSecondary
                        )
                        Text(
                            text = stringResource(R.string.dashboard_days_left_fmt, remainingDays),
                            style = LedgerTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = colors.textSecondary
                        )
                    }
                }
            }

            BudgetPaceRail(
                spendRatio = spendRatio,
                timeRatio = timeRatio,
                warningThreshold = threshold,
                fillColor = railColor
            )

            // 节奏解读文案
            val paceTextAndColor: Pair<String, androidx.compose.ui.graphics.Color> = when {
                isExceeded -> {
                    val overStr = if (isPrivate) "${activeCurrency.symbol}${AmountFormatter.MASK}" else AmountFormatter.formatAbsolute(abs(remainingCents), currency = activeCurrency)
                    val msg = if (isCurrentMonth) {
                        stringResource(R.string.dashboard_pace_exceeded_days_fmt, overStr, remainingDays)
                    } else {
                        stringResource(R.string.dashboard_pace_exceeded_fmt, overStr)
                    }
                    msg to colors.danger
                }
                timeRatio != null && spendRatio <= timeRatio -> {
                    val savedCents = ((timeRatio - spendRatio) * limitCents).roundToInt().coerceAtLeast(0)
                    val savedStr = if (isPrivate) "${activeCurrency.symbol}${AmountFormatter.MASK}" else AmountFormatter.formatAbsolute(savedCents, currency = activeCurrency, omitZeroDecimals = true)
                    stringResource(R.string.dashboard_pace_ahead_fmt, savedStr) to colors.textSecondary
                }
                timeRatio != null -> {
                    val fasterDays = (((spendRatio - timeRatio) * daysInMonth).roundToInt()).coerceAtLeast(1)
                    val dailyCap = (remainingCents / remainingDays).coerceAtLeast(0)
                    val capStr = if (isPrivate) "${activeCurrency.symbol}${AmountFormatter.MASK}" else AmountFormatter.formatAbsolute(dailyCap, currency = activeCurrency, omitZeroDecimals = true)
                    stringResource(R.string.dashboard_pace_faster_fmt, fasterDays, capStr) to colors.warning
                }
                else -> {
                    stringResource(R.string.dashboard_pace_used_fmt, (spendRatio * 100f).roundToInt()) to colors.textSecondary
                }
            }
            Text(
                text = paceTextAndColor.first,
                style = LedgerTheme.typography.bodySmall,
                color = paceTextAndColor.second
            )

            if (isWarning) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = colors.warning,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.dashboard_pace_warning_fmt, warningPercent),
                        style = LedgerTheme.typography.bodySmall,
                        color = colors.warning
                    )
                }
            }
        }
    }
}

// ---------------- 月底预测卡（Spec 4.2.5） ----------------

@Composable
private fun ForecastSummaryCard(
    forecast: ForecastOut,
    budgetLimitCents: Int
) {
    val colors = LedgerTheme.colors
    val isPrivate = LedgerTheme.isPrivacyMode
    val activeCurrency = LedgerTheme.currency

    val (confLabel, confBg, confFg) = when (forecast.confidence) {
        "high" -> Triple(stringResource(R.string.dashboard_conf_high), colors.incomeContainer, colors.onIncomeContainer)
        "low" -> Triple(stringResource(R.string.dashboard_conf_low), colors.warningContainer, colors.onWarningContainer)
        else -> Triple(stringResource(R.string.dashboard_conf_med), colors.fieldFill, colors.textSecondary)
    }

    val rem = forecast.projectedRemainingCents
    val projExpStr = if (isPrivate) "${activeCurrency.symbol}${AmountFormatter.MASK}" else AmountFormatter.formatAbsolute(forecast.projectedExpenseCents, currency = activeCurrency, omitZeroDecimals = true)
    val absRemStr = if (isPrivate) "${activeCurrency.symbol}${AmountFormatter.MASK}" else AmountFormatter.formatAbsolute(abs(rem), currency = activeCurrency, omitZeroDecimals = true)

    val (headline, headlineColor) = when {
        budgetLimitCents <= 0 -> stringResource(R.string.dashboard_forecast_no_budget_fmt, projExpStr) to colors.textPrimary
        rem < 0 -> stringResource(R.string.dashboard_forecast_over_fmt, absRemStr) to colors.danger
        rem < budgetLimitCents * 0.1 -> stringResource(R.string.dashboard_forecast_remain_fmt, absRemStr) to colors.warning
        else -> stringResource(R.string.dashboard_forecast_remain_fmt, absRemStr) to colors.income
    }

    LedgerCardContent {
        Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.dashboard_forecast),
                    style = LedgerTheme.typography.cardTitle,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                LedgerBadge(text = confLabel, containerColor = confBg, contentColor = confFg)
            }

            Text(
                text = headline,
                style = LedgerTheme.typography.sectionTitle,
                color = headlineColor
            )

            Row(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.dashboard_projected_expense),
                        style = LedgerTheme.typography.caption,
                        color = colors.textSecondary
                    )
                    FormattedAmountText(
                        cents = forecast.projectedExpenseCents,
                        style = LedgerTheme.typography.statAmount,
                        color = colors.textPrimary,
                        omitZeroDecimals = true
                    )
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.dashboard_projected_remaining),
                        style = LedgerTheme.typography.caption,
                        color = colors.textSecondary
                    )
                    FormattedAmountText(
                        cents = rem,
                        style = LedgerTheme.typography.statAmount,
                        color = if (rem < 0) colors.danger else colors.textPrimary,
                        omitZeroDecimals = true
                    )
                }
            }

            if (forecast.note.isNotBlank()) {
                Text(
                    text = forecast.note,
                    style = LedgerTheme.typography.caption,
                    color = colors.textTertiary
                )
            }
        }
    }
}

// ---------------- 拿铁因子卡（Spec 4.2.8） ----------------

@Composable
private fun LatteFactorSectionCard(
    latte: LatteFactorOut,
    totalExpenseCents: Int,
    budgetLimitCents: Int,
    daysInMonth: Int
) {
    val colors = LedgerTheme.colors
    val isPrivate = LedgerTheme.isPrivacyMode
    val activeCurrency = LedgerTheme.currency
    val ratioPercent = if (totalExpenseCents > 0) {
        (latte.combinedCents.toFloat() / totalExpenseCents.toFloat() * 100f).roundToInt()
    } else {
        0
    }

    LedgerCardContent {
        Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.dashboard_latte_factor),
                    style = LedgerTheme.typography.cardTitle,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                if (ratioPercent >= 30 && latte.combinedCents > 0) {
                    LedgerBadge(
                        text = stringResource(R.string.dashboard_latte_high),
                        containerColor = colors.warningContainer,
                        contentColor = colors.onWarningContainer
                    )
                }
            }

            if (latte.combinedCents <= 0) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = colors.income,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = stringResource(R.string.dashboard_latte_none),
                        style = LedgerTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }
            } else {
                Text(
                    text = stringResource(R.string.dashboard_latte_share_fmt, ratioPercent),
                    style = LedgerTheme.typography.cardTitle.copy(fontFeatureSettings = "tnum"),
                    color = colors.textPrimary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)
                ) {
                    LatteInsetBlock(
                        category = "外卖",
                        cents = latte.takeoutCents,
                        count = latte.takeoutCount,
                        modifier = Modifier.weight(1f)
                    )
                    LatteInsetBlock(
                        category = "奶茶零食",
                        cents = latte.drinkSnackCents,
                        count = latte.drinkSnackCount,
                        modifier = Modifier.weight(1f)
                    )
                }

                val combinedStr = if (isPrivate) {
                    "${activeCurrency.symbol}${AmountFormatter.MASK}"
                } else {
                    AmountFormatter.formatAbsolute(latte.combinedCents, currency = activeCurrency)
                }
                val anchorNote = if (budgetLimitCents > 0 && daysInMonth > 0) {
                    val dailyBudget = budgetLimitCents.toFloat() / daysInMonth.toFloat()
                    val eqDays = (latte.combinedCents / dailyBudget).roundToInt().coerceAtLeast(1)
                    stringResource(R.string.dashboard_latte_eq_days_fmt, combinedStr, eqDays)
                } else {
                    stringResource(R.string.dashboard_latte_total_fmt, combinedStr)
                }
                Text(
                    text = anchorNote,
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            }
        }
    }
}

@Composable
private fun LatteInsetBlock(
    category: String,
    cents: Int,
    count: Int,
    modifier: Modifier = Modifier
) {
    val colors = LedgerTheme.colors
    val context = LocalContext.current
    LedgerCardInset(
        modifier = modifier,
        contentPadding = PaddingValues(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CategoryIcon(category = category, size = 28.dp, iconSize = 16.dp)
                Text(
                    text = CategoryLocalization.displayCategory(context, category),
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            FormattedAmountText(
                cents = cents,
                style = LedgerTheme.typography.statAmount,
                color = colors.textPrimary
            )
            Text(
                text = stringResource(R.string.dashboard_count_items_fmt, count),
                style = LedgerTheme.typography.caption,
                color = colors.textTertiary
            )
        }
    }
}

// ---------------- 大额异常消费卡（Spec 4.2.9：中性卡片） ----------------

@Composable
private fun LargeExpensesCard(anomalies: List<AnomalyItemOut>) {
    val colors = LedgerTheme.colors
    var expanded by remember { mutableStateOf(false) }
    val visible = if (expanded) anomalies else anomalies.take(3)

    LedgerCardContent(contentPadding = PaddingValues(vertical = LedgerSpacing.s20)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LedgerSpacing.s20),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.dashboard_anomalies),
                style = LedgerTheme.typography.cardTitle,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f)
            )
            LedgerBadge(text = stringResource(R.string.dashboard_count_items_fmt, anomalies.size))
        }

        Spacer(modifier = Modifier.height(LedgerSpacing.s12))

        visible.forEachIndexed { idx, item ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CategoryIcon(category = item.category)
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = item.merchant.ifBlank { item.itemDesc.ifBlank { item.category } },
                        style = LedgerTheme.typography.listTitle,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = item.occurredAt.take(10),
                            style = LedgerTheme.typography.caption,
                            color = colors.textSecondary
                        )
                        if (item.reason.isNotBlank()) {
                            Text(
                                text = item.reason,
                                style = LedgerTheme.typography.caption,
                                color = colors.warning,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                TransactionAmountText(cents = item.amountCents, direction = "expense")
            }
            if (idx < visible.lastIndex) {
                LedgerHairlineDivider(startIndent = 64.dp)
            }
        }

        if (anomalies.size > 3) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.material3.TextButton(onClick = { expanded = !expanded }) {
                    Text(
                        text = if (expanded) {
                            stringResource(R.string.dashboard_collapse)
                        } else {
                            stringResource(R.string.dashboard_view_all_fmt, anomalies.size)
                        },
                        style = LedgerTheme.typography.chip,
                        color = colors.brand
                    )
                }
            }
        }
    }
}

private fun formatOtherCurrenciesText(
    items: List<OtherCurrencyTotalOut>,
    hideAmounts: Boolean
): String = items.mapNotNull { item ->
    val spec = CurrencyCatalog.resolve(item.currency)
    val cents = if (item.expenseCents > 0L) item.expenseCents else item.incomeCents
    if (cents <= 0L) {
        null
    } else if (hideAmounts) {
        "${spec.symbol}${AmountFormatter.MASK}"
    } else {
        AmountFormatter.formatAbsolute(cents, currency = spec, omitZeroDecimals = true)
    }
}.joinToString(" · ")

// ---------------- 骨架屏（Spec 4.2.11） ----------------

@Composable
private fun DashboardSkeleton() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)
    ) {
        Spacer(modifier = Modifier.height(8.dp))
        SkeletonBox(modifier = Modifier.width(72.dp).height(14.dp))
        SkeletonBox(modifier = Modifier.width(180.dp).height(42.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            SkeletonBox(modifier = Modifier.width(96.dp).height(36.dp))
            SkeletonBox(modifier = Modifier.width(96.dp).height(36.dp))
        }
        SkeletonBox(modifier = Modifier.fillMaxWidth().height(180.dp), shape = com.campusledger.app.ui.theme.LedgerShapes.lg)
        SkeletonBox(modifier = Modifier.fillMaxWidth().height(220.dp), shape = com.campusledger.app.ui.theme.LedgerShapes.lg)
    }
}
