package com.campusledger.app.ui.splits

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.campusledger.app.core.MoneyFormat
import kotlin.math.abs

/**
 * OCR 微调 / 手写分账核对页。
 *
 * 底部"保存分账单"按钮由实时试算守卫：`extraFeeError != null` 或校验 `Invalid` 时禁用。
 */
@OptIn(ExperimentalLayoutApi::class)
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
    modifier: Modifier = Modifier
) {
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
    val canSubmit = draft.extraFeeError == null && valid != null && !isSubmitting

    var rawLinesExpanded by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        // ---------------- 顶部工具栏 ----------------
        Surface(color = MaterialTheme.colorScheme.primary) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "返回",
                        tint = MaterialTheme.colorScheme.onPrimary
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "核对分账明细",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Text(
                        text = "识别来源：${modeLabel(draft.detectedMode)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f)
                    )
                }
                if (isRunningOcr) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                }
            }
        }

        // ---------------- 滚动主体 ----------------
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. 模式切换（仅图片来源）
            if (draft.sourceImageUri != null) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "识别模式（切换后将重新识别图片）",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ModeChip("自动", OCR_MODE_AUTO, draft.mode, isRunningOcr, onRescanWithMode)
                            ModeChip("纸质小票", OCR_MODE_RECEIPT, draft.mode, isRunningOcr, onRescanWithMode)
                            ModeChip("外卖截图", OCR_MODE_TAKEOUT, draft.mode, isRunningOcr, onRescanWithMode)
                        }
                        if (isRunningOcr) {
                            Text(
                                text = "正在重新识别…",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }

            // 2. diff 预警
            draft.diffCents?.takeIf { it != 0 }?.let { diff ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "OCR 明细汇总与实付总额相差 ${MoneyFormat.formatCents(abs(diff))}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "请核对商品、配送费或满减金额后再保存。",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            // 3. 基本信息
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = draft.title,
                        onValueChange = onTitleChange,
                        label = { Text("分账标题") },
                        singleLine = true,
                        enabled = !isSubmitting,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        text = "垫付人",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        groupMembers.forEach { member ->
                            FilterChip(
                                selected = draft.payerName == member,
                                onClick = { onPayerChange(member) },
                                label = { Text(member) },
                                enabled = !isSubmitting
                            )
                        }
                    }
                }
            }

            // 4. 商品明细
            Text(
                text = "商品明细（${draft.items.size} 行）",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )

            draft.items.forEachIndexed { index, item ->
                ItemEditorCard(
                    index = index,
                    item = item,
                    groupMembers = groupMembers,
                    errorMessage = if (invalid != null && invalid.itemIndex == index) {
                        invalid.message
                    } else {
                        null
                    },
                    enabled = !isSubmitting,
                    onRemove = { onRemoveItem(item.localId) },
                    onNameChange = { onItemNameChange(item.localId, it) },
                    onPriceChange = { onItemPriceChange(item.localId, it) },
                    onToggleParticipant = { member -> onToggleItemParticipant(item.localId, member) },
                    onSelectAll = { onSelectAllParticipants(item.localId) }
                )
            }

            OutlinedButton(
                onClick = onAddItem,
                enabled = !isSubmitting,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("+ 添加商品")
            }

            // 5. 附加费与优惠
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "附加费与优惠",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    OutlinedTextField(
                        value = draft.feeYuan,
                        onValueChange = onFeeYuanChange,
                        label = { Text("配送 / 打包等附加费（元）") },
                        singleLine = true,
                        enabled = !isSubmitting,
                        isError = draft.extraFeeError != null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = draft.discountYuan,
                        onValueChange = onDiscountYuanChange,
                        label = { Text("满减 / 红包优惠（元）") },
                        singleLine = true,
                        enabled = !isSubmitting,
                        isError = draft.extraFeeError != null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth()
                    )
                    draft.extraFeeError?.let { message ->
                        Text(
                            text = message,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Text(
                        text = extraFeeSummary(draft.computedExtraFeeCents),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 6. 实时试算
            when {
                draft.extraFeeError != null -> GuardCard(
                    title = "请先修正附加费 / 优惠金额",
                    detail = draft.extraFeeError.orEmpty()
                )

                invalid != null -> GuardCard(
                    title = "还差一点就能保存",
                    detail = invalid.message
                )

                valid != null -> ResultCard(valid)

                else -> Unit
            }

            // 7. OCR 原始识别行
            if (draft.rawLines.isNotEmpty()) {
                TextButton(onClick = { rawLinesExpanded = !rawLinesExpanded }) {
                    Text(
                        if (rawLinesExpanded) {
                            "收起 OCR 原始识别行"
                        } else {
                            "查看 OCR 原始识别行（${draft.rawLines.size} 行）"
                        }
                    )
                }
                if (rawLinesExpanded) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            draft.rawLines.forEach { line ->
                                Text(
                                    text = line,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // 8. 提交
            Button(
                onClick = onSubmit,
                enabled = canSubmit,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                if (isSubmitting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                }
                Text(
                    text = if (isSubmitting) "保存中…" else "保存分账单",
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

// ---------------- 组件 ----------------

@Composable
private fun ModeChip(
    label: String,
    mode: String,
    currentMode: String,
    isRunningOcr: Boolean,
    onRescanWithMode: (mode: String) -> Unit
) {
    FilterChip(
        selected = currentMode == mode,
        onClick = { onRescanWithMode(mode) },
        label = { Text(label) },
        enabled = !isRunningOcr
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ItemEditorCard(
    index: Int,
    item: EditableSplitItem,
    groupMembers: List<String>,
    errorMessage: String?,
    enabled: Boolean,
    onRemove: () -> Unit,
    onNameChange: (String) -> Unit,
    onPriceChange: (String) -> Unit,
    onToggleParticipant: (String) -> Unit,
    onSelectAll: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "第 ${index + 1} 项",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onRemove, enabled = enabled) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = "删除该商品",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            OutlinedTextField(
                value = item.name,
                onValueChange = onNameChange,
                label = { Text("商品名称") },
                singleLine = true,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth()
            )

            OutlinedTextField(
                value = item.priceYuan,
                onValueChange = onPriceChange,
                label = { Text("金额（元）") },
                singleLine = true,
                enabled = enabled,
                isError = errorMessage != null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "参与室友",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onSelectAll, enabled = enabled) {
                    Text("全员平摊")
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                groupMembers.forEach { member ->
                    FilterChip(
                        selected = member in item.participants,
                        onClick = { onToggleParticipant(member) },
                        label = { Text(member) },
                        enabled = enabled
                    )
                }
            }

            errorMessage?.let { message ->
                Text(
                    text = message,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun GuardCard(title: String, detail: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )
            Text(text = detail, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun ResultCard(valid: SplitValidationResult.Valid) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "实付总计 ${MoneyFormat.formatCents(valid.totalCents)}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            valid.previewPerPersonCents.forEach { (member, cents) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = member,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = MoneyFormat.formatCents(cents),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

private fun modeLabel(mode: String?): String = when (mode) {
    OCR_MODE_RECEIPT -> "纸质小票"
    OCR_MODE_TAKEOUT -> "外卖截图"
    OCR_MODE_AUTO -> "自动"
    null -> "手动记账"
    else -> mode
}

private fun extraFeeSummary(extraFeeCents: Int): String = when {
    extraFeeCents > 0 -> "净附加费 +${MoneyFormat.formatCents(extraFeeCents)}"
    extraFeeCents < 0 -> "净优惠 ${MoneyFormat.formatCents(extraFeeCents)}"
    else -> "无附加费与优惠"
}
