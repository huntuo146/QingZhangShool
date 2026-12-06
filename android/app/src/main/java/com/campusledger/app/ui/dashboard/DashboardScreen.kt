package com.campusledger.app.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campusledger.app.core.MoneyFormat
import com.campusledger.app.data.remote.dto.AnomalyItemOut
import com.campusledger.app.data.remote.dto.ForecastOut
import com.campusledger.app.data.remote.dto.LatteFactorOut
import com.campusledger.app.data.remote.dto.MonthlyAnalyticsOut
import com.campusledger.app.ui.bills.AddEditBillSheet
import kotlin.math.roundToInt

/**
 * 洞察首页：月份切换、收支概览、预算预警、结余预测、分类环图、每日趋势、
 * 拿铁因子与大额异常消费，右下角 FAB 直接记一笔。
 *
 * 外层用 `Box` 而非 `Scaffold`，避免与 `AppNavHost` 的 Scaffold 双重 insets。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    viewModel: DashboardViewModel,
    onNavigateToBills: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var showAddSheet by remember { mutableStateOf(false) }
    var showBudgetDialog by remember { mutableStateOf(false) }
    var budgetInput by remember { mutableStateOf("") }
    var budgetError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage
        if (!message.isNullOrBlank()) {
            onShowSnackbar(message)
            viewModel.consumeSnackbar()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        val analytics = uiState.analytics

        if (uiState.isLoading && analytics == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                MonthSwitcher(
                    monthLabel = uiState.monthLabel,
                    onPrev = viewModel::prevMonth,
                    onNext = viewModel::nextMonth,
                    onRefresh = viewModel::refresh
                )

                uiState.errorMessage?.let { message ->
                    ErrorCard(message = message, onRetry = viewModel::refresh)
                }

                if (analytics != null) {
                    val isEmptyMonth = analytics.totalExpenseCents == 0 && analytics.totalIncomeCents == 0
                    val isExceeded = analytics.budgetLimitCents > 0 &&
                        analytics.totalExpenseCents > analytics.budgetLimitCents
                    val openBudgetEditor = {
                        val current = analytics.budgetLimitCents
                        budgetInput = if (current > 0) {
                            MoneyFormat.formatCents(current, withSymbol = false)
                        } else {
                            ""
                        }
                        budgetError = null
                        showBudgetDialog = true
                    }

                    // 超支强提醒：只要本月已超总预算，顶部第一时间给出醒目警示
                    if (isExceeded) {
                        OverBudgetAlertCard(
                            overCents = (analytics.totalExpenseCents - analytics.budgetLimitCents).coerceAtLeast(0),
                            hideAmounts = uiState.hideAmounts,
                            onEditBudget = openBudgetEditor
                        )
                    }

                    if (isEmptyMonth) {
                        EmptyGuideCard(
                            isLoadingDemo = uiState.isLoadingDemo,
                            onLoadDemo = viewModel::loadDemoData,
                            onNavigateToBills = onNavigateToBills
                        )
                    }

                    OverviewCard(
                        analytics = analytics,
                        hideAmounts = uiState.hideAmounts,
                        onToggleHideAmounts = viewModel::toggleHideAmounts
                    )

                    BudgetCard(
                        analytics = analytics,
                        warningPercent = uiState.budgetWarningPercent,
                        hideAmounts = uiState.hideAmounts,
                        onEditBudget = openBudgetEditor
                    )

                    ForecastCard(
                        forecast = analytics.forecast,
                        hideAmounts = uiState.hideAmounts
                    )

                    SectionCard(title = "消费结构") {
                        CategoryDonutChart(
                            items = analytics.categoryBreakdown,
                            totalExpenseCents = analytics.totalExpenseCents
                        )
                    }

                    SectionCard(title = "每日支出趋势") {
                        DailyTrendChart(points = analytics.dailyTrend)
                    }

                    LatteFactorCard(
                        latteFactor = analytics.latteFactor,
                        totalExpenseCents = analytics.totalExpenseCents,
                        hideAmounts = uiState.hideAmounts
                    )

                    if (analytics.anomalies.isNotEmpty()) {
                        SectionCard(title = "大额异常消费") {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                analytics.anomalies.forEach { anomaly ->
                                    AnomalyRow(anomaly, hideAmounts = uiState.hideAmounts)
                                }
                            }
                        }
                    }
                }

                // 给 FAB 让位，避免遮挡最后一张卡片
                Spacer(modifier = Modifier.height(84.dp))
            }
        }

        ExtendedFloatingActionButton(
            onClick = { showAddSheet = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp),
            icon = {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = null
                )
            },
            text = { Text("记一笔") }
        )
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
            }
        )
    }

    if (showBudgetDialog) {
        AlertDialog(
            onDismissRequest = { showBudgetDialog = false },
            title = { Text("设置本月消费总预算") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "月份：${uiState.monthLabel}（超出后洞察页将醒目提醒注意消费）",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("1000", "1500", "2000", "2500", "3000").forEach { preset ->
                            AssistChip(
                                onClick = {
                                    budgetInput = preset
                                    budgetError = null
                                },
                                label = { Text("¥$preset") }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = budgetInput,
                        onValueChange = {
                            budgetInput = it
                            budgetError = null
                        },
                        label = { Text("总预算金额（元）") },
                        placeholder = { Text("例如：1500") },
                        singleLine = true,
                        isError = budgetError != null
                    )
                    budgetError?.let { message ->
                        Text(
                            text = message,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val cents = MoneyFormat.parseYuanToCents(budgetInput)
                        if (cents == null) {
                            budgetError = "请输入大于 0 的金额，最多两位小数"
                        } else {
                            viewModel.saveBudget(cents)
                            showBudgetDialog = false
                        }
                    }
                ) {
                    Text("保存")
                }
            },
            dismissButton = {
                TextButton(onClick = { showBudgetDialog = false }) {
                    Text("取消")
                }
            }
        )
    }
}

// ---------------- 组件 ----------------

@Composable
private fun MonthSwitcher(
    monthLabel: String,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onRefresh: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onPrev) {
            Icon(imageVector = Icons.Filled.ChevronLeft, contentDescription = "上月")
        }
        Text(
            text = monthLabel,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onRefresh) {
            Icon(imageVector = Icons.Filled.Refresh, contentDescription = "刷新")
        }
        IconButton(onClick = onNext) {
            Icon(imageVector = Icons.Filled.ChevronRight, contentDescription = "下月")
        }
    }
}

@Composable
private fun ErrorCard(message: String, onRetry: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            TextButton(onClick = onRetry) {
                Text("重试")
            }
        }
    }
}

@Composable
private fun EmptyGuideCard(
    isLoadingDemo: Boolean,
    onLoadDemo: () -> Unit,
    onNavigateToBills: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "本月还没有记账数据",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Text(
                text = "先导入微信 / 支付宝账单，或者一键载入一套模拟大学生数据，马上看到洞察效果。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Button(
                onClick = onLoadDemo,
                enabled = !isLoadingDemo,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (isLoadingDemo) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(if (isLoadingDemo) "载入中…" else "一键载入模拟大学生数据")
            }
            OutlinedButton(
                onClick = onNavigateToBills,
                enabled = !isLoadingDemo,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("去导入微信 / 支付宝账单")
            }
        }
    }
}

private fun displayMoney(cents: Int, hideAmounts: Boolean): String =
    if (hideAmounts) "¥****" else MoneyFormat.formatCents(cents)

@Composable
private fun OverBudgetAlertCard(
    overCents: Int,
    hideAmounts: Boolean,
    onEditBudget: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "本月预算已超出，请注意消费！",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                Text(
                    text = "当前已超支 ${displayMoney(overCents, hideAmounts)}，建议适当放缓本月支出节奏。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            TextButton(onClick = onEditBudget) {
                Text("调整", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun OverviewCard(
    analytics: MonthlyAnalyticsOut,
    hideAmounts: Boolean,
    onToggleHideAmounts: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "本月支出",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                analytics.momExpenseDeltaRatio?.let { ratio ->
                    val percent = (ratio * 100).roundToInt()
                    val text = if (percent > 0) "较上月 +$percent%" else "较上月 $percent%"
                    val color = if (percent > 0) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = color.copy(alpha = 0.12f),
                        contentColor = color
                    ) {
                        Text(
                            text = text,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                IconButton(onClick = onToggleHideAmounts) {
                    Icon(
                        imageVector = if (hideAmounts) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = if (hideAmounts) "显示金额" else "隐藏金额",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Text(
                text = displayMoney(analytics.totalExpenseCents, hideAmounts),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column {
                    Text(
                        text = "本月收入",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = displayMoney(analytics.totalIncomeCents, hideAmounts),
                        style = MaterialTheme.typography.titleSmall
                    )
                }
                Column {
                    Text(
                        text = "本月结余",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = displayMoney(analytics.netBalanceCents, hideAmounts),
                        style = MaterialTheme.typography.titleSmall
                    )
                }
            }
        }
    }
}

@Composable
private fun BudgetCard(
    analytics: MonthlyAnalyticsOut,
    warningPercent: Int,
    hideAmounts: Boolean,
    onEditBudget: () -> Unit
) {
    val hasBudget = analytics.budgetLimitCents > 0
    val usedRatio = if (hasBudget) {
        (analytics.totalExpenseCents.toDouble() / analytics.budgetLimitCents.toDouble())
            .coerceIn(0.0, 1.0)
            .toFloat()
    } else {
        0f
    }
    val percent = if (hasBudget) {
        (analytics.totalExpenseCents.toDouble() / analytics.budgetLimitCents.toDouble() * 100.0)
            .coerceAtLeast(0.0)
            .roundToInt()
    } else {
        0
    }
    val remainingCents = analytics.budgetLimitCents - analytics.totalExpenseCents
    val effectiveStatus = when {
        !hasBudget -> "unset"
        analytics.totalExpenseCents > analytics.budgetLimitCents -> "exceeded"
        percent >= warningPercent -> "warning"
        else -> "normal"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "本月消费总预算",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onEditBudget) {
                    Text(if (hasBudget) "修改预算" else "设置预算")
                }
            }

            if (!hasBudget) {
                Text(
                    text = "还没有设置本月总预算，设定后可在超支时第一时间提醒你控制消费。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = onEditBudget,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("立即设置本月总预算")
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "本月总预算",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = displayMoney(analytics.budgetLimitCents, hideAmounts),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "已消费",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = displayMoney(analytics.totalExpenseCents, hideAmounts),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = if (remainingCents >= 0) "剩余可用" else "已超出",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (remainingCents >= 0) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.error
                            }
                        )
                        Text(
                            text = displayMoney(kotlin.math.abs(remainingCents), hideAmounts),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (remainingCents >= 0) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.error
                            }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "预算使用进度（预警线 $warningPercent%）",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "$percent%",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = progressColor(effectiveStatus)
                    )
                }

                LinearProgressIndicator(
                    progress = { usedRatio },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp),
                    color = progressColor(effectiveStatus),
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )

                when (effectiveStatus) {
                    "warning" -> WarningBanner(
                        text = "本月预算已用 $percent%，已进入你设定的 $warningPercent% 预警区间，请注意控制消费。",
                        isExceeded = false
                    )

                    "exceeded" -> WarningBanner(
                        text = "本月预算已超出 ${displayMoney(kotlin.math.abs(remainingCents), hideAmounts)}，请注意消费！",
                        isExceeded = true
                    )

                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun WarningBanner(text: String, isExceeded: Boolean) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = if (isExceeded) {
            MaterialTheme.colorScheme.errorContainer
        } else {
            MaterialTheme.colorScheme.tertiaryContainer
        },
        contentColor = if (isExceeded) {
            MaterialTheme.colorScheme.onErrorContainer
        } else {
            MaterialTheme.colorScheme.onTertiaryContainer
        }
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        )
    }
}

@Composable
private fun progressColor(status: String) = when (status) {
    "exceeded" -> MaterialTheme.colorScheme.error
    "warning" -> MaterialTheme.colorScheme.tertiary
    else -> MaterialTheme.colorScheme.primary
}

@Composable
private fun ForecastCard(forecast: ForecastOut, hideAmounts: Boolean) {
    val confidenceLabel = when (forecast.confidence) {
        "high" -> "高置信度"
        "medium" -> "中置信度"
        "low" -> "低置信度"
        else -> "参考预测"
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "月底结余预测",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = confidenceLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                Column {
                    Text(
                        text = "预计总支出",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = displayMoney(forecast.projectedExpenseCents, hideAmounts),
                        style = MaterialTheme.typography.titleSmall
                    )
                }
                Column {
                    Text(
                        text = "预计月底剩余",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = displayMoney(forecast.projectedRemainingCents, hideAmounts),
                        style = MaterialTheme.typography.titleSmall
                    )
                }
            }
            if (forecast.note.isNotBlank()) {
                Text(
                    text = forecast.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun LatteFactorCard(
    latteFactor: LatteFactorOut,
    totalExpenseCents: Int,
    hideAmounts: Boolean
) {
    val ratioPercent = if (totalExpenseCents > 0) {
        (latteFactor.combinedCents.toFloat() / totalExpenseCents.toFloat() * 100f).roundToInt()
    } else {
        0
    }

    SectionCard(title = "拿铁因子") {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LatticeRow(
                label = "外卖",
                detail = "${latteFactor.takeoutCount} 笔",
                amount = displayMoney(latteFactor.takeoutCents, hideAmounts)
            )
            LatticeRow(
                label = "奶茶 / 零食",
                detail = "${latteFactor.drinkSnackCount} 笔",
                amount = displayMoney(latteFactor.drinkSnackCents, hideAmounts)
            )
            LatticeRow(
                label = "合计",
                detail = "占本月支出 $ratioPercent%",
                amount = displayMoney(latteFactor.combinedCents, hideAmounts)
            )
        }
    }
}

@Composable
private fun LatticeRow(label: String, detail: String, amount: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = detail,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = amount,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun AnomalyRow(anomaly: AnomalyItemOut, hideAmounts: Boolean) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (anomaly.merchant.isNotBlank()) {
                    "${anomaly.merchant} · ${anomaly.itemDesc}"
                } else {
                    anomaly.itemDesc
                },
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = "${anomaly.category} · ${anomaly.occurredAt.take(10)} · ${anomaly.reason}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            text = displayMoney(anomaly.amountCents, hideAmounts),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.error
        )
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            content()
        }
    }
}
