package com.campusledger.app.ui.ai

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campusledger.app.R
import com.campusledger.app.core.AmountFormatter
import com.campusledger.app.core.BillFileValidator
import com.campusledger.app.core.BillUploadStaging
import com.campusledger.app.data.remote.dto.AIReportOut
import com.campusledger.app.ui.components.BannerTone
import com.campusledger.app.ui.components.FilterPill
import com.campusledger.app.ui.components.GroupSectionHeader
import com.campusledger.app.ui.components.LedgerBanner
import com.campusledger.app.ui.components.LedgerCardContent
import com.campusledger.app.ui.components.LedgerCardList
import com.campusledger.app.ui.components.LedgerEmptyState
import com.campusledger.app.ui.components.LedgerHairlineDivider
import com.campusledger.app.ui.components.LedgerOutlineButton
import com.campusledger.app.ui.components.LedgerPrimaryButton
import com.campusledger.app.ui.components.LedgerSecondaryButton
import com.campusledger.app.ui.components.LedgerSheetPickerHeader
import com.campusledger.app.ui.components.LedgerSubTopBar
import com.campusledger.app.ui.components.LedgerTextField
import com.campusledger.app.ui.components.MonthSwitcherBar
import com.campusledger.app.ui.components.SegmentedControl
import com.campusledger.app.ui.components.SkeletonBox
import com.campusledger.app.ui.theme.AdaptiveCenteredContainer
import com.campusledger.app.ui.theme.LedgerMotion
import com.campusledger.app.ui.theme.LedgerShapes
import com.campusledger.app.ui.theme.LedgerSpacing
import com.campusledger.app.ui.theme.LedgerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class AnalyzeSourceMode { MONTHLY, FILE }

private val ORDERED_LIST_PATTERN = Regex("^(\\d+)[.)]\\s+(.*)$")

/**
 * 2.0 AI 消费顾问页（Spec 4.7 + 自定义分析人设）：
 * - 清爽二级顶栏 + 右侧「历史」弹出历史报告 Sheet
 * - 顾问风格 4 段 Segmented：温和 | 理性 | 毒舌 | 自定义（展开输入框 + 灵感词）
 * - 分析内容双单选卡（月度分析 / 导出账单文件两步脱敏）
 * - 长文 Markdown 报告直接在画布上排布（25sp 行高、3dp 品牌色引用条、隐私遮挡联动）
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AiAdvisorScreen(
    viewModel: AiViewModel,
    onNavigateBack: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LedgerTheme.colors
    val layout = LedgerTheme.layout
    val isPrivate = LedgerTheme.isPrivacyMode
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val leftPaneScrollState = rememberScrollState()
    val rightPaneScrollState = rememberScrollState()

    var sourceMode by remember { mutableStateOf(AnalyzeSourceMode.MONTHLY) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var renamingReport by remember { mutableStateOf<AIReportOut?>(null) }
    var deletingReport by remember { mutableStateOf<AIReportOut?>(null) }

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
            val validation = BillFileValidator.validate(displayName, meta.second)
            val validName = validation.getOrNull()
            if (validName == null) {
                onShowSnackbar(validation.exceptionOrNull()?.message ?: "文件校验失败")
                return@launch
            }
            val staged = withContext(Dispatchers.IO) {
                BillUploadStaging.stageBillUriToTempFile(
                    context = context,
                    uri = uri,
                    validFileName = validName
                )
            }
            val tempFile = staged.getOrNull()
            if (tempFile == null) {
                onShowSnackbar(staged.exceptionOrNull()?.message ?: "读取文件失败，请重新选择")
                return@launch
            }
            viewModel.previewBillTempFile(validName, tempFile)
        }
    }

    val launchFilePick = {
        pickFileLauncher.launch(
            arrayOf(
                "text/csv",
                "text/comma-separated-values",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/octet-stream",
                "*/*"
            )
        )
    }

    val actionControlsContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (sourceMode == AnalyzeSourceMode.FILE) {
                Text(
                    text = "1 选择并预览脱敏   —   2 确认生成报告",
                    style = LedgerTheme.typography.caption,
                    color = colors.textSecondary
                )
            }
            LedgerPrimaryButton(
                text = when {
                    uiState.isAnalyzing -> "正在分析…"
                    uiState.isDesensitizingFile -> "正在脱敏解析…"
                    sourceMode == AnalyzeSourceMode.FILE -> "选择账单文件并预览脱敏"
                    uiState.hasApiKey -> "生成分析报告"
                    else -> "生成离线规则简报"
                },
                loading = uiState.isAnalyzing || uiState.isDesensitizingFile,
                height = 52.dp,
                onClick = {
                    if (sourceMode == AnalyzeSourceMode.FILE) {
                        launchFilePick()
                    } else {
                        viewModel.analyzeMonthly(forceOfflineFallback = !uiState.hasApiKey)
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = if (uiState.hasApiKey) {
                    "${uiState.currentModelLabel} · ${uiState.generationSummary}"
                } else {
                    "未配置 API Key（使用免费离线规则简报，可在设置页配置大模型）"
                },
                style = LedgerTheme.typography.caption,
                color = colors.textTertiary,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onNavigateToSettings)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }

    val configControlsContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)
        ) {
            uiState.missingKeyBannerMessage?.let { msg ->
                LedgerBanner(
                    title = msg,
                    tone = BannerTone.Info,
                    actionLabel = "去配置",
                    onAction = onNavigateToSettings
                )
            }

            uiState.errorMessage?.let { err ->
                LedgerBanner(
                    title = err,
                    tone = BannerTone.Danger,
                    actionLabel = "重试",
                    onAction = { viewModel.analyzeMonthly(forceOfflineFallback = !uiState.hasApiKey) }
                )
            }

            // ---------------- 1. 顾问风格（含自定义人设） ----------------
            Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s8)) {
                GroupSectionHeader(text = "顾问风格", modifier = Modifier.padding(horizontal = 0.dp))
                SegmentedControl(
                    options = AiPresets.personas.map { it.id to it.label },
                    selected = uiState.persona,
                    onSelect = viewModel::selectPersona,
                    height = 40.dp,
                    modifier = Modifier.fillMaxWidth()
                )
                Crossfade(
                    targetState = uiState.persona,
                    animationSpec = tween(LedgerMotion.SHORT_MS),
                    label = "personaDesc"
                ) { p ->
                    Text(
                        text = personaDescription(p),
                        style = LedgerTheme.typography.caption,
                        color = colors.textSecondary
                    )
                }

                AnimatedVisibility(
                    visible = uiState.persona == AiPresets.PERSONA_CUSTOM,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier.padding(top = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        LedgerTextField(
                            value = uiState.customPersonaPrompt,
                            onValueChange = viewModel::updateCustomPersonaPrompt,
                            label = "自定义分析人设提示词",
                            placeholder = "例如：像严厉的理财教练，每条建议都要给出每周具体省钱金额",
                            singleLine = false,
                            minLines = 2,
                            maxLines = 4,
                            helperText = "自动保存，发送给 AI 时将严格按此风格复盘你的账单"
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                "严厉理财教练" to "像严厉的理财教练，直指冲动消费并给出每周省钱目标金额",
                                "攒钱买设备规划师" to "以帮我半年攒够买电脑/手机资金为目标，拆解可压缩开销",
                                "温柔学姐" to "像贴心的学姐，语气温暖有共情，给出轻松易坚持的省钱小习惯"
                            ).forEach { (chipLabel, promptText) ->
                                FilterPill(
                                    label = chipLabel,
                                    selected = uiState.customPersonaPrompt == promptText,
                                    height = 30.dp,
                                    onClick = { viewModel.updateCustomPersonaPrompt(promptText) }
                                )
                            }
                        }
                    }
                }
            }

            // ---------------- 2. 分析内容双单选卡 ----------------
            Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)) {
                GroupSectionHeader(text = "分析内容", modifier = Modifier.padding(horizontal = 0.dp))

                SourceOptionCard(
                    selected = sourceMode == AnalyzeSourceMode.MONTHLY,
                    title = "月度分析",
                    subtitle = "基于 ${uiState.monthLabel} 的分类汇总与趋势，不上传原始敏感明细",
                    onClick = { sourceMode = AnalyzeSourceMode.MONTHLY }
                ) {
                    if (sourceMode == AnalyzeSourceMode.MONTHLY) {
                        Spacer(modifier = Modifier.height(10.dp))
                        MonthSwitcherBar(
                            selectedMonth = uiState.selectedMonth,
                            onPrevMonth = viewModel::prevMonth,
                            onNextMonth = viewModel::nextMonth,
                            onSelectMonth = viewModel::selectMonth
                        )
                    }
                }

                SourceOptionCard(
                    selected = sourceMode == AnalyzeSourceMode.FILE,
                    title = "账单文件深度分析",
                    subtitle = "支持微信 / 支付宝导出文件（最大 ${BillFileValidator.MAX_BILL_FILE_MB}MB），发送前强脱敏预览，分析完服务器即刻销毁原文件",
                    onClick = { sourceMode = AnalyzeSourceMode.FILE }
                )
            }
        }
    }

    val reportContent: @Composable (Boolean) -> Unit = { showEmptyHint ->
        if (uiState.isAnalyzing) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)
            ) {
                Text(
                    text = "正在分析 ${uiState.monthLabel} 账单，约需 15–25 秒…",
                    style = LedgerTheme.typography.caption,
                    color = colors.textSecondary
                )
                repeat(3) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SkeletonBox(modifier = Modifier.width(140.dp).height(18.dp))
                        SkeletonBox(modifier = Modifier.fillMaxWidth().height(14.dp))
                        SkeletonBox(modifier = Modifier.fillMaxWidth(0.88f).height(14.dp))
                        SkeletonBox(modifier = Modifier.fillMaxWidth(0.72f).height(14.dp))
                    }
                }
            }
        } else {
            val report = uiState.selectedReport
            if (report != null) {
                EditorialReportSection(
                    report = report,
                    privacyMode = isPrivate,
                    onCopyFull = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("campus_ledger_ai", report.reportMarkdown))
                        onShowSnackbar("报告全文已复制")
                    },
                    onShare = {
                        scope.launch {
                            val sharedFile = withContext(Dispatchers.IO) {
                                runCatching {
                                    val exportsDir = File(context.cacheDir, "exports")
                                    if (!exportsDir.exists()) exportsDir.mkdirs()
                                    val file = File(exportsDir, "ai_report_${report.id}.md")
                                    file.writeText(report.reportMarkdown, Charsets.UTF_8)
                                    file
                                }.getOrNull()
                            }
                            when {
                                sharedFile == null -> onShowSnackbar("生成报告分享文件失败")
                                !shareReportFile(context, sharedFile, report.displayTitle) ->
                                    onShowSnackbar("未能调起系统分享")
                            }
                        }
                    },
                    onRegenerate = {
                        viewModel.analyzeMonthly(forceOfflineFallback = !uiState.hasApiKey)
                    },
                    onRename = { renamingReport = report },
                    onDelete = { deletingReport = report }
                )
            } else if (showEmptyHint) {
                LedgerCardContent {
                    LedgerEmptyState(
                        icon = Icons.Rounded.QueryStats,
                        title = "准备好开始消费复盘",
                        subtitle = "在左侧选择顾问风格与分析内容，点击生成即可在这里沉浸阅读你的专属消费报告。"
                    )
                }
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.canvas,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            LedgerSubTopBar(
                title = stringResource(R.string.ai_title),
                onNavigateBack = onNavigateBack,
                showBottomHairline = if (layout.useTwoPane) {
                    leftPaneScrollState.value > 0 || rightPaneScrollState.value > 0
                } else {
                    scrollState.value > 0
                },
                actions = {
                    TextButton(onClick = { showHistorySheet = true }) {
                        Text("历史", style = LedgerTheme.typography.chip, color = colors.brand)
                    }
                }
            )
        },
        bottomBar = {
            if (!layout.useTwoPane) {
                // 手机与中屏吸底操作栏（Spec 4.7.1）
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(colors.canvas)
                        .navigationBarsPadding()
                        .imePadding()
                ) {
                    LedgerHairlineDivider()
                    AdaptiveCenteredContainer(maxWidth = layout.singleColumnMaxWidth) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = layout.horizontalPadding, vertical = 12.dp)
                        ) {
                            actionControlsContent()
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        if (layout.useTwoPane) {
            // 平板宽屏左右双栏工作台：左侧参数与操作面板，右侧黄金行宽沉浸阅读区
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .navigationBarsPadding()
                    .imePadding()
            ) {
                Column(
                    modifier = Modifier
                        .width(380.dp)
                        .fillMaxHeight()
                        .verticalScroll(leftPaneScrollState)
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s20)
                ) {
                    configControlsContent()
                    LedgerHairlineDivider()
                    actionControlsContent()
                    Spacer(modifier = Modifier.height(16.dp))
                }

                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(0.5.dp)
                        .background(colors.hairline)
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .verticalScroll(rightPaneScrollState)
                        .padding(horizontal = 32.dp, vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 760.dp)
                    ) {
                        reportContent(true)
                    }
                    Spacer(modifier = Modifier.height(28.dp))
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .verticalScroll(scrollState)
                    .padding(horizontal = layout.horizontalPadding, vertical = LedgerSpacing.s12),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                AdaptiveCenteredContainer(maxWidth = layout.singleColumnMaxWidth) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)
                    ) {
                        configControlsContent()
                        if (uiState.isAnalyzing || uiState.selectedReport != null) {
                            Spacer(modifier = Modifier.height(8.dp))
                            if (!uiState.isAnalyzing) {
                                LedgerHairlineDivider()
                                Spacer(modifier = Modifier.height(4.dp))
                            }
                            reportContent(false)
                        }
                        Spacer(modifier = Modifier.height(24.dp))
                    }
                }
            }
        }
    }

    // 脱敏预览 Sheet
    uiState.pendingFilePreview?.let { pending ->
        FileDesensitizePreviewDialog(
            pending = pending,
            hasApiKey = uiState.hasApiKey,
            isAnalyzing = uiState.isAnalyzing,
            onConfirmOnline = { viewModel.confirmAnalyzePendingFile(forceOfflineFallback = false) },
            onConfirmOffline = { viewModel.confirmAnalyzePendingFile(forceOfflineFallback = true) },
            onDismiss = viewModel::dismissFilePreview
        )
    }

    // 历史报告 Sheet（Spec 4.7.4）
    if (showHistorySheet) {
        ModalBottomSheet(
            onDismissRequest = { showHistorySheet = false },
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
                verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)
            ) {
                LedgerSheetPickerHeader(title = "历史报告", onClose = { showHistorySheet = false })
                if (uiState.reports.isEmpty()) {
                    LedgerEmptyState(
                        icon = Icons.Rounded.QueryStats,
                        title = "还没有生成过报告",
                        subtitle = "点击下方「生成分析报告」即可沉淀你的月度消费复盘。"
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                    ) {
                        item {
                            LedgerCardList {
                                uiState.reports.forEachIndexed { idx, item ->
                                    val sourceLabel = if (item.sourceType == "exported_file") "账单文件" else "月度分析"
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                viewModel.selectReport(item)
                                                showHistorySheet = false
                                            }
                                            .padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                            Text(
                                                text = item.displayTitle,
                                                style = LedgerTheme.typography.listTitle,
                                                color = if (item.id == uiState.selectedReport?.id) colors.brand else colors.textPrimary
                                            )
                                            Text(
                                                text = "${AiPresets.personaLabel(item.persona)}   $sourceLabel   ${item.createdAt.take(10)}",
                                                style = LedgerTheme.typography.caption,
                                                color = colors.textSecondary
                                            )
                                        }
                                        Box(modifier = Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                                            IconButton(
                                                onClick = {
                                                    renamingReport = item
                                                    showHistorySheet = false
                                                }
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Edit,
                                                    contentDescription = "重命名报告",
                                                    tint = colors.textSecondary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                        Box(modifier = Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                                            IconButton(
                                                onClick = {
                                                    deletingReport = item
                                                    showHistorySheet = false
                                                }
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.DeleteOutline,
                                                    contentDescription = "删除报告",
                                                    tint = colors.danger,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                    if (idx < uiState.reports.lastIndex) {
                                        LedgerHairlineDivider(startIndent = 16.dp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    // 重命名报告 Dialog
    renamingReport?.let { report ->
        var renameInput by remember(report.id) { mutableStateOf(report.displayTitle) }
        val trimmedInput = renameInput.trim()
        AlertDialog(
            onDismissRequest = { renamingReport = null },
            containerColor = colors.sheet,
            shape = LedgerShapes.dialog,
            title = {
                Text(
                    text = "重命名报告",
                    style = LedgerTheme.typography.barTitle,
                    color = colors.textPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LedgerTextField(
                        value = renameInput,
                        onValueChange = { if (it.length <= 64) renameInput = it },
                        label = "报告标题",
                        placeholder = "例如：12 月食堂复盘",
                        helperText = "1–64 个字符，保存后可在历史报告中看到"
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = trimmedInput.isNotEmpty(),
                    onClick = {
                        viewModel.renameReport(report.id, trimmedInput) {
                            renamingReport = null
                        }
                    }
                ) {
                    Text("保存", style = LedgerTheme.typography.label, color = colors.brand)
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingReport = null }) {
                    Text("取消", style = LedgerTheme.typography.body, color = colors.textSecondary)
                }
            }
        )
    }

    // 删除报告确认 Dialog
    deletingReport?.let { report ->
        AlertDialog(
            onDismissRequest = { deletingReport = null },
            containerColor = colors.sheet,
            shape = LedgerShapes.dialog,
            title = {
                Text(
                    text = "删除报告",
                    style = LedgerTheme.typography.barTitle,
                    color = colors.textPrimary
                )
            },
            text = {
                Text(
                    text = "删除后无法恢复该条消费复盘，确定删除「${report.displayTitle}」？",
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteReport(report.id) {
                            deletingReport = null
                        }
                    }
                ) {
                    Text("删除", style = LedgerTheme.typography.label, color = colors.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingReport = null }) {
                    Text("取消", style = LedgerTheme.typography.body, color = colors.textSecondary)
                }
            }
        )
    }
}

@Composable
private fun SourceOptionCard(
    selected: Boolean,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    extra: @Composable () -> Unit = {}
) {
    val colors = LedgerTheme.colors
    LedgerCardContent(
        borderColor = if (selected) colors.brand else colors.hairline,
        onClick = onClick,
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(20.dp)
                    .clip(CircleShape)
                    .border(
                        width = if (selected) 6.dp else 1.5.dp,
                        color = if (selected) colors.brand else colors.stroke,
                        shape = CircleShape
                    )
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    style = LedgerTheme.typography.cardTitle,
                    color = colors.textPrimary
                )
                Text(
                    text = subtitle,
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            }
        }
        extra()
    }
}

/** 画布直排长文 Markdown 报告（Spec 4.7.3） */
@Composable
private fun EditorialReportSection(
    report: AIReportOut,
    privacyMode: Boolean,
    onCopyFull: () -> Unit,
    onShare: () -> Unit,
    onRegenerate: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = LedgerTheme.colors
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = report.displayTitle,
                style = LedgerTheme.typography.cardAmount,
                color = colors.textPrimary,
                modifier = Modifier.weight(1f)
            )
            Box(modifier = Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                IconButton(onClick = onRename) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "重命名报告",
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Box(modifier = Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "删除报告",
                        tint = colors.danger,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
        Text(
            text = "${AiPresets.personaLabel(report.persona)}   ${report.modelName}   ${report.createdAt.take(16).replace("T", " ")}",
            style = LedgerTheme.typography.caption,
            color = colors.textTertiary
        )

        Spacer(modifier = Modifier.height(6.dp))

        val maskedMarkdown = remember(report.reportMarkdown, privacyMode) {
            AmountFormatter.maskYuanInText(report.reportMarkdown, privacyMode)
        }
        if (maskedMarkdown.isBlank()) {
            LedgerBanner(
                title = "该条历史报告正文为空（可能是上游模型当时返回异常），点击下方「重新生成」即可重新获取。",
                tone = BannerTone.Warning
            )
        } else {
            val lines = remember(maskedMarkdown) { maskedMarkdown.lines() }

            lines.forEach { rawLine ->
            val trimmed = rawLine.trim()
            when {
                trimmed.isEmpty() -> Spacer(modifier = Modifier.height(4.dp))
                trimmed == "---" || trimmed == "***" -> {
                    LedgerHairlineDivider(modifier = Modifier.padding(vertical = 8.dp))
                }
                trimmed.startsWith("### ") -> {
                    Text(
                        text = parseInlineBold(trimmed.removePrefix("### ")),
                        style = LedgerTheme.typography.reportH3,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                trimmed.startsWith("## ") -> {
                    Text(
                        text = parseInlineBold(trimmed.removePrefix("## ")),
                        style = LedgerTheme.typography.reportH2,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(top = 14.dp, bottom = 2.dp)
                    )
                }
                trimmed.startsWith("# ") -> {
                    Text(
                        text = parseInlineBold(trimmed.removePrefix("# ")),
                        style = LedgerTheme.typography.reportH1,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
                    )
                }
                trimmed.startsWith("> ") -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp))
                            .background(colors.brandContainer.copy(alpha = 0.5f))
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .heightIn(min = 44.dp)
                                .background(colors.brand)
                        )
                        Text(
                            text = parseInlineBold(trimmed.removePrefix("> ")),
                            style = LedgerTheme.typography.reportBody,
                            color = colors.textPrimary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 10.dp, end = 10.dp)
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(colors.textTertiary)
                        )
                        Text(
                            text = parseInlineBold(trimmed.drop(2)),
                            style = LedgerTheme.typography.reportBody,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                ORDERED_LIST_PATTERN.matches(trimmed) -> {
                    val match = ORDERED_LIST_PATTERN.find(trimmed)
                    val num = match?.groupValues?.getOrNull(1).orEmpty()
                    val body = match?.groupValues?.getOrNull(2).orEmpty()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = "$num.",
                            style = LedgerTheme.typography.reportBody,
                            color = colors.textSecondary,
                            modifier = Modifier.width(24.dp)
                        )
                        Text(
                            text = parseInlineBold(body),
                            style = LedgerTheme.typography.reportBody,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                else -> {
                    Text(
                        text = parseInlineBold(trimmed),
                        style = LedgerTheme.typography.reportBody,
                        color = colors.textPrimary
                    )
                }
            }
        }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)
        ) {
            LedgerOutlineButton(
                text = "复制全文",
                onClick = onCopyFull,
                modifier = Modifier.weight(1f)
            )
            LedgerOutlineButton(
                text = "分享",
                onClick = onShare,
                modifier = Modifier.weight(1f)
            )
            LedgerOutlineButton(
                text = "重新生成",
                onClick = onRegenerate,
                modifier = Modifier.weight(1f)
            )
        }

        Text(
            text = "AI 生成内容仅供参考，所有金额均来自你的账单统计。",
            style = LedgerTheme.typography.caption,
            color = colors.textTertiary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

private fun parseInlineBold(raw: String): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    while (cursor < raw.length) {
        val start = raw.indexOf("**", cursor)
        if (start < 0) {
            append(raw.substring(cursor))
            break
        }
        val end = raw.indexOf("**", start + 2)
        if (end < 0) {
            append(raw.substring(cursor))
            break
        }
        append(raw.substring(cursor, start))
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
            append(raw.substring(start + 2, end))
        }
        cursor = end + 2
    }
}

private fun personaDescription(persona: String): String = when (persona) {
    AiPresets.PERSONA_GENTLE -> "温和：先肯定进步，再给出轻松无压力的小步改善建议"
    AiPresets.PERSONA_ROAST -> "毒舌：幽默点破高频冲动消费，直奔省钱核心"
    AiPresets.PERSONA_CUSTOM -> "自定义：完全按你的专属人设提示词复盘消费与提建议"
    else -> "理性：用数据说话，给出具体可执行的消费结构优化建议"
}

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
                val nIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nIdx >= 0 && !cursor.isNull(nIdx)) name = cursor.getString(nIdx)
                if (sIdx >= 0 && !cursor.isNull(sIdx)) size = cursor.getLong(sIdx)
            }
        }
    }
    return name to size
}

/** 将 AI 报告 Markdown 文件通过 FileProvider 交给系统分享面板；调起失败返回 false */
private fun shareReportFile(context: Context, file: File, title: String): Boolean = runCatching {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/markdown"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, title)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(shareIntent, "分享 AI 报告"))
    true
}.getOrDefault(false)
