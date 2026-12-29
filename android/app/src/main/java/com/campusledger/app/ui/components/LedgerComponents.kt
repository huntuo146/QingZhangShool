package com.campusledger.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.ui.res.stringResource
import com.campusledger.app.R
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.campusledger.app.ui.theme.ChartPalette
import com.campusledger.app.ui.theme.LedgerMotion
import com.campusledger.app.ui.theme.LedgerShapes
import com.campusledger.app.ui.theme.LedgerSpacing
import com.campusledger.app.ui.theme.LedgerTheme

// ---------------- 卡片容器（Spec 3.5） ----------------

/** 分析结论类卡片：0.5dp 发丝描边、无阴影、20dp 圆角、20dp 四边内边距 */
@Composable
fun LedgerCardContent(
    modifier: Modifier = Modifier,
    borderColor: Color = LedgerTheme.colors.hairline,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(LedgerSpacing.s20),
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = LedgerTheme.colors
    val cardMod = if (onClick != null) {
        modifier
            .fillMaxWidth()
            .clip(LedgerShapes.lg)
            .clickable(onClick = onClick)
    } else {
        modifier.fillMaxWidth()
    }
    Surface(
        modifier = cardMod,
        shape = LedgerShapes.lg,
        color = colors.card,
        border = BorderStroke(0.5.dp, borderColor),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

/** 分组列表容器（账单按日分组、设置分组）：无阴影、0.5dp 描边、裁剪子行按压圆角 */
@Composable
fun LedgerCardList(
    modifier: Modifier = Modifier,
    borderColor: Color = LedgerTheme.colors.hairline,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = LedgerTheme.colors
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(LedgerShapes.lg),
        shape = LedgerShapes.lg,
        color = colors.card,
        border = BorderStroke(0.5.dp, borderColor),
        shadowElevation = 0.dp,
        tonalElevation = 0.dp
    ) {
        Column(content = content)
    }
}

/** 内嵌信息块 / 工具入口块：fieldFill 底、无描边、14dp 圆角 */
@Composable
fun LedgerCardInset(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(LedgerSpacing.s16),
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = LedgerTheme.colors
    val insetMod = if (onClick != null) {
        modifier
            .clip(LedgerShapes.md)
            .clickable(onClick = onClick)
    } else {
        modifier
    }
    Surface(
        modifier = insetMod,
        shape = LedgerShapes.md,
        color = colors.fieldFill,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

// ---------------- 按钮体系（Spec 3.6） ----------------

@Composable
fun LedgerPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    height: Dp = 48.dp
) {
    val colors = LedgerTheme.colors
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        shape = LedgerShapes.md,
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.brand,
            contentColor = colors.onBrand,
            disabledContainerColor = colors.track,
            disabledContentColor = colors.textDisabled
        ),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        modifier = modifier.height(height)
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = colors.onBrand
            )
        } else {
            Text(text = text, style = LedgerTheme.typography.label, maxLines = 1)
        }
    }
}

@Composable
fun LedgerSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    height: Dp = 44.dp
) {
    val colors = LedgerTheme.colors
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        shape = LedgerShapes.md,
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.fieldFill,
            contentColor = colors.textPrimary,
            disabledContainerColor = colors.track,
            disabledContentColor = colors.textDisabled
        ),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        modifier = modifier.height(height)
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = colors.textPrimary
            )
        } else {
            Text(text = text, style = LedgerTheme.typography.label, maxLines = 1)
        }
    }
}

@Composable
fun LedgerOutlineButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    height: Dp = 44.dp,
    leadingIcon: ImageVector? = null
) {
    val colors = LedgerTheme.colors
    OutlinedButton(
        onClick = onClick,
        enabled = enabled && !loading,
        shape = LedgerShapes.md,
        border = BorderStroke(1.dp, if (enabled) colors.stroke else colors.hairline),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = colors.textPrimary,
            disabledContentColor = colors.textDisabled
        ),
        contentPadding = PaddingValues(horizontal = 14.dp),
        modifier = modifier.height(height)
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = colors.brand
            )
        } else {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(text = text, style = LedgerTheme.typography.label, maxLines = 1)
        }
    }
}

@Composable
fun LedgerDestructiveButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 44.dp
) {
    val colors = LedgerTheme.colors
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = LedgerShapes.md,
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.dangerContainer,
            contentColor = colors.onDangerContainer,
            disabledContainerColor = colors.track,
            disabledContentColor = colors.textDisabled
        ),
        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp, 0.dp, 0.dp, 0.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        modifier = modifier.height(height)
    ) {
        Text(text = text, style = LedgerTheme.typography.label, maxLines = 1)
    }
}

// ---------------- 筛选 Chip（黑白反相，Spec 3.7） ----------------

@Composable
fun FilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    leadingIconTint: Color? = null,
    height: Dp = 32.dp
) {
    val colors = LedgerTheme.colors
    val bg by animateColorAsState(
        targetValue = if (selected) colors.inverseSurface else colors.fieldFill,
        animationSpec = tween(LedgerMotion.SHORT_MS),
        label = "pillBg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) colors.onInverseSurface else colors.textSecondary,
        animationSpec = tween(LedgerMotion.SHORT_MS),
        label = "pillFg"
    )

    Surface(
        modifier = modifier
            .height(height)
            .clip(LedgerShapes.pill)
            .clickable(onClick = onClick),
        shape = LedgerShapes.pill,
        color = bg,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = if (selected) colors.onInverseSurface else (leadingIconTint ?: fg),
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = label,
                style = LedgerTheme.typography.chip.copy(
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = fg,
                maxLines = 1
            )
        }
    }
}

// ---------------- Segmented 滑动切换（Spec 3.8） ----------------

@Composable
fun <T> SegmentedControl(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 38.dp
) {
    if (options.isEmpty()) return
    val colors = LedgerTheme.colors
    val selectedIndex = options.indexOfFirst { it.first == selected }.coerceAtLeast(0)

    BoxWithConstraints(
        modifier = modifier
            .height(height)
            .clip(LedgerShapes.segmented)
            .background(colors.fieldFill)
            .padding(3.dp)
    ) {
        val segmentWidth = maxWidth / options.size
        val thumbOffset by animateDpAsState(
            targetValue = segmentWidth * selectedIndex,
            animationSpec = tween(LedgerMotion.MEDIUM_MS, easing = FastOutSlowInEasing),
            label = "segmentOffset"
        )

        // 滑动块
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .width(segmentWidth)
                .fillMaxHeight()
                .then(
                    if (!colors.isDark) {
                        Modifier.shadow(1.dp, RoundedCornerShape(9.dp), clip = false)
                    } else {
                        Modifier
                    }
                )
                .clip(RoundedCornerShape(9.dp))
                .background(colors.segmentedThumb)
                .then(
                    if (!colors.isDark) {
                        Modifier.border(0.5.dp, colors.hairline, RoundedCornerShape(9.dp))
                    } else {
                        Modifier
                    }
                )
        )

        Row(modifier = Modifier.fillMaxSize()) {
            options.forEach { (value, label) ->
                val isSelected = value == selected
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(9.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelect(value) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = LedgerTheme.typography.chip.copy(
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                        ),
                        color = if (isSelected) colors.textPrimary else colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

// ---------------- 顶部静态标签 + 填充式输入框（Spec 3.9） ----------------

@Composable
fun LedgerTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String = "",
    helperText: String? = null,
    errorText: String? = null,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 4,
    isPassword: Boolean = false,
    passwordVisible: Boolean = false,
    onTogglePasswordVisible: (() -> Unit)? = null,
    leadingIcon: ImageVector? = null,
    trailing: (@Composable () -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default
) {
    val colors = LedgerTheme.colors
    var focused by remember { mutableStateOf(false) }
    val hasError = !errorText.isNullOrBlank()

    val fillColor = when {
        !enabled -> colors.fieldFill
        hasError -> colors.dangerContainer.copy(alpha = 0.45f)
        focused && !colors.isDark -> colors.card
        else -> colors.fieldFill
    }
    val borderColor = when {
        hasError -> colors.danger
        focused -> colors.brand
        else -> Color.Transparent
    }
    val borderWidth = if (hasError || focused) 1.5.dp else 0.dp

    Column(modifier = modifier.fillMaxWidth()) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                style = LedgerTheme.typography.groupHeader,
                color = colors.textSecondary
            )
            Spacer(modifier = Modifier.height(LedgerSpacing.s8))
        }

        val visualTransformation = if (isPassword && !passwordVisible) {
            PasswordVisualTransformation()
        } else {
            VisualTransformation.None
        }

        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            readOnly = readOnly,
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            textStyle = LedgerTheme.typography.body.copy(
                color = if (enabled) colors.textPrimary else colors.textDisabled
            ),
            cursorBrush = SolidColor(colors.brand),
            visualTransformation = visualTransformation,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            modifier = Modifier
                .fillMaxWidth()
                .onFocusChanged { focused = it.isFocused },
            decorationBox = { innerTextField ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = if (singleLine) 52.dp else 88.dp)
                        .clip(LedgerShapes.md)
                        .background(fillColor)
                        .then(
                            if (borderWidth > 0.dp) {
                                Modifier.border(borderWidth, borderColor, LedgerShapes.md)
                            } else {
                                Modifier
                            }
                        )
                        .padding(
                            horizontal = 16.dp,
                            vertical = if (singleLine) 14.dp else 12.dp
                        ),
                    verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top
                ) {
                    if (leadingIcon != null) {
                        Icon(
                            imageVector = leadingIcon,
                            contentDescription = null,
                            tint = colors.textTertiary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                    }

                    Box(modifier = Modifier.weight(1f)) {
                        if (value.isEmpty() && placeholder.isNotEmpty()) {
                            Text(
                                text = placeholder,
                                style = LedgerTheme.typography.body,
                                color = colors.textTertiary,
                                maxLines = if (singleLine) 1 else 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        innerTextField()
                    }

                    if (isPassword && onTogglePasswordVisible != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = stringResource(
                                if (passwordVisible) R.string.common_hide_password else R.string.common_show_password
                            ),
                            tint = colors.textTertiary,
                            modifier = Modifier
                                .size(20.dp)
                                .clickable(onClick = onTogglePasswordVisible)
                        )
                    } else if (trailing != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        trailing()
                    }
                }
            }
        )

        if (hasError) {
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = colors.danger,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = errorText.orEmpty(),
                    style = LedgerTheme.typography.caption,
                    color = colors.danger
                )
            }
        } else if (!helperText.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = helperText,
                style = LedgerTheme.typography.caption,
                color = colors.textTertiary
            )
        }
    }
}

/**
 * 输入框内嵌紧凑动作按钮（用于验证码「获取验证码 / 59s」）：
 * 不使用带 48dp 最小高度的 Material TextButton，避免撑高 52dp 标准 [LedgerTextField]，
 * 保证与上下普通输入框像素级等高对齐。
 */
@Composable
fun InlineFieldActionButton(
    text: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LedgerTheme.colors
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .width(1.dp)
                .height(16.dp)
                .background(colors.hairline)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = text,
            style = LedgerTheme.typography.label,
            color = if (enabled) colors.brand else colors.textTertiary,
            maxLines = 1,
            modifier = Modifier
                .clip(LedgerShapes.xs)
                .clickable(enabled = enabled, onClick = onClick)
                .padding(horizontal = 2.dp, vertical = 1.dp)
        )
    }
}

// ---------------- 4 语气提示条（Spec 3.10） ----------------

enum class BannerTone { Danger, Warning, Success, Info }

@Composable
fun LedgerBanner(
    title: String,
    tone: BannerTone,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val colors = LedgerTheme.colors
    val (bg, iconTint, titleColor, icon) = when (tone) {
        BannerTone.Danger -> Quad(colors.dangerContainer, colors.danger, colors.onDangerContainer, Icons.Rounded.ErrorOutline)
        BannerTone.Warning -> Quad(colors.warningContainer, colors.warning, colors.onWarningContainer, Icons.Rounded.WarningAmber)
        BannerTone.Success -> Quad(colors.incomeContainer, colors.income, colors.onIncomeContainer, Icons.Rounded.CheckCircle)
        BannerTone.Info -> Quad(colors.brandContainer, colors.brand, colors.onBrandContainer, Icons.Rounded.Info)
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = LedgerShapes.md,
        color = bg,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = LedgerTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = titleColor
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = LedgerTheme.typography.bodySmall,
                        color = titleColor.copy(alpha = 0.82f)
                    )
                }
            }
            if (!actionLabel.isNullOrBlank() && onAction != null) {
                TextButton(
                    onClick = onAction,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = actionLabel,
                        style = LedgerTheme.typography.chip.copy(fontWeight = FontWeight.SemiBold),
                        color = iconTint
                    )
                }
            }
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

// ---------------- 共享微组件（Spec 3.13） ----------------

@Composable
fun CategoryIcon(
    category: String,
    modifier: Modifier = Modifier,
    isIncome: Boolean = false,
    size: Dp = 36.dp,
    iconSize: Dp = 20.dp,
    onInverseSurface: Boolean = false
) {
    val colors = LedgerTheme.colors
    val tint = ChartPalette.colorForCategory(category, isDark = colors.isDark || onInverseSurface)
    val bgAlpha = if (colors.isDark) 0.18f else 0.12f
    val bg = if (onInverseSurface) colors.onInverseSurface.copy(alpha = 0.12f) else tint.copy(alpha = bgAlpha)

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = ChartPalette.iconForCategory(category, isIncome = isIncome),
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

@Composable
fun MemberAvatar(
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    selected: Boolean = true
) {
    val colors = LedgerTheme.colors
    val accent = ChartPalette.avatarColor(name, isDark = colors.isDark)
    val initial = name.trim().firstOrNull()?.toString() ?: "?"

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .then(
                if (selected) {
                    Modifier.background(accent.copy(alpha = if (colors.isDark) 0.24f else 0.18f))
                } else {
                    Modifier
                        .background(Color.Transparent)
                        .border(1.dp, colors.stroke, CircleShape)
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initial,
            style = LedgerTheme.typography.chip.copy(fontWeight = FontWeight.SemiBold),
            color = if (selected) accent else colors.textTertiary,
            maxLines = 1
        )
    }
}

/** 环比徽标：支出上升=warningContainer，支出下降=incomeContainer，持平=fieldFill */
@Composable
fun TrendBadge(
    deltaRatio: Double?,
    modifier: Modifier = Modifier
) {
    val colors = LedgerTheme.colors
    if (deltaRatio == null) return

    val percent = (deltaRatio * 100.0)
    val absPercent = kotlin.math.abs(percent)
    val isFlat = absPercent < 0.05
    val isUp = percent > 0

    val bg = when {
        isFlat -> colors.fieldFill
        isUp -> colors.warningContainer
        else -> colors.incomeContainer
    }
    val fg = when {
        isFlat -> colors.textSecondary
        isUp -> colors.onWarningContainer
        else -> colors.onIncomeContainer
    }
    val text = if (isFlat) stringResource(R.string.common_trend_flat) else String.format(java.util.Locale.US, "%.1f%%", absPercent)

    Surface(
        modifier = modifier.height(20.dp),
        shape = LedgerShapes.xs,
        color = bg,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            if (!isFlat) {
                Icon(
                    imageVector = if (isUp) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(12.dp)
                )
            }
            Text(text = text, style = LedgerTheme.typography.badge, color = fg)
        }
    }
}

@Composable
fun LedgerBadge(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = LedgerTheme.colors.fieldFill,
    contentColor: Color = LedgerTheme.colors.textTertiary
) {
    Surface(
        modifier = modifier.height(18.dp),
        shape = LedgerShapes.xs,
        color = containerColor,
        shadowElevation = 0.dp,
        tonalElevation = 0.dp
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 6.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(text = text, style = LedgerTheme.typography.badge, color = contentColor)
        }
    }
}

@Composable
fun LedgerSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colors = LedgerTheme.colors
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        modifier = modifier,
        colors = SwitchDefaults.colors(
            checkedThumbColor = colors.onBrand,
            checkedTrackColor = colors.brand,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = if (colors.isDark) colors.textTertiary else Color.White,
            uncheckedTrackColor = colors.track,
            uncheckedBorderColor = Color.Transparent
        )
    )
}

@Composable
fun LedgerHairlineDivider(
    modifier: Modifier = Modifier,
    startIndent: Dp = 0.dp
) {
    HorizontalDivider(
        modifier = modifier.padding(start = startIndent),
        thickness = 0.5.dp,
        color = LedgerTheme.colors.hairline
    )
}

/** 通用圆角进度条（分类子预算 / 攒钱心愿单 / 分类占比复用），progress 自动裁剪到 0..1 */
@Composable
fun LedgerProgressBar(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier,
    height: Dp = 8.dp,
    trackColor: Color = LedgerTheme.colors.track
) {
    val clamped = if (progress.isNaN()) 0f else progress.coerceIn(0f, 1f)
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
    ) {
        val radius = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(
            color = trackColor,
            topLeft = Offset.Zero,
            size = size,
            cornerRadius = radius
        )
        val fillWidth = size.width * clamped
        if (fillWidth > 0f) {
            drawRoundRect(
                color = color,
                topLeft = Offset.Zero,
                size = Size(fillWidth.coerceAtLeast(0f), size.height),
                cornerRadius = radius
            )
        }
    }
}

@Composable
fun SkeletonBox(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = LedgerShapes.md
) {
    val colors = LedgerTheme.colors
    val transition = rememberInfiniteTransition(label = "skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "skeletonAlpha"
    )
    Box(
        modifier = modifier
            .clip(shape)
            .background(colors.track.copy(alpha = alpha))
    )
}

@Composable
fun LedgerEmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    primaryActionText: String? = null,
    onPrimaryAction: (() -> Unit)? = null,
    secondaryActionText: String? = null,
    onSecondaryAction: (() -> Unit)? = null,
    primaryLoading: Boolean = false
) {
    val colors = LedgerTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = LedgerSpacing.s20, vertical = LedgerSpacing.s28),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(colors.fieldFill),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.textTertiary,
                modifier = Modifier.size(32.dp)
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = title,
            style = LedgerTheme.typography.sectionTitle,
            color = colors.textPrimary,
            textAlign = TextAlign.Center
        )
        Text(
            text = subtitle,
            style = LedgerTheme.typography.bodySmall,
            color = colors.textSecondary,
            textAlign = TextAlign.Center
        )
        if (!primaryActionText.isNullOrBlank() && onPrimaryAction != null) {
            Spacer(modifier = Modifier.height(6.dp))
            LedgerPrimaryButton(
                text = primaryActionText,
                onClick = onPrimaryAction,
                loading = primaryLoading,
                height = 44.dp,
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (!secondaryActionText.isNullOrBlank() && onSecondaryAction != null) {
            LedgerSecondaryButton(
                text = secondaryActionText,
                onClick = onSecondaryAction,
                enabled = !primaryLoading,
                height = 44.dp,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// ---------------- 设置分组与行（Spec 4.6.2） ----------------

@Composable
fun GroupSectionHeader(
    text: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = LedgerSpacing.s16, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            style = LedgerTheme.typography.groupHeader,
            color = LedgerTheme.colors.textSecondary,
            modifier = Modifier.weight(1f)
        )
        trailing?.invoke()
    }
}

@Composable
fun GroupSectionFooter(
    text: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        style = LedgerTheme.typography.caption,
        color = LedgerTheme.colors.textTertiary,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = LedgerSpacing.s16, vertical = 2.dp)
    )
}

@Composable
fun SettingsRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    trailingValue: String? = null,
    trailingValueColor: Color = LedgerTheme.colors.textSecondary,
    showChevron: Boolean = false,
    isDestructive: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    onClick: (() -> Unit)? = null
) {
    val colors = LedgerTheme.colors
    val rowMod = if (onClick != null) {
        modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    } else {
        modifier.fillMaxWidth()
    }
    Row(
        modifier = rowMod
            .defaultMinSize(minHeight = if (subtitle != null) 66.dp else 56.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leading != null) {
            leading()
            Spacer(modifier = Modifier.width(12.dp))
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = LedgerTheme.typography.body,
                color = if (isDestructive) colors.danger else colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
            }
        }
        if (trailing != null) {
            Spacer(modifier = Modifier.width(12.dp))
            trailing()
        } else {
            if (!trailingValue.isNullOrBlank()) {
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = trailingValue,
                    style = LedgerTheme.typography.body.copy(fontFeatureSettings = "tnum"),
                    color = trailingValueColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (showChevron) {
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = colors.textTertiary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

// ---------------- 弹窗头部（Spec 3.11） ----------------

@Composable
fun LedgerSheetFormHeader(
    title: String,
    primaryLabel: String,
    primaryEnabled: Boolean = true,
    onCancel: () -> Unit,
    onPrimary: () -> Unit
) {
    val colors = LedgerTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = onCancel) {
            Text(stringResource(R.string.common_cancel), style = LedgerTheme.typography.body, color = colors.textSecondary)
        }
        Text(
            text = title,
            style = LedgerTheme.typography.barTitle,
            color = colors.textPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onPrimary, enabled = primaryEnabled) {
            Text(
                text = primaryLabel,
                style = LedgerTheme.typography.label,
                color = if (primaryEnabled) colors.brand else colors.textDisabled
            )
        }
    }
}

@Composable
fun LedgerSheetPickerHeader(
    title: String,
    onClose: () -> Unit
) {
    val colors = LedgerTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .padding(horizontal = 8.dp)
    ) {
        Text(
            text = title,
            style = LedgerTheme.typography.barTitle,
            color = colors.textPrimary,
            modifier = Modifier.align(Alignment.Center)
        )
        IconButton(
            onClick = onClose,
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.common_close),
                tint = colors.textSecondary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

// ---------------- 扩展胶囊 FAB + 长按快捷菜单（Spec 3.12） ----------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AddBillFab(
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onQuickOcr: (() -> Unit)? = null,
    onQuickImport: (() -> Unit)? = null
) {
    val colors = LedgerTheme.colors
    var showMenu by remember { mutableStateOf(false) }
    val hasMenu = onQuickOcr != null || onQuickImport != null

    Box(modifier = modifier) {
        val elevation = if (colors.isDark) 2.dp else 6.dp
        val shadowColor = Color(0x2E14171C)

        Surface(
            modifier = Modifier
                .height(52.dp)
                .shadow(
                    elevation = elevation,
                    shape = LedgerShapes.pill,
                    ambientColor = shadowColor,
                    spotColor = shadowColor
                )
                .clip(LedgerShapes.pill)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = if (hasMenu) {
                        { showMenu = true }
                    } else {
                        null
                    }
                ),
            shape = LedgerShapes.pill,
            color = colors.brand,
            contentColor = colors.onBrand,
            shadowElevation = 0.dp,
            tonalElevation = 0.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = if (expanded) 20.dp else 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.bills_add_title),
                    modifier = Modifier.size(20.dp)
                )
                if (expanded) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.bills_add_title),
                        style = LedgerTheme.typography.label,
                        maxLines = 1
                    )
                }
            }
        }

        if (hasMenu) {
            DropdownMenu(
                expanded = showMenu,
                onDismissRequest = { showMenu = false },
                containerColor = colors.sheet,
                shape = LedgerShapes.md
            ) {
                if (onQuickOcr != null) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.bills_tool_scan), style = LedgerTheme.typography.body, color = colors.textPrimary) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.DocumentScanner,
                                contentDescription = null,
                                tint = colors.brand,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        onClick = {
                            showMenu = false
                            onQuickOcr()
                        }
                    )
                }
                if (onQuickImport != null) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.bills_import_file_btn), style = LedgerTheme.typography.body, color = colors.textPrimary) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.FileUpload,
                                contentDescription = null,
                                tint = colors.brand,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        onClick = {
                            showMenu = false
                            onQuickImport()
                        }
                    )
                }
            }
        }
    }
}
