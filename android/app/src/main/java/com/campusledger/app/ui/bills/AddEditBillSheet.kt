package com.campusledger.app.ui.bills

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.KeyboardArrowDown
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.campusledger.app.R
import com.campusledger.app.core.AmountFormatter
import com.campusledger.app.core.CategoryLocalization
import com.campusledger.app.core.CurrencyCatalog
import com.campusledger.app.core.MoneyFormat
import com.campusledger.app.data.remote.dto.BillCreateRequest
import com.campusledger.app.data.remote.dto.BillOut
import com.campusledger.app.data.remote.dto.BillPatchRequest
import com.campusledger.app.data.remote.dto.CategoriesResponse
import com.campusledger.app.data.remote.dto.QuickParseItem
import com.campusledger.app.data.remote.dto.QuickParseResponse
import com.campusledger.app.ui.components.BannerTone
import com.campusledger.app.ui.components.CategoryIcon
import com.campusledger.app.ui.components.CurrencyPickerSheet
import com.campusledger.app.ui.components.FilterPill
import com.campusledger.app.ui.components.LedgerBadge
import com.campusledger.app.ui.components.LedgerBanner
import com.campusledger.app.ui.components.LedgerCardInset
import com.campusledger.app.ui.components.LedgerHairlineDivider
import com.campusledger.app.ui.components.LedgerPrimaryButton
import com.campusledger.app.ui.components.LedgerSheetFormHeader
import com.campusledger.app.ui.components.LedgerSwitch
import com.campusledger.app.ui.components.LedgerTextField
import com.campusledger.app.ui.components.SegmentedControl
import com.campusledger.app.ui.planning.PlanningFormatters
import com.campusledger.app.ui.theme.LedgerShapes
import com.campusledger.app.ui.theme.LedgerSpacing
import com.campusledger.app.ui.theme.LedgerTheme
import java.time.LocalDate
import kotlin.math.abs

private val DATE_PATTERN = Regex("^\\d{4}-\\d{2}-\\d{2}$")
private const val MAX_BILL_TAGS = 10

private data class CategoryCell(
    val name: String,
    val customId: Int? = null,
    val isAdd: Boolean = false
)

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
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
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
    onRequestOcr: (() -> Unit)? = null,
    availableTags: List<String> = emptyList(),
    onQuickParse: ((text: String, onResult: (Result<QuickParseResponse>) -> Unit) -> Unit)? = null,
    onBatchCreate: ((requests: List<BillCreateRequest>, onDone: (Result<Int>) -> Unit) -> Unit)? = null
) {
    val colors = LedgerTheme.colors
    val context = LocalContext.current
    val defaultCurrency = LedgerTheme.currency
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isEditing = existingBill != null
    val stateKey: Any = existingBill?.id ?: ocrDraft?.id ?: -1

    var selectedCurrencyCode by remember(stateKey) {
        mutableStateOf(
            existingBill?.currency?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
        )
    }
    var showCurrencyPicker by remember { mutableStateOf(false) }
    val activeBillCurrency = remember(selectedCurrencyCode, defaultCurrency) {
        CurrencyCatalog.resolve(selectedCurrencyCode, defaultCurrency)
    }

    var direction by remember(stateKey) {
        mutableStateOf(existingBill?.direction?.ifBlank { "expense" } ?: "expense")
    }
    var itemDesc by remember(stateKey) {
        mutableStateOf(existingBill?.itemDesc ?: ocrDraft?.itemDesc.orEmpty())
    }
    var amountText by remember(stateKey) {
        val initCurrency = CurrencyCatalog.resolve(existingBill?.currency, defaultCurrency)
        mutableStateOf(
            (existingBill?.amountCents ?: ocrDraft?.amountCents)
                ?.takeIf { it > 0 }
                ?.let { MoneyFormat.formatCents(it, withSymbol = false, currency = initCurrency) }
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
    var tags by remember(stateKey) {
        mutableStateOf(existingBill?.tags.orEmpty())
    }
    var tagInput by remember(stateKey) { mutableStateOf("") }
    var tagError by remember(stateKey) { mutableStateOf<String?>(null) }

    var rememberRule by remember(stateKey) { mutableStateOf(false) }
    var applyToHistory by remember(stateKey) { mutableStateOf(false) }
    var amountFocused by remember { mutableStateOf(false) }
    var errorMessage by remember(stateKey) { mutableStateOf<String?>(null) }

    var showDeleteConfirm by remember { mutableStateOf(false) }
    var pendingDeleteCategoryId by remember { mutableStateOf<Int?>(null) }
    var showCategoryDialog by remember { mutableStateOf(false) }
    var newCategoryName by remember { mutableStateOf("") }
    var categoryDialogError by remember { mutableStateOf<String?>(null) }

    // 一句话 AI 速记
    var quickText by remember(stateKey) { mutableStateOf("") }
    var quickParsing by remember(stateKey) { mutableStateOf(false) }
    var quickError by remember(stateKey) { mutableStateOf<String?>(null) }
    var quickResponse by remember(stateKey) { mutableStateOf<QuickParseResponse?>(null) }
    var quickSelected by remember(stateKey) { mutableStateOf<Set<Int>>(emptySet()) }
    var quickBatchSaving by remember(stateKey) { mutableStateOf(false) }

    val presets = if (direction == "income") {
        categories?.incomePresets.orEmpty()
    } else {
        categories?.expensePresets.orEmpty()
    }
    val customCategories = categories?.customCategories.orEmpty().filter { it.direction == direction }

    fun commitTag(raw: String) {
        val cleaned = raw.trim().trimStart('#').trim().take(24)
        if (cleaned.isEmpty()) return
        if (cleaned in tags) {
            tagError = null
            return
        }
        if (tags.size >= MAX_BILL_TAGS) {
            tagError = "最多添加 $MAX_BILL_TAGS 个标签"
            return
        }
        tags = tags + cleaned
        tagError = null
    }

    fun onTagInputChange(raw: String) {
        if (raw.any { it == ',' || it == '，' || it == ';' || it == '；' || it == '\n' }) {
            val parts = raw.split(',', '，', ';', '；', '\n')
            parts.dropLast(1).forEach { commitTag(it) }
            tagInput = parts.lastOrNull().orEmpty().take(24)
        } else {
            tagInput = raw.take(24)
        }
        tagError = null
    }

    fun fillFromQuickDraft(item: QuickParseItem) {
        val nextDirection = if (item.direction.trim().lowercase() == "income") "income" else "expense"
        direction = nextDirection
        val cents = item.amountCents.coerceAtLeast(0L)
        amountText = if (cents > 0L) {
            MoneyFormat.formatCents(PlanningFormatters.toIntCents(cents), withSymbol = false)
        } else {
            ""
        }
        val parsedCategory = item.category.trim()
        category = parsedCategory.ifBlank {
            if (nextDirection == "income") "其他收入" else defaultExpenseCategory.ifBlank { "餐饮" }
        }
        merchant = item.merchant.trim()
        itemDesc = item.itemDesc.trim().ifBlank { item.merchant.trim() }.ifBlank { parsedCategory }
        val parsedDate = item.occurredDate.take(10)
        occurredAtText = if (parsedDate.isNotEmpty() && isValidDate(parsedDate)) {
            parsedDate
        } else {
            LocalDate.now().toString()
        }
        note = item.note.trim()
        tags = item.tags
            .map { it.trim().trimStart('#').trim().take(24) }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_BILL_TAGS)
        errorMessage = null
    }

    fun runQuickParse() {
        if (quickParsing) return
        val text = quickText.trim()
        if (text.isEmpty()) {
            quickError = "请先输入一句话消费描述"
            return
        }
        val parser = onQuickParse
        if (parser == null) {
            quickError = "当前页面暂不支持一句话速记"
            return
        }
        quickParsing = true
        quickError = null
        quickResponse = null
        quickSelected = emptySet()
        parser(text) { result ->
            quickParsing = false
            result
                .onSuccess { response ->
                    when {
                        response.items.isEmpty() -> {
                            quickError = "没有识别出账单，换种说法试试，例如「午饭 15 元」"
                        }
                        response.items.size == 1 -> {
                            quickResponse = response
                            quickSelected = setOf(0)
                            fillFromQuickDraft(response.items.first())
                        }
                        else -> {
                            quickResponse = response
                            quickSelected = response.items.indices.toSet()
                        }
                    }
                }
                .onFailure { error ->
                    quickError = error.message ?: "解析失败，请稍后重试"
                }
        }
    }

    fun submitSelectedQuickDrafts() {
        val response = quickResponse ?: return
        if (quickBatchSaving) return
        val requests = response.items
            .filterIndexed { index, _ -> index in quickSelected }
            .map { it.toBillCreateRequest() }
            .filter { it.amountCents > 0 }
        if (requests.isEmpty()) {
            quickError = "请至少勾选一笔金额大于 0 的账单"
            return
        }
        val batch = onBatchCreate
        if (batch == null) {
            quickError = "当前页面暂不支持批量入账"
            return
        }
        quickBatchSaving = true
        quickError = null
        batch(requests) { result ->
            quickBatchSaving = false
            result
                .onSuccess { onDismiss() }
                .onFailure { error ->
                    quickError = error.message ?: "批量入账失败"
                }
        }
    }

    fun submit() {
        val cents = MoneyFormat.parseAmountToIntCents(amountText, activeBillCurrency)
        val trimmedCategory = category.trim()
        val effectiveDesc = itemDesc.trim().ifBlank { merchant.trim().ifBlank { trimmedCategory } }
        val dateText = occurredAtText.trim()

        when {
            cents == null || cents <= 0 -> {
                errorMessage = if (activeBillCurrency.isZeroDecimal) {
                    context.getString(R.string.bills_amount_hint_0dec)
                } else {
                    "请输入大于 0 的金额，最多两位小数"
                }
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
                    val hadExplicitCurrency = !existingBill.currency.isNullOrBlank()
                    onPatchBill?.invoke(
                        existingBill.id,
                        BillPatchRequest(
                            occurredAt = occurredIso,
                            direction = direction,
                            amountCents = cents,
                            currency = selectedCurrencyCode,
                            clearCurrency = selectedCurrencyCode == null && hadExplicitCurrency,
                            merchant = merchant.trim(),
                            itemDesc = effectiveDesc,
                            category = trimmedCategory,
                            note = note.trim(),
                            tags = tags,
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
                            currency = selectedCurrencyCode,
                            itemDesc = effectiveDesc,
                            merchant = merchant.trim(),
                            category = trimmedCategory,
                            note = note.trim(),
                            tags = tags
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
        scrimColor = colors.scrim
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
                    isEditing -> stringResource(R.string.bills_edit_title)
                    ocrDraft != null -> stringResource(R.string.bills_add_title)
                    else -> stringResource(R.string.bills_add_title)
                },
                primaryLabel = if (isSaving) stringResource(R.string.loading) else stringResource(R.string.common_save),
                primaryEnabled = !isSaving && (MoneyFormat.parseAmountToIntCents(amountText, activeBillCurrency) ?: 0) > 0,
                onCancel = onDismiss,
                onPrimary = ::submit
            )

            // 一句话 AI 速记（仅新增账单模式展示）
            if (!isEditing) {
                LedgerCardInset(contentPadding = PaddingValues(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "一句话 AI 速记",
                                style = LedgerTheme.typography.bodySmall.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = colors.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            quickResponse?.let { response ->
                                LedgerBadge(
                                    text = if (response.engineUsed == "ai") {
                                        "AI 解析"
                                    } else {
                                        "本地规则解析"
                                    },
                                    containerColor = colors.brandContainer,
                                    contentColor = colors.onBrandContainer
                                )
                            }
                        }
                        LedgerTextField(
                            value = quickText,
                            onValueChange = { raw ->
                                quickText = raw.take(200)
                                quickError = null
                            },
                            placeholder = "例：刚在二食堂吃麻辣烫18.5，顺手买了瓶水3块",
                            singleLine = false,
                            minLines = 2,
                            maxLines = 3,
                            trailing = {
                                TextButton(
                                    enabled = !quickParsing && quickText.isNotBlank(),
                                    onClick = { runQuickParse() },
                                    contentPadding = PaddingValues(
                                        horizontal = 6.dp,
                                        vertical = 0.dp
                                    )
                                ) {
                                    Text(
                                        text = if (quickParsing) "解析中…" else "解析",
                                        style = LedgerTheme.typography.chip,
                                        color = if (quickParsing || quickText.isBlank()) {
                                            colors.textDisabled
                                        } else {
                                            colors.brand
                                        }
                                    )
                                }
                            }
                        )
                        if (!quickError.isNullOrBlank()) {
                            LedgerBanner(title = quickError.orEmpty(), tone = BannerTone.Danger)
                        }
                        quickResponse?.let { response ->
                            val fallbackReason = response.fallbackReason?.trim().orEmpty()
                            if (fallbackReason.isNotEmpty()) {
                                Text(
                                    text = "回退说明：$fallbackReason",
                                    style = LedgerTheme.typography.caption,
                                    color = colors.textTertiary
                                )
                            }
                            when {
                                response.items.size == 1 -> {
                                    Text(
                                        text = "已回填 1 笔账单：${quickDraftSummary(response.items.first())}，核对后点右上角「保存」即可。",
                                        style = LedgerTheme.typography.bodySmall,
                                        color = colors.textSecondary
                                    )
                                }

                                response.items.size >= 2 -> {
                                    Text(
                                        text = "识别出 ${response.items.size} 笔草稿，可勾选后一键全部入账，或点某笔单独填入下方表单编辑。",
                                        style = LedgerTheme.typography.bodySmall,
                                        color = colors.textSecondary
                                    )
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        response.items.forEachIndexed { index, item ->
                                            val checked = index in quickSelected
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(LedgerShapes.md)
                                                    .clickable {
                                                        quickSelected = if (checked) {
                                                            quickSelected - index
                                                        } else {
                                                            quickSelected + index
                                                        }
                                                        fillFromQuickDraft(item)
                                                    }
                                                    .padding(vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Checkbox(
                                                    checked = checked,
                                                    onCheckedChange = { next ->
                                                        quickSelected = if (next) {
                                                            quickSelected + index
                                                        } else {
                                                            quickSelected - index
                                                        }
                                                    },
                                                    colors = CheckboxDefaults.colors(
                                                        checkedColor = colors.brand,
                                                        checkmarkColor = colors.onBrand
                                                    )
                                                )
                                                Text(
                                                    text = quickDraftSummary(item),
                                                    style = LedgerTheme.typography.bodySmall,
                                                    color = colors.textPrimary,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                        }
                                    }
                                    LedgerPrimaryButton(
                                        text = "一键全部入账（${quickSelected.size} 笔）",
                                        onClick = { submitSelectedQuickDrafts() },
                                        enabled = quickSelected.isNotEmpty() &&
                                            !quickBatchSaving && !isSaving,
                                        loading = quickBatchSaving,
                                        height = 44.dp,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                }
            }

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
                    options = listOf(
                        "expense" to stringResource(R.string.common_expense),
                        "income" to stringResource(R.string.common_income)
                    ),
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

            // 居中 40sp 大金额输入（左侧可点击切换 24 国币种或跟随默认货币）
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Surface(
                        shape = LedgerShapes.pill,
                        color = if (selectedCurrencyCode != null) colors.brandContainer else colors.fieldFill,
                        border = BorderStroke(0.5.dp, colors.hairline),
                        shadowElevation = 0.dp,
                        tonalElevation = 0.dp,
                        modifier = Modifier
                            .clip(LedgerShapes.pill)
                            .clickable { showCurrencyPicker = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = activeBillCurrency.symbol.trim(),
                                style = LedgerTheme.typography.cardTitle.copy(fontWeight = FontWeight.SemiBold),
                                color = if (selectedCurrencyCode != null) colors.onBrandContainer else colors.textPrimary,
                                maxLines = 1,
                                softWrap = false
                            )
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = stringResource(R.string.bills_currency_label),
                                tint = if (selectedCurrencyCode != null) colors.onBrandContainer else colors.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    BasicTextField(
                        value = amountText,
                        onValueChange = { raw ->
                            amountText = if (activeBillCurrency.isZeroDecimal) {
                                raw.filter { it.isDigit() }.take(10)
                            } else {
                                raw.filter { it.isDigit() || it == '.' }.take(10)
                            }
                            errorMessage = null
                        },
                        singleLine = true,
                        textStyle = LedgerTheme.typography.heroAmount.copy(
                            color = if (direction == "income") colors.income else colors.textPrimary,
                            textAlign = TextAlign.Center
                        ),
                        cursorBrush = SolidColor(colors.brand),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = if (activeBillCurrency.isZeroDecimal) KeyboardType.Number else KeyboardType.Decimal
                        ),
                        modifier = Modifier
                            .width(196.dp)
                            .onFocusChanged { amountFocused = it.isFocused },
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.Center) {
                                if (amountText.isEmpty()) {
                                    Text(
                                        text = if (activeBillCurrency.isZeroDecimal) "0" else "0.00",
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
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (selectedCurrencyCode == null) {
                        "${stringResource(R.string.bills_currency_label)}: ${activeBillCurrency.code} (${stringResource(R.string.bills_currency_default_tag)})"
                    } else {
                        "${stringResource(R.string.bills_currency_label)}: ${activeBillCurrency.code} · ${CategoryLocalization.displayCurrencyName(context, activeBillCurrency)}"
                    },
                    style = LedgerTheme.typography.caption,
                    color = if (selectedCurrencyCode != null) colors.brand else colors.textTertiary,
                    modifier = Modifier
                        .clip(LedgerShapes.sm)
                        .clickable { showCurrencyPicker = true }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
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
                                            text = CategoryLocalization.displayCategory(context, cell.name),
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

            // 标签编辑区：逗号 / 回车添加，最多 10 个
            Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s8)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "标签",
                        style = LedgerTheme.typography.groupHeader,
                        color = colors.textSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${tags.size}/$MAX_BILL_TAGS",
                        style = LedgerTheme.typography.caption,
                        color = colors.textTertiary
                    )
                }

                if (tags.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        tags.forEach { tag ->
                            FilterPill(
                                label = "#$tag",
                                selected = true,
                                height = 28.dp,
                                onClick = {
                                    tags = tags - tag
                                    tagError = null
                                }
                            )
                        }
                    }
                    Text(
                        text = "点击已选标签可移除",
                        style = LedgerTheme.typography.caption,
                        color = colors.textTertiary
                    )
                }

                LedgerTextField(
                    value = tagInput,
                    onValueChange = ::onTagInputChange,
                    placeholder = "输入标签，逗号或回车添加（如：夜宵、AA）",
                    errorText = tagError,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            commitTag(tagInput)
                            tagInput = ""
                        }
                    ),
                    trailing = {
                        TextButton(
                            onClick = {
                                commitTag(tagInput)
                                tagInput = ""
                            },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                        ) {
                            Text(
                                text = "添加",
                                style = LedgerTheme.typography.chip,
                                color = colors.brand
                            )
                        }
                    }
                )

                val suggestions = availableTags.filter { it !in tags }.take(12)
                if (suggestions.isNotEmpty()) {
                    Text(
                        text = "已有标签",
                        style = LedgerTheme.typography.caption,
                        color = colors.textTertiary
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        suggestions.forEach { suggestion ->
                            FilterPill(
                                label = "#$suggestion",
                                selected = false,
                                height = 28.dp,
                                onClick = { commitTag(suggestion) }
                            )
                        }
                    }
                }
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

    if (showCurrencyPicker) {
        CurrencyPickerSheet(
            selectedCurrencyCode = selectedCurrencyCode,
            defaultCurrency = defaultCurrency,
            showFollowDefaultOption = true,
            onSelect = { picked ->
                selectedCurrencyCode = picked
                val nextSpec = CurrencyCatalog.resolve(picked, defaultCurrency)
                if (nextSpec.isZeroDecimal && amountText.contains('.')) {
                    amountText = amountText.substringBefore('.')
                }
                errorMessage = null
                showCurrencyPicker = false
            },
            onDismiss = { showCurrencyPicker = false }
        )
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

private fun quickDraftSummary(item: QuickParseItem): String {
    val sign = if (item.direction.trim().lowercase() == "income") "+" else "-"
    val amount = MoneyFormat.formatCents(
        PlanningFormatters.toIntCents(item.amountCents.coerceAtLeast(0L))
    )
    val title = item.merchant.trim()
        .ifBlank { item.itemDesc.trim() }
        .ifBlank { item.category.trim() }
        .ifBlank { "未命名账单" }
    val categoryPart = item.category.trim()
        .takeIf { it.isNotEmpty() && it != title }
        ?.let { " · $it" }
        .orEmpty()
    val datePart = item.occurredDate.take(10)
        .takeIf { it.isNotEmpty() && isValidDate(it) }
        ?.let { " · $it" }
        .orEmpty()
    return "$sign$amount $title$categoryPart$datePart"
}

private fun QuickParseItem.toBillCreateRequest(): BillCreateRequest {
    val nextDirection = if (direction.trim().lowercase() == "income") "income" else "expense"
    val dateText = occurredDate.take(10)
    val occurredIso = if (dateText.isNotEmpty() && isValidDate(dateText)) {
        "${dateText}T12:00:00Z"
    } else {
        null
    }
    val trimmedCategory = category.trim().ifBlank {
        if (nextDirection == "income") "其他收入" else "其他支出"
    }
    val effectiveDesc = itemDesc.trim()
        .ifBlank { merchant.trim() }
        .ifBlank { trimmedCategory }
    val cleanedTags = tags
        .map { it.trim().trimStart('#').trim().take(24) }
        .filter { it.isNotEmpty() }
        .distinct()
        .take(MAX_BILL_TAGS)
    return BillCreateRequest(
        occurredAt = occurredIso,
        direction = nextDirection,
        amountCents = PlanningFormatters.toIntCents(amountCents.coerceAtLeast(0L)),
        itemDesc = effectiveDesc,
        merchant = merchant.trim(),
        category = trimmedCategory,
        note = note.trim(),
        tags = cleanedTags
    )
}
