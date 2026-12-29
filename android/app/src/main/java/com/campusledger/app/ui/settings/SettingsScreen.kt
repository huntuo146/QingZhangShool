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
import androidx.compose.ui.res.stringResource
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
import com.campusledger.app.core.CategoryLocalization
import com.campusledger.app.core.CurrencyCatalog
import com.campusledger.app.core.DailyReminderScheduler
import com.campusledger.app.core.LedgerNotifier
import com.campusledger.app.core.LocaleCatalog
import com.campusledger.app.ui.ai.AiPresets
import com.campusledger.app.ui.auth.AuthValidators
import com.campusledger.app.ui.auth.CaptchaChallengeSheet
import com.campusledger.app.ui.components.BannerTone
import com.campusledger.app.ui.components.CurrencyPickerSheet
import com.campusledger.app.ui.components.InlineFieldActionButton
import com.campusledger.app.ui.components.BudgetSettingSheet
import com.campusledger.app.ui.components.FilterPill
import com.campusledger.app.ui.components.GroupSectionFooter
import com.campusledger.app.ui.components.GroupSectionHeader
import com.campusledger.app.ui.components.LanguagePickerSheet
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
import com.campusledger.app.ui.components.formatLocalizedYearMonth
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
    recurringBillsViewModel: RecurringBillsViewModel? = null,
    onShowActionSnackbar: (message: String, actionLabel: String, onAction: () -> Unit) -> Unit = { msg, _, _ ->
        onShowSnackbar(msg)
    }
) {
    val colors = LedgerTheme.colors
    val layout = LedgerTheme.layout
    val isPrivate = LedgerTheme.isPrivacyMode
    val activeCurrency = LedgerTheme.currency
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    var aiConfigExpanded by remember { mutableStateOf(false) }
    var aiParamsExpanded by remember { mutableStateOf(false) }
    var ocrEngineExpanded by remember { mutableStateOf(false) }
    var showLanguageSheet by remember { mutableStateOf(false) }
    var showCurrencySheet by remember { mutableStateOf(false) }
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
    var updateSignatureMismatch by remember { mutableStateOf(false) }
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
            onShowSnackbar(context.getString(R.string.settings_snack_all_perms_ok))
        } else {
            deniedPermissionSpecs = denied
            deniedPermanently = AppPermissions.isPermanentlyDenied(
                activity = activity,
                deniedPermissions = denied.map { it.manifestPermission },
                hasRequestedBefore = true
            )
        }
    }

    fun launchApkInstaller(apkFile: java.io.File, allowMismatchOverride: Boolean = false) {
        if (!allowMismatchOverride) {
            val compatible = AppUpdateManager.isApkSignatureCompatible(context, apkFile)
            if (compatible == false) {
                updateSignatureMismatch = true
                return
            }
        }
        updateSignatureMismatch = false
        val launched = runCatching {
            context.startActivity(AppUpdateManager.buildInstallApkIntent(context, apkFile))
            true
        }.getOrDefault(false)
        if (!launched) {
            viewModel.showUpdateMessage(context.getString(R.string.settings_snack_installer_failed))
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
            viewModel.showUpdateMessage(context.getString(R.string.settings_snack_no_unknown_sources))
        }
    }

    fun requestInstallPermissionOrDownload() {
        if (!AppUpdateManager.canRequestPackageInstalls(context)) {
            viewModel.showUpdateMessage(context.getString(R.string.settings_snack_enable_unknown_sources))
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
            viewModel.showUpdateMessage(context.getString(R.string.settings_snack_need_storage_perm))
        }
    }

    fun triggerUpdateWithPermissions() {
        val downloaded = uiState.downloadedApkFile
        if (downloaded != null && downloaded.exists() && AppUpdateManager.canRequestPackageInstalls(context)) {
            launchApkInstaller(downloaded, allowMismatchOverride = updateSignatureMismatch)
            return
        }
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
            onShowSnackbar(context.getString(R.string.settings_snack_notif_granted))
        } else {
            onShowSnackbar(context.getString(R.string.settings_snack_notif_denied))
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
    val languageTag = LedgerTheme.languageTag
    val currentMonthLabel = remember(currentMonth, languageTag) {
        formatLocalizedYearMonth(currentMonth, languageTag)
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = colors.canvas,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            LedgerLargeTopBar(
                title = stringResource(R.string.settings_title),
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

                    // ==================== 0. 语言与货币 ====================
                    val activeLanguageOption = remember(uiState.appLanguage) {
                        LocaleCatalog.findByTag(uiState.appLanguage)
                    }
                    val activeCurrencySpec = remember(uiState.defaultCurrencyCode) {
                        CurrencyCatalog.resolve(uiState.defaultCurrencyCode)
                    }
                    GroupSectionHeader(text = stringResource(R.string.settings_section_language_currency))
                    LedgerCardList {
                        SettingsRow(
                            title = stringResource(R.string.settings_row_language),
                            trailingValue = activeLanguageOption.nativeName,
                            showChevron = true,
                            onClick = { showLanguageSheet = true }
                        )
                        LedgerHairlineDivider(startIndent = 16.dp)
                        SettingsRow(
                            title = stringResource(R.string.settings_row_currency),
                            subtitle = CategoryLocalization.displayCurrencyName(context, activeCurrencySpec),
                            trailingValue = "${activeCurrencySpec.code} ${activeCurrencySpec.symbol.trim()}",
                            showChevron = true,
                            onClick = { showCurrencySheet = true }
                        )
                    }
                    GroupSectionFooter(text = stringResource(R.string.settings_currency_footer))

                    Spacer(modifier = Modifier.height(LedgerSpacing.s16))

                    // ==================== 1. AI 消费顾问（统一分组，无冲突大绿卡） ====================
            GroupSectionHeader(text = stringResource(R.string.settings_section_ai))
            LedgerCardList {
                // 直接进入分析页的清爽行
                SettingsRow(
                    title = stringResource(R.string.settings_ai_entry_title),
                    subtitle = if (uiState.isOnlineAiConfigured) {
                        "${AiPresets.localizedProviderName(currentPreset)}  ${uiState.aiModelName}"
                    } else {
                        stringResource(R.string.settings_ai_entry_sub)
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
                    title = stringResource(R.string.settings_ai_model_config),
                    trailingValue = AiPresets.localizedProviderName(currentPreset),
                    trailing = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = AiPresets.localizedProviderName(currentPreset),
                                style = LedgerTheme.typography.body,
                                color = colors.textSecondary
                            )
                            Icon(
                                imageVector = if (aiConfigExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                                contentDescription = null,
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
                                text = stringResource(R.string.settings_ai_provider),
                                style = LedgerTheme.typography.groupHeader,
                                color = colors.textSecondary
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(AiPresets.all, key = { it.id }) { preset ->
                                    FilterPill(
                                        label = AiPresets.localizedProviderName(preset),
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
                                label = stringResource(R.string.settings_ai_model_id),
                                placeholder = "deepseek-chat",
                                enabled = !uiState.isTestingAi && !uiState.isFetchingModels
                            )
                            LedgerOutlineButton(
                                text = if (uiState.isFetchingModels) {
                                    stringResource(R.string.settings_ai_fetching_models)
                                } else {
                                    stringResource(R.string.settings_ai_fetch_models)
                                },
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
                                text = stringResource(R.string.settings_ai_test_conn),
                                loading = uiState.isTestingAi,
                                enabled = !uiState.isFetchingModels,
                                onClick = viewModel::testAiConnection,
                                modifier = Modifier.weight(1f)
                            )
                            LedgerPrimaryButton(
                                text = stringResource(R.string.settings_ai_save_config),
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
                val effortLowLabel = stringResource(R.string.settings_ai_effort_low)
                val effortMediumLabel = stringResource(R.string.settings_ai_effort_medium)
                val effortHighLabel = stringResource(R.string.settings_ai_effort_high)
                val effortMaxLabel = stringResource(R.string.settings_ai_effort_max)
                val activeEffortLabel = when (uiState.aiReasoningEffort) {
                    AiPresets.EFFORT_LOW -> effortLowLabel
                    AiPresets.EFFORT_HIGH -> effortHighLabel
                    AiPresets.EFFORT_MAX -> effortMaxLabel
                    else -> effortMediumLabel
                }
                val thinkSummaryPart = if (uiState.aiEnableThinking) {
                    stringResource(R.string.settings_ai_think_on_fmt, activeEffortLabel)
                } else {
                    stringResource(R.string.settings_ai_think_off)
                }
                val tempSummaryText = String.format(java.util.Locale.US, "%.1f", uiState.aiTemperature)
                SettingsRow(
                    title = stringResource(R.string.settings_ai_gen_params),
                    subtitle = stringResource(
                        R.string.settings_ai_gen_summary_fmt,
                        thinkSummaryPart,
                        uiState.aiMaxTokens,
                        tempSummaryText
                    ),
                    trailing = {
                        Icon(
                            imageVector = if (aiParamsExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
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
                                    text = stringResource(R.string.settings_ai_thinking_toggle),
                                    style = LedgerTheme.typography.body,
                                    color = colors.textPrimary
                                )
                                Text(
                                    text = stringResource(R.string.settings_ai_thinking_sub),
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
                                    text = stringResource(R.string.settings_ai_effort_label),
                                    style = LedgerTheme.typography.groupHeader,
                                    color = colors.textSecondary
                                )
                                SegmentedControl(
                                    options = listOf(
                                        AiPresets.EFFORT_LOW to effortLowLabel,
                                        AiPresets.EFFORT_MEDIUM to effortMediumLabel,
                                        AiPresets.EFFORT_HIGH to effortHighLabel,
                                        AiPresets.EFFORT_MAX to effortMaxLabel
                                    ),
                                    selected = uiState.aiReasoningEffort,
                                    onSelect = viewModel::selectAiReasoningEffort,
                                    height = 38.dp,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(
                                    text = when (uiState.aiReasoningEffort) {
                                        AiPresets.EFFORT_LOW -> stringResource(R.string.settings_ai_effort_desc_low)
                                        AiPresets.EFFORT_HIGH -> stringResource(R.string.settings_ai_effort_desc_high)
                                        AiPresets.EFFORT_MAX -> stringResource(R.string.settings_ai_effort_desc_max)
                                        else -> stringResource(R.string.settings_ai_effort_desc_medium)
                                    },
                                    style = LedgerTheme.typography.caption,
                                    color = colors.textTertiary
                                )
                            }
                        }

                        // 3) 最大输出长度 Max Tokens（快捷档位 + 自定义任意长度）
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.settings_ai_max_tokens_label),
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
                                label = stringResource(R.string.settings_ai_max_tokens_custom),
                                placeholder = "8192",
                                errorText = if (tokensInvalid) "512–65536" else null,
                                helperText = stringResource(R.string.settings_ai_max_tokens_helper),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                            )
                        }

                        // 4) 采样温度 Temperature
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = stringResource(R.string.settings_ai_temp_label),
                                style = LedgerTheme.typography.groupHeader,
                                color = colors.textSecondary
                            )
                            val tempOptions = listOf(
                                0.2f to stringResource(R.string.settings_ai_temp_precise),
                                0.7f to stringResource(R.string.settings_ai_temp_balanced),
                                1.0f to stringResource(R.string.settings_ai_temp_creative)
                            )
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(tempOptions, key = { it.first }) { (tempVal, label) ->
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
                                label = stringResource(R.string.settings_ai_temp_custom),
                                placeholder = "0.7",
                                errorText = if (tempInvalid) "0.0–2.0" else null,
                                helperText = stringResource(R.string.settings_ai_temp_helper),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                            )
                        }

                        LedgerOutlineButton(
                            text = stringResource(R.string.settings_ai_reset_defaults),
                            height = 40.dp,
                            onClick = viewModel::resetAiGenerationDefaults,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                LedgerHairlineDivider(startIndent = 16.dp)

                // 折叠式账单识图引擎（AI 视觉识图 / 本地 RapidOCR）
                val unsetLabel = stringResource(R.string.common_not_set)
                SettingsRow(
                    title = stringResource(R.string.settings_ocr_engine_title),
                    subtitle = when {
                        uiState.ocrEngine == AiPresets.OCR_ENGINE_LOCAL ->
                            stringResource(R.string.settings_ocr_local_only_sub)
                        uiState.ocrVisionSource == AiPresets.VISION_SOURCE_CUSTOM ->
                            stringResource(
                                R.string.settings_ocr_ai_custom_sub_fmt,
                                uiState.ocrVisionModelName.ifBlank { unsetLabel }
                            )
                        else ->
                            stringResource(
                                R.string.settings_ocr_ai_follow_sub_fmt,
                                uiState.aiModelName.ifBlank { unsetLabel }
                            )
                    },
                    trailing = {
                        Icon(
                            imageVector = if (ocrEngineExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                            contentDescription = null,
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
                                text = stringResource(R.string.settings_ocr_engine_label),
                                style = LedgerTheme.typography.groupHeader,
                                color = colors.textSecondary
                            )
                            SegmentedControl(
                                options = listOf(
                                    AiPresets.OCR_ENGINE_AI to stringResource(R.string.settings_ocr_engine_ai),
                                    AiPresets.OCR_ENGINE_LOCAL to stringResource(R.string.settings_ocr_engine_local)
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
                                            text = stringResource(R.string.settings_ocr_auto_switch_title),
                                            style = LedgerTheme.typography.body,
                                            color = colors.textPrimary
                                        )
                                        Text(
                                            text = stringResource(R.string.settings_ocr_auto_switch_sub),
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
                                        text = stringResource(R.string.settings_ocr_vision_source),
                                        style = LedgerTheme.typography.groupHeader,
                                        color = colors.textSecondary
                                    )
                                    SegmentedControl(
                                        options = listOf(
                                            AiPresets.VISION_SOURCE_FOLLOW to stringResource(R.string.settings_ocr_vision_follow),
                                            AiPresets.VISION_SOURCE_CUSTOM to stringResource(R.string.settings_ocr_vision_custom)
                                        ),
                                        selected = uiState.ocrVisionSource,
                                        onSelect = viewModel::selectOcrVisionSource,
                                        height = 38.dp,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                if (uiState.ocrVisionSource == AiPresets.VISION_SOURCE_FOLLOW) {
                                    Text(
                                        text = stringResource(
                                            R.string.settings_ocr_vision_follow_hint_fmt,
                                            uiState.aiModelName.ifBlank { unsetLabel }
                                        ),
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
                                                text = stringResource(R.string.settings_ai_provider),
                                                style = LedgerTheme.typography.groupHeader,
                                                color = colors.textSecondary
                                            )
                                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                items(AiPresets.all, key = { it.id }) { preset ->
                                                    FilterPill(
                                                        label = AiPresets.localizedProviderName(preset),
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
                                            label = "Base URL",
                                            placeholder = "https://api.deepseek.com/v1",
                                            enabled = !uiState.isTestingVisionAi && !uiState.isFetchingVisionModels
                                        )

                                        LedgerTextField(
                                            value = uiState.ocrVisionApiKey,
                                            onValueChange = viewModel::updateVisionApiKey,
                                            label = "API Key",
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
                                                label = stringResource(R.string.settings_ai_model_id),
                                                placeholder = "qwen-vl-max / gpt-4o-mini / gemini-2.5-flash",
                                                enabled = !uiState.isTestingVisionAi && !uiState.isFetchingVisionModels
                                            )
                                            LedgerOutlineButton(
                                                text = if (uiState.isFetchingVisionModels) {
                                                    stringResource(R.string.settings_ai_fetching_models)
                                                } else {
                                                    stringResource(R.string.settings_ai_fetch_models)
                                                },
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
                                                text = stringResource(R.string.settings_ai_test_conn),
                                                loading = uiState.isTestingVisionAi,
                                                enabled = !uiState.isFetchingVisionModels,
                                                onClick = viewModel::testVisionAiConnection,
                                                modifier = Modifier.weight(1f)
                                            )
                                            LedgerPrimaryButton(
                                                text = stringResource(R.string.settings_ocr_vision_save),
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
                    title = stringResource(R.string.settings_privacy_desensitize),
                    trailing = {
                        LedgerSwitch(
                            checked = uiState.aiDesensitized,
                            onCheckedChange = { viewModel.toggleDesensitized() }
                        )
                    }
                )
            }
            GroupSectionFooter(text = stringResource(R.string.settings_footer_ai))

            Spacer(modifier = Modifier.height(LedgerSpacing.s16))

            // ==================== 2. 预算与记账 ====================
            GroupSectionHeader(text = stringResource(R.string.settings_section_budget))
            LedgerCardList {
                val budgetDisplay = uiState.currentMonthBudgetCents?.let { cents ->
                    if (isPrivate) "${activeCurrency.symbol}${AmountFormatter.MASK}"
                    else AmountFormatter.formatAbsolute(cents, currency = activeCurrency, omitZeroDecimals = true)
                } ?: stringResource(R.string.common_not_set)
                SettingsRow(
                    title = stringResource(R.string.settings_monthly_budget),
                    trailingValue = budgetDisplay,
                    showChevron = true,
                    onClick = { showBudgetSheet = true }
                )

                LedgerHairlineDivider(startIndent = 16.dp)

                SettingsRow(
                    title = stringResource(R.string.settings_warning_threshold),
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
                    title = stringResource(R.string.settings_ocr_mode),
                    trailingValue = when (uiState.defaultOcrMode) {
                        "receipt" -> stringResource(R.string.settings_ocr_mode_receipt)
                        "takeout" -> stringResource(R.string.settings_ocr_mode_takeout)
                        else -> stringResource(R.string.settings_ocr_mode_auto)
                    },
                    showChevron = true,
                    onClick = { showOcrModeSheet = true }
                )

                LedgerHairlineDivider(startIndent = 16.dp)

                SettingsRow(
                    title = stringResource(R.string.settings_default_category),
                    trailingValue = if (uiState.defaultExpenseCategory.isBlank()) {
                        stringResource(R.string.settings_ask_every_time)
                    } else {
                        CategoryLocalization.displayCategory(context, uiState.defaultExpenseCategory)
                    },
                    showChevron = true,
                    onClick = { showCategorySheet = true }
                )
            }

            Spacer(modifier = Modifier.height(LedgerSpacing.s16))

            // ==================== 2.5 提醒与通知 ====================
            GroupSectionHeader(text = stringResource(R.string.settings_section_reminders))
            LedgerCardList {
                SettingsRow(
                    title = stringResource(R.string.settings_budget_notify),
                    subtitle = stringResource(R.string.settings_budget_notify_sub),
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
                    title = stringResource(R.string.settings_daily_reminder),
                    subtitle = if (uiState.dailyReminderEnabled) {
                        stringResource(
                            R.string.settings_daily_reminder_on_fmt,
                            formatReminderTime(uiState.dailyReminderHour, uiState.dailyReminderMinute)
                        )
                    } else {
                        stringResource(R.string.settings_daily_reminder_off)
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
                            text = stringResource(R.string.settings_reminder_time),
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
            GroupSectionFooter(text = stringResource(R.string.settings_footer_reminders))

            Spacer(modifier = Modifier.height(LedgerSpacing.s16))

            // ==================== 3. 外观与隐私 ====================
            GroupSectionHeader(text = stringResource(R.string.settings_section_appearance))
            LedgerCardList {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.settings_theme_mode),
                        style = LedgerTheme.typography.body,
                        color = colors.textPrimary
                    )
                    SegmentedControl(
                        options = listOf(
                            "system" to stringResource(R.string.settings_theme_system),
                            "light" to stringResource(R.string.settings_theme_light),
                            "dark" to stringResource(R.string.settings_theme_dark)
                        ),
                        selected = uiState.themeMode,
                        onSelect = viewModel::selectThemeMode,
                        height = 36.dp,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                LedgerHairlineDivider(startIndent = 16.dp)

                SettingsRow(
                    title = stringResource(R.string.settings_hide_amounts),
                    subtitle = stringResource(
                        R.string.settings_hide_amounts_sub_fmt,
                        "${activeCurrency.symbol}${AmountFormatter.MASK}"
                    ),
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
                    title = stringResource(R.string.settings_clear_cache),
                    trailingValue = if (uiState.isClearingCache) {
                        stringResource(R.string.settings_clearing_cache)
                    } else {
                        uiState.cacheSizeText.ifBlank { stringResource(R.string.settings_cache_calculating) }
                    },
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

            GroupSectionHeader(text = stringResource(R.string.settings_section_permissions))
            LedgerCardList {
                SettingsRow(
                    title = stringResource(R.string.settings_grant_all_perms),
                    subtitle = if (allPermissionsGranted) {
                        stringResource(R.string.perm_all_ready_banner)
                    } else {
                        AppPermissions.formatLocalizedDeniedNames(context, missingSpecs)
                    },
                    trailingValue = stringResource(
                        if (allPermissionsGranted) R.string.common_enabled else R.string.perm_retry_request
                    ),
                    trailingValueColor = if (allPermissionsGranted) colors.income else colors.brand,
                    showChevron = !allPermissionsGranted,
                    onClick = {
                        val missing = AppPermissions.missingPermissions(context)
                        if (missing.isEmpty()) {
                            permissionStatuses = AppPermissions.getStatuses(context)
                            onShowSnackbar(context.getString(R.string.nav_all_permissions_granted))
                        } else {
                            settingsPermissionLauncher.launch(missing)
                        }
                    }
                )

                LedgerHairlineDivider(startIndent = 16.dp)

                SettingsRow(
                    title = stringResource(R.string.settings_perm_details),
                    trailingValue = "$grantedCount/$totalPermCount",
                    showChevron = true,
                    onClick = {
                        permissionStatuses = AppPermissions.getStatuses(context)
                        showPermissionSheet = true
                    }
                )

                LedgerHairlineDivider(startIndent = 16.dp)

                SettingsRow(
                    title = stringResource(R.string.settings_legal_row),
                    showChevron = true,
                    onClick = { showLegalSheet = true }
                )
            }
            GroupSectionFooter(text = stringResource(R.string.settings_footer_permissions))

            Spacer(modifier = Modifier.height(LedgerSpacing.s16))

            // ==================== 4.5 数据管理 ====================
            GroupSectionHeader(text = stringResource(R.string.settings_section_data))
            LedgerCardList {
                SettingsRow(
                    title = if (uiState.isExportingCsv) stringResource(R.string.loading) else stringResource(R.string.settings_export_month),
                    subtitle = currentMonthLabel,
                    showChevron = true,
                    onClick = {
                        if (!uiState.isExportingCsv) {
                            viewModel.exportBillsCsv(
                                month = currentMonthParam,
                                scopeLabel = "month",
                                exportsDir = File(context.cacheDir, "exports")
                            ) { file ->
                                if (!shareExportedFile(context, file, "text/csv", context.getString(R.string.settings_export_month))) {
                                    onShowSnackbar(context.getString(R.string.settings_snack_export_share_failed_fmt, file.name))
                                }
                            }
                        }
                    }
                )
                LedgerHairlineDivider(startIndent = 16.dp)
                SettingsRow(
                    title = stringResource(R.string.settings_export_all),
                    showChevron = true,
                    onClick = {
                        if (!uiState.isExportingCsv) {
                            viewModel.exportBillsCsv(
                                month = null,
                                scopeLabel = "all",
                                exportsDir = File(context.cacheDir, "exports")
                            ) { file ->
                                if (!shareExportedFile(context, file, "text/csv", context.getString(R.string.settings_export_all))) {
                                    onShowSnackbar(context.getString(R.string.settings_snack_export_share_failed_fmt, file.name))
                                }
                            }
                        }
                    }
                )
                LedgerHairlineDivider(startIndent = 16.dp)
                SettingsRow(
                    title = stringResource(R.string.settings_recurring_row),
                    showChevron = true,
                    onClick = {
                        if (recurringBillsViewModel != null) {
                            showRecurringSheet = true
                        } else {
                            onShowSnackbar(context.getString(R.string.settings_snack_recurring_unavailable))
                        }
                    }
                )
            }
            GroupSectionFooter(text = stringResource(R.string.settings_footer_data))

            Spacer(modifier = Modifier.height(LedgerSpacing.s16))

            // ==================== 5. 演示数据 ====================
            GroupSectionHeader(text = stringResource(R.string.settings_section_demo))
            LedgerCardList {
                SettingsRow(
                    title = if (uiState.isWorkingDemo) stringResource(R.string.loading) else stringResource(R.string.settings_load_demo),
                    showChevron = true,
                    onClick = { if (!uiState.isWorkingDemo) viewModel.loadDemoData() }
                )
                LedgerHairlineDivider(startIndent = 16.dp)
                SettingsRow(
                    title = stringResource(R.string.settings_clear_demo),
                    isDestructive = true,
                    onClick = { if (!uiState.isWorkingDemo) showClearDemoConfirm = true }
                )
            }
            GroupSectionFooter(text = stringResource(R.string.settings_footer_demo))

            Spacer(modifier = Modifier.height(LedgerSpacing.s16))

            // ==================== 5. 账号 ====================
            GroupSectionHeader(text = stringResource(R.string.settings_section_account))
            LedgerCardList {
                val maskedUserEmail = AuthValidators.maskEmail(uiState.userEmail)
                SettingsRow(
                    title = uiState.username.ifBlank { "-" },
                    subtitle = if (uiState.emailVerified && maskedUserEmail.isNotBlank()) {
                        maskedUserEmail
                    } else {
                        stringResource(R.string.common_not_set)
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
                    title = stringResource(R.string.settings_verify_email),
                    subtitle = if (uiState.emailVerified && maskedUserEmail.isNotBlank()) {
                        maskedUserEmail
                    } else {
                        stringResource(R.string.auth_email_hint)
                    },
                    trailingValue = if (uiState.emailVerified) stringResource(R.string.common_edit) else stringResource(R.string.common_not_set),
                    trailingValueColor = if (uiState.emailVerified) colors.textSecondary else colors.brand,
                    showChevron = true,
                    onClick = { showBindEmailDialog = true }
                )
                LedgerHairlineDivider(startIndent = 16.dp)
                SettingsRow(
                    title = stringResource(R.string.settings_version),
                    trailingValue = "v${BuildConfig.VERSION_NAME}"
                )
                LedgerHairlineDivider(startIndent = 16.dp)
                SettingsRow(
                    title = stringResource(R.string.settings_check_update),
                    trailingValue = if (uiState.isCheckingUpdate) stringResource(R.string.settings_checking) else null,
                    trailingValueColor = colors.brand,
                    showChevron = true,
                    onClick = { viewModel.checkAppUpdate() }
                )
                LedgerHairlineDivider(startIndent = 16.dp)
                SettingsRow(
                    title = stringResource(R.string.settings_repo),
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
                            onShowSnackbar(context.getString(R.string.settings_snack_no_browser))
                        }
                    }
                )
                LedgerHairlineDivider(startIndent = 16.dp)
                SettingsRow(
                    title = stringResource(R.string.settings_change_password),
                    showChevron = true,
                    onClick = { showChangePasswordDialog = true }
                )
                LedgerHairlineDivider(startIndent = 16.dp)
                SettingsRow(
                    title = stringResource(R.string.settings_delete_account),
                    isDestructive = true,
                    showChevron = true,
                    onClick = { showDeleteAccountDialog = true }
                )
                LedgerHairlineDivider(startIndent = 16.dp)
                SettingsRow(
                    title = stringResource(R.string.settings_logout),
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
        BudgetSettingSheet(
            monthLabel = currentMonthLabel,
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

    if (showLanguageSheet) {
        LanguagePickerSheet(
            selectedTag = uiState.appLanguage,
            onSelect = { option ->
                showLanguageSheet = false
                val outcome = viewModel.selectLanguage(option)
                CampusLedgerWidgetProvider.updateAll(context)
                val targetContext = com.campusledger.app.core.LocaleContextHelper.wrap(context, option.tag)
                val synced = outcome.syncedCurrencyCode
                if (synced != null) {
                    val syncedSpec = CurrencyCatalog.resolve(synced)
                    val msg = targetContext.getString(
                        R.string.settings_lang_synced_currency,
                        option.nativeName,
                        "${syncedSpec.code} ${syncedSpec.symbol.trim()}"
                    )
                    val undoLabel = targetContext.getString(
                        R.string.settings_lang_keep_currency,
                        outcome.previousCurrencyCode
                    )
                    onShowActionSnackbar(msg, undoLabel) {
                        viewModel.selectDefaultCurrency(
                            code = outcome.previousCurrencyCode,
                            markManuallyOverridden = true
                        )
                        CampusLedgerWidgetProvider.updateAll(context)
                    }
                } else if (uiState.currencyManuallyOverridden &&
                    uiState.defaultCurrencyCode != option.defaultCurrencyCode
                ) {
                    onShowSnackbar(
                        targetContext.getString(
                            R.string.settings_lang_kept_custom,
                            option.nativeName,
                            uiState.defaultCurrencyCode
                        )
                    )
                }
            },
            onDismiss = { showLanguageSheet = false }
        )
    }

    if (showCurrencySheet) {
        CurrencyPickerSheet(
            selectedCurrencyCode = uiState.defaultCurrencyCode,
            defaultCurrency = activeCurrency,
            showFollowDefaultOption = false,
            onSelect = { selectedCode ->
                showCurrencySheet = false
                if (!selectedCode.isNullOrBlank()) {
                    viewModel.selectDefaultCurrency(selectedCode, markManuallyOverridden = true)
                    CampusLedgerWidgetProvider.updateAll(context)
                    val spec = CurrencyCatalog.resolve(selectedCode)
                    onShowSnackbar(
                        context.getString(
                            R.string.settings_currency_updated,
                            spec.code,
                            spec.symbol.trim()
                        )
                    )
                }
            },
            onDismiss = { showCurrencySheet = false }
        )
    }

    if (showOcrModeSheet) {
        SingleChoiceSheet(
            title = stringResource(R.string.settings_ocr_mode),
            options = listOf(
                "auto" to stringResource(R.string.settings_ocr_mode_auto),
                "receipt" to stringResource(R.string.settings_ocr_mode_receipt),
                "takeout" to stringResource(R.string.settings_ocr_mode_takeout)
            ),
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
            title = stringResource(R.string.settings_default_category),
            options = listOf(
                "食堂正餐" to CategoryLocalization.displayCategory(context, "食堂正餐"),
                "外卖聚餐" to CategoryLocalization.displayCategory(context, "外卖聚餐"),
                "奶茶零食" to CategoryLocalization.displayCategory(context, "奶茶零食"),
                "日用百货" to CategoryLocalization.displayCategory(context, "日用百货"),
                "交通出行" to CategoryLocalization.displayCategory(context, "交通出行"),
                "" to stringResource(R.string.settings_ask_every_time)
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
            title = { Text(stringResource(R.string.settings_dialog_clear_cache_title), style = LedgerTheme.typography.barTitle, color = colors.textPrimary) },
            text = {
                Text(
                    text = stringResource(
                        R.string.settings_dialog_clear_cache_body_fmt,
                        uiState.cacheSizeText.ifBlank { stringResource(R.string.settings_cache_calculating) }
                    ),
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
                    Text(stringResource(R.string.settings_dialog_clear_cache_confirm), style = LedgerTheme.typography.label, color = colors.brand)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearCacheConfirm = false }) {
                    Text(stringResource(R.string.common_cancel), style = LedgerTheme.typography.body, color = colors.textSecondary)
                }
            }
        )
    }

    if (showClearDemoConfirm) {
        AlertDialog(
            onDismissRequest = { showClearDemoConfirm = false },
            containerColor = colors.sheet,
            shape = LedgerShapes.dialog,
            title = { Text(stringResource(R.string.settings_clear_demo), style = LedgerTheme.typography.barTitle, color = colors.textPrimary) },
            text = {
                Text(
                    text = stringResource(R.string.settings_dialog_clear_demo_body),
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
                    Text(stringResource(R.string.settings_clear_demo), style = LedgerTheme.typography.label, color = colors.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDemoConfirm = false }) {
                    Text(stringResource(R.string.common_cancel), style = LedgerTheme.typography.body, color = colors.textSecondary)
                }
            }
        )
    }

    if (showLogoutConfirm) {
        AlertDialog(
            onDismissRequest = { showLogoutConfirm = false },
            containerColor = colors.sheet,
            shape = LedgerShapes.dialog,
            title = { Text(stringResource(R.string.settings_logout), style = LedgerTheme.typography.barTitle, color = colors.textPrimary) },
            text = {
                Text(
                    text = stringResource(R.string.settings_dialog_logout_body),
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
                    Text(stringResource(R.string.settings_logout), style = LedgerTheme.typography.label, color = colors.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutConfirm = false }) {
                    Text(stringResource(R.string.common_cancel), style = LedgerTheme.typography.body, color = colors.textSecondary)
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
                    text = stringResource(
                        if (uiState.emailVerified) R.string.settings_dialog_change_email_title
                        else R.string.settings_dialog_bind_email_title
                    ),
                    style = LedgerTheme.typography.barTitle,
                    color = colors.textPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.settings_dialog_bind_email_desc),
                        style = LedgerTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                    LedgerTextField(
                        value = emailInput,
                        onValueChange = {
                            emailInput = it
                            localError = null
                        },
                        label = stringResource(R.string.auth_email_label),
                        placeholder = stringResource(R.string.settings_dialog_email_placeholder),
                        enabled = !uiState.isAccountWorking,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
                    )
                    LedgerTextField(
                        value = emailCode,
                        onValueChange = {
                            emailCode = AuthValidators.sanitizeCodeInput(it)
                            localError = null
                        },
                        label = stringResource(R.string.auth_code_label),
                        placeholder = stringResource(R.string.settings_dialog_code_placeholder),
                        enabled = !uiState.isAccountWorking,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        trailing = {
                            InlineFieldActionButton(
                                text = when {
                                    uiState.isSendingEmailCode -> stringResource(R.string.settings_dialog_sending_code)
                                    uiState.emailCodeCooldownSeconds > 0 -> "${uiState.emailCodeCooldownSeconds}s"
                                    else -> stringResource(R.string.auth_send_code)
                                },
                                enabled = canSendCode,
                                onClick = {
                                    if (!AuthValidators.isValidEmail(emailInput)) {
                                        localError = context.getString(R.string.settings_err_invalid_email)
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
                        label = stringResource(R.string.settings_dialog_current_pwd_label),
                        placeholder = stringResource(R.string.settings_dialog_current_pwd_hint),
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
                            !AuthValidators.isValidEmail(emailInput) -> context.getString(R.string.settings_err_invalid_email)
                            !AuthValidators.isValidSixDigitCode(emailCode) -> context.getString(R.string.settings_err_invalid_code)
                            currentPassword.isEmpty() -> context.getString(R.string.settings_err_enter_current_pwd)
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
                    Text(stringResource(R.string.settings_dialog_confirm_bind), style = LedgerTheme.typography.label, color = colors.brand)
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !uiState.isAccountWorking,
                    onClick = { showBindEmailDialog = false }
                ) {
                    Text(stringResource(R.string.common_cancel), style = LedgerTheme.typography.body, color = colors.textSecondary)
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
                    Text(stringResource(R.string.settings_dialog_need_email_title), style = LedgerTheme.typography.barTitle, color = colors.textPrimary)
                },
                text = {
                    Text(
                        text = stringResource(R.string.settings_dialog_need_email_body),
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
                        Text(stringResource(R.string.settings_dialog_go_bind_email), style = LedgerTheme.typography.label, color = colors.brand)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showChangePasswordDialog = false }) {
                        Text(stringResource(R.string.update_later), style = LedgerTheme.typography.body, color = colors.textSecondary)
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
                    Text(stringResource(R.string.settings_change_password), style = LedgerTheme.typography.barTitle, color = colors.textPrimary)
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = stringResource(R.string.settings_dialog_pwd_code_target_fmt, maskedTarget),
                            style = LedgerTheme.typography.caption,
                            color = colors.textSecondary
                        )
                        LedgerTextField(
                            value = oldPassword,
                            onValueChange = {
                                oldPassword = it
                                localError = null
                            },
                            label = stringResource(R.string.settings_dialog_old_pwd_label),
                            placeholder = stringResource(R.string.settings_dialog_old_pwd_hint),
                            isPassword = true,
                            enabled = !uiState.isAccountWorking
                        )
                        LedgerTextField(
                            value = emailCode,
                            onValueChange = {
                                emailCode = AuthValidators.sanitizeCodeInput(it)
                                localError = null
                            },
                            label = stringResource(R.string.auth_code_label),
                            placeholder = stringResource(R.string.settings_dialog_code_placeholder),
                            enabled = !uiState.isAccountWorking,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            trailing = {
                                InlineFieldActionButton(
                                    text = when {
                                        uiState.isSendingEmailCode -> stringResource(R.string.settings_dialog_sending_code)
                                        uiState.emailCodeCooldownSeconds > 0 -> "${uiState.emailCodeCooldownSeconds}s"
                                        else -> stringResource(R.string.auth_send_code)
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
                            label = stringResource(R.string.auth_new_password_label),
                            placeholder = stringResource(R.string.settings_dialog_new_pwd_hint),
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
                            label = stringResource(R.string.auth_confirm_password_label),
                            placeholder = stringResource(R.string.settings_dialog_confirm_pwd_hint),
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
                                oldPassword.isEmpty() -> context.getString(R.string.settings_err_enter_old_pwd)
                                !AuthValidators.isValidSixDigitCode(emailCode) -> context.getString(R.string.settings_err_invalid_code)
                                newPassword.length < 6 -> context.getString(R.string.settings_err_pwd_min_6)
                                newPassword != confirmPassword -> context.getString(R.string.settings_err_pwd_mismatch)
                                newPassword == oldPassword -> context.getString(R.string.settings_err_pwd_same)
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
                        Text(stringResource(R.string.settings_dialog_confirm_change), style = LedgerTheme.typography.label, color = colors.brand)
                    }
                },
                dismissButton = {
                    TextButton(
                        enabled = !uiState.isAccountWorking,
                        onClick = { showChangePasswordDialog = false }
                    ) {
                        Text(stringResource(R.string.common_cancel), style = LedgerTheme.typography.body, color = colors.textSecondary)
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

    // 应用内检查更新弹窗（原生结构化更新日志排版、下载进度、签名预检与系统安装器拉起）
    uiState.availableUpdate?.let { release ->
        val alreadyDownloaded = uiState.downloadedApkFile?.exists() == true
        UpdateAvailableDialog(
            release = release,
            isDownloading = uiState.isDownloadingUpdate,
            downloadedBytes = uiState.updateDownloadedBytes,
            totalBytes = uiState.updateTotalBytes,
            alreadyDownloaded = alreadyDownloaded,
            useChinaMirror = uiState.useChinaUpdateMirror,
            errorMessage = uiState.updateErrorMessage,
            signatureMismatchDetected = updateSignatureMismatch,
            onDismiss = {
                updateSignatureMismatch = false
                viewModel.dismissUpdateDialog()
            },
            onPrimaryAction = { triggerUpdateWithPermissions() },
            onOpenReleasePage = {
                AppUpdateManager.openExternalUrl(context, release.htmlUrl)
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
                    text = stringResource(R.string.settings_dialog_mirror_title),
                    style = LedgerTheme.typography.barTitle,
                    color = colors.textPrimary
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.settings_dialog_mirror_body),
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
                        text = stringResource(R.string.settings_dialog_mirror_confirm),
                        style = LedgerTheme.typography.label,
                        color = colors.brand
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissMirrorPrompt) {
                    Text(
                        text = stringResource(R.string.common_cancel),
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
                Text(stringResource(R.string.settings_delete_account), style = LedgerTheme.typography.barTitle, color = colors.danger)
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.settings_dialog_delete_account_body),
                        style = LedgerTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                    LedgerTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = stringResource(R.string.settings_dialog_current_pwd_label),
                        placeholder = stringResource(R.string.settings_dialog_delete_pwd_hint),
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
                    Text(stringResource(R.string.settings_dialog_delete_confirm), style = LedgerTheme.typography.label, color = colors.danger)
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !uiState.isAccountWorking,
                    onClick = { showDeleteAccountDialog = false }
                ) {
                    Text(stringResource(R.string.common_cancel), style = LedgerTheme.typography.body, color = colors.textSecondary)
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
                    onShowSnackbar(context.getString(R.string.settings_snack_all_perms_ok))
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
            LedgerSheetPickerHeader(title = stringResource(R.string.settings_model_picker_title_fmt, models.size), onClose = onDismiss)
            LedgerTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = stringResource(R.string.settings_model_picker_search_hint),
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
                        text = stringResource(R.string.settings_model_picker_empty),
                        style = LedgerTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                    if (query.trim().isNotEmpty()) {
                        TextButton(onClick = { onSelect(query.trim()) }) {
                            Text(
                                text = stringResource(R.string.settings_model_picker_use_raw_fmt, query.trim()),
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
                                    contentDescription = stringResource(R.string.common_selected),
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
                                contentDescription = stringResource(R.string.common_selected),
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
