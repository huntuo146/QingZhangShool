package com.campusledger.app.ui.bills

import android.content.Context
import android.Manifest
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campusledger.app.core.AmountFormatter
import com.campusledger.app.core.AppPermissions
import com.campusledger.app.core.BillFileValidator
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
import com.campusledger.app.ui.components.LedgerEmptyState
import com.campusledger.app.ui.components.LedgerHairlineDivider
import com.campusledger.app.ui.components.LedgerLargeTopBar
import com.campusledger.app.ui.components.LedgerPrimaryButton
import com.campusledger.app.ui.components.LedgerSheetPickerHeader
import com.campusledger.app.ui.components.MonthSwitcherBar
import com.campusledger.app.ui.components.SegmentedControl
import com.campusledger.app.ui.components.SkeletonBox
import com.campusledger.app.ui.components.TopBarRefreshButton
import com.campusledger.app.ui.components.TransactionAmountText
import com.campusledger.app.ui.theme.ChartPalette
import com.campusledger.app.ui.theme.LedgerShapes
import com.campusledger.app.ui.theme.LedgerSpacing
import com.campusledger.app.ui.theme.LedgerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate

private data class DailyBillGroup(
    val dateKey: String,
    val displayTitle: String,
    val expenseCents: Int,
    val incomeCents: Int,
    val bills: List<BillOut>
)

/**
 * 2.0 账单页（Spec 4.3）：
 * - 大标题收起顶栏 + 月份切换器
 * - 两个 64dp 紧凑 Inset 工具块（导入账单 / 扫小票记账）
 * - 吸顶筛选栏（全部|支出|收入 Segmented + 黑白反相分类 Pill + 筛选结果汇总）
 * - 按日分组 `LedgerCardList`（日期头 + 日合计 + 双行明细 + 左滑删除）
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun BillsScreen(
    viewModel: BillsViewModel,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LedgerTheme.colors
    val isPrivate = LedgerTheme.isPrivacyMode
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val listState = rememberLazyListState()
    val fabExpanded by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 48 } }
    val filterStuck by remember { derivedStateOf { listState.firstVisibleItemIndex >= 2 } }

    var showAddSheet by remember { mutableStateOf(false) }
    var editingBill by remember { mutableStateOf<BillOut?>(null) }
    var deletingBill by remember { mutableStateOf<BillOut?>(null) }
    var showOcrSourceSheet by remember { mutableStateOf(false) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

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
            val bytes = withContext(Dispatchers.IO) {
                runCatching {
                    readBytesBounded(context, uri, BillFileValidator.MAX_BILL_FILE_BYTES + 1L)
                }.getOrNull()
            }
            if (bytes == null) {
                onShowSnackbar("读取文件失败，请重新选择")
                return@launch
            }
            viewModel.importBillFile(validName, bytes)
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
            onShowSnackbar("无法创建相机临时文件，请改用相册选图")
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
            onShowSnackbar("相机权限已被拒绝，拍照识别可能异常，可在「设置 → 一键获取权限」开启")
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

    val dailyGroups = remember(uiState.bills) { groupBillsByDay(uiState.bills) }
    val filteredExpenseCents = remember(uiState.bills) {
        uiState.bills.filter { it.direction != "income" }.sumOf { it.amountCents }
    }
    val filteredIncomeCents = remember(uiState.bills) {
        uiState.bills.filter { it.direction == "income" }.sumOf { it.amountCents }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = colors.canvas,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            LedgerLargeTopBar(
                title = "账单",
                scrollBehavior = scrollBehavior,
                actions = {
                    TopBarRefreshButton(
                        isRefreshing = uiState.isLoading,
                        onRefresh = viewModel::refresh
                    )
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 96.dp)
            ) {
                item(key = "month_bar") {
                    MonthSwitcherBar(
                        selectedMonth = uiState.selectedMonth,
                        onPrevMonth = viewModel::prevMonth,
                        onNextMonth = viewModel::nextMonth,
                        onSelectMonth = viewModel::selectMonth,
                        modifier = Modifier.padding(horizontal = LedgerSpacing.s20)
                    )
                }

                item(key = "tool_row") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = LedgerSpacing.s20, vertical = LedgerSpacing.s12),
                        horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)
                    ) {
                        BillToolBlock(
                            icon = Icons.Rounded.FileUpload,
                            title = if (uiState.isImporting) "正在导入…" else "导入账单",
                            subtitle = "微信 / 支付宝",
                            loading = uiState.isImporting,
                            onClick = launchImport,
                            modifier = Modifier.weight(1f)
                        )
                        BillToolBlock(
                            icon = Icons.Rounded.DocumentScanner,
                            title = if (uiState.isRunningOcr) "正在识别…" else "扫小票记账",
                            subtitle = "小票 / 外卖截图",
                            loading = uiState.isRunningOcr,
                            onClick = { showOcrSourceSheet = true },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // 吸顶筛选区
                stickyHeader(key = "sticky_filter") {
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
                    val categoryNames = (presets + customNames).distinct()

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(colors.canvas)
                    ) {
                        Spacer(modifier = Modifier.height(6.dp))
                        SegmentedControl(
                            options = listOf(null to "全部", "expense" to "支出", "income" to "收入"),
                            selected = uiState.selectedDirection,
                            onSelect = viewModel::selectDirection,
                            height = 36.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = LedgerSpacing.s20)
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        LazyRow(
                            contentPadding = PaddingValues(horizontal = LedgerSpacing.s20),
                            horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.s8)
                        ) {
                            item {
                                FilterPill(
                                    label = "全部分类",
                                    selected = uiState.selectedCategory == null,
                                    onClick = { viewModel.selectCategory(null) }
                                )
                            }
                            items(categoryNames, key = { it }) { name ->
                                val isIncomeCat = categories?.incomePresets?.contains(name) == true
                                FilterPill(
                                    label = name,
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
                                .padding(horizontal = LedgerSpacing.s20, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val expStr = if (isPrivate) "${AmountFormatter.CURRENCY}${AmountFormatter.MASK}" else AmountFormatter.formatAbsolute(filteredExpenseCents)
                            val incStr = if (isPrivate) "${AmountFormatter.CURRENCY}${AmountFormatter.MASK}" else AmountFormatter.formatAbsolute(filteredIncomeCents)
                            Text(
                                text = "共 ${uiState.totalCount} 笔   支出 $expStr   收入 $incStr",
                                style = LedgerTheme.typography.caption,
                                color = colors.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (uiState.isFiltered) {
                                TextButton(
                                    onClick = {
                                        viewModel.selectDirection(null)
                                        viewModel.selectCategory(null)
                                    },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text("清除", style = LedgerTheme.typography.caption, color = colors.brand)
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
                            actionLabel = "重试",
                            onAction = viewModel::refresh,
                            modifier = Modifier.padding(horizontal = LedgerSpacing.s20, vertical = 8.dp)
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
                                title = "没有符合条件的账单",
                                subtitle = "试试切换收支方向或清除当前分类筛选。",
                                secondaryActionText = "清除筛选",
                                onSecondaryAction = {
                                    viewModel.selectDirection(null)
                                    viewModel.selectCategory(null)
                                }
                            )
                        } else {
                            LedgerEmptyState(
                                icon = Icons.Rounded.ReceiptLong,
                                title = "这个月还没有账单",
                                subtitle = "点右下角记一笔，或导入微信、支付宝账单文件。",
                                secondaryActionText = "导入账单文件",
                                onSecondaryAction = launchImport
                            )
                        }
                    }
                } else {
                    items(dailyGroups, key = { it.dateKey }) { group ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = LedgerSpacing.s20)
                                .padding(top = LedgerSpacing.s16)
                        ) {
                            // 日期头 + 当日合计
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
                                val dayTotalText = when {
                                    group.expenseCents > 0 -> {
                                        if (isPrivate) "${AmountFormatter.MINUS}${AmountFormatter.CURRENCY}${AmountFormatter.MASK}"
                                        else "${AmountFormatter.MINUS}${AmountFormatter.formatAbsolute(group.expenseCents)}"
                                    }
                                    group.incomeCents > 0 -> {
                                        if (isPrivate) "${AmountFormatter.PLUS}${AmountFormatter.CURRENCY}${AmountFormatter.MASK}"
                                        else "${AmountFormatter.PLUS}${AmountFormatter.formatAbsolute(group.incomeCents)}"
                                    }
                                    else -> ""
                                }
                                if (dayTotalText.isNotEmpty()) {
                                    Text(
                                        text = dayTotalText,
                                        style = LedgerTheme.typography.groupHeader,
                                        color = if (group.expenseCents > 0) colors.textSecondary else colors.income
                                    )
                                }
                            }

                            LedgerCardList {
                                group.bills.forEachIndexed { idx, bill ->
                                    SwipeableBillRow(
                                        bill = bill,
                                        onClick = { editingBill = bill },
                                        onRequestDelete = { deletingBill = bill }
                                    )
                                    if (idx < group.bills.lastIndex) {
                                        LedgerHairlineDivider(startIndent = 64.dp)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            AddBillFab(
                expanded = fabExpanded,
                onClick = { showAddSheet = true },
                onQuickOcr = { showOcrSourceSheet = true },
                onQuickImport = launchImport,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = LedgerSpacing.s20, bottom = LedgerSpacing.s16)
            )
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
            }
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
            onDeleteCategory = { id -> viewModel.deleteCustomCategory(id) }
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
            onDeleteCategory = { id -> viewModel.deleteCustomCategory(id) }
        )
    }

    deletingBill?.let { bill ->
        AlertDialog(
            onDismissRequest = { deletingBill = null },
            containerColor = colors.sheet,
            shape = LedgerShapes.dialog,
            title = { Text("删除账单", style = LedgerTheme.typography.barTitle, color = colors.textPrimary) },
            text = {
                Text(
                    text = "确定删除「${bill.merchant.ifBlank { bill.itemDesc.ifBlank { bill.category } }}」这笔账单吗？",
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
                    Text("删除", style = LedgerTheme.typography.label, color = colors.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingBill = null }) {
                    Text("取消", style = LedgerTheme.typography.body, color = colors.textSecondary)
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
                LedgerSheetPickerHeader(title = "扫小票 / 截图记账", onClose = { showOcrSourceSheet = false })
                Text(
                    text = "无需创建分账组，自动识别金额与商品明细并预填到个人账单。",
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
                // 识图引擎切换（AI 视觉 / 本地 OCR）
                SegmentedControl(
                    options = listOf(
                        AiPresets.OCR_ENGINE_AI to "AI 视觉识别",
                        AiPresets.OCR_ENGINE_LOCAL to "本地 OCR"
                    ),
                    selected = uiState.ocrEngine,
                    onSelect = viewModel::selectOcrEngine,
                    height = 36.dp,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = if (uiState.ocrEngine == AiPresets.OCR_ENGINE_AI) {
                        "优先由 AI 视觉模型直读，未配置或异常时自动兜底本地 OCR"
                    } else {
                        "仅使用本地 OCR 引擎离线识别，不上传给第三方 AI 模型"
                    },
                    style = LedgerTheme.typography.caption,
                    color = colors.textTertiary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)
                ) {
                    OcrSourceOptionCard(
                        icon = Icons.Rounded.PhotoCamera,
                        title = "拍照识小票",
                        subtitle = "纸质小票 / 餐饮单",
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
                        title = "相册选截图",
                        subtitle = "美团 / 饿了么截图",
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
                    contentDescription = "删除",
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
private fun BillRow(bill: BillOut, onClick: () -> Unit) {
    val colors = LedgerTheme.colors
    val isIncome = bill.direction == "income"
    val primaryTitle = bill.merchant.ifBlank { bill.itemDesc.ifBlank { bill.category } }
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
            bill.source.contains("import", ignoreCase = true) -> "导入"
        else -> null
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.card)
            .clickable(onClick = onClick)
            .height(64.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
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
                    text = bill.category,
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
                if (sourceBadge != null) {
                    LedgerBadge(text = sourceBadge)
                }
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        TransactionAmountText(
            cents = bill.amountCents,
            direction = bill.direction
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
            LedgerSheetPickerHeader(title = "账单导入完成", onClose = onDismiss)
            if (result.detectedSource.isNotBlank()) {
                Text(
                    text = "识别来源：${result.detectedSource}",
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            }
            LedgerCardInset(contentPadding = PaddingValues(16.dp)) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    ImportStatCol(value = result.importedCount.toString(), label = "新增账单", modifier = Modifier.weight(1f))
                    ImportStatCol(value = result.duplicateCount.toString(), label = "重复跳过", modifier = Modifier.weight(1f))
                    ImportStatCol(value = result.skippedCount.toString(), label = "其他跳过", modifier = Modifier.weight(1f))
                }
            }
            if (result.skippedReasons.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    result.skippedReasons.forEach { (reason, count) ->
                        Text(
                            text = "$reason  $count 笔",
                            style = LedgerTheme.typography.caption,
                            color = colors.textTertiary
                        )
                    }
                }
            }
            LedgerPrimaryButton(
                text = "完成",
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

private fun groupBillsByDay(bills: List<BillOut>): List<DailyBillGroup> {
    if (bills.isEmpty()) return emptyList()
    val today = LocalDate.now()
    val yesterday = today.minusDays(1)
    return bills
        .groupBy { it.occurredAt.take(10).ifBlank { "未知日期" } }
        .entries
        .sortedByDescending { it.key }
        .map { (dateKey, dayBills) ->
            val title = formatDayHeader(dateKey, today, yesterday)
            val exp = dayBills.filter { it.direction != "income" }.sumOf { it.amountCents }
            val inc = dayBills.filter { it.direction == "income" }.sumOf { it.amountCents }
            DailyBillGroup(
                dateKey = dateKey,
                displayTitle = title,
                expenseCents = exp,
                incomeCents = inc,
                bills = dayBills
            )
        }
}

private fun formatDayHeader(dateKey: String, today: LocalDate, yesterday: LocalDate): String {
    val parsed = runCatching { LocalDate.parse(dateKey) }.getOrNull() ?: return dateKey
    return when (parsed) {
        today -> "今天"
        yesterday -> "昨天"
        else -> {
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

private fun readBytesBounded(context: Context, uri: Uri, maxBytes: Long): ByteArray? {
    val input = context.contentResolver.openInputStream(uri) ?: return null
    return input.use { stream ->
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0L
        while (total < maxBytes) {
            val remaining = (maxBytes - total).coerceAtMost(buffer.size.toLong()).toInt()
            val read = stream.read(buffer, 0, remaining)
            if (read <= 0) break
            out.write(buffer, 0, read)
            total += read
        }
        out.toByteArray()
    }
}
