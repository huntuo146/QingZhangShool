package com.campusledger.app.ui.planning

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ReceiptLong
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campusledger.app.R
import com.campusledger.app.core.AmountFormatter
import com.campusledger.app.core.CategoryLocalization
import com.campusledger.app.core.MoneyFormat
import com.campusledger.app.data.remote.dto.RecurringRuleOut
import com.campusledger.app.ui.components.BannerTone
import com.campusledger.app.ui.components.FilterPill
import com.campusledger.app.ui.components.LedgerBadge
import com.campusledger.app.ui.components.LedgerBanner
import com.campusledger.app.ui.components.LedgerCardContent
import com.campusledger.app.ui.components.LedgerEmptyState
import com.campusledger.app.ui.components.LedgerOutlineButton
import com.campusledger.app.ui.components.LedgerPrimaryButton
import com.campusledger.app.ui.components.LedgerSecondaryButton
import com.campusledger.app.ui.components.LedgerSwitch
import com.campusledger.app.ui.components.LedgerTextField
import com.campusledger.app.ui.components.SegmentedControl
import com.campusledger.app.ui.components.SkeletonBox
import com.campusledger.app.ui.components.TransactionAmountText
import com.campusledger.app.ui.theme.LedgerShapes
import com.campusledger.app.ui.theme.LedgerSpacing
import com.campusledger.app.ui.theme.LedgerTheme
import java.time.LocalDate

private val EXPENSE_CATEGORY_OPTIONS = listOf(
    "餐饮", "交通", "购物", "学习", "娱乐", "生活缴费", "房租", "通讯", "其他支出"
)

private val INCOME_CATEGORY_OPTIONS = listOf(
    "生活费", "兼职", "奖学金", "补贴", "红包", "其他收入"
)

/**
 * 周期账单 / 固定收支模板完整弹层（Wave 2B 功能 #5）：
 * - 顶部到期提醒条：有到期规则时展示「有 N 条固定账单已到期」+ 一键补记
 * - 规则卡片：方向 / 金额、商家 / 品名、分类、周期频率描述、下次执行日、启用开关、立即记一笔、编辑与删除
 * - 新建 / 编辑表单：收支方向、金额、分类芯片、商家 / 品名、备注、按月 / 按周与周期日、下次执行日
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun RecurringBillsSheet(
    viewModel: RecurringBillsViewModel,
    onDismiss: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LedgerTheme.colors
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var creatingRule by remember { mutableStateOf(false) }
    var editingRule by remember { mutableStateOf<RecurringRuleOut?>(null) }
    var deletingRule by remember { mutableStateOf<RecurringRuleOut?>(null) }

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
                    text = stringResource(R.string.settings_recurring_row),
                    style = LedgerTheme.typography.barTitle,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { creatingRule = true }) {
                    Text(
                        text = stringResource(R.string.recurring_new_rule_short),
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

            if (uiState.dueCount > 0) {
                LedgerBanner(
                    title = stringResource(R.string.recurring_due_banner_title_fmt, uiState.dueCount),
                    subtitle = stringResource(R.string.recurring_due_banner_sub),
                    tone = BannerTone.Warning,
                    actionLabel = stringResource(R.string.bills_recurring_apply_now),
                    onAction = { if (!uiState.isSaving) viewModel.applyDue() }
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

            when {
                uiState.isLoading && uiState.items.isEmpty() -> {
                    Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)) {
                        repeat(3) {
                            SkeletonBox(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(156.dp),
                                shape = LedgerShapes.lg
                            )
                        }
                    }
                }

                uiState.items.isEmpty() -> {
                    LedgerEmptyState(
                        icon = Icons.Rounded.ReceiptLong,
                        title = stringResource(R.string.recurring_empty_title),
                        subtitle = stringResource(R.string.recurring_empty_sub),
                        primaryActionText = stringResource(R.string.recurring_new_rule_short),
                        onPrimaryAction = { creatingRule = true }
                    )
                }

                else -> {
                    Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)) {
                        Text(
                            text = stringResource(R.string.recurring_count_fmt, uiState.items.size),
                            style = LedgerTheme.typography.groupHeader,
                            color = colors.textSecondary
                        )
                        uiState.items.forEach { rule ->
                            RecurringRuleCard(
                                rule = rule,
                                isSaving = uiState.isSaving,
                                onToggleActive = { viewModel.toggleActive(rule) },
                                onTriggerNow = { viewModel.triggerNow(rule.id) },
                                onEdit = { editingRule = rule },
                                onDelete = { deletingRule = rule }
                            )
                        }
                    }
                }
            }

            LedgerPrimaryButton(
                text = stringResource(R.string.recurring_new_rule_full),
                onClick = { creatingRule = true },
                height = 48.dp,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    val editing = editingRule
    if (creatingRule || editing != null) {
        RecurringRuleFormDialog(
            initial = editing,
            isSaving = uiState.isSaving,
            onDismiss = {
                creatingRule = false
                editingRule = null
            },
            onSubmit = { direction, amountCents, category, merchant, itemDesc, note, frequency, dayOfPeriod, nextRunDate ->
                if (editing == null) {
                    viewModel.createRule(
                        direction = direction,
                        amountCents = amountCents,
                        category = category,
                        merchant = merchant,
                        itemDesc = itemDesc,
                        note = note,
                        frequency = frequency,
                        dayOfPeriod = dayOfPeriod,
                        nextRunDate = nextRunDate
                    ) { creatingRule = false }
                } else {
                    viewModel.updateRule(
                        ruleId = editing.id,
                        amountCents = amountCents,
                        category = category,
                        merchant = merchant,
                        itemDesc = itemDesc,
                        note = note,
                        frequency = frequency,
                        dayOfPeriod = dayOfPeriod,
                        nextRunDate = nextRunDate
                    ) { editingRule = null }
                }
            }
        )
    }

    deletingRule?.let { rule ->
        val context = LocalContext.current
        AlertDialog(
            onDismissRequest = { if (!uiState.isSaving) deletingRule = null },
            containerColor = colors.sheet,
            shape = LedgerShapes.dialog,
            title = {
                Text(
                    text = stringResource(R.string.recurring_delete_title),
                    style = LedgerTheme.typography.barTitle,
                    color = colors.textPrimary
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.recurring_delete_body_fmt, ruleTitle(context, rule)),
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !uiState.isSaving,
                    onClick = {
                        val id = rule.id
                        viewModel.deleteRule(id)
                        deletingRule = null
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
                    onClick = { deletingRule = null }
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

private fun ruleTitle(context: android.content.Context, rule: RecurringRuleOut): String =
    rule.merchant.trim().ifBlank { rule.itemDesc.trim() }
        .ifBlank { rule.category.trim().let { if (it.isNotEmpty()) CategoryLocalization.displayCategory(context, it) else "" } }
        .ifBlank { context.getString(R.string.recurring_default_title) }

@Composable
private fun RecurringRuleCard(
    rule: RecurringRuleOut,
    isSaving: Boolean,
    onToggleActive: () -> Unit,
    onTriggerNow: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = LedgerTheme.colors
    val context = LocalContext.current
    val title = ruleTitle(context, rule)
    val subtitle = rule.itemDesc.trim().takeIf { it.isNotEmpty() && it != title }.orEmpty()
    val frequency = RecurringFormatters.frequencyLabel(rule.frequency, rule.dayOfPeriod)

    LedgerCardContent(contentPadding = PaddingValues(LedgerSpacing.s16)) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = title,
                            style = LedgerTheme.typography.cardTitle,
                            color = colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (rule.category.isNotBlank()) {
                            LedgerBadge(
                                text = CategoryLocalization.displayCategory(context, rule.category.trim()),
                                containerColor = colors.fieldFill,
                                contentColor = colors.textSecondary
                            )
                        }
                    }
                    if (subtitle.isNotEmpty()) {
                        Text(
                            text = subtitle,
                            style = LedgerTheme.typography.bodySmall,
                            color = colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${RecurringFormatters.directionLabel(rule.direction)} · $frequency",
                            style = LedgerTheme.typography.caption,
                            color = colors.textTertiary
                        )
                        if (rule.note.isNotBlank()) {
                            Text(
                                text = rule.note,
                                style = LedgerTheme.typography.caption,
                                color = colors.textTertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = stringResource(
                            if (rule.isActive) R.string.recurring_status_active else R.string.recurring_status_paused
                        ),
                        style = LedgerTheme.typography.caption,
                        color = if (rule.isActive) colors.textSecondary else colors.textTertiary
                    )
                    LedgerSwitch(
                        checked = rule.isActive,
                        onCheckedChange = { onToggleActive() },
                        enabled = !isSaving
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TransactionAmountText(
                    cents = PlanningFormatters.toIntCents(rule.amountCents),
                    direction = RecurringFormatters.normalizeDirection(rule.direction),
                    withSymbol = true,
                    style = LedgerTheme.typography.statAmount,
                    ignorePrivacy = true
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = stringResource(
                        R.string.recurring_next_run_fmt,
                        rule.nextRunDate.ifBlank { stringResource(R.string.recurring_pending_calc) }
                    ),
                    style = LedgerTheme.typography.caption.copy(fontFeatureSettings = "tnum"),
                    color = colors.textTertiary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LedgerSecondaryButton(
                    text = stringResource(R.string.recurring_trigger_now),
                    onClick = onTriggerNow,
                    enabled = !isSaving,
                    height = 38.dp,
                    modifier = Modifier.weight(1f)
                )
                LedgerOutlineButton(
                    text = stringResource(R.string.common_edit),
                    onClick = onEdit,
                    enabled = !isSaving,
                    height = 38.dp,
                    modifier = Modifier.weight(1f)
                )
                LedgerOutlineButton(
                    text = stringResource(R.string.common_delete),
                    onClick = onDelete,
                    enabled = !isSaving,
                    height = 38.dp,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecurringRuleFormDialog(
    initial: RecurringRuleOut?,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (
        direction: String,
        amountCents: Long,
        category: String,
        merchant: String,
        itemDesc: String,
        note: String,
        frequency: String,
        dayOfPeriod: Int,
        nextRunDate: String?
    ) -> Unit
) {
    val colors = LedgerTheme.colors
    val context = LocalContext.current
    val activeCurrency = LedgerTheme.currency
    val isEdit = initial != null
    val today = remember { LocalDate.now() }
    val initialFrequency = remember(initial?.id) {
        RecurringFormatters.normalizeFrequency(initial?.frequency)
    }
    val initialDay = remember(initial?.id) {
        val rawDay = initial?.dayOfPeriod ?: if (initialFrequency == RecurringFormatters.FREQUENCY_WEEKLY) {
            today.dayOfWeek.value
        } else {
            today.dayOfMonth
        }
        RecurringFormatters.clampDayOfPeriod(initialFrequency, rawDay)
    }

    var direction by remember(initial?.id) {
        mutableStateOf(RecurringFormatters.normalizeDirection(initial?.direction))
    }
    var amountText by remember(initial?.id) {
        mutableStateOf(
            initial?.amountCents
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
    var category by remember(initial?.id) { mutableStateOf(initial?.category.orEmpty()) }
    var merchant by remember(initial?.id) { mutableStateOf(initial?.merchant.orEmpty()) }
    var itemDesc by remember(initial?.id) { mutableStateOf(initial?.itemDesc.orEmpty()) }
    var noteText by remember(initial?.id) { mutableStateOf(initial?.note.orEmpty()) }
    var frequency by remember(initial?.id) { mutableStateOf(initialFrequency) }
    var dayOfPeriod by remember(initial?.id) { mutableStateOf(initialDay) }
    var nextRunDateText by remember(initial?.id) {
        mutableStateOf(
            initial?.nextRunDate?.take(10)?.takeIf { it.isNotBlank() }
                ?.takeIf { isValidDateText(it) }
                ?: today.toString()
        )
    }

    var amountError by remember { mutableStateOf<String?>(null) }
    var categoryError by remember { mutableStateOf<String?>(null) }
    var dateError by remember { mutableStateOf<String?>(null) }
    var dayError by remember { mutableStateOf<String?>(null) }

    val categoryOptions = if (direction == "income") INCOME_CATEGORY_OPTIONS else EXPENSE_CATEGORY_OPTIONS

    AlertDialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        containerColor = colors.sheet,
        shape = LedgerShapes.dialog,
        title = {
            Text(
                text = stringResource(
                    if (isEdit) R.string.recurring_edit_rule_title else R.string.recurring_new_rule_full
                ),
                style = LedgerTheme.typography.barTitle,
                color = colors.textPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 500.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.recurring_direction_label),
                    style = LedgerTheme.typography.groupHeader,
                    color = colors.textSecondary
                )
                SegmentedControl(
                    options = listOf(
                        "expense" to stringResource(R.string.common_expense),
                        "income" to stringResource(R.string.common_income)
                    ),
                    selected = direction,
                    onSelect = { next ->
                        if (isEdit) return@SegmentedControl
                        if (direction != next) {
                            direction = next
                            val nextOptions = if (next == "income") {
                                INCOME_CATEGORY_OPTIONS
                            } else {
                                EXPENSE_CATEGORY_OPTIONS
                            }
                            if (category !in nextOptions) {
                                category = nextOptions.first()
                                categoryError = null
                            }
                        }
                    },
                    height = 36.dp,
                    modifier = Modifier.fillMaxWidth()
                )
                if (isEdit) {
                    Text(
                        text = stringResource(R.string.recurring_direction_edit_hint),
                        style = LedgerTheme.typography.caption,
                        color = colors.textTertiary
                    )
                }

                LedgerTextField(
                    value = amountText,
                    onValueChange = { raw ->
                        amountText = raw.filter { it.isDigit() || it == '.' }.take(10)
                        amountError = null
                    },
                    label = "${stringResource(R.string.bills_amount_label)} (${activeCurrency.code})",
                    placeholder = stringResource(R.string.recurring_amount_hint),
                    errorText = amountError,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (activeCurrency.isZeroDecimal) KeyboardType.Number else KeyboardType.Decimal
                    )
                )

                Text(
                    text = stringResource(R.string.bill_category_label),
                    style = LedgerTheme.typography.groupHeader,
                    color = colors.textSecondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    categoryOptions.forEach { option ->
                        FilterPill(
                            label = CategoryLocalization.displayCategory(context, option),
                            selected = category.trim() == option,
                            height = 30.dp,
                            onClick = {
                                category = option
                                categoryError = null
                            }
                        )
                    }
                }
                if (categoryError != null) {
                    Text(
                        text = categoryError.orEmpty(),
                        style = LedgerTheme.typography.caption,
                        color = colors.danger
                    )
                }
                LedgerTextField(
                    value = category,
                    onValueChange = {
                        category = it.take(20)
                        categoryError = null
                    },
                    placeholder = stringResource(R.string.recurring_cat_input_hint),
                    singleLine = true
                )

                LedgerTextField(
                    value = merchant,
                    onValueChange = { merchant = it.take(64) },
                    label = stringResource(R.string.recurring_merchant_label),
                    placeholder = stringResource(R.string.recurring_merchant_hint)
                )
                LedgerTextField(
                    value = itemDesc,
                    onValueChange = { itemDesc = it.take(128) },
                    label = stringResource(R.string.recurring_item_label),
                    placeholder = stringResource(R.string.recurring_item_hint)
                )
                LedgerTextField(
                    value = noteText,
                    onValueChange = { noteText = it.take(256) },
                    label = stringResource(R.string.goals_note_label),
                    placeholder = stringResource(R.string.recurring_note_hint),
                    singleLine = false,
                    minLines = 2,
                    maxLines = 3
                )

                Text(
                    text = stringResource(R.string.recurring_freq_label),
                    style = LedgerTheme.typography.groupHeader,
                    color = colors.textSecondary
                )
                SegmentedControl(
                    options = listOf(
                        RecurringFormatters.FREQUENCY_MONTHLY to stringResource(R.string.recurring_freq_monthly),
                        RecurringFormatters.FREQUENCY_WEEKLY to stringResource(R.string.recurring_freq_weekly)
                    ),
                    selected = frequency,
                    onSelect = { next ->
                        val normalized = RecurringFormatters.normalizeFrequency(next)
                        frequency = normalized
                        dayOfPeriod = RecurringFormatters.clampDayOfPeriod(normalized, dayOfPeriod)
                        dayError = null
                    },
                    height = 36.dp,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = stringResource(
                        if (frequency == RecurringFormatters.FREQUENCY_WEEKLY) {
                            R.string.recurring_weekday_picker_label
                        } else {
                            R.string.recurring_monthday_picker_label
                        }
                    ),
                    style = LedgerTheme.typography.groupHeader,
                    color = colors.textSecondary
                )
                if (frequency == RecurringFormatters.FREQUENCY_WEEKLY) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RecurringFormatters.localizedWeekdayLabels().forEachIndexed { index, label ->
                            val day = index + 1
                            FilterPill(
                                label = label,
                                selected = dayOfPeriod == day,
                                height = 30.dp,
                                onClick = {
                                    dayOfPeriod = day
                                    dayError = null
                                }
                            )
                        }
                    }
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        (1..RecurringFormatters.MAX_MONTH_DAY).forEach { day ->
                            FilterPill(
                                label = day.toString(),
                                selected = dayOfPeriod == day,
                                height = 28.dp,
                                onClick = {
                                    dayOfPeriod = day
                                    dayError = null
                                }
                            )
                        }
                    }
                }
                Text(
                    text = stringResource(
                        R.string.recurring_current_rule_fmt,
                        RecurringFormatters.frequencyLabel(frequency, dayOfPeriod)
                    ),
                    style = LedgerTheme.typography.caption,
                    color = colors.textTertiary
                )
                if (dayError != null) {
                    Text(
                        text = dayError.orEmpty(),
                        style = LedgerTheme.typography.caption,
                        color = colors.danger
                    )
                }

                LedgerTextField(
                    value = nextRunDateText,
                    onValueChange = { raw ->
                        nextRunDateText = raw.filter { it.isDigit() || it == '-' }.take(10)
                        dateError = null
                    },
                    label = stringResource(
                        if (isEdit) R.string.recurring_next_run_label else R.string.recurring_first_run_label
                    ),
                    placeholder = "YYYY-MM-DD",
                    errorText = dateError,
                    helperText = stringResource(R.string.recurring_run_date_helper)
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isSaving,
                onClick = {
                    val cents = MoneyFormat.parseAmountToIntCents(amountText, activeCurrency)
                    val trimmedCategory = category.trim()
                    val dateText = nextRunDateText.trim()
                    val dateValid = dateText.isEmpty() || isValidDateText(dateText)

                    amountError = if (cents == null || cents <= 0) {
                        context.getString(R.string.bill_err_invalid_amount)
                    } else {
                        null
                    }
                    categoryError = if (trimmedCategory.isEmpty()) context.getString(R.string.bill_err_choose_category) else null
                    dayError = if (!RecurringFormatters.isValidDayOfPeriod(frequency, dayOfPeriod)) {
                        context.getString(R.string.recurring_err_day_range)
                    } else {
                        null
                    }
                    dateError = if (dateValid) null else context.getString(R.string.bill_err_date_format)
                    if (amountError != null || categoryError != null || dayError != null ||
                        dateError != null || cents == null || cents <= 0
                    ) {
                        return@TextButton
                    }
                    onSubmit(
                        direction,
                        cents.toLong(),
                        trimmedCategory,
                        merchant.trim(),
                        itemDesc.trim(),
                        noteText.trim(),
                        frequency,
                        dayOfPeriod,
                        dateText.takeIf { it.isNotEmpty() }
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

private fun isValidDateText(text: String): Boolean {
    if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(text)) return false
    return runCatching { LocalDate.parse(text) }.isSuccess
}
