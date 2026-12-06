package com.campusledger.app.ui.splits

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campusledger.app.core.ImageCompressor
import com.campusledger.app.core.MoneyFormat
import com.campusledger.app.data.remote.dto.SplitBillOut
import java.io.File

/**
 * 分账 Tab：拍照 / 外卖截图 OCR、手动分账、分账组管理、最少转账清账。
 *
 * `reviewDraft != null` 时全屏交给 [OcrReviewScreen]。
 */
@Composable
fun SplitsScreen(
    viewModel: SplitsViewModel,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    var showCreateGroupDialog by remember { mutableStateOf(false) }
    var showDeleteGroupConfirm by remember { mutableStateOf(false) }
    var pendingDeleteBillId by remember { mutableStateOf<Int?>(null) }
    var showSettleAllConfirm by remember { mutableStateOf(false) }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success: Boolean ->
        val file = pendingCameraFile
        val uri = pendingCameraUri
        pendingCameraFile = null
        pendingCameraUri = null

        if (success && file != null && uri != null) {
            viewModel.runOcrFromUri(
                context = context,
                uri = uri,
                mode = OCR_MODE_RECEIPT,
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
            viewModel.runOcrFromUri(context = context, uri = uri, mode = OCR_MODE_TAKEOUT)
        }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage
        if (!message.isNullOrBlank()) {
            onShowSnackbar(message)
            viewModel.consumeSnackbar()
        }
    }

    val draft = uiState.reviewDraft
    if (draft != null) {
        OcrReviewScreen(
            draft = draft,
            groupMembers = uiState.selectedGroup?.members.orEmpty(),
            isRunningOcr = uiState.isRunningOcr,
            isSubmitting = uiState.isSubmitting,
            onClose = viewModel::closeReview,
            onRescanWithMode = { mode ->
                val sourceUri = draft.sourceImageUri
                if (sourceUri != null) {
                    viewModel.runOcrFromUri(context, sourceUri, mode)
                }
            },
            onTitleChange = viewModel::updateReviewTitle,
            onPayerChange = viewModel::updateReviewPayer,
            onAddItem = viewModel::addReviewItem,
            onRemoveItem = viewModel::removeReviewItem,
            onItemNameChange = viewModel::updateReviewItemName,
            onItemPriceChange = viewModel::updateReviewItemPrice,
            onToggleItemParticipant = viewModel::toggleReviewItemParticipant,
            onSelectAllParticipants = viewModel::selectAllParticipantsForItem,
            onFeeYuanChange = viewModel::updateReviewFeeYuan,
            onDiscountYuanChange = viewModel::updateReviewDiscountYuan,
            onSubmit = viewModel::submitReviewBill,
            modifier = modifier
        )
        return
    }

    val selectedGroup = uiState.selectedGroup

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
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
                    TextButton(onClick = viewModel::refreshAll) {
                        Text("重试")
                    }
                }
            }
        }

        if (uiState.isLoadingGroups && uiState.groups.isEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 24.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "正在加载分账组…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // ---------------- 分账组切换 ----------------
        if (uiState.groups.isEmpty() && !uiState.isLoadingGroups) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "还没有分账组",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = "先建一个宿舍分账组（2–20 位室友），就能拍小票 / 选外卖截图智能 AA。" +
                            "也可以在洞察页一键载入演示数据，自动生成“402宿舍”示例组。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Button(
                        onClick = { showCreateGroupDialog = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("+ 新建分账组")
                    }
                }
            }
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(uiState.groups, key = { it.id }) { group ->
                    FilterChip(
                        selected = group.id == uiState.selectedGroupId,
                        onClick = { viewModel.selectGroup(group.id) },
                        label = { Text(group.name) }
                    )
                }
                item {
                    AssistChip(
                        onClick = { showCreateGroupDialog = true },
                        label = { Text("+ 新建分账组") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    )
                }
            }

            if (selectedGroup != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selectedGroup.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = selectedGroup.members.joinToString("、"),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = { showDeleteGroupConfirm = true }) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = "删除分账组",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        // ---------------- OCR 识别中 ----------------
        if (uiState.isRunningOcr) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("正在识别小票 / 外卖截图…", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        // ---------------- 三大快捷动作 ----------------
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val actionsEnabled = selectedGroup != null && !uiState.isRunningOcr

            Button(
                onClick = {
                    runCatching {
                        val file = ImageCompressor.createCameraTempFile(context)
                        val uri = FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            file
                        )
                        pendingCameraFile = file
                        pendingCameraUri = uri
                        takePictureLauncher.launch(uri)
                    }.onFailure { error ->
                        onShowSnackbar("无法启动相机：${error.message ?: "请检查相机权限"}")
                    }
                },
                enabled = actionsEnabled,
                modifier = Modifier.weight(1f)
            ) {
                Text("拍小票")
            }

            OutlinedButton(
                onClick = {
                    pickImageLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                enabled = actionsEnabled,
                modifier = Modifier.weight(1f)
            ) {
                Text("外卖截图")
            }

            OutlinedButton(
                onClick = viewModel::openManualReview,
                enabled = actionsEnabled,
                modifier = Modifier.weight(1f)
            ) {
                Text("手动分账")
            }
        }

        // ---------------- 清账卡片 ----------------
        uiState.settlement?.let { settlement ->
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
                        Text(
                            text = "最少转账清账",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ) {
                            Text(
                                text = "原需 ${settlement.naiveTransferCount} 笔 → 现仅需 ${settlement.optimizedTransferCount} 笔",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Text(
                        text = "未结清 ${settlement.unsettledBillCount} 笔 · " +
                            "总额 ${MoneyFormat.formatCents(settlement.unsettledTotalCents)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (settlement.transfers.isEmpty()) {
                        Text(
                            text = "太棒了，全组已结清！",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        settlement.transfers.forEach { transfer ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${transfer.fromMember} → ${transfer.toMember}",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Text(
                                        text = MoneyFormat.formatCents(transfer.amountCents),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(onClick = { viewModel.markTransferPaid(transfer) }) {
                                    Text("标记已还")
                                }
                            }
                        }
                    }

                    if (settlement.recordedSettlements.isNotEmpty()) {
                        Text(
                            text = "已记录还款",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        settlement.recordedSettlements.forEach { record ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${record.fromMember} → ${record.toMember}",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    Text(
                                        text = MoneyFormat.formatCents(record.amountCents),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(onClick = { viewModel.undoSettlement(record.id) }) {
                                    Text("撤销")
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                clipboard.setText(AnnotatedString(settlement.shareText))
                                onShowSnackbar("已复制微信群结算文案")
                            },
                            enabled = settlement.shareText.isNotBlank(),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("复制结算文案")
                        }
                        OutlinedButton(
                            onClick = { showSettleAllConfirm = true },
                            enabled = settlement.unsettledBillCount > 0 && !uiState.isSubmitting,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("整组一键结清")
                        }
                    }
                }
            }
        }

        // ---------------- 组内分账单 ----------------
        if (uiState.isLoadingDetail) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "正在同步组内账单与清账方案…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (uiState.bills.isNotEmpty()) {
            Text(
                text = "组内分账单（${uiState.bills.size}）",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            uiState.bills.forEach { bill ->
                SplitBillCard(
                    bill = bill,
                    onDelete = { pendingDeleteBillId = bill.id }
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }

    // ---------------- 弹窗 ----------------

    if (showCreateGroupDialog) {
        CreateGroupDialog(
            onDismiss = { showCreateGroupDialog = false },
            onCreate = { name, members ->
                viewModel.createGroup(name, members) { showCreateGroupDialog = false }
            }
        )
    }

    if (showDeleteGroupConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteGroupConfirm = false },
            title = { Text("删除分账组") },
            text = { Text("删除后组内分账单与还款记录将一并移除，确定继续？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteGroupConfirm = false
                        viewModel.deleteCurrentGroup()
                    }
                ) {
                    Text("删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteGroupConfirm = false }) {
                    Text("取消")
                }
            }
        )
    }

    pendingDeleteBillId?.let { billId ->
        AlertDialog(
            onDismissRequest = { pendingDeleteBillId = null },
            title = { Text("删除分账单") },
            text = { Text("确定删除这笔分账单？此操作不可撤销。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteBillId = null
                        viewModel.deleteBill(billId)
                    }
                ) {
                    Text("删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteBillId = null }) {
                    Text("取消")
                }
            }
        )
    }

    if (showSettleAllConfirm) {
        AlertDialog(
            onDismissRequest = { showSettleAllConfirm = false },
            title = { Text("整组一键结清") },
            text = { Text("将结清该组全部未结清分账单并归档已记录还款，确定继续？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSettleAllConfirm = false
                        viewModel.settleAllCurrentGroup()
                    }
                ) {
                    Text("确定结清")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSettleAllConfirm = false }) {
                    Text("取消")
                }
            }
        )
    }
}

// ---------------- 组件 ----------------

@Composable
private fun CreateGroupDialog(
    onDismiss: () -> Unit,
    onCreate: (name: String, members: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var members by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新建分账组") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        error = null
                    },
                    label = { Text("组名（如：402宿舍）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = members,
                    onValueChange = {
                        members = it
                        error = null
                    },
                    label = { Text("室友名单") },
                    placeholder = { Text("用逗号或换行分隔 2–20 位室友") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                error?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (name.trim().isEmpty()) {
                        error = "请填写组名"
                    } else if (members.isBlank()) {
                        error = "请填写室友名单"
                    } else {
                        onCreate(name, members)
                    }
                }
            ) {
                Text("创建")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

@Composable
private fun SplitBillCard(bill: SplitBillOut, onDelete: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = bill.title.ifBlank { "未命名分账单" },
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (bill.isSettled) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.errorContainer
                    },
                    contentColor = if (bill.isSettled) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onErrorContainer
                    }
                ) {
                    Text(
                        text = if (bill.isSettled) "已结清" else "未结清",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = "删除分账单",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            Text(
                text = "${bill.billDate} · 垫付人 ${bill.payerName}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text(
                text = "总金额 ${MoneyFormat.formatCents(bill.totalCents)}" +
                    if (bill.extraFeeCents != 0) {
                        "（含附加费 ${MoneyFormat.formatCents(bill.extraFeeCents)}）"
                    } else {
                        ""
                    },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold
            )

            val perPersonSummary = bill.perPersonCents.entries.joinToString("、") {
                "${it.key} ${MoneyFormat.formatCents(it.value)}"
            }
            if (perPersonSummary.isNotBlank()) {
                Text(
                    text = "每人应付：$perPersonSummary",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
