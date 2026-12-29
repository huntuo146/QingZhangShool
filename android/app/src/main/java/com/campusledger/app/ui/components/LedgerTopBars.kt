package com.campusledger.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.campusledger.app.R
import com.campusledger.app.ui.theme.LedgerTheme

/**
 * 一级 Tab 页收起式大标题顶栏（Spec 3.2A）：
 * - 与画布同色（`canvas`），滚动不变色、无染色抬升
 * - 展开时 `pageTitle` 28sp/W700，收起后 `barTitle` 17sp/W600 并平滑出现 0.5dp 底部分割线
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LedgerLargeTopBar(
    title: String,
    scrollBehavior: TopAppBarScrollBehavior,
    modifier: Modifier = Modifier,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val colors = LedgerTheme.colors
    val collapsed = scrollBehavior.state.collapsedFraction.coerceIn(0f, 1f)
    val hairlineColor = colors.hairline

    LargeTopAppBar(
        title = {
            Text(
                text = title,
                style = if (collapsed > 0.6f) {
                    LedgerTheme.typography.barTitle
                } else {
                    LedgerTheme.typography.pageTitle
                },
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        actions = actions,
        windowInsets = WindowInsets.statusBars,
        scrollBehavior = scrollBehavior,
        colors = TopAppBarDefaults.largeTopAppBarColors(
            containerColor = colors.canvas,
            scrolledContainerColor = colors.canvas,
            titleContentColor = colors.textPrimary,
            actionIconContentColor = colors.textSecondary
        ),
        modifier = modifier.drawBehind {
            if (collapsed > 0.05f) {
                val strokePx = 0.5.dp.toPx()
                drawLine(
                    color = hairlineColor.copy(alpha = collapsed),
                    start = Offset(0f, size.height - strokePx / 2f),
                    end = Offset(size.width, size.height - strokePx / 2f),
                    strokeWidth = strokePx
                )
            }
        }
    )
}

/**
 * 二级页居中小标题顶栏（Spec 3.2B）：高 56dp，canvas 底，左返回箭头，居中 17sp 标题。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LedgerSubTopBar(
    title: String,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    showBottomHairline: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val colors = LedgerTheme.colors
    val hairlineColor = colors.hairline

    CenterAlignedTopAppBar(
        title = {
            Text(
                text = title,
                style = LedgerTheme.typography.barTitle,
                color = colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        navigationIcon = {
            IconButton(onClick = onNavigateBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.common_back),
                    tint = colors.textPrimary,
                    modifier = Modifier.size(24.dp)
                )
            }
        },
        actions = actions,
        windowInsets = WindowInsets.statusBars,
        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
            containerColor = colors.canvas,
            scrolledContainerColor = colors.canvas,
            titleContentColor = colors.textPrimary,
            navigationIconContentColor = colors.textPrimary,
            actionIconContentColor = colors.brand
        ),
        modifier = modifier.drawBehind {
            if (showBottomHairline) {
                val strokePx = 0.5.dp.toPx()
                drawLine(
                    color = hairlineColor,
                    start = Offset(0f, size.height - strokePx / 2f),
                    end = Offset(size.width, size.height - strokePx / 2f),
                    strokeWidth = strokePx
                )
            }
        }
    )
}

/** 顶栏刷新图标按钮：仅在刷新中做 800ms/圈 旋转 */
@Composable
fun TopBarRefreshButton(
    isRefreshing: Boolean,
    onRefresh: () -> Unit
) {
    val colors = LedgerTheme.colors
    val rotation = if (isRefreshing) {
        val transition = rememberInfiniteTransition(label = "refreshSpin")
        val deg by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "refreshDeg"
        )
        deg
    } else {
        0f
    }

    IconButton(onClick = onRefresh) {
        Icon(
            imageVector = Icons.Rounded.Refresh,
            contentDescription = stringResource(R.string.common_refresh),
            tint = colors.textSecondary,
            modifier = Modifier
                .size(22.dp)
                .rotate(rotation)
        )
    }
}
