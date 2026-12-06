package com.campusledger.app.ui.bills

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campusledger.app.core.BillFileValidator
import com.campusledger.app.core.MoneyFormat
import com.campusledger.app.data.remote.dto.BillOut
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * 账单页：月份切换、CSV/XLSX 导入、方向/分类筛选、账单列表与编辑。
 *
 * 文件选择先用 [BillFileValidator] 预校验元数据（名称 / 大小），
 * 通过后才读入内存，避免误选几十 MB 文件导致 OOM。
 */
@Composable
fun BillsScreen(
    viewModel: BillsViewModel,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showAddSheet by remember { mutableStateOf(false) }
    var editingBill by remember { mutableStateOf<BillOut?>(null) }
    var showOcrSourceDialog by remember { mutableStateOf(false) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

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

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage
        if (!message.isNullOrBlank()) {
            onShowSnackbar(message)
            viewModel.consumeSnackbar()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                MonthSwitcher(
                    monthLabel = uiState.monthLabel,
                    onPrev = viewModel::prevMonth,
                    onNext = viewModel::nextMonth,
                    onRefresh = viewModel::refresh
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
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
                        enabled = !uiState.isImporting,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (uiState.isImporting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        Text(if (uiState.isImporting) "导入中…" else "导入 CSV/XLSX")
                    }

                    OutlinedButton(
                        onClick = { showOcrSourceDialog = true },
                        enabled = !uiState.isRunningOcr,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (uiState.isRunningOcr) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("识别中…")
                        } else {
                            Icon(
                                imageVector = Icons.Filled.DocumentScanner,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("扫图记账")
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DirectionChip(
                        label = "全部",
                        selected = uiState.selectedDirection == null,
                        onClick = { viewModel.selectDirection(null) }
                    )
                    DirectionChip(
                        label = "支出",
                        selected = uiState.selectedDirection == "expense",
                        onClick = { viewModel.selectDirection("expense") }
                    )
                    DirectionChip(
                        label = "收入",
                        selected = uiState.selectedDirection == "income",
                        onClick = { viewModel.selectDirection("income") }
                    )
                }
            }

            item {
                val categories = uiState.categories
                val presets = when (uiState.selectedDirection) {
                    "income" -> categories?.incomePresets.orEmpty()
                    "expense" -> categories?.expensePresets.orEmpty()
                    else -> categories?.expensePresets.orEmpty() + categories?.incomePresets.orEmpty()
                }
                val customNames = categories?.customCategories
                    .orEmpty()
                    .filter {
                        uiState.selectedDirection == null || it.direction == uiState.selectedDirection
                    }
                    .map { it.name }
                    .distinct()
                val categoryNames = (presets + customNames).distinct()

                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = uiState.selectedCategory == null,
                            onClick = { viewModel.selectCategory(null) },
                            label = { Text("全部分类") }
                        )
                    }
                    items(categoryNames) { name ->
                        FilterChip(
                            selected = uiState.selectedCategory == name,
                            onClick = { viewModel.selectCategory(name) },
                            label = { Text(name) }
                        )
                    }
                }
            }

            uiState.errorMessage?.let { message ->
                item {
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
                            TextButton(onClick = viewModel::refresh) {
                                Text("重试")
                            }
                        }
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "共 ${uiState.totalCount} 笔",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    if (uiState.isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                    }
                }
            }

            if (uiState.bills.isEmpty() && !uiState.isLoading) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
                    ) {
                        Text(
                            text = "本月暂无符合条件的账单，点右下角「记一笔」或导入 CSV/XLSX 试试。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            }

            items(uiState.bills, key = { it.id }) { bill ->
                BillRow(
                    bill = bill,
                    hideAmounts = uiState.hideAmounts,
                    onClick = { editingBill = bill }
                )
            }

            // 给 FAB 让位
            item { Spacer(modifier = Modifier.height(84.dp)) }
        }

        ExtendedFloatingActionButton(
            onClick = { showAddSheet = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp),
            icon = { Icon(imageVector = Icons.Filled.Add, contentDescription = null) },
            text = { Text("记一笔") }
        )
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
            onPatchBill = null,
            onDeleteBill = null,
            onCreateCategory = { direction, name, onCreated ->
                viewModel.createCustomCategory(direction, name, onCreated)
            },
            onDeleteCategory = { categoryId ->
                viewModel.deleteCustomCategory(categoryId)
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
            onPatchBill = null,
            onDeleteBill = null,
            onCreateCategory = { direction, name, onCreated ->
                viewModel.createCustomCategory(direction, name, onCreated)
            },
            onDeleteCategory = { categoryId ->
                viewModel.deleteCustomCategory(categoryId)
            }
        )
    }

    if (showOcrSourceDialog) {
        AlertDialog(
            onDismissRequest = { showOcrSourceDialog = false },
            title = { Text("OCR 扫图个人记账") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "无需创建分账组，直接拍照识别纸质小票或选择外卖/支付截图，自动填充金额与商品明细。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = {
                            showOcrSourceDialog = false
                            val photoFile = File(
                                context.cacheDir,
                                "ocr_bill_${System.currentTimeMillis()}.jpg"
                            )
                            val photoUri = runCatching {
                                FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    photoFile
                                )
                            }.getOrNull()
                            if (photoUri == null) {
                                onShowSnackbar("无法创建相机临时文件，请改用相册选图")
                            } else {
                                pendingCameraFile = photoFile
                                pendingCameraUri = photoUri
                                takePictureLauncher.launch(photoUri)
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("拍照识别纸质小票")
                    }
                    OutlinedButton(
                        onClick = {
                            showOcrSourceDialog = false
                            pickImageLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("从相册选外卖 / 小票截图")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showOcrSourceDialog = false }) {
                    Text("取消")
                }
            }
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
            onCreateCategory = { direction, name, onCreated ->
                viewModel.createCustomCategory(direction, name, onCreated)
            },
            onDeleteCategory = { categoryId ->
                viewModel.deleteCustomCategory(categoryId)
            }
        )
    }

    uiState.lastImportResult?.let { result ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissImportResult() },
            title = { Text("导入完成") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("识别来源：${result.detectedSource.ifBlank { "未知" }}")
                    Text("新增账单：${result.importedCount} 笔")
                    Text("重复跳过：${result.duplicateCount} 笔")
                    Text("其他跳过：${result.skippedCount} 笔")
                    if (result.skippedReasons.isNotEmpty()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                result.skippedReasons.forEach { (reason, count) ->
                                    Text(
                                        text = "· $reason：$count 笔",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.dismissImportResult() }) {
                    Text("知道了")
                }
            }
        )
    }
}

// ---------------- 组件 ----------------

@Composable
private fun MonthSwitcher(
    monthLabel: String,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onRefresh: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onPrev) {
            Icon(imageVector = Icons.Filled.ChevronLeft, contentDescription = "上月")
        }
        Text(
            text = monthLabel,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onRefresh) {
            Icon(imageVector = Icons.Filled.Refresh, contentDescription = "刷新")
        }
        IconButton(onClick = onNext) {
            Icon(imageVector = Icons.Filled.ChevronRight, contentDescription = "下月")
        }
    }
}

@Composable
private fun DirectionChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(selected = selected, onClick = onClick, label = { Text(label) })
}

@Composable
private fun BillRow(bill: BillOut, hideAmounts: Boolean, onClick: () -> Unit) {
    val isExpense = bill.direction != "income"
    val sign = if (isExpense) "-" else "+"
    val amountColor = if (isExpense) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = bill.itemDesc.ifBlank { bill.category },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
                val subtitle = buildString {
                    if (bill.merchant.isNotBlank()) append("${bill.merchant} · ")
                    if (bill.note.isNotBlank()) append("${bill.note} · ")
                    append(bill.category)
                    if (bill.source.isNotBlank()) append(" · ${bill.source}")
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = bill.occurredAt.take(10),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Text(
                text = if (hideAmounts) "¥****" else "$sign${MoneyFormat.formatCents(bill.amountCents)}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = amountColor
            )
        }
    }
}

/** 读取系统文件选择器返回的文件名与大小（失败时返回 null 项） */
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

/** 限长读取输入流，防止 ContentResolver 未提供文件大小时把超大文件整块读入内存 */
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
