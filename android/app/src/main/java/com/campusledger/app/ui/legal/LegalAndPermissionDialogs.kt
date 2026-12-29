package com.campusledger.app.ui.legal

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.campusledger.app.R
import com.campusledger.app.core.AppPermissionKey
import com.campusledger.app.core.AppPermissionSpec
import com.campusledger.app.core.AppPermissionStatus
import com.campusledger.app.core.AppPermissions
import com.campusledger.app.ui.components.BannerTone
import com.campusledger.app.ui.components.LanguageQuickPill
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
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UserAgreementGateDialog(
    onAgree: () -> Unit,
    onDeclineExit: () -> Unit,
    onChangeLanguage: (() -> Unit)? = null
) {
    val colors = LedgerTheme.colors
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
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
        CompositionLocalProvider(
            LocalContext provides context,
            LocalConfiguration provides configuration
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
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_brand_logo),
                        contentDescription = stringResource(R.string.app_name),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .border(0.5.dp, colors.hairline, RoundedCornerShape(12.dp))
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.legal_welcome_title),
                            style = LedgerTheme.typography.barTitle,
                            color = colors.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.legal_welcome_subtitle),
                            style = LedgerTheme.typography.caption,
                            color = colors.textSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (onChangeLanguage != null) {
                        LanguageQuickPill(
                            languageTag = LedgerTheme.languageTag,
                            onClick = onChangeLanguage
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
                        text = stringResource(R.string.legal_welcome_intro),
                        style = LedgerTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )

                    LedgerCardInset(
                        contentPadding = PaddingValues(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            AgreementBullet(
                                title = stringResource(R.string.legal_bullet_1_title),
                                body = stringResource(R.string.legal_bullet_1_body)
                            )
                            LedgerHairlineDivider()
                            AgreementBullet(
                                title = stringResource(R.string.legal_bullet_2_title),
                                body = stringResource(R.string.legal_bullet_2_body)
                            )
                            LedgerHairlineDivider()
                            val permSummary = permissionSpecs.joinToString("; ") { spec ->
                                "${AppPermissions.localizedTitle(context, spec)} (${AppPermissions.localizedUsage(context, spec)})"
                            }
                            AgreementBullet(
                                title = stringResource(R.string.legal_bullet_3_title),
                                body = stringResource(R.string.legal_bullet_3_body_fmt, permSummary)
                            )
                        }
                    }

                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.legal_read_user_agreement),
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
                            text = stringResource(R.string.legal_read_privacy_policy),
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
                    text = stringResource(R.string.legal_agree_continue),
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
                        text = stringResource(R.string.legal_decline),
                        style = LedgerTheme.typography.bodySmall,
                        color = colors.textSecondary
                    )
                }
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
                    text = stringResource(R.string.legal_decline_title),
                    style = LedgerTheme.typography.barTitle,
                    color = colors.textPrimary
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.legal_decline_body),
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            },
            confirmButton = {
                TextButton(onClick = { showDeclineConfirm = false }) {
                    Text(
                        stringResource(R.string.legal_review_again),
                        style = LedgerTheme.typography.label,
                        color = colors.brand
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showDeclineConfirm = false
                        onDeclineExit()
                    }
                ) {
                    Text(
                        stringResource(R.string.legal_exit_app),
                        style = LedgerTheme.typography.body,
                        color = colors.textSecondary
                    )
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
    val context = LocalContext.current
    val deniedNames = remember(deniedSpecs, LedgerTheme.languageTag) {
        AppPermissions.formatLocalizedDeniedNames(context, deniedSpecs)
    }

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
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.perm_denied_title),
                            style = LedgerTheme.typography.barTitle,
                            color = colors.textPrimary
                        )
                        Text(
                            text = stringResource(R.string.perm_denied_subtitle),
                            style = LedgerTheme.typography.caption,
                            color = colors.warning
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.perm_denied_body_fmt, deniedNames),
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
                                        text = AppPermissions.localizedTitle(context, spec),
                                        style = LedgerTheme.typography.label,
                                        color = colors.textPrimary
                                    )
                                    Text(
                                        text = AppPermissions.localizedDeniedImpact(context, spec),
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
                        text = stringResource(R.string.perm_permanently_denied_hint),
                        style = LedgerTheme.typography.caption,
                        color = colors.textTertiary
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LedgerPrimaryButton(
                        text = stringResource(
                            if (permanentlyDenied) R.string.perm_open_system_settings
                            else R.string.perm_retry_request
                        ),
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
                            text = stringResource(R.string.perm_use_anyway),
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
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val missingCount = statuses.count { !it.isGranted }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.sheet,
        shape = LedgerShapes.sheetTop,
        scrimColor = colors.scrim
    ) {
        CompositionLocalProvider(
            LocalContext provides context,
            LocalConfiguration provides configuration
        ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = LedgerSpacing.s20)
                .padding(bottom = LedgerSpacing.s24),
            verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)
        ) {
            LedgerSheetPickerHeader(
                title = stringResource(R.string.perm_sheet_title),
                onClose = onDismiss
            )

            if (missingCount == 0) {
                LedgerBanner(
                    title = stringResource(R.string.perm_all_ready_banner),
                    tone = BannerTone.Success
                )
            } else {
                LedgerBanner(
                    title = stringResource(R.string.perm_missing_banner_fmt, missingCount),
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
                                text = AppPermissions.localizedTitle(context, item.spec),
                                style = LedgerTheme.typography.body.copy(fontWeight = FontWeight.Medium),
                                color = colors.textPrimary
                            )
                            Text(
                                text = AppPermissions.localizedUsage(context, item.spec),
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
                                text = stringResource(
                                    if (item.isGranted) R.string.common_enabled else R.string.common_disabled
                                ),
                                style = LedgerTheme.typography.caption.copy(fontWeight = FontWeight.Medium),
                                color = if (item.isGranted) colors.onIncomeContainer else colors.onWarningContainer,
                                maxLines = 1,
                                softWrap = false,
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
                        text = stringResource(R.string.perm_permanently_denied_hint),
                        style = LedgerTheme.typography.caption,
                        color = colors.textTertiary
                    )
                    LedgerPrimaryButton(
                        text = stringResource(R.string.perm_open_system_settings),
                        onClick = onOpenSystemSettings,
                        height = 48.dp,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LedgerOutlineButton(
                        text = stringResource(R.string.perm_try_in_app),
                        onClick = onRequestMissing,
                        height = 44.dp,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    LedgerPrimaryButton(
                        text = stringResource(R.string.perm_grant_missing),
                        onClick = onRequestMissing,
                        height = 48.dp,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LedgerOutlineButton(
                        text = stringResource(R.string.perm_open_system_short),
                        onClick = onOpenSystemSettings,
                        height = 44.dp,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                LedgerOutlineButton(
                    text = stringResource(R.string.perm_open_system_short),
                    onClick = onOpenSystemSettings,
                    height = 44.dp,
                    modifier = Modifier.fillMaxWidth()
                )
            }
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
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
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
        CompositionLocalProvider(
            LocalContext provides context,
            LocalConfiguration provides configuration
        ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = LedgerSpacing.s20)
                .padding(bottom = LedgerSpacing.s24),
            verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)
        ) {
            LedgerSheetPickerHeader(
                title = stringResource(R.string.legal_sheet_title),
                onClose = onDismiss
            )

            SegmentedControl(
                options = listOf(
                    LegalDocumentTab.USER_AGREEMENT to stringResource(R.string.legal_tab_user_agreement),
                    LegalDocumentTab.PRIVACY_POLICY to stringResource(R.string.legal_tab_privacy_policy)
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
                        title = stringResource(R.string.legal_ua_s1_title),
                        body = stringResource(R.string.legal_ua_s1_body)
                    )
                    LegalSection(
                        title = stringResource(R.string.legal_ua_s2_title),
                        body = stringResource(R.string.legal_ua_s2_body)
                    )
                    LegalSection(
                        title = stringResource(R.string.legal_ua_s3_title),
                        body = stringResource(R.string.legal_ua_s3_body)
                    )
                    LegalSection(
                        title = stringResource(R.string.legal_ua_s4_title),
                        body = stringResource(R.string.legal_ua_s4_body)
                    )
                } else {
                    LegalSection(
                        title = stringResource(R.string.legal_pp_s1_title),
                        body = stringResource(R.string.legal_pp_s1_body)
                    )
                    LegalSection(
                        title = stringResource(R.string.legal_pp_s2_title),
                        body = stringResource(R.string.legal_pp_s2_body)
                    )
                    LegalSection(
                        title = stringResource(R.string.legal_pp_s3_title),
                        body = stringResource(R.string.legal_pp_s3_body)
                    )
                    LegalSection(
                        title = stringResource(R.string.legal_pp_s4_title),
                        body = stringResource(R.string.legal_pp_s4_body)
                    )
                }
            }

            LedgerPrimaryButton(
                text = stringResource(R.string.common_got_it),
                onClick = onDismiss,
                height = 46.dp,
                modifier = Modifier.fillMaxWidth()
            )
        }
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
