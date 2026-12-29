package com.campusledger.app.ui.splits

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.campusledger.app.R
import com.campusledger.app.core.AmountFormatter
import com.campusledger.app.core.CategoryLocalization
import com.campusledger.app.ui.components.BannerTone
import com.campusledger.app.ui.components.FilterPill
import com.campusledger.app.ui.components.FormattedAmountText
import com.campusledger.app.ui.components.LedgerBanner
import com.campusledger.app.ui.components.LedgerCardContent
import com.campusledger.app.ui.components.LedgerCardList
import com.campusledger.app.ui.components.LedgerHairlineDivider
import com.campusledger.app.ui.components.LedgerPrimaryButton
import com.campusledger.app.ui.components.LedgerSubTopBar
import com.campusledger.app.ui.components.LedgerSwitch
import com.campusledger.app.ui.components.LedgerTextField
import com.campusledger.app.ui.components.MemberAvatar
import com.campusledger.app.ui.components.SegmentedControl
import com.campusledger.app.ui.theme.AdaptiveCenteredContainer
import com.campusledger.app.ui.theme.LedgerShapes
import com.campusledger.app.ui.theme.LedgerSpacing
import com.campusledger.app.ui.theme.LedgerTheme
import kotlin.math.abs

/**
 * 2.0 OCR 分账微调 / 手写分账核对页（Spec 4.5）：
 * - 清爽二级顶栏（canvas 底，无色块）
 * - 模式 Segmented（切换触发确认后重识别）
 * - 差额 Warning / Success Banner
 * - 逐项商品行（可编辑名称 + 紧凑金额输入块 + 圆形参与人头像开关，无人参与时左侧 3dp 警示条）
 * - 附加费与优惠
 * - 吸底实时每人分摊试算面板（核对场景明确不受全局隐私遮挡影响）
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OcrReviewScreen(
    draft: OcrReviewDraft,
    groupMembers: List<String>,
    isRunningOcr: Boolean,
    isSubmitting: Boolean,
    onClose: () -> Unit,
    onRescanWithMode: (mode: String) -> Unit,
    onTitleChange: (String) -> Unit,
    onPayerChange: (String) -> Unit,
    onAddItem: () -> Unit,
    onRemoveItem: (Long) -> Unit,
    onItemNameChange: (Long, String) -> Unit,
    onItemPriceChange: (Long, String) -> Unit,
    onToggleItemParticipant: (Long, String) -> Unit,
    onSelectAllParticipants: (Long) -> Unit,
    onFeeYuanChange: (String) -> Unit,
    onDiscountYuanChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onSyncToPersonalBillChange: (Boolean) -> Unit = {},
    onSelfMemberChange: (String) -> Unit = {},
    onPersonalCategoryChange: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val colors = LedgerTheme.colors
    val layout = LedgerTheme.layout
    val activeCurrency = LedgerTheme.currency
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    var pendingRescanMode by remember { mutableStateOf<String?>(null) }
    var rawLinesExpanded by remember { mutableStateOf(false) }

    val validation = remember(draft, groupMembers) {
        SplitFormValidator.validate(
            title = draft.title,
            payerName = draft.payerName,
            groupMembers = groupMembers,
            items = draft.items,
            extraFeeCents = draft.computedExtraFeeCents
        )
    }
    val invalid = validation as? SplitValidationResult.Invalid
    val valid = validation as? SplitValidationResult.Valid
    val canSubmit = draft.extraFeeError == null && valid != null && !isSubmitting && !isRunningOcr
    val unassignedCount = draft.items.count { it.participants.isEmpty() }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.canvas,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            LedgerSubTopBar(
                title = stringResource(R.string.ocr_review_title),
                onNavigateBack = onClose,
                showBottomHairline = scrollState.value > 0,
                actions = {
                    if (draft.sourceImageUri != null) {
                        TextButton(
                            onClick = { pendingRescanMode = draft.mode },
                            enabled = !isRunningOcr
                        ) {
                            Text(stringResource(R.string.ocr_review_rescan), style = LedgerTheme.typography.chip, color = colors.brand)
                        }
                    }
                }
            )
        },
        bottomBar = {
            // 吸底实时试算面板（Spec 4.5）
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (!colors.isDark) {
                            Modifier.shadow(8.dp, clip = false)
                        } else {
                            Modifier
                        }
                    ),
                color = colors.sheet,
                shadowElevation = 0.dp,
                tonalElevation = 0.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                ) {
                    LedgerHairlineDivider()
                    AdaptiveCenteredContainer(maxWidth = layout.singleColumnMaxWidth) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = layout.horizontalPadding, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.ocr_review_per_person),
                                style = LedgerTheme.typography.cardTitle,
                                color = colors.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            val totalCents = valid?.totalCents ?: 0
                            Text(
                                text = stringResource(
                                    R.string.ocr_review_total_fmt,
                                    AmountFormatter.formatAbsolute(totalCents, currency = activeCurrency)
                                ),
                                style = LedgerTheme.typography.caption.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.textSecondary
                            )
                        }

                        if (valid != null && valid.previewPerPersonCents.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                groupMembers.forEach { member ->
                                    val cents = valid.previewPerPersonCents[member] ?: 0
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        MemberAvatar(name = member, size = 24.dp)
                                        FormattedAmountText(
                                            cents = cents,
                                            style = LedgerTheme.typography.listAmount,
                                            color = colors.textPrimary,
                                            withSymbol = false,
                                            ignorePrivacy = true
                                        )
                                    }
                                }
                            }
                        } else {
                            val hint = draft.extraFeeError
                                ?: if (unassignedCount > 0) stringResource(R.string.ocr_review_unassigned_fmt, unassignedCount) else invalid?.message
                                ?: stringResource(R.string.ocr_review_incomplete_hint)
                            Text(
                                text = hint,
                                style = LedgerTheme.typography.caption,
                                color = colors.warning
                            )
                        }

                        val diffAbs = draft.diffCents?.let { abs(it) } ?: 0
                        val submitLabel = if (diffAbs > 0) {
                            stringResource(
                                R.string.ocr_review_confirm_diff_fmt,
                                AmountFormatter.formatAbsolute(diffAbs, currency = activeCurrency)
                            )
                        } else {
                            stringResource(R.string.ocr_review_confirm_btn)
                        }

                        LedgerPrimaryButton(
                            text = submitLabel,
                            onClick = onSubmit,
                            enabled = canSubmit,
                            loading = isSubmitting,
                            height = 52.dp,
                            modifier = Modifier.fillMaxWidth()
                        )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = layout.horizontalPadding, vertical = LedgerSpacing.s12),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                AdaptiveCenteredContainer(maxWidth = layout.singleColumnMaxWidth) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)
                    ) {
                if (draft.sourceImageUri != null) {
                    SegmentedControl(
                        options = listOf(
                            OCR_MODE_AUTO to stringResource(R.string.settings_ocr_mode_auto),
                            OCR_MODE_RECEIPT to stringResource(R.string.settings_ocr_mode_receipt),
                            OCR_MODE_TAKEOUT to stringResource(R.string.settings_ocr_mode_takeout)
                        ),
                        selected = draft.mode,
                        onSelect = { targetMode ->
                            if (targetMode != draft.mode) {
                                pendingRescanMode = targetMode
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // 识别引擎结果提示 Banner
                val fallbackReason = draft.fallbackReason
                if (!fallbackReason.isNullOrBlank()) {
                    LedgerBanner(
                        title = fallbackReason,
                        tone = BannerTone.Warning
                    )
                } else if (draft.engineUsed == "ai_vision") {
                    LedgerBanner(
                        title = stringResource(R.string.ocr_review_ai_done),
                        tone = BannerTone.Info
                    )
                }

                // 差额提示 Banner
                val diff = draft.diffCents
                if (diff != null && abs(diff) > 0) {
                    val diffFormatted = AmountFormatter.formatAbsolute(abs(diff), currency = activeCurrency)
                    LedgerBanner(
                        title = stringResource(
                            if (diff > 0) R.string.ocr_review_diff_over_fmt else R.string.ocr_review_diff_under_fmt,
                            diffFormatted
                        ),
                        subtitle = stringResource(R.string.ocr_review_diff_sub),
                        tone = BannerTone.Warning
                    )
                } else if (diff == 0 && draft.detectedTotalCents != null) {
                    LedgerBanner(
                        title = stringResource(
                            R.string.ocr_review_matched_fmt,
                            AmountFormatter.formatAbsolute(draft.detectedTotalCents, currency = activeCurrency)
                        ),
                        tone = BannerTone.Success
                    )
                }

                // 基础信息（标题 + 付款人）
                LedgerCardContent {
                    Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)) {
                        LedgerTextField(
                            value = draft.title,
                            onValueChange = onTitleChange,
                            label = stringResource(R.string.ocr_review_bill_title_label),
                            placeholder = stringResource(R.string.ocr_review_bill_title_hint)
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.ocr_review_payer_label),
                                style = LedgerTheme.typography.groupHeader,
                                color = colors.textSecondary
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                groupMembers.forEach { member ->
                                    FilterPill(
                                        label = member,
                                        selected = draft.payerName == member,
                                        onClick = { onPayerChange(member) }
                                    )
                                }
                            }
                        }
                    }
                }

                // 同步入个人账本（可选）
                LedgerCardContent {
                    Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.ocr_review_sync_title),
                                    style = LedgerTheme.typography.body,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = stringResource(R.string.ocr_review_sync_sub),
                                    style = LedgerTheme.typography.caption,
                                    color = colors.textSecondary
                                )
                            }
                            LedgerSwitch(
                                checked = draft.syncToPersonalBill,
                                onCheckedChange = onSyncToPersonalBillChange
                            )
                        }

                        if (draft.syncToPersonalBill) {
                            LedgerHairlineDivider()
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = stringResource(R.string.ocr_review_self_member_label),
                                    style = LedgerTheme.typography.groupHeader,
                                    color = colors.textSecondary
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    groupMembers.forEach { member ->
                                        FilterPill(
                                            label = member,
                                            selected = draft.selfMemberName == member,
                                            onClick = { onSelfMemberChange(member) }
                                        )
                                    }
                                }
                                val selfCents = valid?.previewPerPersonCents?.get(draft.selfMemberName)
                                if (selfCents != null) {
                                    Text(
                                        text = stringResource(
                                            R.string.ocr_review_self_share_fmt,
                                            AmountFormatter.formatAbsolute(selfCents, currency = activeCurrency)
                                        ),
                                        style = LedgerTheme.typography.caption,
                                        color = colors.brand
                                    )
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = stringResource(R.string.ocr_review_personal_cat_label),
                                    style = LedgerTheme.typography.groupHeader,
                                    color = colors.textSecondary
                                )
                                val categoryOptions = if (
                                    draft.personalCategory.isNotBlank() &&
                                    draft.personalCategory !in SPLIT_PERSONAL_CATEGORY_PRESETS
                                ) {
                                    SPLIT_PERSONAL_CATEGORY_PRESETS + draft.personalCategory
                                } else {
                                    SPLIT_PERSONAL_CATEGORY_PRESETS
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    categoryOptions.forEach { categoryName ->
                                        FilterPill(
                                            label = CategoryLocalization.displayCategory(context, categoryName),
                                            selected = draft.personalCategory == categoryName,
                                            onClick = { onPersonalCategoryChange(categoryName) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 商品明细卡片
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.ocr_review_items_section),
                        style = LedgerTheme.typography.sectionTitle,
                        color = colors.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = stringResource(R.string.ocr_review_items_count_fmt, draft.items.size),
                        style = LedgerTheme.typography.caption,
                        color = colors.textSecondary
                    )
                }

                LedgerCardList {
                    draft.items.forEachIndexed { idx, item ->
                        ReviewItemRow(
                            item = item,
                            groupMembers = groupMembers,
                            canDelete = draft.items.size > 1,
                            onNameChange = { onItemNameChange(item.localId, it) },
                            onPriceChange = { onItemPriceChange(item.localId, it) },
                            onToggleParticipant = { onToggleItemParticipant(item.localId, it) },
                            onSelectAll = { onSelectAllParticipants(item.localId) },
                            onDelete = { onRemoveItem(item.localId) }
                        )
                        LedgerHairlineDivider(startIndent = 16.dp)
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .clickable(onClick = onAddItem)
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = colors.brand,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.ocr_review_add_item),
                            style = LedgerTheme.typography.label,
                            color = colors.brand
                        )
                    }
                }

                // 附加费与优惠
                Text(
                    text = stringResource(R.string.ocr_review_fees_section),
                    style = LedgerTheme.typography.sectionTitle,
                    color = colors.textPrimary
                )

                LedgerCardContent {
                    Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)) {
                        InlinePriceRow(
                            label = stringResource(R.string.ocr_review_delivery_fee),
                            value = draft.feeYuan,
                            placeholder = "0.00",
                            valueColor = colors.textPrimary,
                            onValueChange = onFeeYuanChange
                        )
                        LedgerHairlineDivider()
                        InlinePriceRow(
                            label = stringResource(R.string.ocr_review_discount),
                            value = draft.discountYuan,
                            placeholder = "0.00",
                            valueColor = colors.income,
                            prefix = AmountFormatter.MINUS,
                            onValueChange = onDiscountYuanChange
                        )
                        draft.extraFeeError?.let { err ->
                            Text(
                                text = err,
                                style = LedgerTheme.typography.caption,
                                color = colors.danger
                            )
                        }
                    }
                }

                // 可折叠原始 OCR 文本（调试/复核辅助）
                if (draft.rawLines.isNotEmpty()) {
                    LedgerCardList {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { rawLinesExpanded = !rawLinesExpanded }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(R.string.ocr_review_raw_lines_fmt, draft.rawLines.size),
                                style = LedgerTheme.typography.bodySmall,
                                color = colors.textSecondary,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = if (rawLinesExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                contentDescription = null,
                                tint = colors.textTertiary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        if (rawLinesExpanded) {
                            LedgerHairlineDivider()
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                draft.rawLines.forEach { line ->
                                    Text(
                                        text = line,
                                        style = LedgerTheme.typography.caption,
                                        color = colors.textTertiary
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                    }
                }
            }

            // 重新识别遮罩层
            if (isRunningOcr) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(colors.canvas.copy(alpha = 0.82f)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            strokeWidth = 2.5.dp,
                            color = colors.brand
                        )
                        Text(
                            text = stringResource(R.string.ocr_review_scanning),
                            style = LedgerTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                    }
                }
            }
        }
    }

    pendingRescanMode?.let { mode ->
        AlertDialog(
            onDismissRequest = { pendingRescanMode = null },
            containerColor = colors.sheet,
            shape = LedgerShapes.dialog,
            title = { Text(stringResource(R.string.ocr_review_rescan_title), style = LedgerTheme.typography.barTitle, color = colors.textPrimary) },
            text = {
                Text(
                    text = stringResource(R.string.ocr_review_rescan_body),
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingRescanMode = null
                        onRescanWithMode(mode)
                    }
                ) {
                    Text(stringResource(R.string.ocr_review_rescan), style = LedgerTheme.typography.label, color = colors.brand)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRescanMode = null }) {
                    Text(stringResource(R.string.common_cancel), style = LedgerTheme.typography.body, color = colors.textSecondary)
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReviewItemRow(
    item: EditableSplitItem,
    groupMembers: List<String>,
    canDelete: Boolean,
    onNameChange: (String) -> Unit,
    onPriceChange: (String) -> Unit,
    onToggleParticipant: (String) -> Unit,
    onSelectAll: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = LedgerTheme.colors
    val hasNoParticipants = item.participants.isEmpty()

    Row(modifier = Modifier.fillMaxWidth()) {
        // 无人参与时左侧 3dp 黄色警示竖条
        if (hasNoParticipants) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(92.dp)
                    .background(colors.warningFill)
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BasicTextField(
                    value = item.name,
                    onValueChange = onNameChange,
                    singleLine = true,
                    textStyle = LedgerTheme.typography.listTitle.copy(color = colors.textPrimary),
                    cursorBrush = SolidColor(colors.brand),
                    modifier = Modifier.weight(1f),
                    decorationBox = { inner ->
                        Box {
                            if (item.name.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.ocr_review_item_name_hint),
                                    style = LedgerTheme.typography.listTitle,
                                    color = colors.textTertiary
                                )
                            }
                            inner()
                        }
                    }
                )

                // 紧凑金额输入块 84×36dp
                BasicTextField(
                    value = item.priceYuan,
                    onValueChange = { raw ->
                        onPriceChange(raw.filter { it.isDigit() || it == '.' }.take(9))
                    },
                    singleLine = true,
                    textStyle = LedgerTheme.typography.listAmount.copy(
                        color = colors.textPrimary,
                        textAlign = TextAlign.End
                    ),
                    cursorBrush = SolidColor(colors.brand),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .width(84.dp)
                        .height(36.dp)
                        .clip(LedgerShapes.sm)
                        .background(colors.fieldFill)
                        .then(
                            if (hasNoParticipants) {
                                Modifier.border(1.dp, colors.warning, LedgerShapes.sm)
                            } else {
                                Modifier
                            }
                        )
                        .padding(horizontal = 10.dp),
                    decorationBox = { inner ->
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
                            if (item.priceYuan.isEmpty()) {
                                Text(
                                    text = "0.00",
                                    style = LedgerTheme.typography.listAmount,
                                    color = colors.textTertiary
                                )
                            }
                            inner()
                        }
                    }
                )

                if (canDelete) {
                    IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = stringResource(R.string.ocr_review_delete_item_desc),
                            tint = colors.textTertiary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FlowRow(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    groupMembers.forEach { member ->
                        val selected = member in item.participants
                        MemberAvatar(
                            name = member,
                            size = 32.dp,
                            selected = selected,
                            modifier = Modifier.clickable { onToggleParticipant(member) }
                        )
                    }
                }
                TextButton(
                    onClick = onSelectAll,
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (item.participants.isEmpty()) {
                            stringResource(R.string.common_select_all)
                        } else {
                            stringResource(R.string.ocr_review_split_n_fmt, item.participants.size)
                        },
                        style = LedgerTheme.typography.caption,
                        color = if (hasNoParticipants) colors.warning else colors.textSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun InlinePriceRow(
    label: String,
    value: String,
    placeholder: String,
    valueColor: Color,
    prefix: String = "",
    onValueChange: (String) -> Unit
) {
    val colors = LedgerTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = LedgerTheme.typography.body,
            color = colors.textPrimary,
            modifier = Modifier.weight(1f)
        )
        if (prefix.isNotEmpty() && value.isNotBlank()) {
            Text(
                text = prefix,
                style = LedgerTheme.typography.listAmount,
                color = valueColor,
                modifier = Modifier.padding(end = 2.dp)
            )
        }
        BasicTextField(
            value = value,
            onValueChange = { raw ->
                onValueChange(raw.filter { it.isDigit() || it == '.' }.take(9))
            },
            singleLine = true,
            textStyle = LedgerTheme.typography.listAmount.copy(
                color = valueColor,
                textAlign = TextAlign.End
            ),
            cursorBrush = SolidColor(colors.brand),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier
                .width(96.dp)
                .height(36.dp)
                .clip(LedgerShapes.sm)
                .background(colors.fieldFill)
                .padding(horizontal = 10.dp),
            decorationBox = { inner ->
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
                    if (value.isEmpty()) {
                        Text(
                            text = placeholder,
                            style = LedgerTheme.typography.listAmount,
                            color = colors.textTertiary
                        )
                    }
                    inner()
                }
            }
        )
    }
}
