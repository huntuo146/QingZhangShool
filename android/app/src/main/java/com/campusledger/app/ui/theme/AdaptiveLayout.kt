package com.campusledger.app.ui.theme

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 响应式窗口宽度分级（遵循 Material 3 标准断点，兼容手机、折叠屏、平板横竖屏及分屏模式）：
 * - [Compact]：`widthDp < 600`（手机竖屏、平板窄分屏）
 * - [Medium]：`widthDp in 600..839`（平板竖屏、折叠屏展开、1/2 分屏）
 * - [Expanded]：`widthDp >= 840`（平板横屏、大尺寸平板、桌面模式）
 */
enum class LedgerWindowWidthClass {
    Compact,
    Medium,
    Expanded
}

/**
 * 当前窗口的自适应布局规格（纯数据对象，支持纯 JVM 单元测试）。
 */
@Immutable
data class LedgerLayoutSpec(
    val widthClass: LedgerWindowWidthClass,
    val windowWidthDp: Int,
    val windowHeightDp: Int,
    val useNavigationRail: Boolean,
    val useExpandedRail: Boolean,
    val useTwoPane: Boolean,
    val horizontalPaddingDp: Int,
    val singleColumnMaxWidthDp: Int,
    val dashboardMaxWidthDp: Int,
    val twoPaneMaxWidthDp: Int,
    val authMaxWidthDp: Int
) {
    val isTablet: Boolean get() = widthClass != LedgerWindowWidthClass.Compact
    val isExpanded: Boolean get() = widthClass == LedgerWindowWidthClass.Expanded
    val isLandscape: Boolean get() = windowWidthDp > windowHeightDp

    val horizontalPadding: Dp get() = horizontalPaddingDp.dp
    val singleColumnMaxWidth: Dp
        get() = if (singleColumnMaxWidthDp == Int.MAX_VALUE) Dp.Unspecified else singleColumnMaxWidthDp.dp
    val dashboardMaxWidth: Dp
        get() = if (dashboardMaxWidthDp == Int.MAX_VALUE) Dp.Unspecified else dashboardMaxWidthDp.dp
    val twoPaneMaxWidth: Dp
        get() = if (twoPaneMaxWidthDp == Int.MAX_VALUE) Dp.Unspecified else twoPaneMaxWidthDp.dp
    val authMaxWidth: Dp
        get() = if (authMaxWidthDp == Int.MAX_VALUE) Dp.Unspecified else authMaxWidthDp.dp

    companion object {
        const val MEDIUM_BREAKPOINT_DP = 600
        const val EXPANDED_BREAKPOINT_DP = 840
        const val EXPANDED_RAIL_BREAKPOINT_DP = 1040

        fun fromWindowSize(widthDp: Int, heightDp: Int): LedgerLayoutSpec {
            val safeWidth = widthDp.coerceAtLeast(320)
            val safeHeight = heightDp.coerceAtLeast(320)
            val widthClass = when {
                safeWidth >= EXPANDED_BREAKPOINT_DP -> LedgerWindowWidthClass.Expanded
                safeWidth >= MEDIUM_BREAKPOINT_DP -> LedgerWindowWidthClass.Medium
                else -> LedgerWindowWidthClass.Compact
            }
            return when (widthClass) {
                LedgerWindowWidthClass.Compact -> LedgerLayoutSpec(
                    widthClass = widthClass,
                    windowWidthDp = safeWidth,
                    windowHeightDp = safeHeight,
                    useNavigationRail = false,
                    useExpandedRail = false,
                    useTwoPane = false,
                    horizontalPaddingDp = 20,
                    singleColumnMaxWidthDp = Int.MAX_VALUE,
                    dashboardMaxWidthDp = Int.MAX_VALUE,
                    twoPaneMaxWidthDp = Int.MAX_VALUE,
                    authMaxWidthDp = Int.MAX_VALUE
                )

                LedgerWindowWidthClass.Medium -> LedgerLayoutSpec(
                    widthClass = widthClass,
                    windowWidthDp = safeWidth,
                    windowHeightDp = safeHeight,
                    useNavigationRail = true,
                    useExpandedRail = false,
                    useTwoPane = false,
                    horizontalPaddingDp = 24,
                    singleColumnMaxWidthDp = 720,
                    dashboardMaxWidthDp = 760,
                    twoPaneMaxWidthDp = 760,
                    authMaxWidthDp = 480
                )

                LedgerWindowWidthClass.Expanded -> LedgerLayoutSpec(
                    widthClass = widthClass,
                    windowWidthDp = safeWidth,
                    windowHeightDp = safeHeight,
                    useNavigationRail = true,
                    useExpandedRail = safeWidth >= EXPANDED_RAIL_BREAKPOINT_DP,
                    useTwoPane = true,
                    horizontalPaddingDp = 28,
                    singleColumnMaxWidthDp = 840,
                    dashboardMaxWidthDp = 1140,
                    twoPaneMaxWidthDp = 1220,
                    authMaxWidthDp = 920
                )
            }
        }
    }
}

val LocalLedgerLayout = staticCompositionLocalOf {
    LedgerLayoutSpec.fromWindowSize(widthDp = 390, heightDp = 844)
}

/**
 * 居中限宽容器：在平板 / 大屏上自动水平居中并约束阅读与操作宽度，手机上等价全宽。
 */
@Composable
fun AdaptiveCenteredContainer(
    maxWidth: Dp = LedgerTheme.layout.singleColumnMaxWidth,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.TopCenter,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = contentAlignment
    ) {
        val innerModifier = if (maxWidth != Dp.Unspecified) {
            Modifier
                .fillMaxWidth()
                .widthIn(max = maxWidth)
        } else {
            Modifier.fillMaxWidth()
        }
        Box(modifier = innerModifier, content = content)
    }
}

/**
 * 自适应双列行：大屏时左右并排，手机与中屏自动纵向堆叠。
 */
@Composable
fun AdaptiveTwoColumnRow(
    modifier: Modifier = Modifier,
    spacing: Dp = LedgerSpacing.s16,
    verticalSpacing: Dp = LedgerSpacing.s12,
    leftWeight: Float = 1f,
    rightWeight: Float = 1f,
    useTwoColumns: Boolean = LedgerTheme.layout.useTwoPane,
    left: @Composable () -> Unit,
    right: @Composable () -> Unit
) {
    if (useTwoColumns) {
        Row(
            modifier = modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalAlignment = Alignment.Top
        ) {
            Box(modifier = Modifier.weight(leftWeight)) { left() }
            Box(modifier = Modifier.weight(rightWeight)) { right() }
        }
    } else {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(verticalSpacing)
        ) {
            left()
            right()
        }
    }
}
