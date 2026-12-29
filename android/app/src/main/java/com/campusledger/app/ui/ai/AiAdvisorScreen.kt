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
import com.campusledger.app.ui.components.formatLocalizedYearMonth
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
                onShowSnackbar(validation.exceptionOrNull()?.message ?: context.getString(R.string.common_file_validation_failed))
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
                onShowSnackbar(staged.exceptionOrNull()?.message ?: context.getString(R.string.common_file_read_failed))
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
                    text = stringResource(R.string.ai_file_steps_hint),
                    style = LedgerTheme.typography.caption,
                    color = colors.textSecondary
                )
            }
            LedgerPrimaryButton(
                text = when {
                    uiState.isAnalyzing -> stringResource(R.string.ai_btn_analyzing)
                    uiState.isDesensitizingFile -> stringResource(R.string.ai_btn_desensitizing)
                    sourceMode == AnalyzeSourceMode.FILE -> stringResource(R.string.ai_btn_pick_file)
                    uiState.hasApiKey -> stringResource(R.string.ai_btn_generate_online)
                    else -> stringResource(R.string.ai_btn_generate_offline)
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
                    stringResource(R.string.ai_no_key_footer)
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

    val aiLanguageTag = LedgerTheme.languageTag
    val localizedMonthLabel = remember(uiState.selectedMonth, aiLanguageTag) {
        formatLocalizedYearMonth(uiState.selectedMonth, aiLanguageTag)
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
                    actionLabel = stringResource(R.string.tab_settings),
                    onAction = onNavigateToSettings
                )
            }

            uiState.errorMessage?.let { err ->
                LedgerBanner(
                    title = err,
                    tone = BannerTone.Danger,
                    actionLabel = stringResource(R.string.retry),
                    onAction = { viewModel.analyzeMonthly(forceOfflineFallback = !uiState.hasApiKey) }
                )
            }

            // ---------------- 1. 顾问风格（含自定义人设） ----------------
            Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s8)) {
                GroupSectionHeader(
                    text = stringResource(R.string.ai_persona_section),
                    modifier = Modifier.padding(horizontal = 0.dp)
                )
                SegmentedControl(
                    options = listOf(
                        AiPresets.PERSONA_GENTLE to stringResource(R.string.ai_persona_gentle),
                        AiPresets.PERSONA_RATIONAL to stringResource(R.string.ai_persona_rational),
                        AiPresets.PERSONA_ROAST to stringResource(R.string.ai_persona_roast),
                        AiPresets.PERSONA_CUSTOM to stringResource(R.string.ai_persona_custom)
                    ),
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
                        text = when (p) {
                            AiPresets.PERSONA_GENTLE -> stringResource(R.string.ai_persona_desc_gentle)
                            AiPresets.PERSONA_ROAST -> stringResource(R.string.ai_persona_desc_roast)
                            AiPresets.PERSONA_CUSTOM -> stringResource(R.string.ai_persona_desc_custom)
                            else -> stringResource(R.string.ai_persona_desc_rational)
                        },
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
                            label = stringResource(R.string.ai_custom_prompt_label),
                            placeholder = stringResource(R.string.ai_custom_prompt_hint),
                            singleLine = false,
                            minLines = 2,
                            maxLines = 4,
                            helperText = stringResource(R.string.ai_custom_prompt_helper)
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                stringResource(R.string.ai_preset_coach_label) to stringResource(R.string.ai_preset_coach_prompt),
                                stringResource(R.string.ai_preset_gear_label) to stringResource(R.string.ai_preset_gear_prompt),
                                stringResource(R.string.ai_preset_senior_label) to stringResource(R.string.ai_preset_senior_prompt)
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
                GroupSectionHeader(
                    text = stringResource(R.string.ai_source_section),
                    modifier = Modifier.padding(horizontal = 0.dp)
                )

                SourceOptionCard(
                    selected = sourceMode == AnalyzeSourceMode.MONTHLY,
                    title = stringResource(R.string.ai_source_monthly_title),
                    subtitle = stringResource(R.string.ai_source_monthly_sub_fmt, localizedMonthLabel),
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
                    title = stringResource(R.string.ai_source_file_title),
                    subtitle = stringResource(R.string.ai_source_file_sub_fmt, BillFileValidator.MAX_BILL_FILE_MB),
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
                    text = stringResource(R.string.ai_analyzing_month_fmt, localizedMonthLabel),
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
                        onShowSnackbar(context.getString(R.string.ai_report_copied))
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
                                sharedFile == null -> onShowSnackbar(context.getString(R.string.ai_share_file_failed))
                                !shareReportFile(context, sharedFile, report.displayTitle) ->
                                    onShowSnackbar(context.getString(R.string.ai_share_launch_failed))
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
                        title = stringResource(R.string.ai_empty_title),
                        subtitle = stringResource(R.string.ai_empty_sub)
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
                        Text(
                            text = stringResource(R.string.ai_history_btn),
                            style = LedgerTheme.typography.chip,
                            color = colors.brand
                        )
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
                LedgerSheetPickerHeader(title = stringResource(R.string.ai_history_title), onClose = { showHistorySheet = false })
                if (uiState.reports.isEmpty()) {
                    LedgerEmptyState(
                        icon = Icons.Rounded.QueryStats,
                        title = stringResource(R.string.ai_history_empty_title),
                        subtitle = stringResource(R.string.ai_history_empty_sub)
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
                                    val sourceLabel = stringResource(
                                        if (item.sourceType == "exported_file") R.string.ai_source_badge_file
                                        else R.string.ai_source_monthly_title
                                    )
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
                                                    contentDescription = stringResource(R.string.ai_rename_title),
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
                                                    contentDescription = stringResource(R.string.ai_delete_title),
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
                    text = stringResource(R.string.ai_rename_title),
                    style = LedgerTheme.typography.barTitle,
                    color = colors.textPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LedgerTextField(
                        value = renameInput,
                        onValueChange = { if (it.length <= 64) renameInput = it },
                        label = stringResource(R.string.ai_report_title_label),
                        placeholder = stringResource(R.string.ai_report_title_hint),
                        helperText = stringResource(R.string.ai_report_title_helper)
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
                    Text(stringResource(R.string.common_save), style = LedgerTheme.typography.label, color = colors.brand)
                }
            },
            dismissButton = {
                TextButton(onClick = { renamingReport = null }) {
                    Text(stringResource(R.string.common_cancel), style = LedgerTheme.typography.body, color = colors.textSecondary)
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
                    text = stringResource(R.string.ai_delete_title),
                    style = LedgerTheme.typography.barTitle,
                    color = colors.textPrimary
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.ai_delete_body_fmt, report.displayTitle),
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
                    Text(stringResource(R.string.common_delete), style = LedgerTheme.typography.label, color = colors.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingReport = null }) {
                    Text(stringResource(R.string.common_cancel), style = LedgerTheme.typography.body, color = colors.textSecondary)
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
                        contentDescription = stringResource(R.string.ai_rename_title),
                        tint = colors.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Box(modifier = Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.ai_delete_title),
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
                title = stringResource(R.string.ai_empty_report_banner),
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
                text = stringResource(R.string.ai_copy_full_btn),
                onClick = onCopyFull,
                modifier = Modifier.weight(1f)
            )
            LedgerOutlineButton(
                text = stringResource(R.string.common_share),
                onClick = onShare,
                modifier = Modifier.weight(1f)
            )
            LedgerOutlineButton(
                text = stringResource(R.string.ai_regenerate_btn),
                onClick = onRegenerate,
                modifier = Modifier.weight(1f)
            )
        }

        Text(
            text = stringResource(R.string.ai_disclaimer),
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
    context.startActivity(Intent.createChooser(shareIntent, context.getString(R.string.ai_share_chooser)))
    true
}.getOrDefault(false)
