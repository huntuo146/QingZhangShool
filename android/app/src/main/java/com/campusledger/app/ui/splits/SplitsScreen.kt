package com.campusledger.app.ui.splits

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.campusledger.app.R
import com.campusledger.app.core.AmountFormatter
import com.campusledger.app.core.AppPermissions
import com.campusledger.app.data.remote.dto.GroupSettlementOut
import com.campusledger.app.data.remote.dto.SplitBillOut
import com.campusledger.app.data.remote.dto.SplitGroupOut
import com.campusledger.app.data.remote.dto.SplitSettlementOut
import com.campusledger.app.data.remote.dto.TransferItemOut
import com.campusledger.app.ui.components.BannerTone
import com.campusledger.app.ui.components.CategoryIcon
import com.campusledger.app.ui.components.FormattedAmountText
import com.campusledger.app.ui.components.LedgerBadge
import com.campusledger.app.ui.components.LedgerBanner
import com.campusledger.app.ui.components.LedgerCardContent
import com.campusledger.app.ui.components.LedgerCardInset
import com.campusledger.app.ui.components.LedgerCardList
import com.campusledger.app.ui.components.LedgerEmptyState
import com.campusledger.app.ui.components.LedgerHairlineDivider
import com.campusledger.app.ui.components.LedgerLargeTopBar
import com.campusledger.app.ui.components.LedgerPrimaryButton
import com.campusledger.app.ui.components.LedgerSecondaryButton
import com.campusledger.app.ui.components.LedgerSheetFormHeader
import com.campusledger.app.ui.components.LedgerSheetPickerHeader
import com.campusledger.app.ui.components.LedgerTextField
import com.campusledger.app.ui.components.MemberAvatar
import com.campusledger.app.ui.components.SkeletonBox
import com.campusledger.app.ui.components.SegmentedControl
import com.campusledger.app.ui.ai.AiPresets
import com.campusledger.app.ui.theme.AdaptiveCenteredContainer
import com.campusledger.app.ui.theme.AdaptiveTwoColumnRow
import com.campusledger.app.ui.theme.LedgerShapes
import com.campusledger.app.ui.theme.LedgerSpacing
import com.campusledger.app.ui.theme.LedgerTheme
import java.io.File

/**
 * 2.0 分账页（Spec 4.4）：
 * - 大标题 + 溢出菜单（新建/删除分账组）
 * - 分账组切换器（组名 + 叠放头像 + ▾ → 组切换 Sheet）
 * - 三个 80dp 等宽 Inset 发起块（拍小票 / 外卖截图 / 手动记）
 * - 清账方案主卡（待结清总额 + 最少转账行 + 已还记录 + 复制催款文案 / 全部清账）
 * - 分账记录 `LedgerCardList`
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SplitsScreen(
    viewModel: SplitsViewModel,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LedgerTheme.colors
    val layout = LedgerTheme.layout
    val isPrivate = LedgerTheme.isPrivacyMode
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showGroupPickerSheet by remember { mutableStateOf(false) }
    var showCreateGroupSheet by remember { mutableStateOf(false) }
    var showDeleteGroupConfirm by remember { mutableStateOf(false) }
    var showSettleAllConfirm by remember { mutableStateOf(false) }
    var deletingBill by remember { mutableStateOf<SplitBillOut?>(null) }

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

    val launchCameraOcr: () -> Unit = {
        val file = File(context.cacheDir, "split_cam_${System.currentTimeMillis()}.jpg")
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull()
        if (uri == null) {
            onShowSnackbar("无法创建相机临时文件，请改用相册选图")
        } else {
            pendingCameraFile = file
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted: Boolean ->
        if (granted) {
            launchCameraOcr()
        } else {
            onShowSnackbar("相机权限已被拒绝，拍小票功能可能异常，可在「设置 → 一键获取权限」开启")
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

    // 二级微调页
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
            onSyncToPersonalBillChange = viewModel::updateReviewSyncToPersonalBill,
            onSelfMemberChange = viewModel::updateReviewSelfMember,
            onPersonalCategoryChange = viewModel::updateReviewPersonalCategory,
            modifier = modifier
        )
        return
    }

    val selectedGroup = uiState.selectedGroup

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = colors.canvas,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            LedgerLargeTopBar(
                title = stringResource(R.string.splits_title),
                scrollBehavior = scrollBehavior,
                actions = {
                    Box {
                        IconButton(onClick = { showOverflowMenu = true }) {
                            Icon(
                                imageVector = Icons.Rounded.MoreHoriz,
                                contentDescription = "更多操作",
                                tint = colors.textSecondary
                            )
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false },
                            containerColor = colors.sheet,
                            shape = LedgerShapes.md
                        ) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.splits_new_group), style = LedgerTheme.typography.body, color = colors.textPrimary) },
                                onClick = {
                                    showOverflowMenu = false
                                    showCreateGroupSheet = true
                                }
                            )
                            if (selectedGroup != null) {
                                DropdownMenuItem(
                                    text = { Text("删除当前分账组", style = LedgerTheme.typography.body, color = colors.danger) },
                                    onClick = {
                                        showOverflowMenu = false
                                        showDeleteGroupConfirm = true
                                    }
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = layout.horizontalPadding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AdaptiveCenteredContainer(maxWidth = layout.twoPaneMaxWidth) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)
                ) {
                    uiState.errorMessage?.let { message ->
                        LedgerBanner(
                            title = message,
                            tone = BannerTone.Danger,
                            actionLabel = "重试",
                            onAction = viewModel::refreshAll
                        )
                    }

                    if (uiState.isLoadingGroups && uiState.groups.isEmpty()) {
                        SplitsSkeleton()
                    } else if (selectedGroup == null) {
                        LedgerCardContent {
                            LedgerEmptyState(
                                icon = Icons.Rounded.Groups,
                                title = "和室友一起记账",
                                subtitle = "建个宿舍或出游分账组，拍小票或选外卖截图自动算出每人该付多少。",
                                primaryActionText = "新建分账组",
                                onPrimaryAction = { showCreateGroupSheet = true }
                            )
                        }
                    } else {
                        // 顶栏组切换 + 识图引擎（大屏同排，手机/中屏双行）
                        if (layout.useTwoPane) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.s16),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    GroupSwitcherRow(
                                        group = selectedGroup,
                                        onClick = { showGroupPickerSheet = true }
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "识图引擎",
                                        style = LedgerTheme.typography.caption,
                                        color = colors.textSecondary
                                    )
                                    SegmentedControl(
                                        options = listOf(
                                            AiPresets.OCR_ENGINE_AI to "AI 视觉",
                                            AiPresets.OCR_ENGINE_LOCAL to "本地 OCR"
                                        ),
                                        selected = uiState.ocrEngine,
                                        onSelect = viewModel::selectOcrEngine,
                                        height = 32.dp,
                                        modifier = Modifier.width(176.dp)
                                    )
                                }
                            }
                        } else {
                            GroupSwitcherRow(
                                group = selectedGroup,
                                onClick = { showGroupPickerSheet = true }
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "识图引擎",
                                    style = LedgerTheme.typography.caption,
                                    color = colors.textSecondary,
                                    modifier = Modifier.weight(1f)
                                )
                                SegmentedControl(
                                    options = listOf(
                                        AiPresets.OCR_ENGINE_AI to "AI 视觉",
                                        AiPresets.OCR_ENGINE_LOCAL to "本地 OCR"
                                    ),
                                    selected = uiState.ocrEngine,
                                    onSelect = viewModel::selectOcrEngine,
                                    height = 32.dp,
                                    modifier = Modifier.width(176.dp)
                                )
                            }
                        }

                        // 主体双栏：左列「快捷发起 + 清账方案」，右列「分账记录明细」
                        AdaptiveTwoColumnRow(
                            spacing = LedgerSpacing.s20,
                            verticalSpacing = LedgerSpacing.s16,
                            leftWeight = 1.05f,
                            rightWeight = 0.95f,
                            left = {
                                Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)
                                    ) {
                                        SplitActionBlock(
                                            icon = Icons.Rounded.PhotoCamera,
                                            label = "拍小票",
                                            enabled = !uiState.isRunningOcr,
                                            onClick = {
                                                if (AppPermissions.hasCameraPermission(context)) {
                                                    launchCameraOcr()
                                                } else {
                                                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                                }
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                        SplitActionBlock(
                                            icon = Icons.Rounded.PhotoLibrary,
                                            label = "外卖截图",
                                            enabled = !uiState.isRunningOcr,
                                            onClick = {
                                                pickImageLauncher.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                )
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                        SplitActionBlock(
                                            icon = Icons.Rounded.Edit,
                                            label = "手动记",
                                            enabled = !uiState.isRunningOcr,
                                            onClick = viewModel::openManualReview,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }

                                    if (uiState.isRunningOcr) {
                                        LedgerCardInset {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(18.dp),
                                                    strokeWidth = 2.dp,
                                                    color = colors.brand
                                                )
                                                Text(
                                                    text = "正在识别小票 / 外卖截图，请稍候…",
                                                    style = LedgerTheme.typography.bodySmall,
                                                    color = colors.textPrimary
                                                )
                                            }
                                        }
                                    }

                                    SettlementPlanCard(
                                        settlement = uiState.settlement,
                                        hasAnyBills = uiState.bills.isNotEmpty(),
                                        isPrivate = isPrivate,
                                        isSubmitting = uiState.isSubmitting,
                                        onMarkPaid = viewModel::markTransferPaid,
                                        onUndoSettlement = viewModel::undoSettlement,
                                        onCopyShareText = { text ->
                                            copyTextToClipboard(context, text)
                                            onShowSnackbar("已复制，可以粘贴到微信群")
                                        },
                                        onRequestSettleAll = { showSettleAllConfirm = true }
                                    )
                                }
                            },
                            right = {
                                if (uiState.bills.isNotEmpty()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)) {
                                        Text(
                                            text = "分账记录",
                                            style = LedgerTheme.typography.sectionTitle,
                                            color = colors.textPrimary
                                        )
                                        LedgerCardList {
                                            uiState.bills.forEachIndexed { idx, bill ->
                                                SplitBillRow(
                                                    bill = bill,
                                                    onDelete = { deletingBill = bill }
                                                )
                                                if (idx < uiState.bills.lastIndex) {
                                                    LedgerHairlineDivider(startIndent = 64.dp)
                                                }
                                            }
                                        }
                                    }
                                } else if (layout.useTwoPane) {
                                    LedgerCardContent {
                                        LedgerEmptyState(
                                            icon = Icons.Rounded.Groups,
                                            title = "暂无分账记录",
                                            subtitle = "从左侧拍小票、选外卖截图或手动记一笔，系统会自动计算最少转账方案。"
                                        )
                                    }
                                }
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(36.dp))
                }
            }
        }
    }

    if (showGroupPickerSheet) {
        GroupPickerSheet(
            groups = uiState.groups,
            selectedGroupId = uiState.selectedGroupId,
            onSelectGroup = { id ->
                showGroupPickerSheet = false
                viewModel.selectGroup(id)
            },
            onCreateNew = {
                showGroupPickerSheet = false
                showCreateGroupSheet = true
            },
            onDismiss = { showGroupPickerSheet = false }
        )
    }

    if (showCreateGroupSheet) {
        CreateGroupSheet(
            isSubmitting = uiState.isSubmitting,
            onCreate = { name, rawMembers ->
                viewModel.createGroup(name, rawMembers) { showCreateGroupSheet = false }
            },
            onDismiss = { showCreateGroupSheet = false }
        )
    }

    if (showDeleteGroupConfirm && selectedGroup != null) {
        AlertDialog(
            onDismissRequest = { showDeleteGroupConfirm = false },
            containerColor = colors.sheet,
            shape = LedgerShapes.dialog,
            title = { Text("删除分账组", style = LedgerTheme.typography.barTitle, color = colors.textPrimary) },
            text = {
                Text(
                    text = "确定删除「${selectedGroup.name}」吗？组内所有分账记录和还款记录将一并删除，无法恢复。",
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteGroupConfirm = false
                        viewModel.deleteCurrentGroup()
                    }
                ) {
                    Text("删除分账组", style = LedgerTheme.typography.label, color = colors.danger)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteGroupConfirm = false }) {
                    Text("取消", style = LedgerTheme.typography.body, color = colors.textSecondary)
                }
            }
        )
    }

    if (showSettleAllConfirm) {
        val count = uiState.settlement?.transfers?.size ?: 0
        AlertDialog(
            onDismissRequest = { showSettleAllConfirm = false },
            containerColor = colors.sheet,
            shape = LedgerShapes.dialog,
            title = { Text("全部清账", style = LedgerTheme.typography.barTitle, color = colors.textPrimary) },
            text = {
                Text(
                    text = if (count > 0) "将当前 $count 笔待转账与未结分账单全部标记为已清账？" else "确认将本组当前未结分账单全部归档结清？",
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSettleAllConfirm = false
                        viewModel.settleAllCurrentGroup()
                    }
                ) {
                    Text("全部清账", style = LedgerTheme.typography.label, color = colors.brand)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSettleAllConfirm = false }) {
                    Text("取消", style = LedgerTheme.typography.body, color = colors.textSecondary)
                }
            }
        )
    }

    deletingBill?.let { bill ->
        AlertDialog(
            onDismissRequest = { deletingBill = null },
            containerColor = colors.sheet,
            shape = LedgerShapes.dialog,
            title = { Text("删除分账记录", style = LedgerTheme.typography.barTitle, color = colors.textPrimary) },
            text = {
                Text(
                    text = "确定删除「${bill.title}」吗？清账方案将自动重新计算。",
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val id = bill.id
                        deletingBill = null
                        viewModel.deleteBill(id)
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
}

@Composable
private fun GroupSwitcherRow(
    group: SplitGroupOut,
    onClick: () -> Unit
) {
    val colors = LedgerTheme.colors
    Row(
        modifier = Modifier
            .height(40.dp)
            .clip(LedgerShapes.sm)
            .clickable(onClick = onClick)
            .padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = group.name,
            style = LedgerTheme.typography.cardTitle,
            color = colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        OverlappingAvatars(members = group.members)
        Icon(
            imageVector = Icons.Rounded.KeyboardArrowDown,
            contentDescription = "切换分账组",
            tint = colors.textSecondary,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun OverlappingAvatars(members: List<String>) {
    val colors = LedgerTheme.colors
    val shown = members.take(4)
    val overflow = (members.size - shown.size).coerceAtLeast(0)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.width((24 + (shown.size - 1).coerceAtLeast(0) * 16).dp).height(24.dp)) {
            shown.forEachIndexed { idx, member ->
                MemberAvatar(
                    name = member,
                    size = 24.dp,
                    modifier = Modifier
                        .offset(x = (idx * 16).dp)
                        .border(1.5.dp, colors.canvas, CircleShape)
                )
            }
        }
        if (overflow > 0) {
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "+$overflow",
                style = LedgerTheme.typography.caption,
                color = colors.textTertiary
            )
        }
    }
}

@Composable
private fun SplitActionBlock(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LedgerTheme.colors
    LedgerCardInset(
        modifier = modifier.height(80.dp),
        onClick = if (enabled) onClick else null,
        contentPadding = PaddingValues(14.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) colors.brand else colors.textDisabled,
                modifier = Modifier.size(22.dp)
            )
            Text(
                text = label,
                style = LedgerTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (enabled) colors.textPrimary else colors.textDisabled,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SettlementPlanCard(
    settlement: GroupSettlementOut?,
    hasAnyBills: Boolean,
    isPrivate: Boolean,
    isSubmitting: Boolean,
    onMarkPaid: (TransferItemOut) -> Unit,
    onUndoSettlement: (Int) -> Unit,
    onCopyShareText: (String) -> Unit,
    onRequestSettleAll: () -> Unit
) {
    val colors = LedgerTheme.colors
    if (!hasAnyBills && settlement == null) {
        LedgerCardInset {
            Text(
                text = "还没有分账记录，用上方任意方式发起第一笔分账吧。",
                style = LedgerTheme.typography.bodySmall,
                color = colors.textSecondary
            )
        }
        return
    }

    val transfers = settlement?.transfers.orEmpty()
    val recorded = settlement?.recordedSettlements.orEmpty().filterNot { it.isArchived }
    val pendingTotalCents = transfers.sumOf { it.amountCents }

    LedgerCardContent {
        Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "清账方案",
                    style = LedgerTheme.typography.cardTitle,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                if (transfers.isNotEmpty()) {
                    Text(
                        text = "${transfers.size} 笔转账",
                        style = LedgerTheme.typography.caption,
                        color = colors.textSecondary
                    )
                }
            }

            if (transfers.isEmpty() && recorded.isEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = colors.income,
                        modifier = Modifier.size(28.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "已全部结清",
                            style = LedgerTheme.typography.sectionTitle,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "当前没有待转账欠款",
                            style = LedgerTheme.typography.caption,
                            color = colors.textSecondary
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "待结清",
                        style = LedgerTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                    FormattedAmountText(
                        cents = pendingTotalCents,
                        style = LedgerTheme.typography.cardAmount,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "最少转账即可清账",
                        style = LedgerTheme.typography.caption,
                        color = colors.textTertiary
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    transfers.forEachIndexed { idx, transfer ->
                        TransferActionRow(
                            transfer = transfer,
                            onMarkPaid = { onMarkPaid(transfer) }
                        )
                        if (idx < transfers.lastIndex || recorded.isNotEmpty()) {
                            LedgerHairlineDivider()
                        }
                    }

                    recorded.forEachIndexed { idx, item ->
                        RecordedSettlementRow(
                            item = item,
                            onUndo = { onUndoSettlement(item.id) }
                        )
                        if (idx < recorded.lastIndex) {
                            LedgerHairlineDivider()
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)
                ) {
                    val shareText = settlement?.shareText.orEmpty().ifBlank {
                        buildFallbackShareText(transfers)
                    }
                    LedgerSecondaryButton(
                        text = "复制催款文案",
                        onClick = { onCopyShareText(shareText) },
                        enabled = shareText.isNotBlank(),
                        modifier = Modifier.weight(1f)
                    )
                    LedgerPrimaryButton(
                        text = "全部清账",
                        onClick = onRequestSettleAll,
                        loading = isSubmitting,
                        height = 44.dp,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (isPrivate) {
                    Text(
                        text = "复制的催款文案包含实际金额",
                        style = LedgerTheme.typography.caption,
                        color = colors.textTertiary
                    )
                }
            }
        }
    }
}

@Composable
private fun TransferActionRow(
    transfer: TransferItemOut,
    onMarkPaid: () -> Unit
) {
    val colors = LedgerTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MemberAvatar(name = transfer.fromMember, size = 28.dp)
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = transfer.fromMember,
                style = LedgerTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = "转给",
                tint = colors.textTertiary,
                modifier = Modifier
                    .padding(horizontal = 6.dp)
                    .size(16.dp)
            )
            MemberAvatar(name = transfer.toMember, size = 28.dp)
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = transfer.toMember,
                style = LedgerTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            FormattedAmountText(
                cents = transfer.amountCents,
                style = LedgerTheme.typography.listAmount,
                color = colors.textPrimary
            )
        }
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            TextButton(
                onClick = onMarkPaid,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text("标记已还", style = LedgerTheme.typography.chip, color = colors.brand)
            }
        }
    }
}

@Composable
private fun RecordedSettlementRow(
    item: SplitSettlementOut,
    onUndo: () -> Unit
) {
    val colors = LedgerTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "${item.fromMember} → ${item.toMember}",
            style = LedgerTheme.typography.bodySmall,
            color = colors.textTertiary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        LedgerBadge(
            text = "已还",
            containerColor = colors.incomeContainer,
            contentColor = colors.onIncomeContainer
        )
        Spacer(modifier = Modifier.width(8.dp))
        FormattedAmountText(
            cents = item.amountCents,
            style = LedgerTheme.typography.bodySmall,
            color = colors.textTertiary,
            textDecoration = TextDecoration.LineThrough
        )
        TextButton(
            onClick = onUndo,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
        ) {
            Text("撤销", style = LedgerTheme.typography.caption, color = colors.brand)
        }
    }
}

@Composable
private fun SplitBillRow(
    bill: SplitBillOut,
    onDelete: () -> Unit
) {
    val colors = LedgerTheme.colors
    val participantCount = bill.perPersonCents.size.coerceAtLeast(1)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CategoryIcon(category = if (bill.title.contains("外卖")) "外卖" else "餐饮")
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = bill.title.ifBlank { "分账单" },
                    style = LedgerTheme.typography.listTitle,
                    color = colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (bill.isSettled) {
                    LedgerBadge(
                        text = "已清账",
                        containerColor = colors.incomeContainer,
                        contentColor = colors.onIncomeContainer
                    )
                }
                if (bill.syncedTransactionId != null) {
                    LedgerBadge(
                        text = "已入账本",
                        containerColor = colors.brandContainer,
                        contentColor = colors.onBrandContainer
                    )
                }
            }
            Text(
                text = "${bill.payerName}付款  ${participantCount}人  ${bill.billDate.take(10)}",
                style = LedgerTheme.typography.caption,
                color = colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        FormattedAmountText(
            cents = bill.totalCents,
            style = LedgerTheme.typography.listAmount,
            color = colors.textPrimary
        )
        IconButton(
            onClick = onDelete,
            modifier = Modifier.size(32.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Delete,
                contentDescription = "删除分账单",
                tint = colors.textTertiary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GroupPickerSheet(
    groups: List<SplitGroupOut>,
    selectedGroupId: Int?,
    onSelectGroup: (Int) -> Unit,
    onCreateNew: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LedgerTheme.colors
    val layout = LedgerTheme.layout
    val isPrivate = LedgerTheme.isPrivacyMode
    val activeCurrency = LedgerTheme.currency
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
            LedgerSheetPickerHeader(title = stringResource(R.string.splits_title), onClose = onDismiss)
            LedgerCardList {
                groups.forEachIndexed { idx, group ->
                    val isSelected = group.id == selectedGroupId
                    val totalStr = if (isPrivate) {
                        "${activeCurrency.symbol}${AmountFormatter.MASK}"
                    } else {
                        AmountFormatter.formatAbsolute(group.unsettledTotalCents, currency = activeCurrency)
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectGroup(group.id) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OverlappingAvatars(members = group.members)
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = group.name,
                                style = LedgerTheme.typography.listTitle,
                                color = colors.textPrimary
                            )
                            Text(
                                text = "${group.members.size} 人   待结清 $totalStr",
                                style = LedgerTheme.typography.caption,
                                color = colors.textSecondary
                            )
                        }
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = "当前选中",
                                tint = colors.brand,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    if (idx < groups.lastIndex) {
                        LedgerHairlineDivider(startIndent = 16.dp)
                    }
                }
            }
            LedgerSecondaryButton(
                text = "新建分账组",
                onClick = onCreateNew,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreateGroupSheet(
    isSubmitting: Boolean,
    onCreate: (name: String, rawMembers: String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LedgerTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember { mutableStateOf("") }
    var members by remember { mutableStateOf("") }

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
            verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)
        ) {
            LedgerSheetFormHeader(
                title = "新建分账组",
                primaryLabel = if (isSubmitting) "创建中…" else "创建",
                primaryEnabled = !isSubmitting && name.isNotBlank() && members.isNotBlank(),
                onCancel = onDismiss,
                onPrimary = { onCreate(name, members) }
            )
            LedgerTextField(
                value = name,
                onValueChange = { name = it },
                label = "组名称",
                placeholder = "例如：302 宿舍、周末聚餐"
            )
            LedgerTextField(
                value = members,
                onValueChange = { members = it },
                label = "成员姓名（2–20 人）",
                placeholder = "用空格或逗号隔开，例如：我 张伟 李明 王浩",
                helperText = "支持中文逗号、英文逗号、顿号或空格分隔"
            )
        }
    }
}

@Composable
private fun SplitsSkeleton() {
    Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)) {
        SkeletonBox(modifier = Modifier.width(150.dp).height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)) {
            repeat(3) {
                SkeletonBox(modifier = Modifier.weight(1f).height(80.dp))
            }
        }
        SkeletonBox(modifier = Modifier.fillMaxWidth().height(200.dp), shape = LedgerShapes.lg)
    }
}

private fun buildFallbackShareText(transfers: List<TransferItemOut>): String {
    if (transfers.isEmpty()) return ""
    return buildString {
        appendLine("【轻账校园】本期宿舍分账清账方案：")
        transfers.forEach { t ->
            appendLine("- ${t.fromMember} 转给 ${t.toMember} ${AmountFormatter.formatAbsolute(t.amountCents)}")
        }
    }.trim()
}

private fun copyTextToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText("campus_ledger_split", text))
}
