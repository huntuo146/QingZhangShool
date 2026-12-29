package com.campusledger.app.ui.bills

import android.content.Context
import android.Manifest
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campusledger.app.core.AmountFormatter
import com.campusledger.app.core.AppPermissions
import com.campusledger.app.core.BillFileValidator
import com.campusledger.app.core.BillUploadStaging
import com.campusledger.app.data.remote.dto.BillOut
import com.campusledger.app.data.remote.dto.ImportResult
import com.campusledger.app.ui.ai.AiPresets
import com.campusledger.app.ui.components.AddBillFab
import com.campusledger.app.ui.components.BannerTone
import com.campusledger.app.ui.components.CategoryIcon
import com.campusledger.app.ui.components.FilterPill
import com.campusledger.app.ui.components.LedgerBadge
import com.campusledger.app.ui.components.LedgerBanner
import com.campusledger.app.ui.components.LedgerCardInset
import com.campusledger.app.ui.components.LedgerCardList
import com.campusledger.app.ui.components.LedgerDestructiveButton
import com.campusledger.app.ui.components.LedgerEmptyState
import com.campusledger.app.ui.components.LedgerHairlineDivider
import com.campusledger.app.ui.components.LedgerLargeTopBar
import com.campusledger.app.ui.components.LedgerPrimaryButton
import com.campusledger.app.ui.components.LedgerSecondaryButton
import com.campusledger.app.ui.components.LedgerSheetPickerHeader
import com.campusledger.app.ui.components.LedgerTextField
import com.campusledger.app.ui.components.MonthSwitcherBar
import com.campusledger.app.ui.components.SegmentedControl
import com.campusledger.app.ui.components.SkeletonBox
import com.campusledger.app.ui.components.TopBarRefreshButton
import com.campusledger.app.ui.components.TransactionAmountText
import com.campusledger.app.ui.planning.RecurringBillsSheet
import com.campusledger.app.ui.planning.RecurringBillsUiState
import com.campusledger.app.ui.planning.RecurringBillsViewModel
import com.campusledger.app.ui.theme.AdaptiveCenteredContainer
import com.campusledger.app.ui.theme.ChartPalette
import com.campusledger.app.ui.theme.LedgerShapes
import com.campusledger.app.ui.theme.LedgerSpacing
import com.campusledger.app.ui.theme.LedgerTheme
import com.campusledger.app.widget.CampusLedgerWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.ui.res.stringResource
import com.campusledger.app.R
import com.campusledger.app.core.CategoryLocalization
import com.campusledger.app.core.CurrencyCatalog
import com.campusledger.app.core.CurrencySpec
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private data class DailyBillGroup(
    val dateKey: String,
    val displayTitle: String,
    val expenseCents: Int,
    val incomeCents: Int,
    val otherCurrencyExpenses: Map<String, Long> = emptyMap(),
    val otherCurrencyIncomes: Map<String, Long> = emptyMap(),
    val bills: List<BillOut>
)

/**
 * 2.0 账单页（Spec 4.3）：
 * - 大标题收起顶栏 + 月份切换器
 * - 两个 64dp 紧凑 Inset 工具块（导入账单 / 扫小票记账）
 * - 吸顶筛选栏（全部|支出|收入 Segmented + 黑白反相分类 Pill + 筛选结果汇总）
 * - 按日分组 `LedgerCardList`（日期头 + 日合计 + 双行明细 + 左滑删除）
 */
@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalFoundationApi::class,
    ExperimentalLayoutApi::class
)
@Composable
fun BillsScreen(
    viewModel: BillsViewModel,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
    recurringBillsViewModel: RecurringBillsViewModel? = null,
    pendingAction: String? = null,
    onPendingActionConsumed: () -> Unit = {}
) {
    val colors = LedgerTheme.colors
    val layout = LedgerTheme.layout
    val isPrivate = LedgerTheme.isPrivacyMode
    val defaultCurrency = LedgerTheme.currency
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val listState = rememberLazyListState()
    val fabExpanded by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 48 } }
    val filterStuck by remember { derivedStateOf { listState.firstVisibleItemIndex >= 2 } }
    val recurringState: RecurringBillsUiState? = if (recurringBillsViewModel != null) {
        val state by recurringBillsViewModel.uiState.collectAsStateWithLifecycle()
        state
    } else {
        null
    }
    val recurringDueCount = recurringState?.dueCount ?: 0

    var showAddSheet by remember { mutableStateOf(false) }
    var editingBill by remember { mutableStateOf<BillOut?>(null) }
    var deletingBill by remember { mutableStateOf<BillOut?>(null) }
    var showOcrSourceSheet by remember { mutableStateOf(false) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var showBatchCategoryDialog by remember { mutableStateOf(false) }
    var showBatchTagDialog by remember { mutableStateOf(false) }
    var showBatchDeleteDialog by remember { mutableStateOf(false) }
    var showRecurringSheet by remember { mutableStateOf(false) }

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
            viewModel.importBillTempFile(validName, tempFile)
        }
    }

    val launchImport = {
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

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        val file = pendingCameraFile
        val uri = pendingCameraUri
        pendingCameraFile = null
        pendingCameraUri = null
        if (success && file != null && uri != null) {
            val mode = if (uiState.defaultOcrMode == "auto") "receipt" else uiState.defaultOcrMode
            viewModel.runPersonalOcrFromUri(
                context = context,
                uri = uri,
                explicitMode = mode,
                cleanupOriginalFile = file
            )
        } else if (file != null) {
            runCatching { if (file.exists()) file.delete() }
        }
    }

    val launchCameraOcr: () -> Unit = {
        val photoFile = File(context.cacheDir, "ocr_bill_${System.currentTimeMillis()}.jpg")
        val photoUri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photoFile)
        }.getOrNull()
        if (photoUri == null) {
            onShowSnackbar(context.getString(R.string.splits_camera_temp_err))
        } else {
            pendingCameraFile = photoFile
            pendingCameraUri = photoUri
            takePictureLauncher.launch(photoUri)
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted: Boolean ->
        if (granted) {
            launchCameraOcr()
        } else {
            onShowSnackbar(context.getString(R.string.splits_camera_perm_denied))
        }
    }

    val pickImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            val mode = if (uiState.defaultOcrMode == "auto") "auto" else uiState.defaultOcrMode
            viewModel.runPersonalOcrFromUri(
                context = context,
                uri = uri,
                explicitMode = mode
            )
        }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage
        if (!message.isNullOrBlank()) {
            onShowSnackbar(message)
            viewModel.consumeSnackbar()
        }
    }

    LaunchedEffect(pendingAction) {
        when (pendingAction) {
            CampusLedgerWidgetProvider.ACTION_ADD_BILL -> showAddSheet = true
            CampusLedgerWidgetProvider.ACTION_OCR_SPLIT -> showOcrSourceSheet = true
        }
        if (pendingAction != null) {
            onPendingActionConsumed()
        }
    }

    val languageTag = LedgerTheme.languageTag
    val dailyGroups = remember(uiState.bills, defaultCurrency.code, languageTag) {
        groupBillsByDay(uiState.bills, context, defaultCurrency, languageTag)
    }
    val primaryBills = remember(uiState.bills, defaultCurrency.code) {
        uiState.bills.filter {
            it.currency.isNullOrBlank() || it.currency.equals(defaultCurrency.code, ignoreCase = true)
        }
    }
    val filteredExpenseCents = remember(primaryBills) {
        primaryBills.filter { it.direction != "income" }.sumOf { it.amountCents }
    }
    val filteredIncomeCents = remember(primaryBills) {
        primaryBills.filter { it.direction == "income" }.sumOf { it.amountCents }
    }
    val otherCurrencySummary = remember(uiState.bills, defaultCurrency.code, isPrivate) {
        val grouped = linkedMapOf<String, Long>()
        uiState.bills.forEach { bill ->
            val raw = bill.currency?.trim()?.uppercase()
            if (!raw.isNullOrEmpty() && !raw.equals(defaultCurrency.code, ignoreCase = true)) {
                if (bill.direction != "income") {
                    grouped[raw] = (grouped[raw] ?: 0L) + bill.amountCents.toLong()
                }
            }
        }
        if (grouped.isEmpty()) {
            ""
        } else {
            val joined = grouped.entries.joinToString(" · ") { (code, cents) ->
                val spec = CurrencyCatalog.resolve(code)
                if (isPrivate) "${spec.symbol}${AmountFormatter.MASK}"
                else AmountFormatter.formatAbsolute(cents, currency = spec, omitZeroDecimals = true)
            }
            "   " + context.getString(R.string.bills_day_other_currencies_fmt, joined)
        }
    }
    val categoryNames = remember(uiState.categories, uiState.selectedDirection) {
        val categories = uiState.categories
        val presets = when (uiState.selectedDirection) {
            "income" -> categories?.incomePresets.orEmpty()
            "expense" -> categories?.expensePresets.orEmpty()
            else -> categories?.expensePresets.orEmpty() + categories?.incomePresets.orEmpty()
        }
        val customNames = categories?.customCategories.orEmpty()
            .filter { uiState.selectedDirection == null || it.direction == uiState.selectedDirection }
            .map { it.name }
            .distinct()
        (presets + customNames).distinct()
    }
    val summaryText = remember(
        uiState.totalCount,
        filteredExpenseCents,
        filteredIncomeCents,
        otherCurrencySummary,
        defaultCurrency.code,
        isPrivate,
        languageTag
    ) {
        val expStr = if (isPrivate) "${defaultCurrency.symbol}${AmountFormatter.MASK}"
            else AmountFormatter.formatAbsolute(filteredExpenseCents, currency = defaultCurrency)
        val incStr = if (isPrivate) "${defaultCurrency.symbol}${AmountFormatter.MASK}"
            else AmountFormatter.formatAbsolute(filteredIncomeCents, currency = defaultCurrency)
        "${uiState.totalCount} · ${context.getString(R.string.common_expense)} $expStr   ${context.getString(R.string.common_income)} $incStr$otherCurrencySummary"
    }

    val searchAndFilterPanel: @Composable (Modifier) -> Unit = { panelModifier ->
        Column(
            modifier = panelModifier,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LedgerTextField(
                value = uiState.searchKeyword,
                onValueChange = viewModel::updateSearchKeyword,
                placeholder = stringResource(R.string.bills_search_hint),
                leadingIcon = Icons.Rounded.Search,
                trailing = if (uiState.searchKeyword.isNotEmpty()) {
                    {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.bills_clear_search_desc),
                            tint = colors.textTertiary,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable(onClick = viewModel::clearSearchKeyword)
                        )
                    }
                } else {
                    null
                }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterPill(
                    label = stringResource(R.string.bills_filter_btn),
                    selected = uiState.filterExpanded,
                    onClick = viewModel::toggleFilterExpanded
                )
                uiState.selectedTag?.let { tag ->
                    FilterPill(
                        label = "#$tag",
                        selected = true,
                        onClick = { viewModel.selectTag(null) }
                    )
                }
                if (uiState.minAmountCents != null || uiState.maxAmountCents != null) {
                    FilterPill(
                        label = amountRangeSummary(
                            uiState.minAmountCents,
                            uiState.maxAmountCents,
                            defaultCurrency
                        ),
                        selected = true,
                        onClick = { viewModel.selectMinAmountPreset(null) }
                    )
                }
                Spacer(modifier = Modifier.weight(1f))
                if (uiState.isFiltered) {
                    TextButton(
                        onClick = viewModel::clearAllFilters,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.bills_clear_filters),
                            style = LedgerTheme.typography.caption,
                            color = colors.brand
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = uiState.filterExpanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                LedgerCardInset(contentPadding = PaddingValues(14.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (uiState.availableTags.isNotEmpty()) {
                            Text(
                                text = stringResource(R.string.bills_filter_tags_label),
                                style = LedgerTheme.typography.groupHeader,
                                color = colors.textSecondary
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterPill(
                                    label = stringResource(R.string.bills_filter_all_tags),
                                    selected = uiState.selectedTag == null,
                                    height = 28.dp,
                                    onClick = { viewModel.selectTag(null) }
                                )
                                uiState.availableTags.take(20).forEach { tag ->
                                    FilterPill(
                                        label = "#$tag",
                                        selected = uiState.selectedTag == tag,
                                        height = 28.dp,
                                        onClick = {
                                            viewModel.selectTag(
                                                if (uiState.selectedTag == tag) null else tag
                                            )
                                        }
                                    )
                                }
                            }
                            LedgerHairlineDivider()
                        }

                        Text(
                            text = stringResource(R.string.bills_filter_amount_label),
                            style = LedgerTheme.typography.groupHeader,
                            color = colors.textSecondary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val lowCents = defaultCurrency.quickFilterLowCents
                            val highCents = defaultCurrency.quickFilterHighCents
                            listOf<Pair<String, Long?>>(
                                stringResource(R.string.common_all) to null,
                                "≥${AmountFormatter.formatAbsolute(lowCents, currency = defaultCurrency, omitZeroDecimals = true)}" to lowCents,
                                "≥${AmountFormatter.formatAbsolute(highCents, currency = defaultCurrency, omitZeroDecimals = true)}" to highCents
                            ).forEach { (label, minCents) ->
                                FilterPill(
                                    label = label,
                                    selected = uiState.maxAmountCents == null &&
                                        uiState.minAmountCents == minCents,
                                    height = 28.dp,
                                    onClick = { viewModel.selectMinAmountPreset(minCents) }
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            LedgerTextField(
                                value = uiState.minAmountInput,
                                onValueChange = viewModel::updateMinAmountInput,
                                placeholder = stringResource(R.string.bills_filter_min_amount),
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Decimal
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            LedgerTextField(
                                value = uiState.maxAmountInput,
                                onValueChange = viewModel::updateMaxAmountInput,
                                placeholder = stringResource(R.string.bills_filter_max_amount),
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Decimal
                                ),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }
    }

    val toolBlocksPanel: @Composable (Modifier) -> Unit = { panelModifier ->
        Column(
            modifier = panelModifier,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val recurringLabel = stringResource(R.string.bills_recurring_pill)
                FilterPill(
                    label = if (recurringDueCount > 0) {
                        "$recurringLabel · $recurringDueCount"
                    } else {
                        recurringLabel
                    },
                    selected = false,
                    leadingIcon = Icons.Rounded.ReceiptLong,
                    onClick = { showRecurringSheet = true }
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)
            ) {
                BillToolBlock(
                    icon = Icons.Rounded.FileUpload,
                    title = if (uiState.isImporting) stringResource(R.string.loading) else stringResource(R.string.bills_import_btn),
                    subtitle = "≤${BillFileValidator.MAX_BILL_FILE_MB}MB · CSV/XLSX",
                    loading = uiState.isImporting,
                    onClick = launchImport,
                    modifier = Modifier.weight(1f)
                )
                BillToolBlock(
                    icon = Icons.Rounded.DocumentScanner,
                    title = if (uiState.isRunningOcr) stringResource(R.string.loading) else stringResource(R.string.bills_tool_scan),
                    subtitle = stringResource(R.string.bills_tool_scan_sub),
                    loading = uiState.isRunningOcr,
                    onClick = { showOcrSourceSheet = true },
                    modifier = Modifier.weight(1f)
                )
            }
            BillUploadLimitNotice()
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = colors.canvas,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            LedgerLargeTopBar(
                title = stringResource(R.string.bills_title),
                scrollBehavior = scrollBehavior,
                actions = {
                    TextButton(
                        onClick = viewModel::toggleBatchMode
                    ) {
                        Text(
                            text = if (uiState.isBatchMode) stringResource(R.string.common_done) else stringResource(R.string.common_edit),
                            style = LedgerTheme.typography.chip,
                            color = colors.brand
                        )
                    }
                    TopBarRefreshButton(
                        isRefreshing = uiState.isLoading,
                        onRefresh = viewModel::refresh
                    )
                }
            )
        },
        bottomBar = {
            if (uiState.isBatchMode) {
                BatchActionBar(
                    selectedCount = uiState.selectedBillIds.size,
                    isWorking = uiState.isBatchWorking,
                    onEditCategory = {
                        if (uiState.selectedBillIds.isNotEmpty()) showBatchCategoryDialog = true
                    },
                    onAddTags = {
                        if (uiState.selectedBillIds.isNotEmpty()) showBatchTagDialog = true
                    },
                    onDelete = {
                        if (uiState.selectedBillIds.isNotEmpty()) showBatchDeleteDialog = true
                    }
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (layout.useTwoPane) {
                // 平板宽屏左右双栏高效记账台：左侧筛选与导入工具面板，右侧按日账单明细流
                Row(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .width(360.dp)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 24.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)
                    ) {
                        MonthSwitcherBar(
                            selectedMonth = uiState.selectedMonth,
                            onPrevMonth = viewModel::prevMonth,
                            onNextMonth = viewModel::nextMonth,
                            onSelectMonth = viewModel::selectMonth
                        )

                        if (recurringDueCount > 0) {
                            RecurringDueNoticeBar(
                                dueCount = recurringDueCount,
                                isSaving = recurringState?.isSaving == true,
                                onApplyDue = { recurringBillsViewModel?.applyDue() },
                                onManage = { showRecurringSheet = true }
                            )
                        }

                        searchAndFilterPanel(Modifier.fillMaxWidth())

                        LedgerHairlineDivider()

                        toolBlocksPanel(Modifier.fillMaxWidth())

                        LedgerHairlineDivider()

                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SegmentedControl(
                                options = listOf(
                                    null to stringResource(R.string.common_all),
                                    "expense" to stringResource(R.string.common_expense),
                                    "income" to stringResource(R.string.common_income)
                                ),
                                selected = uiState.selectedDirection,
                                onSelect = viewModel::selectDirection,
                                height = 36.dp,
                                modifier = Modifier.fillMaxWidth()
                            )

                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.s8),
                                verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s8)
                            ) {
                                FilterPill(
                                    label = stringResource(R.string.common_all),
                                    selected = uiState.selectedCategory == null,
                                    onClick = { viewModel.selectCategory(null) }
                                )
                                categoryNames.forEach { name ->
                                    val isIncomeCat = uiState.categories?.incomePresets?.contains(name) == true
                                    FilterPill(
                                        label = CategoryLocalization.displayCategory(context, name),
                                        selected = uiState.selectedCategory == name,
                                        leadingIcon = ChartPalette.iconForCategory(name, isIncome = isIncomeCat),
                                        leadingIconTint = ChartPalette.colorForCategory(name, isDark = colors.isDark),
                                        onClick = { viewModel.selectCategory(name) }
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = summaryText,
                                    style = LedgerTheme.typography.caption,
                                    color = colors.textSecondary,
                                    modifier = Modifier.weight(1f)
                                )
                                if (uiState.isFiltered) {
                                    TextButton(
                                        onClick = viewModel::clearAllFilters,
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(stringResource(R.string.common_clear), style = LedgerTheme.typography.caption, color = colors.brand)
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(24.dp))
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(0.5.dp)
                            .background(colors.hairline)
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth()
                                .widthIn(max = 820.dp),
                            contentPadding = PaddingValues(
                                start = 24.dp,
                                end = 24.dp,
                                top = 8.dp,
                                bottom = 96.dp
                            )
                        ) {
                            if (uiState.isBatchMode) {
                                item(key = "batch_header_tablet") {
                                    val allSelected = uiState.bills.isNotEmpty() &&
                                        uiState.selectedBillIds.size >= uiState.bills.size
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = stringResource(R.string.bills_batch_selected_fmt, uiState.selectedBillIds.size),
                                            style = LedgerTheme.typography.bodySmall.copy(
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = colors.textPrimary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(
                                            onClick = {
                                                if (allSelected) {
                                                    viewModel.clearBillSelection()
                                                } else {
                                                    viewModel.selectAllVisibleBills()
                                                }
                                            },
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = stringResource(
                                                    if (allSelected) R.string.common_deselect_all else R.string.common_select_all
                                                ),
                                                style = LedgerTheme.typography.caption,
                                                color = colors.brand
                                            )
                                        }
                                    }
                                }
                            }

                            uiState.errorMessage?.let { message ->
                                item(key = "error_tablet") {
                                    LedgerBanner(
                                        title = message,
                                        tone = BannerTone.Danger,
                                        actionLabel = stringResource(R.string.retry),
                                        onAction = viewModel::refresh,
                                        modifier = Modifier.padding(vertical = 8.dp)
                                    )
                                }
                            }

                            if (uiState.isLoading && uiState.bills.isEmpty()) {
                                item(key = "skeleton_tablet") {
                                    BillsSkeleton()
                                }
                            } else if (dailyGroups.isEmpty() && !uiState.isLoading) {
                                item(key = "empty_tablet") {
                                    if (uiState.isFiltered) {
                                        LedgerEmptyState(
                                            icon = Icons.Rounded.ReceiptLong,
                                            title = stringResource(R.string.bills_empty_filtered_title),
                                            subtitle = stringResource(R.string.bills_empty_filtered_sub),
                                            secondaryActionText = stringResource(R.string.bills_clear_filters),
                                            onSecondaryAction = viewModel::clearAllFilters
                                        )
                                    } else {
                                        LedgerEmptyState(
                                            icon = Icons.Rounded.ReceiptLong,
                                            title = stringResource(R.string.bills_empty),
                                            subtitle = stringResource(R.string.bills_empty_month_sub_fmt, BillFileValidator.MAX_BILL_FILE_MB),
                                            secondaryActionText = stringResource(R.string.bills_import_file_btn),
                                            onSecondaryAction = launchImport
                                        )
                                    }
                                }
                            } else {
                                items(dailyGroups, key = { it.dateKey }) { group ->
                                    DailyBillGroupCard(
                                        group = group,
                                        isPrivate = isPrivate,
                                        isBatchMode = uiState.isBatchMode,
                                        selectedBillIds = uiState.selectedBillIds,
                                        onToggleSelection = viewModel::toggleBillSelection,
                                        onEditBill = { editingBill = it },
                                        onDeleteBill = { deletingBill = it },
                                        modifier = Modifier.padding(top = LedgerSpacing.s16)
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                // 手机单栏 / 中屏平板居中限宽单栏
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    val listModifier = if (layout.singleColumnMaxWidth != androidx.compose.ui.unit.Dp.Unspecified) {
                        Modifier
                            .fillMaxHeight()
                            .fillMaxWidth()
                            .widthIn(max = layout.singleColumnMaxWidth)
                    } else {
                        Modifier.fillMaxSize()
                    }
                    LazyColumn(
                        state = listState,
                        modifier = listModifier,
                        contentPadding = PaddingValues(bottom = 96.dp)
                    ) {
                        item(key = "month_bar") {
                            MonthSwitcherBar(
                                selectedMonth = uiState.selectedMonth,
                                onPrevMonth = viewModel::prevMonth,
                                onNextMonth = viewModel::nextMonth,
                                onSelectMonth = viewModel::selectMonth,
                                modifier = Modifier.padding(horizontal = layout.horizontalPadding)
                            )
                        }

                        if (recurringDueCount > 0) {
                            item(key = "recurring_due_notice") {
                                RecurringDueNoticeBar(
                                    dueCount = recurringDueCount,
                                    isSaving = recurringState?.isSaving == true,
                                    onApplyDue = { recurringBillsViewModel?.applyDue() },
                                    onManage = { showRecurringSheet = true },
                                    modifier = Modifier
                                        .padding(horizontal = layout.horizontalPadding)
                                        .padding(top = LedgerSpacing.s8)
                                )
                            }
                        }

                        item(key = "search_filter") {
                            searchAndFilterPanel(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = layout.horizontalPadding, vertical = LedgerSpacing.s8)
                            )
                        }

                        item(key = "tool_row") {
                            toolBlocksPanel(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = layout.horizontalPadding, vertical = LedgerSpacing.s12)
                            )
                        }

                        // 吸顶筛选区
                        stickyHeader(key = "sticky_filter") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(colors.canvas)
                            ) {
                                Spacer(modifier = Modifier.height(6.dp))
                                if (uiState.isBatchMode) {
                                    val allSelected = uiState.bills.isNotEmpty() &&
                                        uiState.selectedBillIds.size >= uiState.bills.size
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = layout.horizontalPadding, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = stringResource(R.string.bills_batch_selected_fmt, uiState.selectedBillIds.size),
                                            style = LedgerTheme.typography.bodySmall.copy(
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = colors.textPrimary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(
                                            onClick = {
                                                if (allSelected) {
                                                    viewModel.clearBillSelection()
                                                } else {
                                                    viewModel.selectAllVisibleBills()
                                                }
                                            },
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = stringResource(
                                                    if (allSelected) R.string.common_deselect_all else R.string.common_select_all
                                                ),
                                                style = LedgerTheme.typography.caption,
                                                color = colors.brand
                                            )
                                        }
                                    }
                                }
                                SegmentedControl(
                                    options = listOf(
                                        null to stringResource(R.string.common_all),
                                        "expense" to stringResource(R.string.common_expense),
                                        "income" to stringResource(R.string.common_income)
                                    ),
                                    selected = uiState.selectedDirection,
                                    onSelect = viewModel::selectDirection,
                                    height = 36.dp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = layout.horizontalPadding)
                                )

                                Spacer(modifier = Modifier.height(10.dp))

                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = layout.horizontalPadding),
                                    horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.s8)
                                ) {
                                    item {
                                        FilterPill(
                                            label = stringResource(R.string.common_all),
                                            selected = uiState.selectedCategory == null,
                                            onClick = { viewModel.selectCategory(null) }
                                        )
                                    }
                                    items(categoryNames, key = { it }) { name ->
                                        val isIncomeCat = uiState.categories?.incomePresets?.contains(name) == true
                                        FilterPill(
                                            label = CategoryLocalization.displayCategory(context, name),
                                            selected = uiState.selectedCategory == name,
                                            leadingIcon = ChartPalette.iconForCategory(name, isIncome = isIncomeCat),
                                            leadingIconTint = ChartPalette.colorForCategory(name, isDark = colors.isDark),
                                            onClick = { viewModel.selectCategory(name) }
                                        )
                                    }
                                }

                                // 摘要统计行
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = layout.horizontalPadding, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = summaryText,
                                        style = LedgerTheme.typography.caption,
                                        color = colors.textSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (uiState.isFiltered) {
                                        TextButton(
                                            onClick = viewModel::clearAllFilters,
                                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(stringResource(R.string.common_clear), style = LedgerTheme.typography.caption, color = colors.brand)
                                        }
                                    }
                                }

                                if (filterStuck) {
                                    LedgerHairlineDivider()
                                }
                            }
                        }

                        uiState.errorMessage?.let { message ->
                            item(key = "error") {
                                LedgerBanner(
                                    title = message,
                                    tone = BannerTone.Danger,
                                    actionLabel = stringResource(R.string.retry),
                                    onAction = viewModel::refresh,
                                    modifier = Modifier.padding(horizontal = layout.horizontalPadding, vertical = 8.dp)
                                )
                            }
                        }

                        if (uiState.isLoading && uiState.bills.isEmpty()) {
                            item(key = "skeleton") {
                                BillsSkeleton()
                            }
                        } else if (dailyGroups.isEmpty() && !uiState.isLoading) {
                            item(key = "empty") {
                                if (uiState.isFiltered) {
                                    LedgerEmptyState(
                                        icon = Icons.Rounded.ReceiptLong,
                                        title = stringResource(R.string.bills_empty_filtered_title),
                                        subtitle = stringResource(R.string.bills_empty_filtered_sub),
                                        secondaryActionText = stringResource(R.string.bills_clear_filters),
                                        onSecondaryAction = viewModel::clearAllFilters
                                    )
                                } else {
                                    LedgerEmptyState(
                                        icon = Icons.Rounded.ReceiptLong,
                                        title = stringResource(R.string.bills_empty),
                                        subtitle = stringResource(R.string.bills_empty_month_sub_fmt, BillFileValidator.MAX_BILL_FILE_MB),
                                        secondaryActionText = stringResource(R.string.bills_import_file_btn),
                                        onSecondaryAction = launchImport
                                    )
                                }
                            }
                        } else {
                            items(dailyGroups, key = { it.dateKey }) { group ->
                                DailyBillGroupCard(
                                    group = group,
                                    isPrivate = isPrivate,
                                    isBatchMode = uiState.isBatchMode,
                                    selectedBillIds = uiState.selectedBillIds,
                                    onToggleSelection = viewModel::toggleBillSelection,
                                    onEditBill = { editingBill = it },
                                    onDeleteBill = { deletingBill = it },
                                    modifier = Modifier
                                        .padding(horizontal = layout.horizontalPadding)
                                        .padding(top = LedgerSpacing.s16)
                                )
                            }
                        }
                    }
                }
            }

            if (!uiState.isBatchMode) {
                AddBillFab(
                    expanded = fabExpanded,
                    onClick = { showAddSheet = true },
                    onQuickOcr = { showOcrSourceSheet = true },
                    onQuickImport = launchImport,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = layout.horizontalPadding, bottom = LedgerSpacing.s16)
                )
            }
        }
    }

    if (showAddSheet) {
        AddEditBillSheet(
            existingBill = null,
            defaultExpenseCategory = uiState.defaultExpenseCategory,
            categories = uiState.categories,
            isSaving = uiState.isSaving,
            onDismiss = { showAddSheet = false },
            onCreateBill = { request ->
                viewModel.createBill(request) { showAddSheet = false }
            },
            onCreateCategory = { dir, name, onCreated ->
                viewModel.createCustomCategory(dir, name, onCreated)
            },
            onDeleteCategory = { id -> viewModel.deleteCustomCategory(id) },
            onRequestOcr = {
                showAddSheet = false
                showOcrSourceSheet = true
            },
            availableTags = uiState.availableTags,
            onQuickParse = { text, onResult -> viewModel.quickParse(text, onResult) },
            onBatchCreate = { requests, onDone -> viewModel.createBillsBatch(requests, onDone) }
        )
    }

    uiState.ocrDraft?.let { ocrDraft ->
        AddEditBillSheet(
            existingBill = null,
            ocrDraft = ocrDraft,
            defaultExpenseCategory = uiState.defaultExpenseCategory,
            categories = uiState.categories,
            isSaving = uiState.isSaving,
            onDismiss = viewModel::dismissOcrDraft,
            onCreateBill = { request ->
                viewModel.createBill(request) { viewModel.dismissOcrDraft() }
            },
            onCreateCategory = { dir, name, onCreated ->
                viewModel.createCustomCategory(dir, name, onCreated)
            },
            onDeleteCategory = { id -> viewModel.deleteCustomCategory(id) },
            availableTags = uiState.availableTags
        )
    }

    editingBill?.let { bill ->
        AddEditBillSheet(
            existingBill = bill,
            categories = uiState.categories,
            isSaving = uiState.isSaving,
            onDismiss = { editingBill = null },
            onCreateBill = { request ->
                viewModel.createBill(request) { editingBill = null }
            },
            onPatchBill = { billId, request ->
                viewModel.patchBill(billId, request) { editingBill = null }
            },
            onDeleteBill = { billId ->
                viewModel.deleteBill(billId) { editingBill = null }
            },
            onCreateCategory = { dir, name, onCreated ->
                viewModel.createCustomCategory(dir, name, onCreated)
            },
            onDeleteCategory = { id -> viewModel.deleteCustomCategory(id) },
            availableTags = uiState.availableTags
        )
    }

    deletingBill?.let { bill ->
        val billLabel = bill.merchant.ifBlank {
            bill.itemDesc.ifBlank { CategoryLocalization.displayCategory(context, bill.category) }
        }
        AlertDialog(
            onDismissRequest = { deletingBill = null },
            containerColor = colors.sheet,
            shape = LedgerShapes.dialog,
            title = { Text(stringResource(R.string.bill_delete_title), style = LedgerTheme.typography.barTitle, color = colors.textPrimary) },
            text = {
                Text(
                    text = stringResource(R.string.bill_delete_body_fmt, billLabel),
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val id = bill.id
                        deletingBill = null
                        viewModel.deleteBill(id) {}
                    }
                ) {
                    Text(stringResource(R.string.common_delete), style = LedgerTheme.typography.label, color = colors.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingBill = null }) {
                    Text(stringResource(R.string.common_cancel), style = LedgerTheme.typography.body, color = colors.textSecondary)
                }
            }
        )
    }

    // 批量改分类弹窗
    if (showBatchCategoryDialog) {
        val categories = uiState.categories
        val categoryOptions = (
            categories?.expensePresets.orEmpty() +
                categories?.incomePresets.orEmpty() +
                categories?.customCategories.orEmpty().map { it.name }
            ).distinct()
        AlertDialog(
            onDismissRequest = { showBatchCategoryDialog = false },
            containerColor = colors.sheet,
            shape = LedgerShapes.dialog,
            title = {
                Text(
                    text = stringResource(R.string.bills_batch_cat_title_fmt, uiState.selectedBillIds.size),
                    style = LedgerTheme.typography.barTitle,
                    color = colors.textPrimary
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (categoryOptions.isEmpty()) {
                        Text(
                            text = stringResource(R.string.bills_batch_no_categories),
                            style = LedgerTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            categoryOptions.forEach { name ->
                                FilterPill(
                                    label = CategoryLocalization.displayCategory(context, name),
                                    selected = false,
                                    height = 32.dp,
                                    onClick = {
                                        showBatchCategoryDialog = false
                                        viewModel.batchUpdateCategory(name)
                                    }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showBatchCategoryDialog = false }) {
                    Text(stringResource(R.string.common_cancel), style = LedgerTheme.typography.body, color = colors.textSecondary)
                }
            }
        )
    }

    // 批量加标签弹窗
    if (showBatchTagDialog) {
        var batchTagInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showBatchTagDialog = false },
            containerColor = colors.sheet,
            shape = LedgerShapes.dialog,
            title = {
                Text(
                    text = stringResource(R.string.bills_batch_tag_title_fmt, uiState.selectedBillIds.size),
                    style = LedgerTheme.typography.barTitle,
                    color = colors.textPrimary
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = stringResource(R.string.bills_batch_tag_hint),
                        style = LedgerTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                    LedgerTextField(
                        value = batchTagInput,
                        onValueChange = { batchTagInput = it },
                        label = stringResource(R.string.bill_field_tags),
                        placeholder = stringResource(R.string.bills_batch_tag_placeholder)
                    )
                    if (uiState.availableTags.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            uiState.availableTags.take(10).forEach { tag ->
                                FilterPill(
                                    label = "#$tag",
                                    selected = false,
                                    height = 28.dp,
                                    onClick = {
                                        val existing = batchTagInput
                                            .split(',', '，', '、', ';', '；', ' ', '\n')
                                            .map { it.trim().trimStart('#').trim() }
                                            .filter { it.isNotEmpty() }
                                        if (tag !in existing) {
                                            batchTagInput = if (batchTagInput.isBlank()) {
                                                tag
                                            } else {
                                                "${batchTagInput.trimEnd()}, $tag"
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = batchTagInput.isNotBlank() && !uiState.isBatchWorking,
                    onClick = {
                        val raw = batchTagInput
                        showBatchTagDialog = false
                        viewModel.batchAddTags(raw)
                    }
                ) {
                    Text(stringResource(R.string.bills_batch_add_tags_btn), style = LedgerTheme.typography.label, color = colors.brand)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBatchTagDialog = false }) {
                    Text(stringResource(R.string.common_cancel), style = LedgerTheme.typography.body, color = colors.textSecondary)
                }
            }
        )
    }

    // 批量删除确认弹窗
    if (showBatchDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showBatchDeleteDialog = false },
            containerColor = colors.sheet,
            shape = LedgerShapes.dialog,
            title = {
                Text(stringResource(R.string.bills_batch_delete_title), style = LedgerTheme.typography.barTitle, color = colors.textPrimary)
            },
            text = {
                Text(
                    text = stringResource(R.string.bills_batch_delete_body_fmt, uiState.selectedBillIds.size),
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !uiState.isBatchWorking,
                    onClick = {
                        showBatchDeleteDialog = false
                        viewModel.batchDeleteSelected()
                    }
                ) {
                    Text(stringResource(R.string.common_delete), style = LedgerTheme.typography.label, color = colors.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBatchDeleteDialog = false }) {
                    Text(stringResource(R.string.common_cancel), style = LedgerTheme.typography.body, color = colors.textSecondary)
                }
            }
        )
    }

    // OCR 扫图来源选择 Sheet
    if (showOcrSourceSheet) {
        ModalBottomSheet(
            onDismissRequest = { showOcrSourceSheet = false },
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
                LedgerSheetPickerHeader(title = stringResource(R.string.bills_ocr_sheet_title), onClose = { showOcrSourceSheet = false })
                Text(
                    text = stringResource(R.string.bills_ocr_sheet_sub),
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
                // 识图引擎切换（AI 视觉 / 本地 OCR）
                SegmentedControl(
                    options = listOf(
                        AiPresets.OCR_ENGINE_AI to stringResource(R.string.settings_ocr_engine_ai),
                        AiPresets.OCR_ENGINE_LOCAL to stringResource(R.string.settings_ocr_engine_local)
                    ),
                    selected = uiState.ocrEngine,
                    onSelect = viewModel::selectOcrEngine,
                    height = 36.dp,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = stringResource(
                        if (uiState.ocrEngine == AiPresets.OCR_ENGINE_AI) R.string.bills_ocr_ai_desc
                        else R.string.bills_ocr_local_desc
                    ),
                    style = LedgerTheme.typography.caption,
                    color = colors.textTertiary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)
                ) {
                    OcrSourceOptionCard(
                        icon = Icons.Rounded.PhotoCamera,
                        title = stringResource(R.string.bills_ocr_camera_title),
                        subtitle = stringResource(R.string.bills_ocr_camera_sub),
                        onClick = {
                            showOcrSourceSheet = false
                            if (AppPermissions.hasCameraPermission(context)) {
                                launchCameraOcr()
                            } else {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    OcrSourceOptionCard(
                        icon = Icons.Rounded.PhotoLibrary,
                        title = stringResource(R.string.bills_ocr_gallery_title),
                        subtitle = stringResource(R.string.bills_ocr_gallery_sub),
                        onClick = {
                            showOcrSourceSheet = false
                            pickImageLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }

    // 导入结果三栏统计 Sheet（Spec 4.3.5）
    uiState.lastImportResult?.let { result ->
        ImportResultSheet(result = result, onDismiss = viewModel::dismissImportResult)
    }

    if (showRecurringSheet && recurringBillsViewModel != null) {
        RecurringBillsSheet(
            viewModel = recurringBillsViewModel,
            onDismiss = { showRecurringSheet = false },
            onShowSnackbar = onShowSnackbar
        )
    }
}

@Composable
private fun RecurringDueNoticeBar(
    dueCount: Int,
    isSaving: Boolean,
    onApplyDue: () -> Unit,
    onManage: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LedgerTheme.colors
    LedgerCardInset(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.ReceiptLong,
                contentDescription = null,
                tint = colors.warning,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = stringResource(R.string.bills_recurring_due_title_fmt, dueCount),
                    style = LedgerTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary
                )
                Text(
                    text = stringResource(R.string.bills_recurring_due_sub),
                    style = LedgerTheme.typography.caption,
                    color = colors.textTertiary
                )
            }
            TextButton(
                onClick = onApplyDue,
                enabled = !isSaving,
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = stringResource(R.string.bills_recurring_apply_now),
                    style = LedgerTheme.typography.chip,
                    color = if (isSaving) colors.textDisabled else colors.brand
                )
            }
            TextButton(
                onClick = onManage,
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text(
                    text = stringResource(R.string.dashboard_manage),
                    style = LedgerTheme.typography.chip,
                    color = colors.textSecondary
                )
            }
        }
    }
}

@Composable
private fun BillToolBlock(
    icon: ImageVector,
    title: String,
    subtitle: String,
    loading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LedgerTheme.colors
    LedgerCardInset(
        modifier = modifier.height(64.dp),
        onClick = if (loading) null else onClick,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(colors.brandContainer),
                contentAlignment = Alignment.Center
            ) {
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = colors.brand
                    )
                } else {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = colors.brand,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = title,
                    style = LedgerTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = LedgerTheme.typography.caption,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun OcrSourceOptionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LedgerTheme.colors
    LedgerCardInset(
        modifier = modifier,
        onClick = onClick,
        contentPadding = PaddingValues(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.brand,
                modifier = Modifier.size(24.dp)
            )
            Text(
                text = title,
                style = LedgerTheme.typography.cardTitle,
                color = colors.textPrimary
            )
            Text(
                text = subtitle,
                style = LedgerTheme.typography.caption,
                color = colors.textSecondary
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableBillRow(
    bill: BillOut,
    onClick: () -> Unit,
    onRequestDelete: () -> Unit
) {
    val colors = LedgerTheme.colors
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) {
                onRequestDelete()
            }
            false
        }
    )

    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.danger)
                    .padding(end = 24.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = stringResource(R.string.common_delete),
                    tint = colors.onBrand,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    ) {
        BillRow(bill = bill, onClick = onClick)
    }
}

@Composable
private fun BillRow(
    bill: BillOut,
    onClick: () -> Unit,
    selectionMode: Boolean = false,
    selected: Boolean = false
) {
    val colors = LedgerTheme.colors
    val context = LocalContext.current
    val defaultCurrency = LedgerTheme.currency
    val billCurrency = CurrencyCatalog.resolve(bill.currency, defaultCurrency)
    val isForeignCurrency = !bill.currency.isNullOrBlank() &&
        !billCurrency.code.equals(defaultCurrency.code, ignoreCase = true)
    val isIncome = bill.direction == "income"
    val localizedCategory = CategoryLocalization.displayCategory(context, bill.category)
    val primaryTitle = bill.merchant.ifBlank { bill.itemDesc.ifBlank { localizedCategory } }
    val timeText = extractTimeHm(bill.occurredAt)
    val extraNote = when {
        bill.merchant.isNotBlank() && bill.itemDesc.isNotBlank() -> bill.itemDesc
        bill.note.isNotBlank() -> bill.note
        else -> ""
    }
    val sourceBadge = when {
        bill.source.contains("ocr", ignoreCase = true) -> "OCR"
        bill.source.contains("wechat", ignoreCase = true) ||
            bill.source.contains("alipay", ignoreCase = true) ||
            bill.source.contains("import", ignoreCase = true) -> "CSV"
        else -> null
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.card)
            .clickable(onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selectionMode) {
            Checkbox(
                checked = selected,
                onCheckedChange = { onClick() },
                colors = CheckboxDefaults.colors(
                    checkedColor = colors.brand,
                    checkmarkColor = colors.onBrand
                )
            )
            Spacer(modifier = Modifier.width(4.dp))
        }
        CategoryIcon(category = bill.category, isIncome = isIncome)
        Spacer(modifier = Modifier.width(12.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = primaryTitle,
                style = LedgerTheme.typography.listTitle,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = localizedCategory,
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary,
                    maxLines = 1
                )
                if (timeText.isNotEmpty()) {
                    Text(
                        text = timeText,
                        style = LedgerTheme.typography.caption,
                        color = colors.textTertiary,
                        maxLines = 1
                    )
                }
                if (extraNote.isNotEmpty()) {
                    Text(
                        text = extraNote,
                        style = LedgerTheme.typography.caption,
                        color = colors.textTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                }
                if (isForeignCurrency) {
                    LedgerBadge(
                        text = billCurrency.code,
                        containerColor = colors.brandContainer,
                        contentColor = colors.onBrandContainer
                    )
                }
                if (sourceBadge != null) {
                    LedgerBadge(text = sourceBadge)
                }
            }
            if (bill.tags.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    bill.tags.take(2).forEach { tag ->
                        val displayTag = if (tag.length > 8) "${tag.take(8)}…" else tag
                        LedgerBadge(
                            text = "#$displayTag",
                            containerColor = colors.brandContainer,
                            contentColor = colors.onBrandContainer
                        )
                    }
                    if (bill.tags.size > 2) {
                        Text(
                            text = "+${bill.tags.size - 2}",
                            style = LedgerTheme.typography.caption,
                            color = colors.textTertiary
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        TransactionAmountText(
            cents = bill.amountCents,
            direction = bill.direction,
            withSymbol = isForeignCurrency,
            currency = billCurrency
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ImportResultSheet(
    result: ImportResult,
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
            verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)
        ) {
            LedgerSheetPickerHeader(title = stringResource(R.string.bills_import_done_title), onClose = onDismiss)
            if (result.detectedSource.isNotBlank()) {
                Text(
                    text = stringResource(R.string.bills_import_source_fmt, result.detectedSource),
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            }
            LedgerCardInset(contentPadding = PaddingValues(16.dp)) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    ImportStatCol(value = result.importedCount.toString(), label = stringResource(R.string.bills_import_stat_added), modifier = Modifier.weight(1f))
                    ImportStatCol(value = result.duplicateCount.toString(), label = stringResource(R.string.bills_import_stat_dup), modifier = Modifier.weight(1f))
                    ImportStatCol(value = result.skippedCount.toString(), label = stringResource(R.string.bills_import_stat_skip), modifier = Modifier.weight(1f))
                }
            }
            if (result.skippedReasons.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    result.skippedReasons.forEach { (reason, count) ->
                        Text(
                            text = stringResource(R.string.bills_import_reason_fmt, reason, count),
                            style = LedgerTheme.typography.caption,
                            color = colors.textTertiary
                        )
                    }
                }
            }
            LedgerPrimaryButton(
                text = stringResource(R.string.common_done),
                onClick = onDismiss,
                height = 50.dp,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun ImportStatCol(value: String, label: String, modifier: Modifier = Modifier) {
    val colors = LedgerTheme.colors
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(text = value, style = LedgerTheme.typography.cardAmount, color = colors.textPrimary)
        Text(text = label, style = LedgerTheme.typography.caption, color = colors.textSecondary)
    }
}

@Composable
private fun BillsSkeleton() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = LedgerSpacing.s20, vertical = LedgerSpacing.s16),
        verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)
    ) {
        repeat(3) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SkeletonBox(modifier = Modifier.width(100.dp).height(14.dp))
                SkeletonBox(modifier = Modifier.fillMaxWidth().height(160.dp), shape = LedgerShapes.lg)
            }
        }
    }
}

@Composable
private fun BillUploadLimitNotice(modifier: Modifier = Modifier) {
    val colors = LedgerTheme.colors
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(LedgerShapes.sm)
            .background(colors.fieldFill)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Info,
            contentDescription = null,
            tint = colors.brand,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = stringResource(R.string.bills_import_limit_hint),
            style = LedgerTheme.typography.caption,
            color = colors.textSecondary
        )
    }
}

@Composable
private fun DailyBillGroupCard(
    group: DailyBillGroup,
    isPrivate: Boolean,
    isBatchMode: Boolean,
    selectedBillIds: Set<Int>,
    onToggleSelection: (Int) -> Unit,
    onEditBill: (BillOut) -> Unit,
    onDeleteBill: (BillOut) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LedgerTheme.colors
    val context = LocalContext.current
    val defaultCurrency = LedgerTheme.currency
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = group.displayTitle,
                style = LedgerTheme.typography.groupHeader,
                color = colors.textSecondary,
                modifier = Modifier.weight(1f)
            )
            val primaryText = when {
                group.expenseCents > 0 -> {
                    if (isPrivate) "${AmountFormatter.MINUS}${defaultCurrency.symbol}${AmountFormatter.MASK}"
                    else "${AmountFormatter.MINUS}${AmountFormatter.formatAbsolute(group.expenseCents, currency = defaultCurrency)}"
                }
                group.incomeCents > 0 -> {
                    if (isPrivate) "${AmountFormatter.PLUS}${defaultCurrency.symbol}${AmountFormatter.MASK}"
                    else "${AmountFormatter.PLUS}${AmountFormatter.formatAbsolute(group.incomeCents, currency = defaultCurrency)}"
                }
                else -> ""
            }
            val foreignParts = buildList {
                group.otherCurrencyExpenses.forEach { (code, cents) ->
                    val spec = CurrencyCatalog.resolve(code)
                    add(
                        if (isPrivate) "${AmountFormatter.MINUS}${spec.symbol}${AmountFormatter.MASK}"
                        else "${AmountFormatter.MINUS}${AmountFormatter.formatAbsolute(cents, currency = spec, omitZeroDecimals = true)}"
                    )
                }
                group.otherCurrencyIncomes.forEach { (code, cents) ->
                    if (code !in group.otherCurrencyExpenses) {
                        val spec = CurrencyCatalog.resolve(code)
                        add(
                            if (isPrivate) "${AmountFormatter.PLUS}${spec.symbol}${AmountFormatter.MASK}"
                            else "${AmountFormatter.PLUS}${AmountFormatter.formatAbsolute(cents, currency = spec, omitZeroDecimals = true)}"
                        )
                    }
                }
            }
            val dayTotalText = when {
                primaryText.isNotEmpty() && foreignParts.isNotEmpty() ->
                    "$primaryText · ${context.getString(R.string.bills_day_other_currencies_fmt, foreignParts.joinToString(" "))}"
                primaryText.isNotEmpty() -> primaryText
                foreignParts.isNotEmpty() -> foreignParts.joinToString(" · ")
                else -> ""
            }
            if (dayTotalText.isNotEmpty()) {
                Text(
                    text = dayTotalText,
                    style = LedgerTheme.typography.groupHeader,
                    color = if (group.expenseCents > 0) colors.textSecondary else colors.income,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        LedgerCardList {
            group.bills.forEachIndexed { idx, bill ->
                if (isBatchMode) {
                    BillRow(
                        bill = bill,
                        onClick = { onToggleSelection(bill.id) },
                        selectionMode = true,
                        selected = bill.id in selectedBillIds
                    )
                } else {
                    SwipeableBillRow(
                        bill = bill,
                        onClick = { onEditBill(bill) },
                        onRequestDelete = { onDeleteBill(bill) }
                    )
                }
                if (idx < group.bills.lastIndex) {
                    LedgerHairlineDivider(startIndent = 64.dp)
                }
            }
        }
    }
}

@Composable
private fun BatchActionBar(
    selectedCount: Int,
    isWorking: Boolean,
    onEditCategory: () -> Unit,
    onAddTags: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = LedgerTheme.colors
    val layout = LedgerTheme.layout
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.sheet)
            .navigationBarsPadding()
    ) {
        LedgerHairlineDivider()
        AdaptiveCenteredContainer(maxWidth = layout.singleColumnMaxWidth) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = layout.horizontalPadding, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LedgerSecondaryButton(
                    text = stringResource(R.string.bills_batch_bar_category),
                    onClick = onEditCategory,
                    enabled = selectedCount > 0 && !isWorking,
                    height = 42.dp,
                    modifier = Modifier.weight(1f)
                )
                LedgerSecondaryButton(
                    text = stringResource(R.string.bills_batch_bar_tags),
                    onClick = onAddTags,
                    enabled = selectedCount > 0 && !isWorking,
                    height = 42.dp,
                    modifier = Modifier.weight(1f)
                )
                LedgerDestructiveButton(
                    text = stringResource(R.string.bills_batch_bar_delete_fmt, selectedCount),
                    onClick = onDelete,
                    enabled = selectedCount > 0 && !isWorking,
                    height = 42.dp,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

private fun amountRangeSummary(
    minCents: Long?,
    maxCents: Long?,
    currency: CurrencySpec = CurrencyCatalog.CNY
): String = when {
    minCents != null && maxCents != null ->
        "${AmountFormatter.formatAbsolute(minCents, currency = currency, omitZeroDecimals = true)}–${AmountFormatter.formatAbsolute(maxCents, currency = currency, omitZeroDecimals = true)}"
    minCents != null -> "≥${AmountFormatter.formatAbsolute(minCents, currency = currency, omitZeroDecimals = true)}"
    maxCents != null -> "≤${AmountFormatter.formatAbsolute(maxCents, currency = currency, omitZeroDecimals = true)}"
    else -> currency.symbol.trim()
}

private fun formatYuanForFilter(cents: Long): String {
    val abs = kotlin.math.abs(cents)
    val yuan = abs / 100
    val fen = abs % 100
    return if (fen == 0L) yuan.toString() else "$yuan.${fen.toString().padStart(2, '0')}"
}

private fun groupBillsByDay(
    bills: List<BillOut>,
    context: Context,
    defaultCurrency: CurrencySpec = CurrencyCatalog.CNY,
    languageTag: String = "zh-CN"
): List<DailyBillGroup> {
    if (bills.isEmpty()) return emptyList()
    val today = LocalDate.now()
    val yesterday = today.minusDays(1)
    return bills
        .groupBy { it.occurredAt.take(10).ifBlank { "-" } }
        .entries
        .sortedByDescending { it.key }
        .map { (dateKey, dayBills) ->
            val title = formatDayHeader(dateKey, today, yesterday, context, languageTag)
            var exp = 0
            var inc = 0
            val otherExp = linkedMapOf<String, Long>()
            val otherInc = linkedMapOf<String, Long>()
            dayBills.forEach { bill ->
                val rawCur = bill.currency?.trim()?.uppercase()
                val isPrimary = rawCur.isNullOrEmpty() || rawCur.equals(defaultCurrency.code, ignoreCase = true)
                if (isPrimary) {
                    if (bill.direction == "income") inc += bill.amountCents else exp += bill.amountCents
                } else {
                    if (bill.direction == "income") {
                        otherInc[rawCur!!] = (otherInc[rawCur] ?: 0L) + bill.amountCents.toLong()
                    } else {
                        otherExp[rawCur!!] = (otherExp[rawCur] ?: 0L) + bill.amountCents.toLong()
                    }
                }
            }
            DailyBillGroup(
                dateKey = dateKey,
                displayTitle = title,
                expenseCents = exp,
                incomeCents = inc,
                otherCurrencyExpenses = otherExp,
                otherCurrencyIncomes = otherInc,
                bills = dayBills
            )
        }
}

private fun formatDayHeader(
    dateKey: String,
    today: LocalDate,
    yesterday: LocalDate,
    context: Context,
    languageTag: String
): String {
    val parsed = runCatching { LocalDate.parse(dateKey) }.getOrNull() ?: return dateKey
    return when (parsed) {
        today -> context.getString(R.string.bills_day_today)
        yesterday -> context.getString(R.string.bills_day_yesterday)
        else -> {
            if (languageTag.startsWith("zh")) {
                val weekday = when (parsed.dayOfWeek) {
                    DayOfWeek.MONDAY -> "周一"
                    DayOfWeek.TUESDAY -> "周二"
                    DayOfWeek.WEDNESDAY -> "周三"
                    DayOfWeek.THURSDAY -> "周四"
                    DayOfWeek.FRIDAY -> "周五"
                    DayOfWeek.SATURDAY -> "周六"
                    DayOfWeek.SUNDAY -> "周日"
                }
                if (parsed.year == today.year) {
                    "${parsed.monthValue}月${parsed.dayOfMonth}日 $weekday"
                } else {
                    "${parsed.year}年${parsed.monthValue}月${parsed.dayOfMonth}日 $weekday"
                }
            } else {
                val locale = Locale.forLanguageTag(languageTag)
                val pattern = when {
                    languageTag.startsWith("ja") ->
                        if (parsed.year == today.year) "M月d日 (E)" else "yyyy年M月d日 (E)"
                    else ->
                        if (parsed.year == today.year) "MMM d, EEE" else "MMM d, yyyy · EEE"
                }
                DateTimeFormatter.ofPattern(pattern, locale).format(parsed)
            }
        }
    }
}

private fun extractTimeHm(occurredAt: String): String {
    val tIdx = occurredAt.indexOf('T')
    if (tIdx < 0 || occurredAt.length < tIdx + 6) return ""
    val hm = occurredAt.substring(tIdx + 1, tIdx + 6)
    return if (hm == "12:00" || hm == "00:00") "" else hm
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
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIndex >= 0 && !cursor.isNull(nameIndex)) name = cursor.getString(nameIndex)
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
            }
        }
    }
    return name to size
}
