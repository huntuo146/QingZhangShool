package com.campusledger.app.ui.legal

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.campusledger.app.R
import com.campusledger.app.core.AppPermissionKey
import com.campusledger.app.core.AppPermissionSpec
import com.campusledger.app.core.AppPermissionStatus
import com.campusledger.app.core.AppPermissions
import com.campusledger.app.ui.components.BannerTone
import com.campusledger.app.ui.components.LedgerBanner
import com.campusledger.app.ui.components.LedgerCardInset
import com.campusledger.app.ui.components.LedgerCardList
import com.campusledger.app.ui.components.LedgerHairlineDivider
import com.campusledger.app.ui.components.LedgerOutlineButton
import com.campusledger.app.ui.components.LedgerPrimaryButton
import com.campusledger.app.ui.components.LedgerSheetPickerHeader
import com.campusledger.app.ui.components.SegmentedControl
import com.campusledger.app.ui.theme.LedgerShapes
import com.campusledger.app.ui.theme.LedgerSpacing
import com.campusledger.app.ui.theme.LedgerTheme

enum class LegalDocumentTab {
    USER_AGREEMENT,
    PRIVACY_POLICY
}

/**
 * 首次进入应用前的《用户服务协议》与《隐私保护政策》弹窗（完全沿用 2.0 视觉规范）。
 *
 * - 未同意前不可通过返回键或点击空白处跳过
 * - 清晰告知最小必要信息收集、账单/AI 强脱敏及系统权限用途
 * - 点击「暂不同意」时给出合规二次确认，支持重新查看或退出应用
 */
@Composable
fun UserAgreementGateDialog(
    onAgree: () -> Unit,
    onDeclineExit: () -> Unit
) {
    val colors = LedgerTheme.colors
    var readingDoc by remember { mutableStateOf<LegalDocumentTab?>(null) }
    var showDeclineConfirm by remember { mutableStateOf(false) }
    val permissionSpecs = remember { AppPermissions.requiredSpecs() }

    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LedgerSpacing.s20),
            shape = LedgerShapes.dialog,
            color = colors.sheet,
            border = BorderStroke(0.5.dp, colors.hairline),
            shadowElevation = 0.dp,
            tonalElevation = 0.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(LedgerSpacing.s24)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_brand_logo),
                        contentDescription = "轻账校园",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(0.5.dp, colors.hairline, RoundedCornerShape(12.dp))
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "欢迎使用轻账校园",
                            style = LedgerTheme.typography.barTitle,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "用户协议与隐私保护声明",
                            style = LedgerTheme.typography.caption,
                            color = colors.textSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(LedgerSpacing.s16))

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)
                ) {
                    Text(
                        text = "在您进入应用前，请仔细阅读并理解以下说明。我们严格遵循合法、正当、最小必要原则保护您的账单数据与个人隐私：",
                        style = LedgerTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )

                    LedgerCardInset(
                        contentPadding = PaddingValues(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            AgreementBullet(
                                title = "1. 仅收集必要信息",
                                body = "仅收集实现账号登录、个人记账、宿舍分账及云同步所必需的最少信息（用户名与您主动录入的账单记录），不收集通讯录、位置、设备识别码等无关信息，无任何第三方广告追踪。"
                            )
                            LedgerHairlineDivider()
                            AgreementBullet(
                                title = "2. 账单隐私强脱敏",
                                body = "导入微信/支付宝账单或使用 AI 消费顾问时，默认对姓名、手机号、银行卡号、交易单号与敏感备注进行脱敏处理；您填写的 AI API Key 仅加密保存在本机，服务端零落盘、不留日志。"
                            )
                            LedgerHairlineDivider()
                            val permSummary = permissionSpecs.joinToString("；") {
                                "${it.title}（${it.usageDescription}）"
                            }
                            AgreementBullet(
                                title = "3. 系统权限申请说明",
                                body = "同意协议后，应用将按安卓规范向您申请：$permSummary。您可自主选择拒绝，拒绝后仅影响对应功能，不影响手动记账与账单查看，也可随时在「设置」中重新管理。"
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "阅读《用户服务协议》",
                            style = LedgerTheme.typography.caption.copy(
                                fontWeight = FontWeight.Medium,
                                textDecoration = TextDecoration.Underline
                            ),
                            color = colors.brand,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { readingDoc = LegalDocumentTab.USER_AGREEMENT }
                                .padding(vertical = 4.dp)
                        )
                        Text(
                            text = "阅读《隐私保护政策》",
                            style = LedgerTheme.typography.caption.copy(
                                fontWeight = FontWeight.Medium,
                                textDecoration = TextDecoration.Underline
                            ),
                            color = colors.brand,
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { readingDoc = LegalDocumentTab.PRIVACY_POLICY }
                                .padding(vertical = 4.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(LedgerSpacing.s20))

                LedgerPrimaryButton(
                    text = "同意并继续",
                    onClick = onAgree,
                    height = 48.dp,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(6.dp))

                TextButton(
                    onClick = { showDeclineConfirm = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "暂不同意",
                        style = LedgerTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }
            }
        }
    }

    readingDoc?.let { tab ->
        LegalDocumentSheet(
            initialTab = tab,
            onDismiss = { readingDoc = null }
        )
    }

    if (showDeclineConfirm) {
        AlertDialog(
            onDismissRequest = { showDeclineConfirm = false },
            containerColor = colors.sheet,
            shape = LedgerShapes.dialog,
            title = {
                Text(
                    text = "需要您的同意才能继续",
                    style = LedgerTheme.typography.barTitle,
                    color = colors.textPrimary
                )
            },
            text = {
                Text(
                    text = "很遗憾，若您不同意《用户服务协议》与《隐私保护政策》，我们将无法为您提供记账、分账及同步服务。您可以重新查看条款，或选择退出应用。",
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = { showDeclineConfirm = false }) {
                    Text("重新查看", style = LedgerTheme.typography.label, color = colors.brand)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showDeclineConfirm = false
                        onDeclineExit()
                    }
                ) {
                    Text("退出应用", style = LedgerTheme.typography.body, color = colors.textSecondary)
                }
            }
        )
    }
}

/**
 * 权限被拒绝后的明确提示弹窗（沿用 2.0 Dialog 样式）。
 *
 * 告知用户具体哪些权限被拒绝、可能导致的功能异常，并给出「重新授权 / 前往系统设置」与「先去使用」清晰分支。
 */
@Composable
fun PermissionDeniedNoticeDialog(
    deniedSpecs: List<AppPermissionSpec>,
    permanentlyDenied: Boolean,
    onRetryRequest: () -> Unit,
    onOpenSystemSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LedgerTheme.colors
    val deniedNames = remember(deniedSpecs) { AppPermissions.formatDeniedNames(deniedSpecs) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LedgerSpacing.s20),
            shape = LedgerShapes.dialog,
            color = colors.sheet,
            border = BorderStroke(0.5.dp, colors.hairline),
            shadowElevation = 0.dp,
            tonalElevation = 0.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(LedgerSpacing.s24),
                verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(colors.warningContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = colors.warning,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "部分权限已被拒绝",
                            style = LedgerTheme.typography.barTitle,
                            color = colors.textPrimary
                        )
                        Text(
                            text = "该权限拒绝可能导致部分功能异常",
                            style = LedgerTheme.typography.caption,
                            color = colors.warning
                        )
                    }
                }

                Text(
                    text = "您拒绝了「$deniedNames」权限。以下功能可能因此无法正常使用，您可随时在「设置 → 一键获取权限」中重新开启：",
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary
                )

                LedgerCardInset(
                    contentPadding = PaddingValues(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        deniedSpecs.forEachIndexed { idx, spec ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                Icon(
                                    imageVector = permissionIcon(spec.key),
                                    contentDescription = null,
                                    tint = colors.warning,
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .size(18.dp)
                                )
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = spec.title,
                                        style = LedgerTheme.typography.label,
                                        color = colors.textPrimary
                                    )
                                    Text(
                                        text = spec.deniedImpact,
                                        style = LedgerTheme.typography.caption,
                                        color = colors.textSecondary
                                    )
                                }
                            }
                            if (idx < deniedSpecs.lastIndex) {
                                LedgerHairlineDivider()
                            }
                        }
                    }
                }

                if (permanentlyDenied) {
                    Text(
                        text = "系统已限制重复弹窗，请前往系统「应用权限」页面手动允许，返回应用后将自动生效。",
                        style = LedgerTheme.typography.caption,
                        color = colors.textTertiary
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LedgerPrimaryButton(
                        text = if (permanentlyDenied) "前往系统设置开启" else "重新授权",
                        onClick = {
                            if (permanentlyDenied) onOpenSystemSettings() else onRetryRequest()
                        },
                        height = 46.dp,
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "先去使用",
                            style = LedgerTheme.typography.bodySmall,
                            color = colors.textSecondary
                        )
                    }
                }
            }
        }
    }
}

/**
 * 设置页「权限详情与一键获取」底部 Sheet（完全沿用 2.0 Sheet + 分组卡片风格）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionStatusSheet(
    statuses: List<AppPermissionStatus>,
    permanentlyDenied: Boolean,
    onRequestMissing: () -> Unit,
    onOpenSystemSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LedgerTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val missingCount = statuses.count { !it.isGranted }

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
                .navigationBarsPadding()
                .padding(horizontal = LedgerSpacing.s20)
                .padding(bottom = LedgerSpacing.s24),
            verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)
        ) {
            LedgerSheetPickerHeader(title = "应用权限管理", onClose = onDismiss)

            if (missingCount == 0) {
                LedgerBanner(
                    title = "所有运行所需权限均已授权，拍照 OCR、相册选图与预算提醒均可正常使用。",
                    tone = BannerTone.Success
                )
            } else {
                LedgerBanner(
                    title = "还有 $missingCount 项权限未开启，拒绝权限可能导致对应功能异常。",
                    tone = BannerTone.Warning
                )
            }

            LedgerCardList {
                statuses.forEachIndexed { idx, item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(
                                    if (item.isGranted) colors.incomeContainer else colors.warningContainer
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = permissionIcon(item.spec.key),
                                contentDescription = null,
                                tint = if (item.isGranted) colors.income else colors.warning,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = item.spec.title,
                                style = LedgerTheme.typography.body.copy(fontWeight = FontWeight.Medium),
                                color = colors.textPrimary
                            )
                            Text(
                                text = item.spec.usageDescription,
                                style = LedgerTheme.typography.caption,
                                color = colors.textSecondary
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (item.isGranted) colors.incomeContainer else colors.warningContainer,
                            shadowElevation = 0.dp,
                            tonalElevation = 0.dp
                        ) {
                            Text(
                                text = if (item.isGranted) "已开启" else "未开启",
                                style = LedgerTheme.typography.caption.copy(fontWeight = FontWeight.Medium),
                                color = if (item.isGranted) colors.onIncomeContainer else colors.onWarningContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    if (idx < statuses.lastIndex) {
                        LedgerHairlineDivider(startIndent = 64.dp)
                    }
                }
            }

            if (missingCount > 0) {
                if (permanentlyDenied) {
                    Text(
                        text = "部分权限已被系统设为「不再询问」，请前往系统应用设置中开启，返回后将自动刷新状态。",
                        style = LedgerTheme.typography.caption,
                        color = colors.textTertiary
                    )
                    LedgerPrimaryButton(
                        text = "前往系统设置开启",
                        onClick = onOpenSystemSettings,
                        height = 48.dp,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LedgerOutlineButton(
                        text = "再次尝试应用内授权",
                        onClick = onRequestMissing,
                        height = 44.dp,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    LedgerPrimaryButton(
                        text = "一键获取未开启权限",
                        onClick = onRequestMissing,
                        height = 48.dp,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LedgerOutlineButton(
                        text = "前往系统权限设置",
                        onClick = onOpenSystemSettings,
                        height = 44.dp,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                LedgerOutlineButton(
                    text = "前往系统权限设置",
                    onClick = onOpenSystemSettings,
                    height = 44.dp,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/**
 * 完整版《用户服务协议》与《隐私保护政策》阅读 Sheet（支持启动弹窗与设置页复用）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LegalDocumentSheet(
    initialTab: LegalDocumentTab = LegalDocumentTab.PRIVACY_POLICY,
    onDismiss: () -> Unit
) {
    val colors = LedgerTheme.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var currentTab by remember(initialTab) { mutableStateOf(initialTab) }
    val scrollState = rememberScrollState()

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
                .navigationBarsPadding()
                .padding(horizontal = LedgerSpacing.s20)
                .padding(bottom = LedgerSpacing.s24),
            verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)
        ) {
            LedgerSheetPickerHeader(title = "协议与隐私说明", onClose = onDismiss)

            SegmentedControl(
                options = listOf(
                    LegalDocumentTab.USER_AGREEMENT to "用户服务协议",
                    LegalDocumentTab.PRIVACY_POLICY to "隐私保护政策"
                ),
                selected = currentTab,
                onSelect = { currentTab = it },
                height = 38.dp,
                modifier = Modifier.fillMaxWidth()
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)
            ) {
                if (currentTab == LegalDocumentTab.USER_AGREEMENT) {
                    LegalSection(
                        title = "一、服务内容与适用范围",
                        body = "「轻账校园」面向在校学生及日常个人用户提供记账管理、消费洞察、宿舍 AA 分账、小票/外卖截图 OCR 识别、微信/支付宝账单导入及可选 AI 消费复盘服务。您点击同意并开始使用本应用，即视为已阅读并同意遵守本协议。"
                    )
                    LegalSection(
                        title = "二、账号安全与数据归属",
                        body = "您注册并使用的账号及其名下录入的个人账单、预算与分账记录归您本人所有。请妥善保管您的账号密码与自配的第三方 AI API Key，不要将账号凭证泄露给他人。您可随时在应用内新增、修改、删除记录或退出登录。"
                    )
                    LegalSection(
                        title = "三、AI 顾问与第三方接口说明",
                        body = "AI 消费顾问采用「用户自配模型接口（BYOK）」模式，您可自由选择兼容 OpenAI 接口规范的模型服务商或仅使用内置离线规则简报。AI 生成的消费建议仅供参考，不构成任何金融、投资或法律意见。"
                    )
                    LegalSection(
                        title = "四、合法合规使用规范",
                        body = "请确保您上传的账单截图、导入文件与备注内容合法合规，不包含侵犯他人隐私或违反法律法规的信息。因网络波动、第三方模型服务商限流或不可抗力导致的临时服务中断，我们将尽快协助恢复。"
                    )
                } else {
                    LegalSection(
                        title = "一、我们仅收集实现功能所需的最少信息",
                        body = "我们严格恪守「最小必要」原则：仅收集账号登录所需的用户名/密码凭证（服务端加密摘要存储），以及您主动录入或导入的记账/分账明细。我们不收集通讯录、精准定位、通话记录、短信、设备 IMEI/MAC 等无关个人信息，也不接入任何第三方广告或营销追踪 SDK。"
                    )
                    LegalSection(
                        title = "二、账单隐私脱敏与密钥安全",
                        body = "1）导入微信/支付宝账单文件及发起 AI 消费分析时，默认开启强隐私脱敏机制，自动隐藏或替换其中的真实姓名、手机号、银行卡号、交易流水号及敏感备注字段。\n" +
                            "2）应用内提供「金额隐私遮挡」开关，开启后首页与账单列表金额显示为 ¥****，方便在宿舍、教室等公共场合防窥查看。\n" +
                            "3）您填写的第三方 AI API Key 仅通过 Android Jetpack EncryptedSharedPreferences 加密存储于本机，仅在发起分析时按需透传，服务端绝不落盘、绝不记录日志。"
                    )
                    LegalSection(
                        title = "三、安卓系统权限使用清单",
                        body = "• 相机权限（CAMERA）：仅在您主动点击「拍小票」进行 OCR 识别时调用，不会在后台静默拍照。\n" +
                            "• 相册与图片权限（READ_MEDIA_IMAGES / READ_EXTERNAL_STORAGE）：仅在您主动选取外卖、超市或支付截图及导入账单文件时读取所选内容。\n" +
                            "• 通知权限（POST_NOTIFICATIONS，Android 13+）：仅用于本月消费接近或超出预算阈值时向您发出预警提醒。\n" +
                            "• 网络权限（INTERNET）：用于账单云端同步、多人分账协作与 OCR/AI 接口请求。\n" +
                            "以上运行时权限均需经您明确同意，拒绝后不会强制退出应用，仅影响对应单项功能。"
                    )
                    LegalSection(
                        title = "四、您的隐私控制权",
                        body = "您可以随时在「设置」中清理本机 OCR 临时图片缓存、开启/关闭发送前隐私脱敏与金额隐私遮挡、清除模拟数据、撤回或重新开启系统权限。如对隐私保护有任何疑问，可通过项目开源仓库渠道反馈。"
                    )
                }
            }

            LedgerPrimaryButton(
                text = "我知道了",
                onClick = onDismiss,
                height = 46.dp,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun AgreementBullet(
    title: String,
    body: String
) {
    val colors = LedgerTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = title,
            style = LedgerTheme.typography.label,
            color = colors.textPrimary
        )
        Text(
            text = body,
            style = LedgerTheme.typography.caption,
            color = colors.textSecondary
        )
    }
}

@Composable
private fun LegalSection(
    title: String,
    body: String
) {
    val colors = LedgerTheme.colors
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Security,
                contentDescription = null,
                tint = colors.brand,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = title,
                style = LedgerTheme.typography.label,
                color = colors.textPrimary
            )
        }
        Text(
            text = body,
            style = LedgerTheme.typography.bodySmall,
            color = colors.textSecondary
        )
    }
}

private fun permissionIcon(key: AppPermissionKey): ImageVector = when (key) {
    AppPermissionKey.CAMERA -> Icons.Rounded.PhotoCamera
    AppPermissionKey.MEDIA_IMAGES -> Icons.Rounded.PhotoLibrary
    AppPermissionKey.NOTIFICATIONS -> Icons.Rounded.NotificationsNone
}
