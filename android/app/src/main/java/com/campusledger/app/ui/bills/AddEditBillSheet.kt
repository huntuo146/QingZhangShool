package com.campusledger.app.ui.bills

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.campusledger.app.core.AmountFormatter
import com.campusledger.app.core.MoneyFormat
import com.campusledger.app.data.remote.dto.BillCreateRequest
import com.campusledger.app.data.remote.dto.BillOut
import com.campusledger.app.data.remote.dto.BillPatchRequest
import com.campusledger.app.data.remote.dto.CategoriesResponse
import com.campusledger.app.ui.components.BannerTone
import com.campusledger.app.ui.components.CategoryIcon
import com.campusledger.app.ui.components.FilterPill
import com.campusledger.app.ui.components.LedgerBanner
import com.campusledger.app.ui.components.LedgerCardInset
import com.campusledger.app.ui.components.LedgerHairlineDivider
import com.campusledger.app.ui.components.LedgerSheetFormHeader
import com.campusledger.app.ui.components.LedgerSwitch
import com.campusledger.app.ui.components.LedgerTextField
import com.campusledger.app.ui.components.SegmentedControl
import com.campusledger.app.ui.theme.LedgerShapes
import com.campusledger.app.ui.theme.LedgerSpacing
import com.campusledger.app.ui.theme.LedgerTheme
import java.time.LocalDate
import kotlin.math.abs

private val DATE_PATTERN = Regex("^\\d{4}-\\d{2}-\\d{2}$")

/**
 * 个人记账 OCR 预填草稿：由小票 / 外卖截图识别生成，
 * 直接带入 [AddEditBillSheet] 供用户微调后保存为个人支出账单。
 */
data class PersonalOcrBillDraft(
    val id: Long = System.currentTimeMillis(),
    val itemDesc: String = "",
    val amountCents: Int = 0,
    val merchant: String = "",
    val note: String = "",
    val category: String = "",
    val detectedMode: String = "receipt",
    val recognizedItemCount: Int = 0,
    val diffCents: Int? = null
)

/**
 * 2.0 记一笔 / 编辑账单底部弹窗（Spec 4.3.6，洞察页与账单页共用）。
 *
 * 注意：编辑与填单场景不受全局金额隐私遮挡影响。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun AddEditBillSheet(
    existingBill: BillOut? = null,
    ocrDraft: PersonalOcrBillDraft? = null,
    defaultExpenseCategory: String = "",
    categories: CategoriesResponse?,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onCreateBill: (BillCreateRequest) -> Unit,
    onPatchBill: ((billId: Int, request: BillPatchRequest) -> Unit)? = null,
    onDeleteBill: ((billId: Int) -> Unit)? = null,
    onCreateCategory: (direction: String, name: String, onCreated: (String) -> Unit) -> Unit,
    onDeleteCategory: (categoryId: Int) -> Unit,
    onRequestOcr: (() -> Unit)? = null
) {
    val colors = LedgerTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isEditing = existingBill != null
    val stateKey: Any = existingBill?.id ?: ocrDraft?.id ?: -1

    var direction by remember(stateKey) {
        mutableStateOf(existingBill?.direction?.ifBlank { "expense" } ?: "expense")
    }
    var itemDesc by remember(stateKey) {
        mutableStateOf(existingBill?.itemDesc ?: ocrDraft?.itemDesc.orEmpty())
    }
    var amountText by remember(stateKey) {
        mutableStateOf(
            (existingBill?.amountCents ?: ocrDraft?.amountCents)
                ?.takeIf { it > 0 }
                ?.let { MoneyFormat.formatCents(it, withSymbol = false) }
                .orEmpty()
        )
    }
    var occurredAtText by remember(stateKey) {
        mutableStateOf(
            existingBill?.occurredAt?.take(10)?.takeIf { it.isNotBlank() }
                ?: LocalDate.now().toString()
        )
    }
    var merchant by remember(stateKey) {
        mutableStateOf(existingBill?.merchant ?: ocrDraft?.merchant.orEmpty())
    }
    var note by remember(stateKey) {
        mutableStateOf(existingBill?.note ?: ocrDraft?.note.orEmpty())
    }
    var category by remember(stateKey) {
        mutableStateOf(
            existingBill?.category
                ?: ocrDraft?.category?.ifBlank { defaultExpenseCategory }
                ?: defaultExpenseCategory
        )
    }

    var rememberRule by remember(stateKey) { mutableStateOf(false) }
    var applyToHistory by remember(stateKey) { mutableStateOf(false) }
    var amountFocused by remember { mutableStateOf(false) }
    var errorMessage by remember(stateKey) { mutableStateOf<String?>(null) }

    var showDeleteConfirm by remember { mutableStateOf(false) }
    var pendingDeleteCategoryId by remember { mutableStateOf<Int?>(null) }
    var showCategoryDialog by remember { mutableStateOf(false) }
    var newCategoryName by remember { mutableStateOf("") }
    var categoryDialogError by remember { mutableStateOf<String?>(null) }

    val presets = if (direction == "income") {
        categories?.incomePresets.orEmpty()
    } else {
        categories?.expensePresets.orEmpty()
    }
    val customCategories = categories?.customCategories.orEmpty().filter { it.direction == direction }

    fun submit() {
        val cents = MoneyFormat.parseYuanToCents(amountText)
        val trimmedCategory = category.trim()
        val effectiveDesc = itemDesc.trim().ifBlank { merchant.trim().ifBlank { trimmedCategory } }
        val dateText = occurredAtText.trim()

        when {
            cents == null || cents <= 0 -> {
                errorMessage = "请输入大于 0 的金额，最多两位小数"
            }
            trimmedCategory.isEmpty() -> {
                errorMessage = "请选择一个分类"
            }
            dateText.isNotEmpty() && !isValidDate(dateText) -> {
                errorMessage = "日期格式应为 YYYY-MM-DD"
            }
            else -> {
                errorMessage = null
                val occurredIso = if (dateText.isEmpty()) null else "${dateText}T12:00:00Z"
                if (isEditing && existingBill != null) {
                    onPatchBill?.invoke(
                        existingBill.id,
                        BillPatchRequest(
                            occurredAt = occurredIso,
                            direction = direction,
                            amountCents = cents,
                            merchant = merchant.trim(),
                            itemDesc = effectiveDesc,
                            category = trimmedCategory,
                            note = note.trim(),
                            rememberRule = rememberRule,
                            applyToHistory = applyToHistory
                        )
                    )
                } else {
                    onCreateBill(
                        BillCreateRequest(
                            occurredAt = occurredIso,
                            direction = direction,
                            amountCents = cents,
                            itemDesc = effectiveDesc,
                            merchant = merchant.trim(),
                            category = trimmedCategory,
                            note = note.trim()
                        )
                    )
                }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.sheet,
        shape = LedgerShapes.sheetTop,
        scrimColor = colors.scrim,
        tonalElevation = 0.dp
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
            LedgerSheetFormHeader(
                title = when {
                    isEditing -> "编辑账单"
                    ocrDraft != null -> "核对扫图账单"
                    else -> "记一笔"
                },
                primaryLabel = if (isSaving) "保存中…" else "保存",
                primaryEnabled = !isSaving && (MoneyFormat.parseYuanToCents(amountText) ?: 0) > 0,
                onCancel = onDismiss,
                onPrimary = ::submit
            )

            // OCR 自动填单条 / 快捷入口
            if (!isEditing && ocrDraft != null) {
                val modeLabel = if (ocrDraft.detectedMode == "takeout") "外卖截图" else "小票识别"
                val diffSubtitle = ocrDraft.diffCents
                    ?.takeIf { abs(it) > 0 }
                    ?.let { "明细与实付差额 ${AmountFormatter.formatAbsolute(it)}，请核对实付金额" }
                LedgerBanner(
                    title = "已通过 $modeLabel 自动填写（${ocrDraft.recognizedItemCount} 项）",
                    subtitle = diffSubtitle ?: "核对金额、分类与备注后点右上角保存即可",
                    tone = if (diffSubtitle != null) BannerTone.Warning else BannerTone.Success
                )
            } else if (!isEditing && onRequestOcr != null) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(LedgerShapes.md)
                        .clickable { onRequestOcr() },
                    shape = LedgerShapes.md,
                    color = colors.brandContainer,
                    shadowElevation = 0.dp,
                    tonalElevation = 0.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DocumentScanner,
                            contentDescription = null,
                            tint = colors.brand,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "扫小票或外卖截图自动填写",
                            style = LedgerTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.onBrandContainer,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = colors.brand,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // 居中支出/收入 Segmented
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                SegmentedControl(
                    options = listOf("expense" to "支出", "income" to "收入"),
                    selected = direction,
                    onSelect = { next ->
                        if (direction != next) {
                            direction = next
                            category = if (next == "expense") defaultExpenseCategory else ""
                        }
                    },
                    height = 36.dp,
                    modifier = Modifier.width(172.dp)
                )
            }

            // 居中 40sp 大金额输入
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = AmountFormatter.CURRENCY,
                        style = LedgerTheme.typography.heroCurrency,
                        color = colors.textSecondary,
                        modifier = Modifier.alignByBaseline()
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    BasicTextField(
                        value = amountText,
                        onValueChange = { raw ->
                            amountText = raw.filter { it.isDigit() || it == '.' }.take(10)
                            errorMessage = null
                        },
                        singleLine = true,
                        textStyle = LedgerTheme.typography.heroAmount.copy(
                            color = if (direction == "income") colors.income else colors.textPrimary,
                            textAlign = TextAlign.Center
                        ),
                        cursorBrush = SolidColor(colors.brand),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .width(210.dp)
                            .alignByBaseline()
                            .onFocusChanged { amountFocused = it.isFocused },
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.Center) {
                                if (amountText.isEmpty()) {
                                    Text(
                                        text = "0.00",
                                        style = LedgerTheme.typography.heroAmount,
                                        color = colors.textDisabled
                                    )
                                }
                                inner()
                            }
                        }
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .width(210.dp)
                        .height(if (amountFocused) 1.5.dp else 1.dp)
                        .background(if (amountFocused) colors.brand else colors.stroke)
                )
            }

            if (!errorMessage.isNullOrBlank()) {
                LedgerBanner(title = errorMessage.orEmpty(), tone = BannerTone.Danger)
            }

            // 4 列分类网格（黑白反相选中，长按自定义分类删除）
            Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s8)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "分类",
                        style = LedgerTheme.typography.groupHeader,
                        color = colors.textSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    if (customCategories.isNotEmpty()) {
                        Text(
                            text = "长按自定义分类可删除",
                            style = LedgerTheme.typography.caption,
                            color = colors.textTertiary
                        )
                    }
                }

                data class CategoryCell(val name: String, val customId: Int? = null, val isAdd: Boolean = false)
                val cells = buildList {
                    presets.forEach { add(CategoryCell(it)) }
                    customCategories.forEach { c ->
                        if (presets.none { it == c.name }) {
                            add(CategoryCell(c.name, customId = c.id))
                        }
                    }
                    add(CategoryCell("自定义", isAdd = true))
                }

                val rows = cells.chunked(4)
                Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s8)) {
                    rows.forEach { rowCells ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.s8)
                        ) {
                            rowCells.forEach { cell ->
                                if (cell.isAdd) {
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(LedgerShapes.md)
                                            .clickable {
                                                newCategoryName = ""
                                                categoryDialogError = null
                                                showCategoryDialog = true
                                            }
                                            .padding(vertical = 8.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(colors.fieldFill),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Add,
                                                contentDescription = "自定义分类",
                                                tint = colors.textSecondary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                        Text(
                                            text = "自定义",
                                            style = LedgerTheme.typography.caption,
                                            color = colors.textSecondary,
                                            maxLines = 1
                                        )
                                    }
                                } else {
                                    val isSel = category == cell.name
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(LedgerShapes.md)
                                            .background(if (isSel) colors.inverseSurface else Color.Transparent)
                                            .combinedClickable(
                                                onClick = {
                                                    category = cell.name
                                                    errorMessage = null
                                                },
                                                onLongClick = cell.customId?.let { id ->
                                                    { pendingDeleteCategoryId = id }
                                                }
                                            )
                                            .padding(vertical = 8.dp, horizontal = 2.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        CategoryIcon(
                                            category = cell.name,
                                            isIncome = direction == "income",
                                            size = 36.dp,
                                            iconSize = 20.dp,
                                            onInverseSurface = isSel
                                        )
                                        Text(
                                            text = cell.name,
                                            style = LedgerTheme.typography.caption.copy(
                                                fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal
                                            ),
                                            color = if (isSel) colors.onInverseSurface else colors.textSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                            repeat(4 - rowCells.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            // 详情分组（fieldFill 块，行内右对齐输入）
            LedgerCardInset(contentPadding = PaddingValues(0.dp)) {
                InlineDetailRow(
                    label = "消费项目",
                    value = itemDesc,
                    placeholder = "例如：食堂午饭、瑞幸拿铁",
                    onValueChange = {
                        itemDesc = it
                        errorMessage = null
                    }
                )
                LedgerHairlineDivider(startIndent = 16.dp)
                InlineDetailRow(
                    label = "日期",
                    value = occurredAtText,
                    placeholder = "YYYY-MM-DD",
                    onValueChange = {
                        occurredAtText = it
                        errorMessage = null
                    }
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val todayStr = remember { LocalDate.now().toString() }
                    val yesterdayStr = remember { LocalDate.now().minusDays(1).toString() }
                    FilterPill(
                        label = "今天",
                        selected = occurredAtText == todayStr,
                        height = 28.dp,
                        onClick = { occurredAtText = todayStr }
                    )
                    FilterPill(
                        label = "昨天",
                        selected = occurredAtText == yesterdayStr,
                        height = 28.dp,
                        onClick = { occurredAtText = yesterdayStr }
                    )
                }
                LedgerHairlineDivider(startIndent = 16.dp)
                InlineDetailRow(
                    label = "商户",
                    value = merchant,
                    placeholder = "选填（如：麦当劳）",
                    onValueChange = { merchant = it }
                )
                LedgerHairlineDivider(startIndent = 16.dp)
                InlineDetailRow(
                    label = "备注",
                    value = note,
                    placeholder = "添加备注",
                    onValueChange = { note = it }
                )
            }

            // 编辑态：商户分类规则记忆 + 历史回刷 + 删除
            if (isEditing && existingBill != null) {
                val targetMerchant = merchant.trim().ifBlank { existingBill.merchant }
                if (targetMerchant.isNotBlank()) {
                    LedgerCardInset(contentPadding = PaddingValues(14.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "以后「$targetMerchant」都记为 ${category.ifBlank { "当前分类" }}",
                                        style = LedgerTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                        color = colors.textPrimary
                                    )
                                    Text(
                                        text = "下次导入或识别该商户时自动归类",
                                        style = LedgerTheme.typography.caption,
                                        color = colors.textSecondary
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                LedgerSwitch(
                                    checked = rememberRule,
                                    onCheckedChange = {
                                        rememberRule = it
                                        if (!it) applyToHistory = false
                                    }
                                )
                            }
                            if (rememberRule) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { applyToHistory = !applyToHistory }
                                ) {
                                    Checkbox(
                                        checked = applyToHistory,
                                        onCheckedChange = { applyToHistory = it },
                                        colors = CheckboxDefaults.colors(
                                            checkedColor = colors.brand,
                                            checkmarkColor = colors.onBrand
                                        )
                                    )
                                    Text(
                                        text = "同时更新历史相同商户的账单分类",
                                        style = LedgerTheme.typography.bodySmall,
                                        color = colors.textSecondary
                                    )
                                }
                            }
                        }
                    }
                }

                if (onDeleteBill != null) {
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        TextButton(onClick = { showDeleteConfirm = true }) {
                            Text(
                                text = "删除这笔账单",
                                style = LedgerTheme.typography.label,
                                color = colors.danger
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCategoryDialog) {
        AlertDialog(
            onDismissRequest = { showCategoryDialog = false },
            containerColor = colors.sheet,
            shape = LedgerShapes.dialog,
            title = {
                Text(
                    text = if (direction == "income") "新建收入分类" else "新建支出分类",
                    style = LedgerTheme.typography.barTitle,
                    color = colors.textPrimary
                )
            },
            text = {
                LedgerTextField(
                    value = newCategoryName,
                    onValueChange = {
                        newCategoryName = it
                        categoryDialogError = null
                    },
                    placeholder = "例如：社团活动、宠物、数码",
                    errorText = categoryDialogError
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = newCategoryName.trim()
                        if (trimmed.isEmpty() || trimmed.length > 20) {
                            categoryDialogError = "分类名称需为 1–20 个字符"
                        } else {
                            showCategoryDialog = false
                            onCreateCategory(direction, trimmed) { createdName ->
                                category = createdName
                            }
                        }
                    }
                ) {
                    Text("创建", style = LedgerTheme.typography.label, color = colors.brand)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCategoryDialog = false }) {
                    Text("取消", style = LedgerTheme.typography.body, color = colors.textSecondary)
                }
            }
        )
    }

    pendingDeleteCategoryId?.let { catId ->
        AlertDialog(
            onDismissRequest = { pendingDeleteCategoryId = null },
            containerColor = colors.sheet,
            shape = LedgerShapes.dialog,
            title = { Text("删除自定义分类", style = LedgerTheme.typography.barTitle, color = colors.textPrimary) },
            text = {
                Text(
                    text = "删除后不影响已有账单的分类名称，确定删除吗？",
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteCategoryId = null
                        onDeleteCategory(catId)
                    }
                ) {
                    Text("删除", style = LedgerTheme.typography.label, color = colors.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteCategoryId = null }) {
                    Text("取消", style = LedgerTheme.typography.body, color = colors.textSecondary)
                }
            }
        )
    }

    if (showDeleteConfirm && existingBill != null && onDeleteBill != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = colors.sheet,
            shape = LedgerShapes.dialog,
            title = { Text("删除账单", style = LedgerTheme.typography.barTitle, color = colors.textPrimary) },
            text = {
                Text(
                    text = "确定删除「${existingBill.itemDesc.ifBlank { existingBill.category }}」这笔账单吗？删除后无法恢复。",
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteBill(existingBill.id)
                    }
                ) {
                    Text("删除", style = LedgerTheme.typography.label, color = colors.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("取消", style = LedgerTheme.typography.body, color = colors.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun InlineDetailRow(
    label: String,
    value: String,
    placeholder: String,
    onValueChange: (String) -> Unit
) {
    val colors = LedgerTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = LedgerTheme.typography.body,
            color = colors.textSecondary,
            modifier = Modifier.width(76.dp)
        )
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = LedgerTheme.typography.body.copy(
                color = colors.textPrimary,
                textAlign = TextAlign.End
            ),
            cursorBrush = SolidColor(colors.brand),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = LedgerTheme.typography.body,
                            color = colors.textTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    inner()
                }
            }
        )
    }
}

private fun isValidDate(text: String): Boolean {
    if (!DATE_PATTERN.matches(text)) return false
    return runCatching { LocalDate.parse(text) }.isSuccess
}
