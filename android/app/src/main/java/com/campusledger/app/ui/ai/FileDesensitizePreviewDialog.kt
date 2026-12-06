package com.campusledger.app.ui.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.campusledger.app.core.MoneyFormat
import com.campusledger.app.data.remote.dto.FileDesensitizePreviewOut

/**
 * 两步脱敏预览弹窗：先展示强脱敏结果，用户确认后才把文件发给 AI。
 */
@Composable
fun FileDesensitizePreviewDialog(
    fileName: String,
    preview: FileDesensitizePreviewOut,
    hasApiKey: Boolean,
    isAnalyzing: Boolean,
    onDismiss: () -> Unit,
    onConfirmOnlineAnalyze: () -> Unit,
    onConfirmOfflineFallback: () -> Unit
) {
    val stats = preview.redactionStats

    val nonZeroStats = buildList {
        add("手机号" to stats.phoneCount)
        add("身份证号" to stats.idCardCount)
        add("长单号 / 卡号" to stats.longNumberCount)
        add("邮箱" to stats.emailCount)
        add("宿舍地址" to stats.addressCount)
        add("个人转账姓名" to stats.personalTransferCount)
    }.filter { it.second > 0 }

    AlertDialog(
        onDismissRequest = { if (!isAnalyzing) onDismiss() },
        title = { Text("账单文件脱敏预览") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 1. 元信息
                Text(
                    text = fileName.ifBlank { "未命名账单文件" },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "来源：${sourceLabel(preview.detectedSource)} · " +
                        "日期范围：${preview.dateRange.ifBlank { "未知" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "解析 ${preview.totalRows} 行 · 跳过 ${preview.skippedCount} 行",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // 2. 隐私脱敏统计
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (stats.headerStripped) {
                                "已剥离表头（${stats.headerLinesRemoved} 行）"
                            } else {
                                "未检测到表头"
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "累计已脱敏 ${stats.totalRedacted} 处",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (nonZeroStats.isEmpty()) {
                            Text(
                                text = "未检测到手机号 / 身份证等敏感字段",
                                style = MaterialTheme.typography.labelSmall
                            )
                        } else {
                            nonZeroStats.forEach { (label, count) ->
                                Text(
                                    text = "· $label：$count 处",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                    }
                }

                // 3. 前 15 行脱敏样本
                if (preview.previewRows.isNotEmpty()) {
                    Text(
                        text = "脱敏样本（前 ${minOf(15, preview.previewRows.size)} 行）",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    preview.previewRows.take(15).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${row.date} · ${row.category}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = row.redactedDesc.ifBlank { "（空）" },
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Text(
                                text = if (row.direction == "income") {
                                    "+${MoneyFormat.formatCents(row.amountCents)}"
                                } else {
                                    "-${MoneyFormat.formatCents(row.amountCents)}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (hasApiKey) {
                TextButton(
                    onClick = onConfirmOnlineAnalyze,
                    enabled = !isAnalyzing
                ) {
                    if (isAnalyzing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        Text(text = "  分析中…")
                    } else {
                        Text("确认脱敏，AI 分析")
                    }
                }
            } else {
                Text(
                    text = "未配置 Key，可先生成离线简报",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        },
        dismissButton = {
            Row {
                TextButton(
                    onClick = onConfirmOfflineFallback,
                    enabled = !isAnalyzing
                ) {
                    Text("离线规则简报")
                }
                TextButton(onClick = onDismiss, enabled = !isAnalyzing) {
                    Text("取消")
                }
            }
        }
    )
}

private fun sourceLabel(source: String): String = when (source.lowercase()) {
    "wechat" -> "微信"
    "alipay" -> "支付宝"
    "standard" -> "标准账单"
    else -> source.ifBlank { "未知来源" }
}
