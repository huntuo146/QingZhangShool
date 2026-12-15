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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
                    text = "周期账单与固定收支",
                    style = LedgerTheme.typography.barTitle,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { creatingRule = true }) {
                    Text(
                        text = "新建规则",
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
                        contentDescription = "关闭",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (uiState.dueCount > 0) {
                LedgerBanner(
                    title = "有 ${uiState.dueCount} 条固定账单已到期",
                    subtitle = "确认后一键补记到账单，已补记的规则不会重复入账",
                    tone = BannerTone.Warning,
                    actionLabel = "一键补记",
                    onAction = { if (!uiState.isSaving) viewModel.applyDue() }
                )
            }

            uiState.errorMessage?.let { message ->
                LedgerBanner(
                    title = message,
                    tone = BannerTone.Danger,
                    actionLabel = "重试",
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
                        title = "还没有周期账单规则",
                        subtitle = "把房租、话费、生活费这类固定收支设成模板，到期自动提醒并一键入账。",
                        primaryActionText = "新建规则",
                        onPrimaryAction = { creatingRule = true }
                    )
                }

                else -> {
                    Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)) {
                        Text(
                            text = "共 ${uiState.items.size} 条规则",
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
                text = "新建周期规则",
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
        AlertDialog(
            onDismissRequest = { if (!uiState.isSaving) deletingRule = null },
            containerColor = colors.sheet,
            shape = LedgerShapes.dialog,
            title = {
                Text(
                    text = "删除周期规则",
                    style = LedgerTheme.typography.barTitle,
                    color = colors.textPrimary
                )
            },
            text = {
                Text(
                    text = "删除后不再自动提醒或补记「${ruleTitle(rule)}」的固定收支，已生成的账单不受影响。确定删除？",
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
                        text = "删除",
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
                        text = "取消",
                        style = LedgerTheme.typography.body,
                        color = colors.textSecondary
                    )
                }
            }
        )
    }
}

private fun ruleTitle(rule: RecurringRuleOut): String =
    rule.merchant.trim().ifBlank { rule.itemDesc.trim() }
        .ifBlank { rule.category.trim() }
        .ifBlank { "固定收支" }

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
    val isIncome = RecurringFormatters.normalizeDirection(rule.direction) == "income"
    val title = ruleTitle(rule)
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
                                text = rule.category.trim(),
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
                        text = if (rule.isActive) "启用" else "已暂停",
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
                    text = "下次执行 ${rule.nextRunDate.ifBlank { "待计算" }}",
                    style = LedgerTheme.typography.caption.copy(fontFeatureSettings = "tnum"),
                    color = colors.textTertiary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LedgerSecondaryButton(
                    text = "立即记一笔",
                    onClick = onTriggerNow,
                    enabled = !isSaving,
                    height = 38.dp,
                    modifier = Modifier.weight(1f)
                )
                LedgerOutlineButton(
                    text = "编辑",
                    onClick = onEdit,
                    enabled = !isSaving,
                    height = 38.dp,
                    modifier = Modifier.weight(1f)
                )
                LedgerOutlineButton(
                    text = "删除",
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
                    MoneyFormat.formatCents(
                        PlanningFormatters.toIntCents(it),
                        withSymbol = false
                    ).removeSuffix(".00")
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
                text = if (isEdit) "编辑周期规则" else "新建周期规则",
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
                    text = "收支方向",
                    style = LedgerTheme.typography.groupHeader,
                    color = colors.textSecondary
                )
                SegmentedControl(
                    options = listOf("expense" to "支出", "income" to "收入"),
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
                        text = "编辑时保持原收支方向不变",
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
                    label = "金额（元）",
                    placeholder = "如 1200",
                    errorText = amountError,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                )

                Text(
                    text = "分类",
                    style = LedgerTheme.typography.groupHeader,
                    color = colors.textSecondary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    categoryOptions.forEach { option ->
                        FilterPill(
                            label = option,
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
                    placeholder = "选择上方芯片，或输入自定义分类",
                    singleLine = true
                )

                LedgerTextField(
                    value = merchant,
                    onValueChange = { merchant = it.take(64) },
                    label = "商家 / 付款方（可选）",
                    placeholder = "如：学校宿舍、中国移动"
                )
                LedgerTextField(
                    value = itemDesc,
                    onValueChange = { itemDesc = it.take(128) },
                    label = "品名 / 项目（可选）",
                    placeholder = "如：房租、话费充值"
                )
                LedgerTextField(
                    value = noteText,
                    onValueChange = { noteText = it.take(256) },
                    label = "备注（可选）",
                    placeholder = "补充说明",
                    singleLine = false,
                    minLines = 2,
                    maxLines = 3
                )

                Text(
                    text = "周期频率",
                    style = LedgerTheme.typography.groupHeader,
                    color = colors.textSecondary
                )
                SegmentedControl(
                    options = listOf(
                        RecurringFormatters.FREQUENCY_MONTHLY to "按月",
                        RecurringFormatters.FREQUENCY_WEEKLY to "按周"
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
                    text = if (frequency == RecurringFormatters.FREQUENCY_WEEKLY) {
                        "每周执行日（周一到周日）"
                    } else {
                        "每月执行日（1-28 日）"
                    },
                    style = LedgerTheme.typography.groupHeader,
                    color = colors.textSecondary
                )
                if (frequency == RecurringFormatters.FREQUENCY_WEEKLY) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RecurringFormatters.WEEKDAY_LABELS.forEachIndexed { index, label ->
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
                    text = "当前规则：${RecurringFormatters.frequencyLabel(frequency, dayOfPeriod)}",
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
                    label = if (isEdit) "下次执行日" else "首次执行日",
                    placeholder = "YYYY-MM-DD",
                    errorText = dateError,
                    helperText = "默认今天，到期后可一键补记"
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isSaving,
                onClick = {
                    val cents = MoneyFormat.parseYuanToCents(amountText)
                    val trimmedCategory = category.trim()
                    val dateText = nextRunDateText.trim()
                    val dateValid = dateText.isEmpty() || isValidDateText(dateText)

                    amountError = if (cents == null) {
                        "请输入大于 0 的金额，最多两位小数"
                    } else {
                        null
                    }
                    categoryError = if (trimmedCategory.isEmpty()) "请选择分类" else null
                    dayError = if (!RecurringFormatters.isValidDayOfPeriod(frequency, dayOfPeriod)) {
                        "周期日不在合法范围内"
                    } else {
                        null
                    }
                    dateError = if (dateValid) null else "日期格式应为 YYYY-MM-DD"
                    if (amountError != null || categoryError != null || dayError != null ||
                        dateError != null || cents == null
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
                    text = if (isEdit) "保存" else "创建",
                    style = LedgerTheme.typography.label,
                    color = if (isSaving) colors.textDisabled else colors.brand
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isSaving) {
                Text(
                    text = "取消",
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
