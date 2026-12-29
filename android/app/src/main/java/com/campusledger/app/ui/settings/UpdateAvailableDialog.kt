package com.campusledger.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.campusledger.app.BuildConfig
import com.campusledger.app.R
import com.campusledger.app.core.AppReleaseInfo
import com.campusledger.app.core.AppUpdateManager
import com.campusledger.app.core.ReleaseNoteBlock
import com.campusledger.app.core.ReleaseNoteSpan
import com.campusledger.app.core.ReleaseNoteSpanStyle
import com.campusledger.app.core.ReleaseNotesParser
import com.campusledger.app.ui.components.BannerTone
import com.campusledger.app.ui.components.LedgerBanner
import com.campusledger.app.ui.components.LedgerHairlineDivider
import com.campusledger.app.ui.components.LedgerPrimaryButton
import com.campusledger.app.ui.components.LedgerSecondaryButton
import com.campusledger.app.ui.theme.LedgerShapes
import com.campusledger.app.ui.theme.LedgerSpacing
import com.campusledger.app.ui.theme.LedgerTheme

/**
 * 原生卡片化版本更新弹窗：
 * - 顶部版本跃迁徽章 + 安装包体积 + 下载通道标签
 * - 中间使用 [ReleaseNotesParser] 将 Markdown 更新日志渲染为层次分明的原生小节与要点列表
 * - 底部内置下载进度、签名冲突友好提示（旧测试签名升级引导）与主次操作按钮
 * - 平板大屏自动约束最大宽度 500dp，保持清爽精致的视觉比例
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UpdateAvailableDialog(
    release: AppReleaseInfo,
    isDownloading: Boolean,
    downloadedBytes: Long,
    totalBytes: Long,
    alreadyDownloaded: Boolean,
    useChinaMirror: Boolean,
    errorMessage: String?,
    signatureMismatchDetected: Boolean,
    onDismiss: () -> Unit,
    onPrimaryAction: () -> Unit,
    onOpenReleasePage: () -> Unit
) {
    val colors = LedgerTheme.colors
    val parsedBlocks = remember(release.releaseNotes) {
        ReleaseNotesParser.parse(release.releaseNotes)
    }
    val progress = if (totalBytes > 0L) {
        (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
    } else {
        null
    }

    Dialog(
        onDismissRequest = {
            if (!isDownloading) onDismiss()
        },
        properties = DialogProperties(
            dismissOnBackPress = !isDownloading,
            dismissOnClickOutside = !isDownloading,
            usePlatformDefaultWidth = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 24.dp)
                .widthIn(max = 500.dp),
            shape = LedgerShapes.dialog,
            color = colors.sheet,
            tonalElevation = 0.dp,
            shadowElevation = if (colors.isDark) 0.dp else 12.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (colors.isDark) {
                            Modifier.border(0.75.dp, colors.stroke, LedgerShapes.dialog)
                        } else {
                            Modifier
                        }
                    )
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 1. 顶部品牌图标 + 标题 + 版本跃迁胶囊
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(LedgerShapes.md)
                            .background(colors.brandContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = colors.brand,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.update_new_version_title),
                            style = LedgerTheme.typography.sectionTitle,
                            color = colors.textPrimary
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            UpdateMetaChip(
                                text = "v${BuildConfig.VERSION_NAME} → ${release.tagName}",
                                highlighted = true
                            )
                            if (release.apkSizeBytes > 0L) {
                                UpdateMetaChip(
                                    text = AppUpdateManager.formatFileSize(release.apkSizeBytes),
                                    highlighted = false
                                )
                            }
                            if (useChinaMirror) {
                                UpdateMetaChip(
                                    text = stringResource(R.string.update_mirror_chip),
                                    highlighted = false
                                )
                            }
                        }
                    }
                }

                // 2. 结构化原生排版更新说明阅读区
                if (parsedBlocks.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .clip(LedgerShapes.md)
                            .background(colors.fieldFill)
                            .border(0.5.dp, colors.hairline, LedgerShapes.md)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        parsedBlocks.forEachIndexed { index, block ->
                            when (block) {
                                is ReleaseNoteBlock.SectionHeading -> {
                                    if (index > 0) {
                                        Spacer(modifier = Modifier.height(2.dp))
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(3.dp)
                                                .height(14.dp)
                                                .clip(CircleShape)
                                                .background(colors.brand)
                                        )
                                        Text(
                                            text = block.title,
                                            style = LedgerTheme.typography.listTitle.copy(
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            color = colors.textPrimary
                                        )
                                    }
                                }

                                is ReleaseNoteBlock.BulletItem -> {
                                    val startIndent = if (block.indentLevel > 0) 14.dp else 0.dp
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = startIndent),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .padding(top = 8.dp)
                                                .size(if (block.indentLevel > 0) 4.dp else 5.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (block.indentLevel > 0) colors.textTertiary else colors.brand
                                                )
                                        )
                                        Text(
                                            text = buildStyledNoteText(block.spans),
                                            style = LedgerTheme.typography.bodySmall.copy(
                                                lineHeight = 20.sp
                                            ),
                                            color = colors.textPrimary,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }

                                is ReleaseNoteBlock.Paragraph -> {
                                    Text(
                                        text = buildStyledNoteText(block.spans),
                                        style = LedgerTheme.typography.bodySmall.copy(
                                            lineHeight = 20.sp
                                        ),
                                        color = colors.textSecondary
                                    )
                                }
                            }
                        }
                    }
                }

                // 3. 签名不一致友好提示（仅旧随机测试签名升级至固定正式签名时触发）
                if (signatureMismatchDetected) {
                    LedgerBanner(
                        title = stringResource(R.string.update_sig_mismatch_title),
                        subtitle = stringResource(R.string.update_sig_mismatch_body),
                        tone = BannerTone.Warning,
                        actionLabel = stringResource(R.string.update_browser_download),
                        onAction = onOpenReleasePage
                    )
                }

                // 4. 下载进度区
                if (isDownloading) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(LedgerShapes.sm)
                            .background(colors.fieldFill)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CloudDownload,
                                contentDescription = null,
                                tint = colors.brand,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = if (progress != null) {
                                    stringResource(R.string.update_downloading_pct_fmt, (progress * 100).toInt())
                                } else {
                                    stringResource(R.string.update_downloading_indet)
                                },
                                style = LedgerTheme.typography.caption.copy(
                                    fontWeight = FontWeight.Medium
                                ),
                                color = colors.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = if (totalBytes > 0L) {
                                    "${AppUpdateManager.formatFileSize(downloadedBytes)} / ${AppUpdateManager.formatFileSize(totalBytes)}"
                                } else {
                                    AppUpdateManager.formatFileSize(downloadedBytes)
                                },
                                style = LedgerTheme.typography.caption,
                                color = colors.textSecondary
                            )
                        }
                        if (progress != null) {
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape),
                                color = colors.brand,
                                trackColor = colors.track,
                                strokeCap = StrokeCap.Round
                            )
                        } else {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape),
                                color = colors.brand,
                                trackColor = colors.track,
                                strokeCap = StrokeCap.Round
                            )
                        }
                    }
                } else if (!signatureMismatchDetected) {
                    Text(
                        text = stringResource(
                            if (useChinaMirror) R.string.update_mirror_footer else R.string.update_direct_footer
                        ),
                        style = LedgerTheme.typography.caption,
                        color = colors.textTertiary
                    )
                }

                // 5. 下载错误提示
                if (!errorMessage.isNullOrBlank()) {
                    LedgerBanner(
                        title = errorMessage,
                        tone = BannerTone.Danger,
                        actionLabel = stringResource(R.string.update_browser_download),
                        onAction = onOpenReleasePage
                    )
                }

                LedgerHairlineDivider()

                // 6. 底部主次操作按钮
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.s12),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LedgerSecondaryButton(
                        text = if (isDownloading) stringResource(R.string.common_cancel) else stringResource(R.string.update_later),
                        onClick = onDismiss,
                        height = 44.dp,
                        modifier = Modifier.weight(0.9f)
                    )
                    LedgerPrimaryButton(
                        text = when {
                            isDownloading -> stringResource(R.string.loading)
                            signatureMismatchDetected -> stringResource(R.string.update_try_install_anyway)
                            alreadyDownloaded -> stringResource(R.string.update_download_now)
                            errorMessage != null -> stringResource(R.string.retry)
                            else -> stringResource(R.string.update_download_now)
                        },
                        enabled = !isDownloading,
                        loading = isDownloading,
                        onClick = onPrimaryAction,
                        height = 44.dp,
                        modifier = Modifier.weight(1.2f)
                    )
                }

                if (!isDownloading && errorMessage.isNullOrBlank() && !signatureMismatchDetected) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        TextButton(
                            onClick = onOpenReleasePage,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.OpenInNew,
                                contentDescription = null,
                                tint = colors.textTertiary,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = stringResource(R.string.update_open_github_release),
                                style = LedgerTheme.typography.caption,
                                color = colors.textTertiary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateMetaChip(
    text: String,
    highlighted: Boolean
) {
    val colors = LedgerTheme.colors
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (highlighted) colors.brandContainer else colors.fieldFill)
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = LedgerTheme.typography.caption.copy(
                fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Medium
            ),
            color = if (highlighted) colors.brand else colors.textSecondary
        )
    }
}

@Composable
private fun buildStyledNoteText(spans: List<ReleaseNoteSpan>): AnnotatedString {
    val colors = LedgerTheme.colors
    return buildAnnotatedString {
        spans.forEach { span ->
            when (span.style) {
                ReleaseNoteSpanStyle.PLAIN -> append(span.text)
                ReleaseNoteSpanStyle.BOLD -> {
                    withStyle(
                        SpanStyle(
                            fontWeight = FontWeight.SemiBold,
                            color = colors.textPrimary
                        )
                    ) {
                        append(span.text)
                    }
                }
                ReleaseNoteSpanStyle.CODE -> {
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Medium,
                            color = colors.brand,
                            background = colors.brandContainer.copy(alpha = 0.65f)
                        )
                    ) {
                        append(" ${span.text} ")
                    }
                }
            }
        }
    }
}
