package com.campusledger.app.ui.planning

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campusledger.app.R
import com.campusledger.app.core.AmountFormatter
import com.campusledger.app.core.MoneyFormat
import com.campusledger.app.data.remote.dto.SavingsGoalOut
import com.campusledger.app.ui.components.BannerTone
import com.campusledger.app.ui.components.FilterPill
import com.campusledger.app.ui.components.FormattedAmountText
import com.campusledger.app.ui.components.LedgerBadge
import com.campusledger.app.ui.components.LedgerBanner
import com.campusledger.app.ui.components.LedgerCardContent
import com.campusledger.app.ui.components.LedgerEmptyState
import com.campusledger.app.ui.components.LedgerOutlineButton
import com.campusledger.app.ui.components.LedgerPrimaryButton
import com.campusledger.app.ui.components.LedgerProgressBar
import com.campusledger.app.ui.components.LedgerSecondaryButton
import com.campusledger.app.ui.components.LedgerTextField
import com.campusledger.app.ui.components.SkeletonBox
import com.campusledger.app.ui.theme.LedgerShapes
import com.campusledger.app.ui.theme.LedgerSpacing
import com.campusledger.app.ui.theme.LedgerTheme
import java.time.LocalDate

/**
 * 洞察页月度模式下的轻量「攒钱心愿单」入口卡片：
 * 展示进行中心愿数量与最近一条心愿进度（金额遵循隐私遮挡），点击展开 [SavingsGoalsSheet]。
 */
@Composable
fun SavingsGoalsEntryCard(
    goals: List<SavingsGoalOut>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LedgerTheme.colors
    val activeCount = goals.count { !it.isCompleted }
    val latestGoal = goals
        .filter { !it.isCompleted }
        .maxByOrNull { it.updatedAt.ifBlank { it.createdAt } }
        ?: goals.firstOrNull()

    LedgerCardContent(
        modifier = modifier,
        onClick = onClick,
        contentPadding = PaddingValues(LedgerSpacing.s16)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(colors.brandContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AccountBalanceWallet,
                    contentDescription = null,
                    tint = colors.brand,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.dashboard_savings_goals),
                        style = LedgerTheme.typography.cardTitle,
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    if (activeCount > 0) {
                        LedgerBadge(
                            text = stringResource(R.string.dashboard_savings_active_fmt, activeCount),
                            containerColor = colors.brandContainer,
                            contentColor = colors.onBrandContainer
                        )
                    }
                }
                if (latestGoal == null) {
                    Text(
                        text = stringResource(R.string.dashboard_savings_empty),
                        style = LedgerTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    val percent = PlanningFormatters.goalProgressPercent(
                        savedCents = latestGoal.savedCents,
                        targetCents = latestGoal.targetCents
                    )
                    Text(
                        text = "${latestGoal.name.ifBlank { stringResource(R.string.dashboard_savings_goals) }} · $percent%",
                        style = LedgerTheme.typography.bodySmall,
                        color = colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.dashboard_savings_saved_label),
                            style = LedgerTheme.typography.caption,
                            color = colors.textTertiary
                        )
                        FormattedAmountText(
                            cents = PlanningFormatters.toIntCents(latestGoal.savedCents),
                            style = LedgerTheme.typography.caption,
                            color = colors.textSecondary,
                            omitZeroDecimals = true
                        )
                        Text(
                            text = "/",
                            style = LedgerTheme.typography.caption,
                            color = colors.textTertiary
                        )
                        FormattedAmountText(
                            cents = PlanningFormatters.toIntCents(latestGoal.targetCents),
                            style = LedgerTheme.typography.caption,
                            color = colors.textSecondary,
                            omitZeroDecimals = true
                        )
                        Text(
                            text = " · ${PlanningFormatters.goalEtaText(latestGoal.isCompleted, latestGoal.estimatedDaysToReach)}",
                            style = LedgerTheme.typography.caption,
                            color = colors.textTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    LedgerProgressBar(
                        progress = PlanningFormatters.goalProgressRatio(
                            savedCents = latestGoal.savedCents,
                            targetCents = latestGoal.targetCents
                        ),
                        color = if (latestGoal.isCompleted) colors.income else colors.brand,
                        height = 6.dp
                    )
                }
            }
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = stringResource(R.string.goals_open_desc),
                tint = colors.textTertiary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

private data class GoalContributeTarget(
    val goal: SavingsGoalOut,
    val isDeposit: Boolean
)

/**
 * 攒钱心愿单完整弹层（Wave 2A 功能 #8）：
 * - 心愿卡片：名称、已存 / 目标（隐私遮挡）、进度条与百分比、截止日期、预计达成徽章、备注
 * - 每条心愿支持 + 存入 / - 取出（快捷金额芯片）、编辑与删除（二次确认）
 * - 新建 / 编辑表单：名称、目标金额、初始已存（仅新建）、截止日期、备注
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SavingsGoalsSheet(
    viewModel: SavingsGoalsViewModel,
    onDismiss: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LedgerTheme.colors
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var creatingGoal by remember { mutableStateOf(false) }
    var editingGoal by remember { mutableStateOf<SavingsGoalOut?>(null) }
    var deletingGoal by remember { mutableStateOf<SavingsGoalOut?>(null) }
    var contributeTarget by remember { mutableStateOf<GoalContributeTarget?>(null) }

    LaunchedEffect(Unit) {
        viewModel.refresh()
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage
        if (!message.isNullOrBlank()) {
            onShowSnackbar(message)
            viewModel.consumeSnackbar()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.sheet,
        shape = LedgerShapes.sheetTop,
        scrimColor = colors.scrim,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = LedgerSpacing.s20)
                .padding(bottom = LedgerSpacing.s24),
            verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.dashboard_savings_goals),
                    style = LedgerTheme.typography.barTitle,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { creatingGoal = true }) {
                    Text(
                        text = stringResource(R.string.goals_new_btn),
                        style = LedgerTheme.typography.chip,
                        color = colors.brand
                    )
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.common_close),
                        tint = colors.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            uiState.errorMessage?.let { message ->
                LedgerBanner(
                    title = message,
                    tone = BannerTone.Danger,
                    actionLabel = stringResource(R.string.retry),
                    onAction = viewModel::refresh
                )
            }

            when {
                uiState.isLoading && uiState.goals.isEmpty() -> {
                    Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)) {
                        repeat(3) {
                            SkeletonBox(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(132.dp),
                                shape = LedgerShapes.lg
                            )
                        }
                    }
                }

                uiState.goals.isEmpty() -> {
                    LedgerEmptyState(
                        icon = Icons.Rounded.AccountBalanceWallet,
                        title = stringResource(R.string.goals_empty_title),
                        subtitle = stringResource(R.string.goals_empty_sub),
                        primaryActionText = stringResource(R.string.goals_new_btn),
                        onPrimaryAction = { creatingGoal = true }
                    )
                }

                else -> {
                    val activeGoals = uiState.goals.filter { !it.isCompleted }
                    val completedGoals = uiState.goals.filter { it.isCompleted }
                    Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)) {
                        if (activeGoals.isNotEmpty()) {
                            GoalGroupHeader(text = stringResource(R.string.goals_group_active_fmt, activeGoals.size))
                            activeGoals.forEach { goal ->
                                GoalCard(
                                    goal = goal,
                                    onDeposit = {
                                        contributeTarget = GoalContributeTarget(goal, isDeposit = true)
                                    },
                                    onWithdraw = {
                                        contributeTarget = GoalContributeTarget(goal, isDeposit = false)
                                    },
                                    onEdit = { editingGoal = goal },
                                    onDelete = { deletingGoal = goal }
                                )
                            }
                        }
                        if (completedGoals.isNotEmpty()) {
                            GoalGroupHeader(text = stringResource(R.string.goals_group_done_fmt, completedGoals.size))
                            completedGoals.forEach { goal ->
                                GoalCard(
                                    goal = goal,
                                    onDeposit = {
                                        contributeTarget = GoalContributeTarget(goal, isDeposit = true)
                                    },
                                    onWithdraw = {
                                        contributeTarget = GoalContributeTarget(goal, isDeposit = false)
                                    },
                                    onEdit = { editingGoal = goal },
                                    onDelete = { deletingGoal = goal }
                                )
                            }
                        }
                    }
                }
            }

            LedgerPrimaryButton(
                text = stringResource(R.string.goals_new_btn),
                onClick = { creatingGoal = true },
                height = 48.dp,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    val editing = editingGoal
    if (creatingGoal || editing != null) {
        GoalFormDialog(
            initial = editing,
            isSaving = uiState.isSaving,
            onDismiss = {
                creatingGoal = false
                editingGoal = null
            },
            onSubmit = { name, targetCents, savedCents, deadlineDate, note ->
                if (editing == null) {
                    viewModel.createGoal(
                        name = name,
                        targetCents = targetCents,
                        savedCents = savedCents,
                        deadlineDate = deadlineDate,
                        note = note
                    ) { creatingGoal = false }
                } else {
                    viewModel.updateGoal(
                        goalId = editing.id,
                        name = name,
                        targetCents = targetCents,
                        deadlineDate = deadlineDate,
                        note = note
                    ) { editingGoal = null }
                }
            }
        )
    }

    contributeTarget?.let { target ->
        ContributeDialog(
            target = target,
            isSaving = uiState.isSaving,
            onDismiss = { contributeTarget = null },
            onConfirm = { deltaCents ->
                viewModel.contribute(target.goal.id, deltaCents) {
                    contributeTarget = null
                }
            }
        )
    }

    deletingGoal?.let { goal ->
        AlertDialog(
            onDismissRequest = { if (!uiState.isSaving) deletingGoal = null },
            containerColor = colors.sheet,
            shape = LedgerShapes.dialog,
            title = {
                Text(
                    text = stringResource(R.string.goals_delete_title),
                    style = LedgerTheme.typography.barTitle,
                    color = colors.textPrimary
                )
            },
            text = {
                Text(
                    text = stringResource(
                        R.string.goals_delete_body_fmt,
                        goal.name.ifBlank { stringResource(R.string.goals_unnamed) }
                    ),
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !uiState.isSaving,
                    onClick = {
                        viewModel.deleteGoal(goal.id) { deletingGoal = null }
                    }
                ) {
                    Text(
                        text = stringResource(R.string.common_delete),
                        style = LedgerTheme.typography.label,
                        color = if (uiState.isSaving) colors.textDisabled else colors.danger
                    )
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !uiState.isSaving,
                    onClick = { deletingGoal = null }
                ) {
                    Text(
                        text = stringResource(R.string.common_cancel),
                        style = LedgerTheme.typography.body,
                        color = colors.textSecondary
                    )
                }
            }
        )
    }
}

@Composable
private fun GoalGroupHeader(text: String) {
    Text(
        text = text,
        style = LedgerTheme.typography.groupHeader,
        color = LedgerTheme.colors.textSecondary
    )
}

@Composable
private fun GoalCard(
    goal: SavingsGoalOut,
    onDeposit: () -> Unit,
    onWithdraw: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = LedgerTheme.colors
    val ratio = PlanningFormatters.goalProgressRatio(goal.savedCents, goal.targetCents)
    val percent = PlanningFormatters.goalProgressPercent(goal.savedCents, goal.targetCents)
    val isDone = goal.isCompleted
    val accent = if (isDone) colors.income else colors.brand

    LedgerCardContent(contentPadding = PaddingValues(LedgerSpacing.s16)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = goal.name.ifBlank { stringResource(R.string.goals_unnamed) },
                        style = LedgerTheme.typography.cardTitle,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!goal.deadlineDate.isNullOrBlank()) {
                        Text(
                            text = stringResource(R.string.goals_deadline_fmt, goal.deadlineDate),
                            style = LedgerTheme.typography.caption,
                            color = colors.textTertiary
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                LedgerBadge(
                    text = PlanningFormatters.goalEtaText(isDone, goal.estimatedDaysToReach),
                    containerColor = if (isDone) colors.incomeContainer else colors.fieldFill,
                    contentColor = if (isDone) colors.onIncomeContainer else colors.textSecondary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                FormattedAmountText(
                    cents = PlanningFormatters.toIntCents(goal.savedCents),
                    style = LedgerTheme.typography.statAmount,
                    color = colors.textPrimary,
                    omitZeroDecimals = true
                )
                Text(
                    text = "/",
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textTertiary
                )
                FormattedAmountText(
                    cents = PlanningFormatters.toIntCents(goal.targetCents),
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    omitZeroDecimals = true
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "$percent%",
                    style = LedgerTheme.typography.statAmount.copy(fontFeatureSettings = "tnum"),
                    color = accent
                )
            }

            LedgerProgressBar(
                progress = ratio,
                color = accent,
                height = 8.dp
            )

            if (goal.note.isNotBlank()) {
                Text(
                    text = goal.note,
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LedgerSecondaryButton(
                    text = stringResource(R.string.goals_deposit_btn),
                    onClick = onDeposit,
                    height = 38.dp,
                    modifier = Modifier.weight(1f)
                )
                LedgerSecondaryButton(
                    text = stringResource(R.string.goals_withdraw_btn),
                    onClick = onWithdraw,
                    height = 38.dp,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LedgerOutlineButton(
                    text = stringResource(R.string.common_edit),
                    onClick = onEdit,
                    height = 38.dp,
                    modifier = Modifier.weight(1f)
                )
                LedgerOutlineButton(
                    text = stringResource(R.string.common_delete),
                    onClick = onDelete,
                    height = 38.dp,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ContributeDialog(
    target: GoalContributeTarget,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (deltaCents: Long) -> Unit
) {
    val colors = LedgerTheme.colors
    val context = LocalContext.current
    val activeCurrency = LedgerTheme.currency
    val actionLabel = stringResource(
        if (target.isDeposit) R.string.goals_action_deposit else R.string.goals_action_withdraw
    )
    var amountText by remember(target.goal.id, target.isDeposit) { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        containerColor = colors.sheet,
        shape = LedgerShapes.dialog,
        title = {
            Text(
                text = "$actionLabel · ${target.goal.name.ifBlank { stringResource(R.string.goals_unnamed) }}",
                style = LedgerTheme.typography.barTitle,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.goals_current_saved),
                        style = LedgerTheme.typography.caption,
                        color = colors.textSecondary
                    )
                    FormattedAmountText(
                        cents = PlanningFormatters.toIntCents(target.goal.savedCents),
                        style = LedgerTheme.typography.caption,
                        color = colors.textPrimary,
                        omitZeroDecimals = true
                    )
                }
                LedgerTextField(
                    value = amountText,
                    onValueChange = { raw ->
                        amountText = raw.filter { it.isDigit() || it == '.' }.take(10)
                        errorText = null
                    },
                    label = "${stringResource(R.string.goals_action_amount_fmt, actionLabel)} (${activeCurrency.code})",
                    placeholder = stringResource(R.string.goals_amount_hint),
                    errorText = errorText,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (activeCurrency.isZeroDecimal) KeyboardType.Number else KeyboardType.Decimal
                    )
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val sym = activeCurrency.symbol.trim()
                    listOf("50", "100", "500").forEach { raw ->
                        FilterPill(
                            label = "+$sym$raw",
                            selected = amountText == raw,
                            height = 32.dp,
                            onClick = {
                                amountText = raw
                                errorText = null
                            }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isSaving,
                onClick = {
                    val cents = MoneyFormat.parseAmountToIntCents(amountText, activeCurrency)
                    if (cents == null || cents <= 0) {
                        errorText = context.getString(R.string.bill_err_invalid_amount)
                    } else {
                        errorText = null
                        onConfirm(if (target.isDeposit) cents.toLong() else -cents.toLong())
                    }
                }
            ) {
                Text(
                    text = actionLabel,
                    style = LedgerTheme.typography.label,
                    color = if (isSaving) colors.textDisabled else colors.brand
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text(
                    text = stringResource(R.string.common_cancel),
                    style = LedgerTheme.typography.body,
                    color = colors.textSecondary
                )
            }
        }
    )
}

@Composable
private fun GoalFormDialog(
    initial: SavingsGoalOut?,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (
        name: String,
        targetCents: Long,
        savedCents: Long,
        deadlineDate: String?,
        note: String
    ) -> Unit
) {
    val colors = LedgerTheme.colors
    val context = LocalContext.current
    val activeCurrency = LedgerTheme.currency
    val isEdit = initial != null

    var name by remember(initial?.id) { mutableStateOf(initial?.name.orEmpty()) }
    var targetText by remember(initial?.id) {
        mutableStateOf(
            initial?.targetCents
                ?.takeIf { it > 0L }
                ?.let {
                    AmountFormatter.formatAbsolute(
                        PlanningFormatters.toIntCents(it),
                        withSymbol = false,
                        omitZeroDecimals = true,
                        currency = activeCurrency
                    ).replace(",", "")
                }
                .orEmpty()
        )
    }
    var savedText by remember(initial?.id) { mutableStateOf("") }
    var deadlineText by remember(initial?.id) { mutableStateOf(initial?.deadlineDate.orEmpty()) }
    var noteText by remember(initial?.id) { mutableStateOf(initial?.note.orEmpty()) }

    var nameError by remember { mutableStateOf<String?>(null) }
    var targetError by remember { mutableStateOf<String?>(null) }
    var savedError by remember { mutableStateOf<String?>(null) }
    var deadlineError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        containerColor = colors.sheet,
        shape = LedgerShapes.dialog,
        title = {
            Text(
                text = stringResource(if (isEdit) R.string.goals_edit_title else R.string.goals_new_btn),
                style = LedgerTheme.typography.barTitle,
                color = colors.textPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LedgerTextField(
                    value = name,
                    onValueChange = { raw ->
                        if (raw.length <= 64) {
                            name = raw
                            nameError = null
                        }
                    },
                    label = stringResource(R.string.goals_name_label),
                    placeholder = stringResource(R.string.goals_name_hint),
                    errorText = nameError
                )
                LedgerTextField(
                    value = targetText,
                    onValueChange = { raw ->
                        targetText = raw.filter { it.isDigit() || it == '.' }.take(10)
                        targetError = null
                    },
                    label = "${stringResource(R.string.goals_target_label)} (${activeCurrency.code})",
                    placeholder = stringResource(R.string.goals_target_hint),
                    errorText = targetError,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (activeCurrency.isZeroDecimal) KeyboardType.Number else KeyboardType.Decimal
                    )
                )
                if (!isEdit) {
                    LedgerTextField(
                        value = savedText,
                        onValueChange = { raw ->
                            savedText = raw.filter { it.isDigit() || it == '.' }.take(10)
                            savedError = null
                        },
                        label = stringResource(R.string.goals_init_saved_label),
                        placeholder = stringResource(R.string.goals_init_saved_hint),
                        errorText = savedError,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = if (activeCurrency.isZeroDecimal) KeyboardType.Number else KeyboardType.Decimal
                        )
                    )
                }
                LedgerTextField(
                    value = deadlineText,
                    onValueChange = { raw ->
                        deadlineText = raw.filter { it.isDigit() || it == '-' }.take(10)
                        deadlineError = null
                    },
                    label = stringResource(R.string.goals_deadline_label),
                    placeholder = "YYYY-MM-DD",
                    errorText = deadlineError,
                    helperText = stringResource(
                        if (isEdit) R.string.goals_deadline_helper_edit else R.string.goals_deadline_helper_new
                    )
                )
                LedgerTextField(
                    value = noteText,
                    onValueChange = { raw ->
                        if (raw.length <= 256) noteText = raw
                    },
                    label = stringResource(R.string.goals_note_label),
                    placeholder = stringResource(R.string.goals_note_hint),
                    singleLine = false,
                    minLines = 2,
                    maxLines = 4
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isSaving,
                onClick = {
                    val trimmedName = name.trim()
                    val targetCents = MoneyFormat.parseAmountToIntCents(targetText, activeCurrency)
                    val parsedSaved = if (savedText.isBlank()) {
                        0L
                    } else {
                        MoneyFormat.parseAmountToIntCents(savedText, activeCurrency)?.toLong()
                    }
                    val deadlineRaw = deadlineText.trim()
                    val deadlineValid = deadlineRaw.isEmpty() ||
                        runCatching { LocalDate.parse(deadlineRaw) }.isSuccess

                    nameError = if (trimmedName.isEmpty()) context.getString(R.string.goals_err_name_empty) else null
                    targetError = if (targetCents == null || targetCents <= 0) {
                        context.getString(R.string.goals_err_target_invalid)
                    } else {
                        null
                    }
                    savedError = if (!isEdit && savedText.isNotBlank() && parsedSaved == null) {
                        context.getString(R.string.goals_err_init_invalid)
                    } else {
                        null
                    }
                    deadlineError = if (deadlineValid) null else context.getString(R.string.bill_err_date_format)

                    if (nameError != null || targetError != null || savedError != null ||
                        !deadlineValid || targetCents == null || targetCents <= 0
                    ) {
                        return@TextButton
                    }
                    onSubmit(
                        trimmedName,
                        targetCents.toLong(),
                        parsedSaved ?: 0L,
                        deadlineRaw.takeIf { it.isNotEmpty() },
                        noteText.trim()
                    )
                }
            ) {
                Text(
                    text = stringResource(if (isEdit) R.string.common_save else R.string.common_create),
                    style = LedgerTheme.typography.label,
                    color = if (isSaving) colors.textDisabled else colors.brand
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text(
                    text = stringResource(R.string.common_cancel),
                    style = LedgerTheme.typography.body,
                    color = colors.textSecondary
                )
            }
        }
    )
}
