package com.campusledger.app.ui.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlin.math.abs
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campusledger.app.BuildConfig
import com.campusledger.app.R
import com.campusledger.app.core.AmountFormatter
import com.campusledger.app.core.AppPermissionSpec
import com.campusledger.app.core.AppPermissions
import com.campusledger.app.core.AppPermissions.findActivity
import com.campusledger.app.core.AppUpdateManager
import com.campusledger.app.core.DailyReminderScheduler
import com.campusledger.app.core.LedgerNotifier
import com.campusledger.app.ui.ai.AiPresets
import com.campusledger.app.ui.auth.AuthValidators
import com.campusledger.app.ui.auth.CaptchaChallengeSheet
import com.campusledger.app.ui.components.BannerTone
import com.campusledger.app.ui.components.InlineFieldActionButton
import com.campusledger.app.ui.components.BudgetSettingSheet
import com.campusledger.app.ui.components.FilterPill
import com.campusledger.app.ui.components.GroupSectionFooter
import com.campusledger.app.ui.components.GroupSectionHeader
import com.campusledger.app.ui.components.LedgerBanner
import com.campusledger.app.ui.components.LedgerCardList
import com.campusledger.app.ui.components.LedgerHairlineDivider
import com.campusledger.app.ui.components.LedgerLargeTopBar
import com.campusledger.app.ui.components.LedgerOutlineButton
import com.campusledger.app.ui.components.LedgerPrimaryButton
import com.campusledger.app.ui.components.LedgerSheetPickerHeader
import com.campusledger.app.ui.components.LedgerSwitch
import com.campusledger.app.ui.components.LedgerTextField
import com.campusledger.app.ui.components.MemberAvatar
import com.campusledger.app.ui.components.SegmentedControl
import com.campusledger.app.ui.components.SettingsRow
import com.campusledger.app.ui.legal.LegalDocumentSheet
import com.campusledger.app.ui.legal.LegalDocumentTab
import com.campusledger.app.ui.legal.PermissionDeniedNoticeDialog
import com.campusledger.app.ui.legal.PermissionStatusSheet
import com.campusledger.app.ui.planning.RecurringBillsSheet
import com.campusledger.app.ui.planning.RecurringBillsViewModel
import com.campusledger.app.ui.theme.AdaptiveCenteredContainer
import com.campusledger.app.ui.theme.LedgerShapes
import com.campusledger.app.ui.theme.LedgerSpacing
import com.campusledger.app.ui.theme.LedgerTheme
import com.campusledger.app.widget.CampusLedgerWidgetProvider
import java.io.File
import java.time.YearMonth

/**
 * 2.0 设置页（Spec 4.6，类 iOS 分组列表）：
 * - 已删除顶部与配置冲突的独立 AI 绿色卡片，将「开始消费分析」「模型与接口配置」「隐私脱敏」统一收进「AI 消费顾问」分组
 * - 彻底隐去后端服务器地址配置项
 * - 完整保留预算、预警线、OCR 默认模式、默认分类、主题实时切换、金额隐私、缓存清理、演示数据与账号管理
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onOpenAiAdvisor: () -> Unit,
    onLoggedOut: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    recurringBillsViewModel: RecurringBillsViewModel? = null
) {
    val colors = LedgerTheme.colors
    val layout = LedgerTheme.layout
    val isPrivate = LedgerTheme.isPrivacyMode
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    var aiConfigExpanded by remember { mutableStateOf(false) }
    var aiParamsExpanded by remember { mutableStateOf(false) }
    var ocrEngineExpanded by remember { mutableStateOf(false) }
    var showBudgetSheet by remember { mutableStateOf(false) }
    var showOcrModeSheet by remember { mutableStateOf(false) }
    var showCategorySheet by remember { mutableStateOf(false) }
    var showClearCacheConfirm by remember { mutableStateOf(false) }
    var showClearDemoConfirm by remember { mutableStateOf(false) }
    var showLogoutConfirm by remember { mutableStateOf(false) }
    var showBindEmailDialog by remember { mutableStateOf(false) }
    var showChangePasswordDialog by remember { mutableStateOf(false) }
    var showDeleteAccountDialog by remember { mutableStateOf(false) }
    var showPermissionSheet by remember { mutableStateOf(false) }
    var showLegalSheet by remember { mutableStateOf(false) }
    var showRecurringSheet by remember { mutableStateOf(false) }
    var permissionStatuses by remember { mutableStateOf(AppPermissions.getStatuses(context)) }
    var deniedPermissionSpecs by remember { mutableStateOf<List<AppPermissionSpec>>(emptyList()) }
    var deniedPermanently by remember { mutableStateOf(false) }

    val settingsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grantResults ->
        permissionStatuses = AppPermissions.getStatuses(context)
        val denied = AppPermissions.resolveDeniedSpecs(context, grantResults)
        if (denied.isEmpty()) {
            showPermissionSheet = false
            deniedPermissionSpecs = emptyList()
            onShowSnackbar("已成功获取全部应用权限")
        } else {
            deniedPermissionSpecs = denied
            deniedPermanently = AppPermissions.isPermanentlyDenied(
                activity = activity,
                deniedPermissions = denied.map { it.manifestPermission },
                hasRequestedBefore = true
            )
        }
    }

    fun launchApkInstaller(apkFile: java.io.File) {
        val launched = runCatching {
            context.startActivity(AppUpdateManager.buildInstallApkIntent(context, apkFile))
            true
        }.getOrDefault(false)
        if (!launched) {
            viewModel.showUpdateMessage("拉起系统安装器失败，请检查安装权限或改用浏览器下载")
        }
    }

    val unknownSourcesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        if (AppUpdateManager.canRequestPackageInstalls(context)) {
            val downloaded = uiState.downloadedApkFile
            if (downloaded != null && downloaded.exists()) {
                launchApkInstaller(downloaded)
            } else if (uiState.availableUpdate != null) {
                viewModel.startUpdateDownload(context) { apkFile ->
                    launchApkInstaller(apkFile)
                }
            }
        } else {
            viewModel.showUpdateMessage("未开启「安装未知应用」权限，暂无法拉起安装器")
        }
    }

    fun requestInstallPermissionOrDownload() {
        if (!AppUpdateManager.canRequestPackageInstalls(context)) {
            viewModel.showUpdateMessage("请开启「允许来自此来源的应用」，返回后将自动继续更新")
            unknownSourcesLauncher.launch(AppUpdateManager.buildUnknownSourcesSettingsIntent(context))
            return
        }
        viewModel.startUpdateDownload(context) { apkFile ->
            if (AppUpdateManager.canRequestPackageInstalls(context)) {
                launchApkInstaller(apkFile)
            } else {
                unknownSourcesLauncher.launch(AppUpdateManager.buildUnknownSourcesSettingsIntent(context))
            }
        }
    }

    val updateStoragePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            requestInstallPermissionOrDownload()
        } else {
            viewModel.showUpdateMessage("需要文件写入权限才能保存更新安装包")
        }
    }

    fun triggerUpdateWithPermissions() {
        if (AppUpdateManager.needsLegacyStoragePermission(context)) {
            updateStoragePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            return
        }
        requestInstallPermissionOrDownload()
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            DailyReminderScheduler.sync(
                context = context,
                enabled = uiState.dailyReminderEnabled,
                hour = uiState.dailyReminderHour,
                minute = uiState.dailyReminderMinute
            )
            onShowSnackbar("通知权限已授予，提醒已生效")
        } else {
            onShowSnackbar("未授予通知权限，提醒可能在系统层面被静默，可在「权限与合规」中开启")
        }
    }

    // 从系统设置页返回时自动刷新实时权限状态
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissionStatuses = AppPermissions.getStatuses(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        viewModel.refreshCacheSize(context.cacheDir)
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage
        if (!message.isNullOrBlank()) {
            onShowSnackbar(message)
            viewModel.consumeSnackbar()
        }
    }

    val currentPreset = AiPresets.findById(uiState.presetId)
    val currentMonth = remember { YearMonth.now() }
    val currentMonthParam = remember(currentMonth) {
        "${currentMonth.year}-${currentMonth.monthValue.toString().padStart(2, '0')}"
    }
    val currentMonthLabel = remember(currentMonth) {
        "${currentMonth.year}年${currentMonth.monthValue}月"
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = colors.canvas,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            LedgerLargeTopBar(
                title = "设置",
                scrollBehavior = scrollBehavior
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = layout.horizontalPadding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AdaptiveCenteredContainer(maxWidth = layout.singleColumnMaxWidth) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s8)
                ) {
                    Spacer(modifier = Modifier.height(4.dp))

                    // ==================== 1. AI 消费顾问（统一分组，无冲突大绿卡） ====================
            GroupSectionHeader(text = "AI 消费顾问")
            LedgerCardList {
                // 直接进入分析页的清爽行
                SettingsRow(
                    title = "消费分析与复盘",
                    subtitle = if (uiState.isOnlineAiConfigured) {
                        "${currentPreset.displayName}  ${uiState.aiModelName}"
                    } else {
                        "未配置 Key，支持离线规则简报"
                    },
                    showChevron = true,
                    leading = {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(colors.brandContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.QueryStats,
                                contentDescription = null,
                                tint = colors.brand,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    },
                    onClick = onOpenAiAdvisor
                )

                LedgerHairlineDivider(startIndent = 16.dp)

                // 折叠式模型与接口配置
                SettingsRow(
                    title = "模型与接口配置",
                    trailingValue = currentPreset.displayName,
                    trailing = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = currentPreset.displayName,
                                style = LedgerTheme.typography.body,
                                color = colors.textSecondary
                            )
                            Icon(
                                imageVector = if (aiConfigExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                contentDescription = if (aiConfigExpanded) "收起" else "展开",
                                tint = colors.textTertiary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    },
                    onClick = { aiConfigExpanded = !aiConfigExpanded }
                )

                AnimatedVisibility(
                    visible = aiConfigExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)
                    ) {
                        LedgerHairlineDivider()

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "服务商",
                                style = LedgerTheme.typography.groupHeader,
                                color = colors.textSecondary
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(AiPresets.all, key = { it.id }) { preset ->
                                    FilterPill(
                                        label = preset.displayName,
                                        selected = uiState.presetId == preset.id,
                                        onClick = { viewModel.selectPreset(preset.id) }
                                    )
                                }
                            }
                            if (currentPreset.hint.isNotBlank()) {
                                Text(
                                    text = currentPreset.hint,
                                    style = LedgerTheme.typography.caption,
                                    color = colors.textTertiary
                                )
                            }
                        }

                        LedgerTextField(
                            value = uiState.aiBaseUrl,
                            onValueChange = viewModel::updateAiBaseUrl,
                            label = "Base URL",
                            placeholder = "https://api.deepseek.com/v1",
                            enabled = !uiState.isTestingAi && !uiState.isFetchingModels
                        )

                        LedgerTextField(
                            value = uiState.aiApiKey,
                            onValueChange = viewModel::updateAiApiKey,
                            label = "API Key",
                            placeholder = "sk-...",
                            isPassword = true,
                            passwordVisible = uiState.apiKeyVisible,
                            onTogglePasswordVisible = viewModel::toggleApiKeyVisible,
                            enabled = !uiState.isTestingAi && !uiState.isFetchingModels
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            LedgerTextField(
                                value = uiState.aiModelName,
                                onValueChange = viewModel::updateAiModelName,
                                label = "模型 ID",
                                placeholder = "deepseek-chat",
                                enabled = !uiState.isTestingAi && !uiState.isFetchingModels
                            )
                            LedgerOutlineButton(
                                text = if (uiState.isFetchingModels) "正在拉取可用模型…" else "自动拉取模型列表",
                                leadingIcon = Icons.Rounded.CloudDownload,
                                loading = uiState.isFetchingModels,
                                enabled = !uiState.isTestingAi,
                                onClick = viewModel::fetchAvailableModels,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)
                        ) {
                            LedgerOutlineButton(
                                text = "测试连接",
                                loading = uiState.isTestingAi,
                                enabled = !uiState.isFetchingModels,
                                onClick = viewModel::testAiConnection,
                                modifier = Modifier.weight(1f)
                            )
                            LedgerPrimaryButton(
                                text = "保存配置",
                                enabled = !uiState.isTestingAi && !uiState.isFetchingModels,
                                height = 44.dp,
                                onClick = viewModel::saveAiConfig,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        uiState.aiTestMessage?.let { message ->
                            LedgerBanner(
                                title = message,
                                tone = if (uiState.aiTestIsError) BannerTone.Danger else BannerTone.Success
                            )
                        }
                    }
                }

                LedgerHairlineDivider(startIndent = 16.dp)

                // 折叠式 AI 生成参数与思考模式配置
                SettingsRow(
                    title = "生成参数与思考模式",
                    subtitle = AiPresets.generationSummary(
                        enableThinking = uiState.aiEnableThinking,
                        reasoningEffort = uiState.aiReasoningEffort,
                        maxTokens = uiState.aiMaxTokens,
                        temperature = uiState.aiTemperature
                    ),
                    trailing = {
                        Icon(
                            imageVector = if (aiParamsExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                            contentDescription = if (aiParamsExpanded) "收起" else "展开",
                            tint = colors.textTertiary,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    onClick = { aiParamsExpanded = !aiParamsExpanded }
                )

                AnimatedVisibility(
                    visible = aiParamsExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)
                    ) {
                        LedgerHairlineDivider()

                        // 1) 思考模式总开关（默认开启）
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
                                    text = "允许模型开启思考模式",
                                    style = LedgerTheme.typography.body,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = "默认开启；支持思考的模型将深度分析账单，不支持的普通模型自动兼容降级",
                                    style = LedgerTheme.typography.caption,
                                    color = colors.textSecondary
                                )
                            }
                            LedgerSwitch(
                                checked = uiState.aiEnableThinking,
                                onCheckedChange = { viewModel.toggleAiEnableThinking() }
                            )
                        }

                        // 2) 思考强度（低 / 中 / 高 / 极限）
                        AnimatedVisibility(
                            visible = uiState.aiEnableThinking,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "思考强度",
                                    style = LedgerTheme.typography.groupHeader,
                                    color = colors.textSecondary
                                )
                                SegmentedControl(
                                    options = AiPresets.reasoningEfforts,
                                    selected = uiState.aiReasoningEffort,
                                    onSelect = viewModel::selectAiReasoningEffort,
                                    height = 38.dp,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(
                                    text = AiPresets.reasoningEffortDescription(uiState.aiReasoningEffort),
                                    style = LedgerTheme.typography.caption,
                                    color = colors.textTertiary
                                )
                            }
                        }

                        // 3) 最大输出长度 Max Tokens（快捷档位 + 自定义任意长度）
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "最大输出长度（Max Tokens）",
                                style = LedgerTheme.typography.groupHeader,
                                color = colors.textSecondary
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(AiPresets.maxTokensPresets, key = { it }) { presetTokens ->
                                    FilterPill(
                                        label = presetTokens.toString(),
                                        selected = uiState.aiMaxTokens == presetTokens,
                                        onClick = { viewModel.selectAiMaxTokensPreset(presetTokens) }
                                    )
                                }
                            }
                            val tokensParsed = uiState.aiMaxTokensInput.toIntOrNull()
                            val tokensInvalid = uiState.aiMaxTokensInput.isNotEmpty() &&
                                (tokensParsed == null || tokensParsed !in 512..65536)
                            LedgerTextField(
                                value = uiState.aiMaxTokensInput,
                                onValueChange = viewModel::updateAiMaxTokensInput,
                                label = "自定义长度（512–65536）",
                                placeholder = "8192",
                                errorText = if (tokensInvalid) "请输入 512 到 65536 之间的整数" else null,
                                helperText = "思考过程与正文共用上限；开启高/极限思考建议设为 16384 以上避免截断",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                            )
                        }

                        // 4) 采样温度 Temperature
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "采样温度（Temperature）",
                                style = LedgerTheme.typography.groupHeader,
                                color = colors.textSecondary
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(AiPresets.temperaturePresets, key = { it.first }) { (tempVal, label) ->
                                    FilterPill(
                                        label = label,
                                        selected = abs(uiState.aiTemperature - tempVal) < 0.05f,
                                        onClick = { viewModel.selectAiTemperaturePreset(tempVal) }
                                    )
                                }
                            }
                            val tempParsed = uiState.aiTemperatureInput.toFloatOrNull()
                            val tempInvalid = uiState.aiTemperatureInput.isNotEmpty() &&
                                (tempParsed == null || tempParsed !in 0.0f..2.0f)
                            LedgerTextField(
                                value = uiState.aiTemperatureInput,
                                onValueChange = viewModel::updateAiTemperatureInput,
                                label = "自定义温度（0.0–2.0）",
                                placeholder = "0.7",
                                errorText = if (tempInvalid) "请输入 0.0 到 2.0 之间的数值" else null,
                                helperText = "数值越低结论越稳定严谨，越高表达越灵活多样",
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                            )
                        }

                        LedgerOutlineButton(
                            text = "恢复推荐默认值（思考·中 · 8192）",
                            height = 40.dp,
                            onClick = viewModel::resetAiGenerationDefaults,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                LedgerHairlineDivider(startIndent = 16.dp)

                // 折叠式账单识图引擎（AI 视觉识图 / 本地 RapidOCR）
                SettingsRow(
                    title = "账单识图引擎",
                    subtitle = when {
                        uiState.ocrEngine == AiPresets.OCR_ENGINE_LOCAL ->
                            "仅本地 OCR（离线快速解析）"
                        uiState.ocrVisionSource == AiPresets.VISION_SOURCE_CUSTOM ->
                            "AI 视觉（自定义 · ${uiState.ocrVisionModelName.ifBlank { "未设模型" }}）"
                        else ->
                            "AI 视觉（跟随分析模型 · ${uiState.aiModelName.ifBlank { "未设模型" }}）"
                    },
                    trailing = {
                        Icon(
                            imageVector = if (ocrEngineExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                            contentDescription = if (ocrEngineExpanded) "收起" else "展开",
                            tint = colors.textTertiary,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    onClick = { ocrEngineExpanded = !ocrEngineExpanded }
                )

                AnimatedVisibility(
                    visible = ocrEngineExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)
                    ) {
                        LedgerHairlineDivider()

                        // 1) 识图引擎选择
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "识图引擎",
                                style = LedgerTheme.typography.groupHeader,
                                color = colors.textSecondary
                            )
                            SegmentedControl(
                                options = listOf(
                                    AiPresets.OCR_ENGINE_AI to "AI 视觉识别",
                                    AiPresets.OCR_ENGINE_LOCAL to "本地 OCR"
                                ),
                                selected = uiState.ocrEngine,
                                onSelect = viewModel::selectOcrEngine,
                                height = 38.dp,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        AnimatedVisibility(
                            visible = uiState.ocrEngine == AiPresets.OCR_ENGINE_AI,
                            enter = expandVertically() + fadeIn(),
                            exit = shrinkVertically() + fadeOut()
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)) {
                                // 2) 本地 OCR 自动切换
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
                                            text = "本地 OCR 自动切换",
                                            style = LedgerTheme.typography.body,
                                            color = colors.textPrimary
                                        )
                                        Text(
                                            text = "AI 视觉未配 Key、不支持图片或请求失败时自动切换本地 OCR",
                                            style = LedgerTheme.typography.caption,
                                            color = colors.textSecondary
                                        )
                                    }
                                    LedgerSwitch(
                                        checked = uiState.ocrFallbackToLocal,
                                        onCheckedChange = { viewModel.toggleOcrFallbackToLocal() }
                                    )
                                }

                                // 3) 视觉模型来源
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = "视觉模型来源",
                                        style = LedgerTheme.typography.groupHeader,
                                        color = colors.textSecondary
                                    )
                                    SegmentedControl(
                                        options = listOf(
                                            AiPresets.VISION_SOURCE_FOLLOW to "跟随分析模型",
                                            AiPresets.VISION_SOURCE_CUSTOM to "自定义视觉 API"
                                        ),
                                        selected = uiState.ocrVisionSource,
                                        onSelect = viewModel::selectOcrVisionSource,
                                        height = 38.dp,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                if (uiState.ocrVisionSource == AiPresets.VISION_SOURCE_FOLLOW) {
                                    Text(
                                        text = "当前跟随上方模型：${uiState.aiModelName.ifBlank { "未配置" }}" +
                                            "（需所选模型支持图片输入，否则自动切换本地 OCR）",
                                        style = LedgerTheme.typography.caption,
                                        color = colors.textTertiary
                                    )
                                }

                                // 4) 自定义视觉模型配置
                                AnimatedVisibility(
                                    visible = uiState.ocrVisionSource == AiPresets.VISION_SOURCE_CUSTOM,
                                    enter = expandVertically() + fadeIn(),
                                    exit = shrinkVertically() + fadeOut()
                                ) {
                                    val visionPreset = AiPresets.findById(uiState.ocrVisionPresetId)
                                    Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)) {
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                text = "视觉服务商",
                                                style = LedgerTheme.typography.groupHeader,
                                                color = colors.textSecondary
                                            )
                                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                items(AiPresets.all, key = { it.id }) { preset ->
                                                    FilterPill(
                                                        label = preset.displayName,
                                                        selected = uiState.ocrVisionPresetId == preset.id,
                                                        onClick = { viewModel.selectVisionPreset(preset.id) }
                                                    )
                                                }
                                            }
                                            if (visionPreset.hint.isNotBlank()) {
                                                Text(
                                                    text = visionPreset.hint,
                                                    style = LedgerTheme.typography.caption,
                                                    color = colors.textTertiary
                                                )
                                            }
                                        }

                                        LedgerTextField(
                                            value = uiState.ocrVisionBaseUrl,
                                            onValueChange = viewModel::updateVisionBaseUrl,
                                            label = "视觉 Base URL",
                                            placeholder = "https://api.deepseek.com/v1",
                                            enabled = !uiState.isTestingVisionAi && !uiState.isFetchingVisionModels
                                        )

                                        LedgerTextField(
                                            value = uiState.ocrVisionApiKey,
                                            onValueChange = viewModel::updateVisionApiKey,
                                            label = "视觉 API Key",
                                            placeholder = "sk-...",
                                            isPassword = true,
                                            passwordVisible = uiState.visionApiKeyVisible,
                                            onTogglePasswordVisible = viewModel::toggleVisionApiKeyVisible,
                                            enabled = !uiState.isTestingVisionAi && !uiState.isFetchingVisionModels
                                        )

                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            LedgerTextField(
                                                value = uiState.ocrVisionModelName,
                                                onValueChange = viewModel::updateVisionModelName,
                                                label = "视觉模型 ID",
                                                placeholder = "如 qwen-vl-max / gpt-4o-mini / gemini-2.5-flash",
                                                enabled = !uiState.isTestingVisionAi && !uiState.isFetchingVisionModels
                                            )
                                            LedgerOutlineButton(
                                                text = if (uiState.isFetchingVisionModels) "正在拉取可用模型…" else "自动拉取视觉模型列表",
                                                leadingIcon = Icons.Rounded.CloudDownload,
                                                loading = uiState.isFetchingVisionModels,
                                                enabled = !uiState.isTestingVisionAi,
                                                onClick = viewModel::fetchAvailableVisionModels,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)
                                        ) {
                                            LedgerOutlineButton(
                                                text = "测试连接",
                                                loading = uiState.isTestingVisionAi,
                                                enabled = !uiState.isFetchingVisionModels,
                                                onClick = viewModel::testVisionAiConnection,
                                                modifier = Modifier.weight(1f)
                                            )
                                            LedgerPrimaryButton(
                                                text = "保存视觉配置",
                                                enabled = !uiState.isTestingVisionAi && !uiState.isFetchingVisionModels,
                                                height = 44.dp,
                                                onClick = viewModel::saveVisionAiConfig,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }

                                        uiState.visionTestMessage?.let { message ->
                                            LedgerBanner(
                                                title = message,
                                                tone = if (uiState.visionTestIsError) BannerTone.Danger else BannerTone.Success
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                LedgerHairlineDivider(startIndent = 16.dp)

                SettingsRow(
                    title = "发送前隐私脱敏",
                    trailing = {
                        LedgerSwitch(
                            checked = uiState.aiDesensitized,
                            onCheckedChange = { viewModel.toggleDesensitized() }
                        )
                    }
                )
            }
            GroupSectionFooter(text = "发送给 AI 前自动隐藏商户与备注中的个人敏感信息；API Key 仅加密保存在本机。")

            Spacer(modifier = Modifier.height(LedgerSpacing.s16))

            // ==================== 2. 预算与记账 ====================
            GroupSectionHeader(text = "预算与记账")
            LedgerCardList {
                val budgetDisplay = uiState.currentMonthBudgetCents?.let { cents ->
                    if (isPrivate) "${AmountFormatter.CURRENCY}${AmountFormatter.MASK}"
                    else AmountFormatter.formatAbsolute(cents, omitZeroDecimals = true)
                } ?: "未设置"
                SettingsRow(
                    title = "本月消费总预算",
                    trailingValue = budgetDisplay,
                    showChevron = true,
                    onClick = { showBudgetSheet = true }
                )

                LedgerHairlineDivider(startIndent = 16.dp)

                SettingsRow(
                    title = "预警阈值",
                    trailing = {
                        SegmentedControl(
                            options = listOf(70 to "70%", 80 to "80%", 90 to "90%"),
                            selected = uiState.budgetWarningPercent,
                            onSelect = viewModel::selectBudgetWarningPercent,
                            height = 32.dp,
                            modifier = Modifier.width(164.dp)
                        )
                    }
                )

                LedgerHairlineDivider(startIndent = 16.dp)

                SettingsRow(
                    title = "OCR 默认模式",
                    trailingValue = ocrModeDisplay(uiState.defaultOcrMode),
                    showChevron = true,
                    onClick = { showOcrModeSheet = true }
                )

                LedgerHairlineDivider(startIndent = 16.dp)

                SettingsRow(
                    title = "记一笔默认分类",
                    trailingValue = uiState.defaultExpenseCategory.ifBlank { "每次手选" },
                    showChevron = true,
                    onClick = { showCategorySheet = true }
                )
            }

            Spacer(modifier = Modifier.height(LedgerSpacing.s16))

            // ==================== 2.5 提醒与通知 ====================
            GroupSectionHeader(text = "提醒与通知")
            LedgerCardList {
                SettingsRow(
                    title = "预算超支 / 预警通知",
                    subtitle = "本月消费达到预警线或超支时发送本地通知，同月同级别不重复提醒",
                    trailing = {
                        LedgerSwitch(
                            checked = uiState.budgetNotifyEnabled,
                            onCheckedChange = { next ->
                                viewModel.setBudgetNotifyEnabled(next)
                                if (next && !LedgerNotifier.hasNotificationPermission(context)) {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notificationPermissionLauncher.launch(
                                            Manifest.permission.POST_NOTIFICATIONS
                                        )
                                    }
                                }
                            }
                        )
                    }
                )

                LedgerHairlineDivider(startIndent = 16.dp)

                SettingsRow(
                    title = "每日记账提醒",
                    subtitle = if (uiState.dailyReminderEnabled) {
                        "每天 ${formatReminderTime(uiState.dailyReminderHour, uiState.dailyReminderMinute)} 提醒你记一笔"
                    } else {
                        "每天固定时间提醒记下当天开销"
                    },
                    trailing = {
                        LedgerSwitch(
                            checked = uiState.dailyReminderEnabled,
                            onCheckedChange = { next ->
                                viewModel.setDailyReminderEnabled(next)
                                DailyReminderScheduler.sync(
                                    context = context,
                                    enabled = next,
                                    hour = uiState.dailyReminderHour,
                                    minute = uiState.dailyReminderMinute
                                )
                                if (next && !LedgerNotifier.hasNotificationPermission(context)) {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notificationPermissionLauncher.launch(
                                            Manifest.permission.POST_NOTIFICATIONS
                                        )
                                    }
                                }
                            }
                        )
                    }
                )

                AnimatedVisibility(
                    visible = uiState.dailyReminderEnabled,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "提醒时间",
                            style = LedgerTheme.typography.groupHeader,
                            color = colors.textSecondary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(20 to 0, 21 to 0, 21 to 30, 22 to 0).forEach { (hour, minute) ->
                                FilterPill(
                                    label = formatReminderTime(hour, minute),
                                    selected = uiState.dailyReminderHour == hour &&
                                        uiState.dailyReminderMinute == minute,
                                    onClick = {
                                        viewModel.selectDailyReminderTime(hour, minute)
                                        DailyReminderScheduler.sync(
                                            context = context,
                                            enabled = uiState.dailyReminderEnabled,
                                            hour = hour,
                                            minute = minute
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }
            GroupSectionFooter(text = "提醒完全由本机本地通知实现，不联网、不推送营销消息；Android 13+ 需要授予通知权限。")

            Spacer(modifier = Modifier.height(LedgerSpacing.s16))

            // ==================== 3. 外观与隐私 ====================
            GroupSectionHeader(text = "外观与隐私")
            LedgerCardList {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "主题模式",
                        style = LedgerTheme.typography.body,
                        color = colors.textPrimary
                    )
                    SegmentedControl(
                        options = listOf("system" to "跟随系统", "light" to "浅色", "dark" to "深色"),
                        selected = uiState.themeMode,
                        onSelect = viewModel::selectThemeMode,
                        height = 36.dp,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                LedgerHairlineDivider(startIndent = 16.dp)

                SettingsRow(
                    title = "金额隐私遮挡",
                    subtitle = "开启后首页与账单金额显示为 ¥****，核对小票与编辑页除外",
                    trailing = {
                        LedgerSwitch(
                            checked = uiState.hideAmounts,
                            onCheckedChange = {
                                viewModel.toggleHideAmounts()
                                CampusLedgerWidgetProvider.updateAll(context)
                            }
                        )
                    }
                )

                LedgerHairlineDivider(startIndent = 16.dp)

                SettingsRow(
                    title = "清理 OCR 图片缓存",
                    trailingValue = if (uiState.isClearingCache) "清理中…" else uiState.cacheSizeText,
                    showChevron = true,
                    onClick = { if (!uiState.isClearingCache) showClearCacheConfirm = true }
                )
            }

            Spacer(modifier = Modifier.height(LedgerSpacing.s16))

            // ==================== 4. 权限与合规 ====================
            val grantedCount = permissionStatuses.count { it.isGranted }
            val totalPermCount = permissionStatuses.size
            val missingSpecs = permissionStatuses.filter { !it.isGranted }.map { it.spec }
            val allPermissionsGranted = missingSpecs.isEmpty()

            GroupSectionHeader(text = "权限与合规")
            LedgerCardList {
                SettingsRow(
                    title = "一键获取权限",
                    subtitle = if (allPermissionsGranted) {
                        "所需系统权限已全部就绪"
                    } else {
                        "未开启：${AppPermissions.formatDeniedNames(missingSpecs)}（拒绝可能导致部分功能异常）"
                    },
                    trailingValue = if (allPermissionsGranted) "已全部授权" else "立即授权",
                    trailingValueColor = if (allPermissionsGranted) colors.income else colors.brand,
                    showChevron = !allPermissionsGranted,
                    onClick = {
                        val missing = AppPermissions.missingPermissions(context)
                        if (missing.isEmpty()) {
                            permissionStatuses = AppPermissions.getStatuses(context)
                            onShowSnackbar("应用所需权限已全部开启，无需重复授权")
                        } else {
                            settingsPermissionLauncher.launch(missing)
                        }
                    }
                )

                LedgerHairlineDivider(startIndent = 16.dp)

                SettingsRow(
                    title = "权限详情与状态",
                    trailingValue = "$grantedCount/$totalPermCount 项已开启",
                    showChevron = true,
                    onClick = {
                        permissionStatuses = AppPermissions.getStatuses(context)
                        showPermissionSheet = true
                    }
                )

                LedgerHairlineDivider(startIndent = 16.dp)

                SettingsRow(
                    title = "用户协议与隐私政策",
                    showChevron = true,
                    onClick = { showLegalSheet = true }
                )
            }
            GroupSectionFooter(text = "仅收集记账与分账所需的最少信息，账单分析默认脱敏处理；可随时在此一键补齐或管理权限。")

            Spacer(modifier = Modifier.height(LedgerSpacing.s16))

            // ==================== 4.5 数据管理 ====================
            GroupSectionHeader(text = "数据管理")
            LedgerCardList {
                SettingsRow(
                    title = if (uiState.isExportingCsv) "正在导出…" else "导出本月账单 CSV",
                    subtitle = "导出 $currentMonthLabel 的全部个人账单，可通过系统分享保存或发送",
                    showChevron = true,
                    onClick = {
                        if (!uiState.isExportingCsv) {
                            viewModel.exportBillsCsv(
                                month = currentMonthParam,
                                scopeLabel = "month",
                                exportsDir = File(context.cacheDir, "exports")
                            ) { file ->
                                if (!shareExportedFile(context, file, "text/csv", "导出账单 CSV")) {
                                    onShowSnackbar("已导出，但未能调起系统分享：${file.name}")
                                }
                            }
                        }
                    }
                )
                LedgerHairlineDivider(startIndent = 16.dp)
                SettingsRow(
                    title = "导出全部账单 CSV",
                    subtitle = "导出所有月份的真实账单（不含演示数据）",
                    showChevron = true,
                    onClick = {
                        if (!uiState.isExportingCsv) {
                            viewModel.exportBillsCsv(
                                month = null,
                                scopeLabel = "all",
                                exportsDir = File(context.cacheDir, "exports")
                            ) { file ->
                                if (!shareExportedFile(context, file, "text/csv", "导出账单 CSV")) {
                                    onShowSnackbar("已导出，但未能调起系统分享：${file.name}")
                                }
                            }
                        }
                    }
                )
                LedgerHairlineDivider(startIndent = 16.dp)
                SettingsRow(
                    title = "周期账单与固定收支",
                    subtitle = "房租、话费、生活费自动提醒与一键入账",
                    showChevron = true,
                    onClick = {
                        if (recurringBillsViewModel != null) {
                            showRecurringSheet = true
                        } else {
                            onShowSnackbar("周期账单服务暂不可用，请稍后重试")
                        }
                    }
                )
            }
            GroupSectionFooter(text = "导出文件保存在应用缓存目录，并通过系统分享面板发送给其它应用；不包含演示数据。")

            Spacer(modifier = Modifier.height(LedgerSpacing.s16))

            // ==================== 5. 演示数据 ====================
            GroupSectionHeader(text = "演示数据")
            LedgerCardList {
                SettingsRow(
                    title = if (uiState.isWorkingDemo) "正在处理演示数据…" else "载入模拟大学生数据",
                    showChevron = true,
                    onClick = { if (!uiState.isWorkingDemo) viewModel.loadDemoData() }
                )
                LedgerHairlineDivider(startIndent = 16.dp)
                SettingsRow(
                    title = "清除模拟数据",
                    isDestructive = true,
                    onClick = { if (!uiState.isWorkingDemo) showClearDemoConfirm = true }
                )
            }
            GroupSectionFooter(text = "清除模拟数据仅移除示例账单与分账，不会影响你自己的真实记录。")

            Spacer(modifier = Modifier.height(LedgerSpacing.s16))

            // ==================== 5. 账号 ====================
            GroupSectionHeader(text = "账号")
            LedgerCardList {
                val maskedUserEmail = AuthValidators.maskEmail(uiState.userEmail)
                SettingsRow(
                    title = uiState.username.ifBlank { "未登录" },
                    subtitle = if (uiState.emailVerified && maskedUserEmail.isNotBlank()) {
                        "已验证邮箱 · $maskedUserEmail"
                    } else {
                        "已登录 · 尚未绑定验证邮箱"
                    },
                    leading = {
                        MemberAvatar(
                            name = uiState.username.ifBlank { "U" },
                            size = 40.dp
                        )
                    }
                )
                LedgerHairlineDivider(startIndent = 16.dp)
                SettingsRow(
                    title = "验证邮箱",
                    subtitle = if (uiState.emailVerified && maskedUserEmail.isNotBlank()) {
                        maskedUserEmail
                    } else {
                        "用于修改密码与忘记密码找回"
                    },
                    trailingValue = if (uiState.emailVerified) "更换" else "去绑定",
                    trailingValueColor = if (uiState.emailVerified) colors.textSecondary else colors.brand,
                    showChevron = true,
                    onClick = { showBindEmailDialog = true }
                )
                LedgerHairlineDivider(startIndent = 16.dp)
                SettingsRow(
                    title = "版本",
                    trailingValue = "v${BuildConfig.VERSION_NAME}"
                )
                LedgerHairlineDivider(startIndent = 16.dp)
                SettingsRow(
                    title = "检查更新",
                    trailingValue = if (uiState.isCheckingUpdate) "检查中…" else null,
                    trailingValueColor = colors.brand,
                    showChevron = true,
                    onClick = { viewModel.checkAppUpdate() }
                )
                LedgerHairlineDivider(startIndent = 16.dp)
                SettingsRow(
                    title = "仓库地址",
                    subtitle = "github.com/huntuo146/QingZhangShool",
                    leading = {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_github_logo),
                            contentDescription = "GitHub",
                            tint = colors.textPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    },
                    trailingValue = "GitHub",
                    showChevron = true,
                    onClick = {
                        if (!AppUpdateManager.openExternalUrl(context, AppUpdateManager.GITHUB_REPO_URL)) {
                            onShowSnackbar("未检测到可用浏览器")
                        }
                    }
                )
                LedgerHairlineDivider(startIndent = 16.dp)
                SettingsRow(
                    title = "修改密码",
                    subtitle = if (uiState.emailVerified) {
                        "通过绑定邮箱验证码验证后修改，保持当前登录态"
                    } else {
                        "请先绑定验证邮箱后再修改密码"
                    },
                    showChevron = true,
                    onClick = { showChangePasswordDialog = true }
                )
                LedgerHairlineDivider(startIndent = 16.dp)
                SettingsRow(
                    title = "注销账号",
                    subtitle = "永久删除账号及全部账单、分账、预算、计划与 AI 报告",
                    isDestructive = true,
                    showChevron = true,
                    onClick = { showDeleteAccountDialog = true }
                )
                LedgerHairlineDivider(startIndent = 16.dp)
                SettingsRow(
                    title = "退出登录",
                    isDestructive = true,
                    onClick = { showLogoutConfirm = true }
                )
            }

            Spacer(modifier = Modifier.height(36.dp))
                }
            }
        }
    }

    // 模型搜索选择 Sheet（Spec 4.6.3）
    if (uiState.showModelPicker) {
        ModelPickerSheet(
            models = uiState.availableModels,
            currentModel = uiState.aiModelName,
            onSelect = viewModel::selectFetchedModel,
            onDismiss = viewModel::dismissModelPicker
        )
    }

    // 视觉模型搜索选择 Sheet（复用 4.6.3 组件）
    if (uiState.showVisionModelPicker) {
        ModelPickerSheet(
            models = uiState.availableVisionModels,
            currentModel = uiState.ocrVisionModelName,
            onSelect = viewModel::selectFetchedVisionModel,
            onDismiss = viewModel::dismissVisionModelPicker
        )
    }

    // 本月总预算设置 Sheet
    if (showBudgetSheet) {
        val now = remember { YearMonth.now() }
        BudgetSettingSheet(
            monthLabel = "${now.year}年${now.monthValue}月",
            initialBudgetCents = uiState.currentMonthBudgetCents ?: 0,
            initialWarningPercent = uiState.budgetWarningPercent,
            isSaving = uiState.isSavingBudget,
            onDismiss = { showBudgetSheet = false },
            onSave = { limitCents, warningPercent ->
                viewModel.saveCurrentMonthBudget(limitCents, warningPercent) {
                    showBudgetSheet = false
                }
            }
        )
    }

    if (showOcrModeSheet) {
        SingleChoiceSheet(
            title = "OCR 默认模式",
            options = listOf("auto" to "智能自动", "receipt" to "纸质小票", "takeout" to "外卖截图"),
            selected = uiState.defaultOcrMode,
            onSelect = {
                viewModel.selectDefaultOcrMode(it)
                showOcrModeSheet = false
            },
            onDismiss = { showOcrModeSheet = false }
        )
    }

    if (showCategorySheet) {
        SingleChoiceSheet(
            title = "记一笔默认支出分类",
            options = listOf(
                "餐饮" to "餐饮",
                "外卖" to "外卖",
                "奶茶零食" to "奶茶零食",
                "日用" to "日用",
                "交通" to "交通",
                "" to "每次手选"
            ),
            selected = uiState.defaultExpenseCategory,
            onSelect = {
                viewModel.selectDefaultExpenseCategory(it)
                showCategorySheet = false
            },
            onDismiss = { showCategorySheet = false }
        )
    }

    if (showClearCacheConfirm) {
        AlertDialog(
            onDismissRequest = { showClearCacheConfirm = false },
            containerColor = colors.sheet,
            shape = LedgerShapes.dialog,
            title = { Text("清理图片缓存", style = LedgerTheme.typography.barTitle, color = colors.textPrimary) },
            text = {
                Text(
                    text = "将删除 ${uiState.cacheSizeText} 的 OCR 本地临时图片，不会影响已保存的账单记录。",
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearCacheConfirm = false
                        viewModel.clearImageCache(context.cacheDir)
                    }
                ) {
                    Text("清理缓存", style = LedgerTheme.typography.label, color = colors.brand)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearCacheConfirm = false }) {
                    Text("取消", style = LedgerTheme.typography.body, color = colors.textSecondary)
                }
            }
        )
    }

    if (showClearDemoConfirm) {
        AlertDialog(
            onDismissRequest = { showClearDemoConfirm = false },
            containerColor = colors.sheet,
            shape = LedgerShapes.dialog,
            title = { Text("清除模拟数据", style = LedgerTheme.typography.barTitle, color = colors.textPrimary) },
            text = {
                Text(
                    text = "仅清除模拟生成的账单与分账，保留你自己的真实记录与预算。确定继续？",
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDemoConfirm = false
                        viewModel.clearDemoData()
                    }
                ) {
                    Text("清除模拟数据", style = LedgerTheme.typography.label, color = colors.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDemoConfirm = false }) {
                    Text("取消", style = LedgerTheme.typography.body, color = colors.textSecondary)
                }
            }
        )
    }

    if (showLogoutConfirm) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirm = false },
            containerColor = colors.sheet,
            shape = LedgerShapes.dialog,
            title = { Text("退出登录", style = LedgerTheme.typography.barTitle, color = colors.textPrimary) },
            text = {
                Text(
                    text = "退出后需要重新输入用户名和密码登录，本机保存的 AI 配置与主题偏好会保留。",
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLogoutConfirm = false
                        viewModel.logout()
                        onLoggedOut()
                    }
                ) {
                    Text("退出登录", style = LedgerTheme.typography.label, color = colors.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutConfirm = false }) {
                    Text("取消", style = LedgerTheme.typography.body, color = colors.textSecondary)
                }
            }
        )
    }

    if (showBindEmailDialog) {
        var emailInput by remember { mutableStateOf(uiState.userEmail.orEmpty()) }
        var emailCode by remember { mutableStateOf("") }
        var currentPassword by remember { mutableStateOf("") }
        var localError by remember { mutableStateOf<String?>(null) }
        val canSendCode = !uiState.isSendingEmailCode &&
            uiState.emailCodeCooldownSeconds <= 0 &&
            !uiState.isAccountWorking

        AlertDialog(
            onDismissRequest = {
                if (!uiState.isAccountWorking) showBindEmailDialog = false
            },
            containerColor = colors.sheet,
            shape = LedgerShapes.dialog,
            title = {
                Text(
                    text = if (uiState.emailVerified) "更换验证邮箱" else "绑定验证邮箱",
                    style = LedgerTheme.typography.barTitle,
                    color = colors.textPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "绑定后可用于修改密码安全验证、忘记密码重置以及邮箱登录。",
                        style = LedgerTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                    LedgerTextField(
                        value = emailInput,
                        onValueChange = {
                            emailInput = it
                            localError = null
                        },
                        label = "电子邮箱",
                        placeholder = "请输入常用邮箱地址",
                        enabled = !uiState.isAccountWorking,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
                    )
                    LedgerTextField(
                        value = emailCode,
                        onValueChange = {
                            emailCode = AuthValidators.sanitizeCodeInput(it)
                            localError = null
                        },
                        label = "邮箱验证码",
                        placeholder = "6 位数字验证码",
                        enabled = !uiState.isAccountWorking,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        trailing = {
                            InlineFieldActionButton(
                                text = when {
                                    uiState.isSendingEmailCode -> "发送中…"
                                    uiState.emailCodeCooldownSeconds > 0 -> "${uiState.emailCodeCooldownSeconds}s"
                                    else -> "获取验证码"
                                },
                                enabled = canSendCode,
                                onClick = {
                                    if (!AuthValidators.isValidEmail(emailInput)) {
                                        localError = "请输入有效的电子邮箱地址"
                                    } else {
                                        localError = null
                                        viewModel.sendBindEmailCode(emailInput)
                                    }
                                }
                            )
                        }
                    )
                    LedgerTextField(
                        value = currentPassword,
                        onValueChange = {
                            currentPassword = it
                            localError = null
                        },
                        label = "当前登录密码",
                        placeholder = "请输入登录密码确认本人操作",
                        isPassword = true,
                        errorText = localError,
                        enabled = !uiState.isAccountWorking
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !uiState.isAccountWorking,
                    onClick = {
                        val error = when {
                            !AuthValidators.isValidEmail(emailInput) -> "请输入有效的电子邮箱地址"
                            !AuthValidators.isValidSixDigitCode(emailCode) -> "请输入 6 位数字邮箱验证码"
                            currentPassword.isEmpty() -> "请输入当前登录密码"
                            else -> null
                        }
                        if (error != null) {
                            localError = error
                        } else {
                            viewModel.bindEmail(emailInput, emailCode, currentPassword) {
                                showBindEmailDialog = false
                            }
                        }
                    }
                ) {
                    Text("确认绑定", style = LedgerTheme.typography.label, color = colors.brand)
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !uiState.isAccountWorking,
                    onClick = { showBindEmailDialog = false }
                ) {
                    Text("取消", style = LedgerTheme.typography.body, color = colors.textSecondary)
                }
            }
        )
    }

    if (showChangePasswordDialog) {
        if (!uiState.emailVerified || uiState.userEmail.isNullOrBlank()) {
            AlertDialog(
                onDismissRequest = { showChangePasswordDialog = false },
                containerColor = colors.sheet,
                shape = LedgerShapes.dialog,
                title = {
                    Text("请先绑定验证邮箱", style = LedgerTheme.typography.barTitle, color = colors.textPrimary)
                },
                text = {
                    Text(
                        text = "为保障账号安全，修改密码前必须先绑定并验证个人邮箱。",
                        style = LedgerTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showChangePasswordDialog = false
                            showBindEmailDialog = true
                        }
                    ) {
                        Text("去绑定邮箱", style = LedgerTheme.typography.label, color = colors.brand)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showChangePasswordDialog = false }) {
                        Text("稍后再说", style = LedgerTheme.typography.body, color = colors.textSecondary)
                    }
                }
            )
        } else {
            var oldPassword by remember { mutableStateOf("") }
            var emailCode by remember { mutableStateOf("") }
            var newPassword by remember { mutableStateOf("") }
            var confirmPassword by remember { mutableStateOf("") }
            var localError by remember { mutableStateOf<String?>(null) }
            val maskedTarget = AuthValidators.maskEmail(uiState.userEmail)
            val canSendCode = !uiState.isSendingEmailCode &&
                uiState.emailCodeCooldownSeconds <= 0 &&
                !uiState.isAccountWorking

            AlertDialog(
                onDismissRequest = {
                    if (!uiState.isAccountWorking) showChangePasswordDialog = false
                },
                containerColor = colors.sheet,
                shape = LedgerShapes.dialog,
                title = {
                    Text("修改密码", style = LedgerTheme.typography.barTitle, color = colors.textPrimary)
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "验证码将发送至已绑定邮箱：$maskedTarget",
                            style = LedgerTheme.typography.caption,
                            color = colors.textSecondary
                        )
                        LedgerTextField(
                            value = oldPassword,
                            onValueChange = {
                                oldPassword = it
                                localError = null
                            },
                            label = "旧密码",
                            placeholder = "请输入当前密码",
                            isPassword = true,
                            enabled = !uiState.isAccountWorking
                        )
                        LedgerTextField(
                            value = emailCode,
                            onValueChange = {
                                emailCode = AuthValidators.sanitizeCodeInput(it)
                                localError = null
                            },
                            label = "邮箱验证码",
                            placeholder = "6 位数字验证码",
                            enabled = !uiState.isAccountWorking,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            trailing = {
                                InlineFieldActionButton(
                                    text = when {
                                        uiState.isSendingEmailCode -> "发送中…"
                                        uiState.emailCodeCooldownSeconds > 0 -> "${uiState.emailCodeCooldownSeconds}s"
                                        else -> "获取验证码"
                                    },
                                    enabled = canSendCode,
                                    onClick = { viewModel.sendChangePasswordEmailCode() }
                                )
                            }
                        )
                        LedgerTextField(
                            value = newPassword,
                            onValueChange = {
                                newPassword = it
                                localError = null
                            },
                            label = "新密码",
                            placeholder = "至少 6 位",
                            isPassword = true,
                            errorText = localError,
                            enabled = !uiState.isAccountWorking
                        )
                        LedgerTextField(
                            value = confirmPassword,
                            onValueChange = {
                                confirmPassword = it
                                localError = null
                            },
                            label = "确认新密码",
                            placeholder = "再次输入新密码",
                            isPassword = true,
                            enabled = !uiState.isAccountWorking
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = !uiState.isAccountWorking,
                        onClick = {
                            val error = when {
                                oldPassword.isEmpty() -> "请输入旧密码"
                                !AuthValidators.isValidSixDigitCode(emailCode) -> "请输入 6 位数字邮箱验证码"
                                newPassword.length < 6 -> "新密码长度至少为 6 位"
                                newPassword != confirmPassword -> "两次输入的新密码不一致"
                                newPassword == oldPassword -> "新密码不能与旧密码相同"
                                else -> null
                            }
                            if (error != null) {
                                localError = error
                            } else {
                                viewModel.changePassword(
                                    oldPassword = oldPassword,
                                    newPassword = newPassword,
                                    confirmPassword = confirmPassword,
                                    emailCode = emailCode
                                ) {
                                    showChangePasswordDialog = false
                                }
                            }
                        }
                    ) {
                        Text("确认修改", style = LedgerTheme.typography.label, color = colors.brand)
                    }
                },
                dismissButton = {
                    TextButton(
                        enabled = !uiState.isAccountWorking,
                        onClick = { showChangePasswordDialog = false }
                    ) {
                        Text("取消", style = LedgerTheme.typography.body, color = colors.textSecondary)
                    }
                }
            )
        }
    }

    // 设置页绑定邮箱 / 修改密码发码时的 ESA 无感优先人机验证
    uiState.activeCaptchaScene?.let { scene ->
        CaptchaChallengeSheet(
            config = uiState.securityConfig.captcha,
            scene = scene,
            onSuccess = viewModel::onCaptchaVerified,
            onDismiss = viewModel::dismissCaptchaChallenge,
            onError = viewModel::onCaptchaFailed
        )
    }

    // 应用内检查更新弹窗（支持文件/安装权限引导、下载进度与系统安装器拉起）
    uiState.availableUpdate?.let { release ->
        val progress = if (uiState.updateTotalBytes > 0L) {
            (uiState.updateDownloadedBytes.toFloat() / uiState.updateTotalBytes.toFloat()).coerceIn(0f, 1f)
        } else {
            null
        }
        val alreadyDownloaded = uiState.downloadedApkFile?.exists() == true
        AlertDialog(
            onDismissRequest = {
                if (!uiState.isDownloadingUpdate) viewModel.dismissUpdateDialog()
            },
            containerColor = colors.sheet,
            shape = LedgerShapes.dialog,
            title = {
                Text(
                    text = "发现新版本 ${release.tagName}",
                    style = LedgerTheme.typography.barTitle,
                    color = colors.textPrimary
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "当前版本 v${BuildConfig.VERSION_NAME} → 最新版本 ${release.tagName}（${AppUpdateManager.formatFileSize(release.apkSizeBytes)}）",
                        style = LedgerTheme.typography.caption,
                        color = colors.textSecondary
                    )
                    if (release.releaseNotes.isNotBlank()) {
                        Text(
                            text = release.releaseNotes,
                            style = LedgerTheme.typography.bodySmall,
                            color = colors.textPrimary
                        )
                    }
                    Text(
                        text = if (uiState.useChinaUpdateMirror) {
                            "当前下载通道：国内镜像加速（点击更新将按需申请文件与安装权限）"
                        } else {
                            "点击更新将按需向你申请文件与「安装未知应用」权限，下载完成后自动拉起系统安装器。"
                        },
                        style = LedgerTheme.typography.caption,
                        color = colors.textTertiary
                    )
                    if (uiState.isDownloadingUpdate) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (progress != null) {
                                LinearProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = colors.brand
                                )
                                val percent = (progress * 100).toInt()
                                Text(
                                    text = "正在下载安装包… $percent%（${AppUpdateManager.formatFileSize(uiState.updateDownloadedBytes)} / ${AppUpdateManager.formatFileSize(uiState.updateTotalBytes)}）",
                                    style = LedgerTheme.typography.caption,
                                    color = colors.textSecondary
                                )
                            } else {
                                LinearProgressIndicator(
                                    modifier = Modifier.fillMaxWidth(),
                                    color = colors.brand
                                )
                                Text(
                                    text = "正在下载安装包… ${AppUpdateManager.formatFileSize(uiState.updateDownloadedBytes)}",
                                    style = LedgerTheme.typography.caption,
                                    color = colors.textSecondary
                                )
                            }
                        }
                    }
                    uiState.updateErrorMessage?.let { err ->
                        LedgerBanner(title = err, tone = BannerTone.Danger)
                        TextButton(
                            onClick = {
                                AppUpdateManager.openExternalUrl(context, release.htmlUrl)
                            }
                        ) {
                            Text(
                                text = "在浏览器中打开 Release 页面下载",
                                style = LedgerTheme.typography.caption,
                                color = colors.brand
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !uiState.isDownloadingUpdate,
                    onClick = { triggerUpdateWithPermissions() }
                ) {
                    Text(
                        text = when {
                            uiState.isDownloadingUpdate -> "下载中…"
                            alreadyDownloaded -> "立即安装"
                            uiState.updateErrorMessage != null -> "重试下载"
                            else -> "立即更新"
                        },
                        style = LedgerTheme.typography.label,
                        color = if (uiState.isDownloadingUpdate) colors.textTertiary else colors.brand
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissUpdateDialog) {
                    Text(
                        text = if (uiState.isDownloadingUpdate) "取消下载" else "稍后再说",
                        style = LedgerTheme.typography.body,
                        color = colors.textSecondary
                    )
                }
            }
        )
    }

    // 中国网络环境下 GitHub 直连长时间无响应或失败时，询问是否切换到国内镜像
    if (uiState.mirrorPromptTrigger != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissMirrorPrompt,
            containerColor = colors.sheet,
            shape = LedgerShapes.dialog,
            title = {
                Text(
                    text = "切换国内镜像",
                    style = LedgerTheme.typography.barTitle,
                    color = colors.textPrimary
                )
            },
            text = {
                Text(
                    text = "当前网络环境可能无法通过 GitHub 直连下载，是否切换到国内镜像？",
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.confirmSwitchToChinaMirror(context) { apkFile ->
                            if (AppUpdateManager.canRequestPackageInstalls(context)) {
                                launchApkInstaller(apkFile)
                            } else {
                                unknownSourcesLauncher.launch(
                                    AppUpdateManager.buildUnknownSourcesSettingsIntent(context)
                                )
                            }
                        }
                    }
                ) {
                    Text(
                        text = "切换到国内镜像",
                        style = LedgerTheme.typography.label,
                        color = colors.brand
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissMirrorPrompt) {
                    Text(
                        text = "取消",
                        style = LedgerTheme.typography.body,
                        color = colors.textSecondary
                    )
                }
            }
        )
    }

    if (showDeleteAccountDialog) {
        var password by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = {
                if (!uiState.isAccountWorking) showDeleteAccountDialog = false
            },
            containerColor = colors.sheet,
            shape = LedgerShapes.dialog,
            title = {
                Text("注销账号", style = LedgerTheme.typography.barTitle, color = colors.danger)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "注销后将永久删除该账号下的所有账单、分账、预算、周期计划、攒钱心愿单与 AI 报告，且不可恢复。",
                        style = LedgerTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                    LedgerTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = "当前登录密码",
                        placeholder = "请输入密码确认注销",
                        isPassword = true,
                        enabled = !uiState.isAccountWorking
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = password.isNotEmpty() && !uiState.isAccountWorking,
                    onClick = {
                        viewModel.deleteAccount(password) {
                            showDeleteAccountDialog = false
                            onLoggedOut()
                        }
                    }
                ) {
                    Text("永久注销", style = LedgerTheme.typography.label, color = colors.danger)
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !uiState.isAccountWorking,
                    onClick = { showDeleteAccountDialog = false }
                ) {
                    Text("取消", style = LedgerTheme.typography.body, color = colors.textSecondary)
                }
            }
        )
    }

    if (showPermissionSheet) {
        val missingNamesList = permissionStatuses.filter { !it.isGranted }.map { it.spec.manifestPermission }
        val sheetPermanentlyDenied = AppPermissions.isPermanentlyDenied(
            activity = activity,
            deniedPermissions = missingNamesList,
            hasRequestedBefore = true
        )
        PermissionStatusSheet(
            statuses = permissionStatuses,
            permanentlyDenied = sheetPermanentlyDenied,
            onRequestMissing = {
                val missing = AppPermissions.missingPermissions(context)
                if (missing.isEmpty()) {
                    showPermissionSheet = false
                    onShowSnackbar("所有所需权限均已开启")
                } else {
                    settingsPermissionLauncher.launch(missing)
                }
            },
            onOpenSystemSettings = {
                showPermissionSheet = false
                AppPermissions.openAppSettings(context)
            },
            onDismiss = { showPermissionSheet = false }
        )
    }

    if (deniedPermissionSpecs.isNotEmpty()) {
        PermissionDeniedNoticeDialog(
            deniedSpecs = deniedPermissionSpecs,
            permanentlyDenied = deniedPermanently,
            onRetryRequest = {
                val missing = AppPermissions.missingPermissions(context)
                deniedPermissionSpecs = emptyList()
                if (missing.isNotEmpty()) {
                    settingsPermissionLauncher.launch(missing)
                }
            },
            onOpenSystemSettings = {
                deniedPermissionSpecs = emptyList()
                AppPermissions.openAppSettings(context)
            },
            onDismiss = { deniedPermissionSpecs = emptyList() }
        )
    }

    if (showLegalSheet) {
        LegalDocumentSheet(
            initialTab = LegalDocumentTab.PRIVACY_POLICY,
            onDismiss = { showLegalSheet = false }
        )
    }

    if (showRecurringSheet && recurringBillsViewModel != null) {
        RecurringBillsSheet(
            viewModel = recurringBillsViewModel,
            onDismiss = { showRecurringSheet = false },
            onShowSnackbar = onShowSnackbar
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModelPickerSheet(
    models: List<String>,
    currentModel: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LedgerTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var query by remember { mutableStateOf("") }
    val filtered = remember(models, query) {
        val kw = query.trim().lowercase()
        if (kw.isEmpty()) models else models.filter { it.lowercase().contains(kw) }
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
                .padding(horizontal = LedgerSpacing.s20)
                .padding(bottom = LedgerSpacing.s24),
            verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)
        ) {
            LedgerSheetPickerHeader(title = "选择模型（${models.size}）", onClose = onDismiss)
            LedgerTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = "搜索模型 ID（如 deepseek / qwen / glm）",
                leadingIcon = Icons.Rounded.Search
            )

            if (filtered.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "没有匹配的模型",
                        style = LedgerTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                    if (query.trim().isNotEmpty()) {
                        TextButton(onClick = { onSelect(query.trim()) }) {
                            Text(
                                text = "直接使用「${query.trim()}」",
                                style = LedgerTheme.typography.label,
                                color = colors.brand
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp)
                ) {
                    items(filtered, key = { it }) { modelId ->
                        val isSel = modelId == currentModel
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .clickable { onSelect(modelId) }
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = modelId,
                                style = LedgerTheme.typography.body.copy(
                                    fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal
                                ),
                                color = if (isSel) colors.brand else colors.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            if (isSel) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = "已选中",
                                    tint = colors.brand,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                        LedgerHairlineDivider()
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SingleChoiceSheet(
    title: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LedgerTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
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
            LedgerSheetPickerHeader(title = title, onClose = onDismiss)
            LedgerCardList {
                options.forEachIndexed { idx, (value, label) ->
                    val isSel = value == selected
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .clickable { onSelect(value) }
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = label,
                            style = LedgerTheme.typography.body.copy(
                                fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = if (isSel) colors.brand else colors.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        if (isSel) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "已选中",
                                tint = colors.brand,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    if (idx < options.lastIndex) {
                        LedgerHairlineDivider(startIndent = 16.dp)
                    }
                }
            }
        }
    }
}

private fun ocrModeDisplay(mode: String): String = when (mode) {
    "receipt" -> "纸质小票"
    "takeout" -> "外卖截图"
    else -> "智能自动"
}

private fun formatReminderTime(hour: Int, minute: Int): String =
    "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"

/** 通过 FileProvider 把导出的缓存文件交给系统分享面板；调起失败返回 false */
private fun shareExportedFile(
    context: Context,
    file: File,
    mimeType: String,
    chooserTitle: String
): Boolean = runCatching {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(shareIntent, chooserTitle))
    true
}.getOrDefault(false)
