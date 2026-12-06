package com.campusledger.app.ui.ai

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campusledger.app.core.BillFileValidator
import com.campusledger.app.data.remote.dto.AIReportOut
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.InputStream

private val ORDERED_LIST_PATTERN = Regex("^(\\d+)[.)]\\s+(.*)$")

/**
 * AI 消费顾问页：月度分析、账单文件强脱敏预览、报告阅读与历史列表。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiAdvisorScreen(
    viewModel: AiViewModel,
    onNavigateToSettings: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // 从设置页配完 Key 返回时刷新配置快照
    LaunchedEffect(Unit) { viewModel.refreshConfigSnapshot() }

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage
        if (!message.isNullOrBlank()) {
            onShowSnackbar(message)
            viewModel.consumeSnackbar()
        }
    }

    val pickFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult

        scope.launch {
            val meta = withContext(Dispatchers.IO) { queryFileMeta(context, uri) }
            val displayName = meta.first ?: uri.lastPathSegment ?: "bills.csv"
            val sizeBytes = meta.second

            val validation = BillFileValidator.validate(displayName, sizeBytes)
            val validName = validation.getOrNull()
            if (validName == null) {
                onShowSnackbar(validation.exceptionOrNull()?.message ?: "文件校验失败")
                return@launch
            }

            val maxBytes = BillFileValidator.MAX_BILL_FILE_BYTES + 1L
            val bytes = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        readBytesLimited(input, maxBytes)
                    }
                }.getOrNull()
            }
            if (bytes == null) {
                onShowSnackbar("读取文件失败，或文件超过 10MB 上限")
                return@launch
            }

            viewModel.previewBillFile(validName, bytes)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. 当前 AI 状态条
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "AI 消费顾问",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (uiState.hasApiKey) {
                                "当前模型：${uiState.currentModelLabel}"
                            } else {
                                "未配置 API Key，可使用离线规则简报"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = onNavigateToSettings) {
                        Text("去配置")
                    }
                }
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (uiState.desensitized) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    },
                    contentColor = if (uiState.desensitized) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onErrorContainer
                    }
                ) {
                    Text(
                        text = if (uiState.desensitized) "隐私脱敏：已开启" else "隐私脱敏：已关闭",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        // 2. 缺 Key 引导
        if (!uiState.hasApiKey || uiState.missingKeyBannerMessage != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.tertiaryContainer,
                contentColor = MaterialTheme.colorScheme.onTertiaryContainer
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = uiState.missingKeyBannerMessage
                            ?: "尚未配置 AI API Key。在线分析需要 Key，也可以直接生成离线规则简报。",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onNavigateToSettings,
                            enabled = !uiState.isAnalyzing
                        ) {
                            Text("前往配置 API Key")
                        }
                        OutlinedButton(
                            onClick = { viewModel.analyzeMonthly(forceOfflineFallback = true) },
                            enabled = !uiState.isAnalyzing
                        ) {
                            Text("一键生成离线规则简报")
                        }
                    }
                }
            }
        }

        // 3. 点评人设
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "点评风格",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AiPresets.personas.forEach { persona ->
                        FilterChip(
                            selected = uiState.persona == persona.id,
                            onClick = { viewModel.selectPersona(persona.id) },
                            label = { Text(persona.label) },
                            enabled = !uiState.isAnalyzing
                        )
                    }
                }
            }
        }

        // 4. 按月账单洞察
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "按月账单洞察",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = viewModel::prevMonth,
                        enabled = !uiState.isAnalyzing
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ChevronLeft,
                            contentDescription = "上月"
                        )
                    }
                    Text(
                        text = uiState.monthLabel,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = viewModel::nextMonth,
                        enabled = !uiState.isAnalyzing
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ChevronRight,
                            contentDescription = "下月"
                        )
                    }
                }

                Button(
                    onClick = { viewModel.analyzeMonthly(forceOfflineFallback = false) },
                    enabled = !uiState.isAnalyzing,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (uiState.isAnalyzing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Text(text = "  分析中…")
                    } else {
                        Text("生成本月 AI 消费分析")
                    }
                }

                OutlinedButton(
                    onClick = { viewModel.analyzeMonthly(forceOfflineFallback = true) },
                    enabled = !uiState.isAnalyzing,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("离线规则简报")
                }
            }
        }

        // 5. 账单文件强脱敏分析
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "读取账单导出文件分析（自动强脱敏）",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "直接选择微信 / 支付宝导出的 CSV / XLSX，先在本地查看脱敏计数与样本，确认无误再发给 AI。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = {
                        pickFileLauncher.launch(
                            arrayOf(
                                "text/csv",
                                "text/comma-separated-values",
                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                "application/octet-stream",
                                "*/*"
                            )
                        )
                    },
                    enabled = !uiState.isDesensitizingFile && !uiState.isAnalyzing,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (uiState.isDesensitizingFile) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Text(text = "  正在脱敏预览…")
                    } else {
                        Text("选择账单文件并预览脱敏")
                    }
                }
            }
        }

        // 6. 错误提示（可重试）
        uiState.errorMessage?.let { message ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                    TextButton(onClick = viewModel::loadReports) {
                        Text("重新加载报告")
                    }
                }
            }
        }

        // 7. 当前报告
        uiState.selectedReport?.let { report ->
            ReportCard(report = report)
        }

        // 8. 历史报告
        if (uiState.isLoadingReports || uiState.reports.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "历史报告（${uiState.reports.size}）",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (uiState.isLoadingReports) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                }
            }
            uiState.reports.forEach { report ->
                HistoryRow(
                    report = report,
                    selected = report.id == uiState.selectedReport?.id,
                    onClick = { viewModel.selectReport(report) }
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }

    // 8. 脱敏预览弹窗
    val pending = uiState.pendingFilePreview
    if (pending != null) {
        FileDesensitizePreviewDialog(
            fileName = pending.fileName,
            preview = pending.preview,
            hasApiKey = uiState.hasApiKey,
            isAnalyzing = uiState.isAnalyzing,
            onDismiss = viewModel::dismissFilePreview,
            onConfirmOnlineAnalyze = {
                viewModel.confirmAnalyzePendingFile(forceOfflineFallback = false)
            },
            onConfirmOfflineFallback = {
                viewModel.confirmAnalyzePendingFile(forceOfflineFallback = true)
            }
        )
    }
}

// ---------------- 报告展示 ----------------

@Composable
private fun ReportCard(report: AIReportOut) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                ) {
                    Text(
                        text = sourceLabelOf(report.sourceType),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = report.createdAt.take(10),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = "${report.modelName.ifBlank { "未知模型" }} · " +
                    AiPresets.personaLabel(report.persona) +
                    if (report.yearMonth.isNotBlank()) " · ${report.yearMonth}" else "",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text(
                text = if (report.desensitized) "隐私脱敏：已开启" else "隐私脱敏：已关闭",
                style = MaterialTheme.typography.labelSmall,
                color = if (report.desensitized) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.error
                }
            )

            report.redactionStats?.let { stats ->
                Text(
                    text = "本次共脱敏 ${stats.totalRedacted} 处敏感信息",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            MarkdownText(markdown = report.reportMarkdown)
        }
    }
}

@Composable
private fun HistoryRow(report: AIReportOut, selected: Boolean, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (selected) 0.dp else 1.dp)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = sourceLabelOf(report.sourceType) +
                        (if (report.yearMonth.isNotBlank()) " · ${report.yearMonth}" else ""),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "${report.modelName.ifBlank { "未知模型" }} · ${report.createdAt.take(10)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (selected) {
                Text(
                    text = "查看中",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

/** 轻量 Markdown 渲染：标题 / 列表 / `**加粗**`，零第三方依赖 */
@Composable
private fun MarkdownText(markdown: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        markdown.lines().forEach { rawLine ->
            val line = rawLine.trimEnd()
            when {
                line.isBlank() -> Spacer(modifier = Modifier.height(4.dp))

                line.startsWith("### ") -> Text(
                    text = inlineBold(line.removePrefix("### ")),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )

                line.startsWith("## ") -> Text(
                    text = inlineBold(line.removePrefix("## ")),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )

                line.startsWith("# ") -> Text(
                    text = inlineBold(line.removePrefix("# ")),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )

                line.startsWith("- ") || line.startsWith("* ") -> BulletRow(
                    marker = "•",
                    content = inlineBold(line.drop(2))
                )

                ORDERED_LIST_PATTERN.matches(line) -> {
                    val match = ORDERED_LIST_PATTERN.matchEntire(line)
                    BulletRow(
                        marker = "${match?.groupValues?.getOrNull(1) ?: "1"}.",
                        content = inlineBold(match?.groupValues?.getOrNull(2).orEmpty())
                    )
                }

                else -> Text(
                    text = inlineBold(line),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

@Composable
private fun BulletRow(marker: String, content: AnnotatedString) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = marker,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(end = 6.dp)
        )
        Text(
            text = content,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
    }
}

/** 解析段落内 `**加粗**` */
private fun inlineBold(text: String): AnnotatedString = buildAnnotatedString {
    var index = 0
    while (index < text.length) {
        val start = text.indexOf("**", index)
        if (start < 0) {
            append(text.substring(index))
            break
        }
        val end = text.indexOf("**", start + 2)
        if (end < 0) {
            append(text.substring(index))
            break
        }
        append(text.substring(index, start))
        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
            append(text.substring(start + 2, end))
        }
        index = end + 2
    }
}

// ---------------- 工具 ----------------

private fun sourceLabelOf(sourceType: String): String =
    if (sourceType == "exported_file") "文件分析" else "月度分析"

/** 读取系统文件选择器返回的文件名与大小 */
private fun queryFileMeta(context: Context, uri: Uri): Pair<String?, Long?> {
    var name: String? = null
    var size: Long? = null

    runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIndex >= 0 && !cursor.isNull(nameIndex)) {
                    name = cursor.getString(nameIndex)
                }
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                    size = cursor.getLong(sizeIndex)
                }
            }
        }
    }

    return name to size
}

/** 流式限长读取，超过上限返回 null，避免大文件 OOM */
private fun readBytesLimited(input: InputStream, maxBytes: Long): ByteArray? {
    val buffer = ByteArray(8192)
    val output = ByteArrayOutputStream()
    var total = 0L

    while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        total += read
        if (total > maxBytes) return null
        output.write(buffer, 0, read)
    }

    return output.toByteArray()
}
