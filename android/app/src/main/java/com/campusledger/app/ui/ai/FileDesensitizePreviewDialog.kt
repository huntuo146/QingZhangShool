package com.campusledger.app.ui.ai

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.campusledger.app.R
import com.campusledger.app.core.AmountFormatter
import com.campusledger.app.data.remote.dto.DesensitizedBillRowOut
import com.campusledger.app.ui.components.LedgerBadge
import com.campusledger.app.ui.components.LedgerCardInset
import com.campusledger.app.ui.components.LedgerHairlineDivider
import com.campusledger.app.ui.components.LedgerPrimaryButton
import com.campusledger.app.ui.components.LedgerSecondaryButton
import com.campusledger.app.ui.components.LedgerSheetPickerHeader
import com.campusledger.app.ui.theme.LedgerShapes
import com.campusledger.app.ui.theme.LedgerSpacing
import com.campusledger.app.ui.theme.LedgerTheme

/**
 * 2.0 账单导出文件强脱敏预览 Sheet（Spec 4.7.2）：
 * - 三栏统计 Inset 块（有效记录数 / 脱敏替换处 / 移除表头行）
 * - 横向可滚的预览表格（日期 / 分类 / 脱敏描述 / 金额）
 * - 底部在线确认分析 + 离线规则简报兜底按钮
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileDesensitizePreviewDialog(
    pending: PendingBillFile,
    hasApiKey: Boolean,
    isAnalyzing: Boolean,
    onConfirmOnline: () -> Unit,
    onConfirmOffline: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LedgerTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val preview = pending.preview
    val stats = preview.redactionStats

    ModalBottomSheet(
        onDismissRequest = { if (!isAnalyzing) onDismiss() },
        sheetState = sheetState,
        containerColor = colors.sheet,
        shape = LedgerShapes.sheetTop,
        scrimColor = colors.scrim
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = LedgerSpacing.s20)
                .padding(bottom = LedgerSpacing.s24),
            verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)
        ) {
            LedgerSheetPickerHeader(title = stringResource(R.string.ai_preview_title), onClose = { if (!isAnalyzing) onDismiss() })

            // 三栏统计
            LedgerCardInset(contentPadding = PaddingValues(14.dp)) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    PreviewStatCol(value = preview.totalRows.toString(), label = stringResource(R.string.ai_preview_stat_rows), modifier = Modifier.weight(1f))
                    PreviewStatCol(value = stats.totalRedacted.toString(), label = stringResource(R.string.ai_preview_stat_redacted), modifier = Modifier.weight(1f))
                    PreviewStatCol(value = stats.headerLinesRemoved.toString(), label = stringResource(R.string.ai_preview_stat_headers), modifier = Modifier.weight(1f))
                }
            }

            Text(
                text = stringResource(R.string.ai_preview_desc),
                style = LedgerTheme.typography.caption,
                color = colors.textTertiary
            )

            // 预览表格
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = LedgerShapes.md,
                color = colors.card,
                border = BorderStroke(0.5.dp, colors.hairline),
                shadowElevation = 0.dp,
                tonalElevation = 0.dp
            ) {
                Column(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                    // 表头
                    Row(
                        modifier = Modifier
                            .background(colors.fieldFill)
                            .height(36.dp)
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(R.string.bill_field_date), style = LedgerTheme.typography.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.textSecondary, modifier = Modifier.width(60.dp))
                        Text(stringResource(R.string.bill_category_label), style = LedgerTheme.typography.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.textSecondary, modifier = Modifier.width(68.dp))
                        Text(stringResource(R.string.ai_preview_col_content), style = LedgerTheme.typography.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.textSecondary, modifier = Modifier.width(156.dp))
                        Text(stringResource(R.string.bills_amount_label), style = LedgerTheme.typography.caption.copy(fontWeight = FontWeight.SemiBold), color = colors.textSecondary, textAlign = TextAlign.End, modifier = Modifier.width(76.dp))
                    }

                    if (preview.previewRows.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .width(384.dp)
                                .padding(20.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(stringResource(R.string.ai_preview_empty), style = LedgerTheme.typography.caption, color = colors.textTertiary)
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .width(384.dp)
                                .heightIn(max = 220.dp)
                        ) {
                            items(preview.previewRows) { row ->
                                DesensitizedTableRow(row)
                                LedgerHairlineDivider()
                            }
                        }
                    }
                }
            }

            Text(
                text = stringResource(
                    R.string.ai_preview_sample_fmt,
                    preview.previewRows.size,
                    preview.totalRows,
                    preview.dateRange.ifBlank { stringResource(R.string.common_unknown) }
                ),
                style = LedgerTheme.typography.caption,
                color = colors.textTertiary
            )

            Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s8)) {
                if (hasApiKey) {
                    LedgerPrimaryButton(
                        text = stringResource(R.string.ai_preview_confirm_online),
                        loading = isAnalyzing,
                        height = 50.dp,
                        onClick = onConfirmOnline,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LedgerSecondaryButton(
                        text = stringResource(R.string.ai_preview_use_offline),
                        enabled = !isAnalyzing,
                        onClick = onConfirmOffline,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    LedgerPrimaryButton(
                        text = stringResource(R.string.ai_btn_generate_offline),
                        loading = isAnalyzing,
                        height = 50.dp,
                        onClick = onConfirmOffline,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewStatCol(value: String, label: String, modifier: Modifier = Modifier) {
    val colors = LedgerTheme.colors
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(text = value, style = LedgerTheme.typography.statAmount, color = colors.textPrimary)
        Text(text = label, style = LedgerTheme.typography.caption, color = colors.textSecondary, textAlign = TextAlign.Center)
    }
}

@Composable
private fun DesensitizedTableRow(row: DesensitizedBillRowOut) {
    val colors = LedgerTheme.colors
    val isIncome = row.direction == "income"
    val amountText = AmountFormatter.formatTransaction(
        row.amountCents,
        row.direction,
        currency = LedgerTheme.currency
    )

    Row(
        modifier = Modifier
            .height(40.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = row.date.takeLast(5),
            style = LedgerTheme.typography.caption,
            color = colors.textSecondary,
            modifier = Modifier.width(60.dp)
        )
        Text(
            text = row.category,
            style = LedgerTheme.typography.caption,
            color = colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(68.dp)
        )
        Box(modifier = Modifier.width(156.dp)) {
            if (row.redactedDesc.contains("[")) {
                LedgerBadge(
                    text = row.redactedDesc.take(24),
                    containerColor = colors.fieldFill,
                    contentColor = colors.textSecondary
                )
            } else {
                Text(
                    text = row.redactedDesc.ifBlank { "-" },
                    style = LedgerTheme.typography.caption,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text(
            text = amountText,
            style = LedgerTheme.typography.caption.copy(fontWeight = FontWeight.Medium),
            color = if (isIncome) colors.income else colors.textPrimary,
            textAlign = TextAlign.End,
            modifier = Modifier.width(76.dp)
        )
    }
}
