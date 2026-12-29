package com.campusledger.app.ui.dashboard

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.campusledger.app.R
import com.campusledger.app.core.AmountFormatter
import com.campusledger.app.core.CategoryLocalization
import com.campusledger.app.data.remote.dto.CategoryShareOut
import com.campusledger.app.data.remote.dto.DailySpendPoint
import com.campusledger.app.ui.components.FormattedAmountText
import com.campusledger.app.ui.components.SegmentedControl
import com.campusledger.app.ui.theme.ChartPalette
import com.campusledger.app.ui.theme.LedgerMotion
import com.campusledger.app.ui.theme.LedgerShapes
import com.campusledger.app.ui.theme.LedgerSpacing
import com.campusledger.app.ui.theme.LedgerTheme
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 2.0 核心视觉记忆点：预算「节奏轨 Pace Rail」（Spec 4.2.4）。
 *
 * 一根 8dp 轨道同时呈现「钱花了多少」与「月份过了多少」：
 * - 填充色：正常 `budgetOk` / 达到预警 `warningFill` / 超支 `danger`
 * - 「今天」竖向刻度线：2dp × 16dp `textPrimary` 圆头，当查看当月时绘制
 * - 预警线小刻点：轨道上方 2dp 处 3dp `textTertiary` 圆点，超过预警线后自动隐藏
 */
@Composable
fun BudgetPaceRail(
    spendRatio: Float,
    timeRatio: Float?,
    warningThreshold: Float,
    fillColor: Color,
    modifier: Modifier = Modifier
) {
    val colors = LedgerTheme.colors
    val animatedFill = remember { Animatable(0f) }
    val clampedTarget = spendRatio.coerceIn(0f, 1f)

    LaunchedEffect(clampedTarget) {
        animatedFill.animateTo(
            targetValue = clampedTarget,
            animationSpec = tween(durationMillis = LedgerMotion.CHART_MS, easing = FastOutSlowInEasing)
        )
    }

    val usedPercent = (spendRatio.coerceAtLeast(0f) * 100f).roundToInt()
    val overPercent = ((spendRatio - 1f).coerceAtLeast(0f) * 100f).roundToInt()

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
            ) {
                val trackHeight = 8.dp.toPx()
                val trackTop = (size.height - trackHeight) / 2f
                val corner = CornerRadius(4.dp.toPx(), 4.dp.toPx())

                // 预警刻点（未越过预警线时显示于轨道上方）
                if (spendRatio < warningThreshold && warningThreshold in 0.05f..0.98f) {
                    val dotX = size.width * warningThreshold
                    drawCircle(
                        color = colors.textTertiary,
                        radius = 1.5.dp.toPx(),
                        center = Offset(dotX, trackTop - 3.dp.toPx())
                    )
                }

                // 轨道底
                drawRoundRect(
                    color = colors.track,
                    topLeft = Offset(0f, trackTop),
                    size = Size(size.width, trackHeight),
                    cornerRadius = corner
                )

                // 已用填充
                val fillWidth = (size.width * animatedFill.value).coerceAtLeast(0f)
                if (fillWidth > 0.5f) {
                    drawRoundRect(
                        color = fillColor,
                        topLeft = Offset(0f, trackTop),
                        size = Size(fillWidth, trackHeight),
                        cornerRadius = corner
                    )
                }

                // 今天刻度线（2dp 宽 × 16dp 高，圆头）
                if (timeRatio != null && timeRatio in 0.02f..0.99f) {
                    val tickX = (size.width * timeRatio).coerceIn(2.dp.toPx(), size.width - 2.dp.toPx())
                    val tickHalf = 8.dp.toPx()
                    val centerY = size.height / 2f
                    drawLine(
                        color = colors.textPrimary,
                        start = Offset(tickX, centerY - tickHalf),
                        end = Offset(tickX, centerY + tickHalf),
                        strokeWidth = 2.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(4.dp))

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val totalWidth = maxWidth
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.dashboard_budget_used_pct_fmt, usedPercent),
                    style = LedgerTheme.typography.caption,
                    color = colors.textSecondary
                )
                if (overPercent > 0) {
                    Text(
                        text = stringResource(R.string.dashboard_budget_over_pct_fmt, overPercent),
                        style = LedgerTheme.typography.caption.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.danger
                    )
                }
            }

            // 「今天」标签居中于刻度下方，避免与左侧「已用 xx%」重叠
            if (timeRatio != null && timeRatio in 0.24f..0.82f) {
                val labelOffsetX = (totalWidth * timeRatio - 14.dp).coerceIn(68.dp, totalWidth - 40.dp)
                Text(
                    text = stringResource(R.string.dashboard_budget_today),
                    style = LedgerTheme.typography.caption,
                    color = colors.textTertiary,
                    modifier = Modifier.offset(x = labelOffsetX)
                )
            }
        }
    }
}

private data class DonutSlice(
    val category: String,
    val amountCents: Int,
    val ratio: Float,
    val color: Color
)

/**
 * 2.0 消费结构环形图（Spec 4.2.7）：
 * - 168dp 居中环图 + 下方分类明细行
 * - Top 5 + 其余（及 < 3° 微小扇区）合并入「其他」(C8 Mist)
 * - 2° 间隙，700ms 扫入动画，点击分类行高亮该扇区（20dp -> 26dp）并切换中心文字
 */
@Composable
fun CategoryDonutChart(
    items: List<CategoryShareOut>,
    totalExpenseCents: Int,
    modifier: Modifier = Modifier
) {
    val colors = LedgerTheme.colors
    val isPrivate = LedgerTheme.isPrivacyMode
    val totalCents = if (totalExpenseCents > 0) totalExpenseCents else items.sumOf { it.amountCents }

    if (items.isEmpty() || totalCents <= 0) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(modifier = Modifier.size(168.dp), contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.size(168.dp)) {
                    val strokePx = 20.dp.toPx()
                    val diameter = size.minDimension - strokePx
                    drawArc(
                        color = colors.track,
                        startAngle = 0f,
                        sweepAngle = 360f,
                        useCenter = false,
                        topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f),
                        size = Size(diameter, diameter),
                        style = Stroke(width = strokePx, cap = StrokeCap.Butt)
                    )
                }
                Text(
                    text = stringResource(R.string.dashboard_no_expense_short),
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textTertiary
                )
            }
        }
        return
    }

    val slices = remember(items, totalCents, colors.isDark) {
        val sorted = items.filter { it.amountCents > 0 }.sortedByDescending { it.amountCents }
        val kept = mutableListOf<CategoryShareOut>()
        var otherCents = 0
        sorted.forEach { item ->
            val deg = 360f * item.amountCents / totalCents.toFloat()
            val isExplicitOther = item.category.trim() == "其他" || item.category.trim() == "其他支出"
            if (isExplicitOther || kept.size >= 5 || deg < 3f) {
                otherCents += item.amountCents
            } else {
                kept.add(item)
            }
        }
        val names = kept.map { it.category } + if (otherCents > 0) listOf("其他") else emptyList()
        val assigned = ChartPalette.assignDistinctColors(names, isDark = colors.isDark)
        val result = kept.mapIndexed { idx, item ->
            DonutSlice(
                category = item.category.ifBlank { "未分类" },
                amountCents = item.amountCents,
                ratio = item.amountCents.toFloat() / totalCents.toFloat(),
                color = assigned[idx]
            )
        }.toMutableList()
        if (otherCents > 0) {
            result.add(
                DonutSlice(
                    category = "其他",
                    amountCents = otherCents,
                    ratio = otherCents.toFloat() / totalCents.toFloat(),
                    color = assigned.last()
                )
            )
        }
        result
    }

    var selectedIndex by remember(slices) { mutableIntStateOf(-1) }
    val sweepAnim = remember(slices) { Animatable(0f) }
    LaunchedEffect(slices) {
        sweepAnim.snapTo(0f)
        sweepAnim.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = LedgerMotion.CHART_MS, easing = FastOutSlowInEasing)
        )
    }

    val selectedSlice = slices.getOrNull(selectedIndex)

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(180.dp)
                .clickable(enabled = selectedIndex >= 0) { selectedIndex = -1 },
            contentAlignment = Alignment.Center
        ) {
            val activeStrokeDp by animateDpAsState(
                targetValue = if (selectedIndex >= 0) 25.dp else 20.dp,
                animationSpec = tween(LedgerMotion.MEDIUM_MS),
                label = "donutActiveStroke"
            )
            val dimAlpha by animateFloatAsState(
                targetValue = if (selectedIndex >= 0) 0.32f else 1f,
                animationSpec = tween(LedgerMotion.MEDIUM_MS),
                label = "donutDimAlpha"
            )

            Canvas(modifier = Modifier.size(180.dp)) {
                val baseStrokePx = 20.dp.toPx()
                val activeStrokePx = activeStrokeDp.toPx()
                val outerPad = activeStrokePx
                val diameter = size.minDimension - outerPad
                val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
                val arcSize = Size(diameter, diameter)

                val gapDeg = if (slices.size > 1) 2f else 0f
                val maxAngle = 360f * sweepAnim.value
                var cursor = -90f
                var drawnSoFar = 0f

                slices.forEachIndexed { idx, slice ->
                    val rawSweep = 360f * slice.ratio
                    val available = (maxAngle - drawnSoFar).coerceAtLeast(0f)
                    val visibleSweep = (min(rawSweep, available) - gapDeg).coerceAtLeast(0f)
                    if (visibleSweep > 0.2f) {
                        val isSel = idx == selectedIndex
                        val strokeW = if (isSel) activeStrokePx else baseStrokePx
                        val color = if (selectedIndex >= 0 && !isSel) {
                            slice.color.copy(alpha = dimAlpha)
                        } else {
                            slice.color
                        }
                        drawArc(
                            color = color,
                            startAngle = cursor + gapDeg / 2f,
                            sweepAngle = visibleSweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokeW, cap = StrokeCap.Butt)
                        )
                    }
                    cursor += rawSweep
                    drawnSoFar += rawSweep
                }
            }

            val chartContext = LocalContext.current
            val activeCurrency = LedgerTheme.currency
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = selectedSlice?.let { CategoryLocalization.displayCategory(chartContext, it.category) }
                        ?: stringResource(R.string.dashboard_monthly_expense),
                    style = LedgerTheme.typography.caption,
                    color = colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                FormattedAmountText(
                    cents = selectedSlice?.amountCents ?: totalCents,
                    style = LedgerTheme.typography.cardAmount.copy(fontSize = 20.sp),
                    color = colors.textPrimary,
                    omitZeroDecimals = selectedSlice == null
                )
                if (selectedSlice != null) {
                    Text(
                        text = "${(selectedSlice.ratio * 100f).roundToInt()}%",
                        style = LedgerTheme.typography.caption.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.brand
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(LedgerSpacing.s20))

        val legendContext = LocalContext.current
        val legendCurrency = LedgerTheme.currency
        Column(modifier = Modifier.fillMaxWidth()) {
            slices.forEachIndexed { idx, slice ->
                val isSel = idx == selectedIndex
                val percent = (slice.ratio * 100f).roundToInt()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(LedgerShapes.sm)
                        .background(if (isSel) colors.fieldFill else Color.Transparent)
                        .clickable {
                            selectedIndex = if (isSel) -1 else idx
                        }
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(slice.color)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = CategoryLocalization.displayCategory(legendContext, slice.category),
                        style = LedgerTheme.typography.listTitle,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = if (isPrivate) {
                            "${legendCurrency.symbol}${AmountFormatter.MASK}"
                        } else {
                            AmountFormatter.formatAbsolute(slice.amountCents, currency = legendCurrency)
                        },
                        style = LedgerTheme.typography.listAmount,
                        color = colors.textPrimary
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "$percent%",
                        style = LedgerTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = colors.textSecondary,
                        textAlign = TextAlign.End,
                        modifier = Modifier.width(38.dp)
                    )
                }
            }
        }
    }
}

private enum class TrendChartMode { BAR, CUMULATIVE }

/**
 * 2.0 每日支出趋势图（Spec 4.2.6）：
 * - 支持「柱状 / 累计」双模式切换
 * - 柱状：普通柱 `barNormal`、高额柱（> 日均 × 1.8）`warningFill`、今天柱 `brand`、零支出/未来日小圆点
 * - 虚线日均线 + Y 轴规整刻度（隐私模式隐藏 Y 轴数字）+ 触摸/拖动 Tooltip 与触感反馈
 */
@Composable
fun DailyTrendChart(
    points: List<DailySpendPoint>,
    selectedMonth: YearMonth,
    budgetLimitCents: Int = 0,
    modifier: Modifier = Modifier
) {
    val colors = LedgerTheme.colors
    val isPrivate = LedgerTheme.isPrivacyMode
    val activeCurrency = LedgerTheme.currency
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    var mode by remember { mutableStateOf(TrendChartMode.BAR) }

    val daysInMonth = selectedMonth.lengthOfMonth()
    val today = remember { LocalDate.now() }
    val todayDay = if (YearMonth.from(today) == selectedMonth) today.dayOfMonth else -1
    val isFutureMonth = selectedMonth.isAfter(YearMonth.from(today))

    val dayAmounts = remember(points, selectedMonth) {
        val arr = IntArray(daysInMonth)
        points.forEach { pt ->
            val day = pt.date.takeLast(2).toIntOrNull()
            if (day != null && day in 1..daysInMonth) {
                arr[day - 1] = pt.amountCents.coerceAtLeast(0)
            }
        }
        arr
    }

    val elapsedDays = when {
        isFutureMonth -> 0
        todayDay > 0 -> todayDay
        else -> daysInMonth
    }.coerceAtLeast(1)

    val totalCents = remember(dayAmounts) { dayAmounts.sum() }
    val avgDailyCents = if (totalCents > 0) totalCents / elapsedDays else 0

    val cumulativeAmounts = remember(dayAmounts) {
        val cum = IntArray(daysInMonth)
        var acc = 0
        for (i in 0 until daysInMonth) {
            acc += dayAmounts[i]
            cum[i] = acc
        }
        cum
    }

    var selectedDayIndex by remember(points, selectedMonth, mode) { mutableIntStateOf(-1) }
    val barGrowth = remember(points, selectedMonth, mode) { Animatable(0f) }
    LaunchedEffect(points, selectedMonth, mode) {
        barGrowth.snapTo(0f)
        barGrowth.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = LedgerMotion.CHART_MS, easing = FastOutSlowInEasing)
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)
    ) {
        // 头部：标题 + 模式切换 + 日均
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.dashboard_daily_trend),
                    style = LedgerTheme.typography.cardTitle,
                    color = colors.textPrimary
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.dashboard_daily_avg),
                        style = LedgerTheme.typography.caption,
                        color = colors.textSecondary
                    )
                    FormattedAmountText(
                        cents = avgDailyCents,
                        style = LedgerTheme.typography.statAmount,
                        color = colors.textPrimary
                    )
                }
            }
            SegmentedControl(
                options = listOf(
                    TrendChartMode.BAR to stringResource(R.string.dashboard_chart_bar),
                    TrendChartMode.CUMULATIVE to stringResource(R.string.dashboard_chart_cumulative)
                ),
                selected = mode,
                onSelect = { mode = it },
                height = 32.dp,
                modifier = Modifier.width(136.dp)
            )
        }

        val rawMaxCents = when (mode) {
            TrendChartMode.BAR -> dayAmounts.maxOrNull() ?: 0
            TrendChartMode.CUMULATIVE -> maxOf(cumulativeAmounts.lastOrNull() ?: 0, budgetLimitCents)
        }
        val niceMaxCents = computeNiceMaxCents(rawMaxCents)

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val chartWidthPx = with(density) { maxWidth.toPx() }
            val chartHeightDp = 160.dp
            val chartHeightPx = with(density) { chartHeightDp.toPx() }
            val barPath = remember { Path() }
            val linePath = remember { Path() }
            val fillPath = remember { Path() }
            val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f) }

            fun resolveIndex(xPx: Float): Int {
                if (chartWidthPx <= 0f || daysInMonth <= 0) return -1
                val idx = ((xPx / chartWidthPx) * daysInMonth).toInt().coerceIn(0, daysInMonth - 1)
                return idx
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(chartHeightDp)
                        .pointerInput(daysInMonth, totalCents, mode) {
                            if (totalCents <= 0) return@pointerInput
                            detectTapGestures { offset ->
                                val idx = resolveIndex(offset.x)
                                selectedDayIndex = if (selectedDayIndex == idx) -1 else idx
                                if (selectedDayIndex >= 0) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        }
                        .pointerInput(daysInMonth, totalCents, mode) {
                            if (totalCents <= 0) return@pointerInput
                            detectHorizontalDragGestures(
                                onDragStart = { offset ->
                                    val idx = resolveIndex(offset.x)
                                    if (idx != selectedDayIndex) {
                                        selectedDayIndex = idx
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                },
                                onHorizontalDrag = { change, _ ->
                                    val idx = resolveIndex(change.position.x)
                                    if (idx != selectedDayIndex) {
                                        selectedDayIndex = idx
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                            )
                        }
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(chartHeightDp)
                    ) {
                        val topPad = 14.dp.toPx()
                        val bottomY = size.height - 2.dp.toPx()
                        val usableH = (bottomY - topPad).coerceAtLeast(1f)

                        // 三条水平网格线 + 1dp 基线
                        val gridStroke = 0.5.dp.toPx()
                        drawLine(
                            color = colors.hairline,
                            start = Offset(0f, topPad),
                            end = Offset(size.width, topPad),
                            strokeWidth = gridStroke
                        )
                        drawLine(
                            color = colors.hairline,
                            start = Offset(0f, topPad + usableH / 2f),
                            end = Offset(size.width, topPad + usableH / 2f),
                            strokeWidth = gridStroke
                        )
                        drawLine(
                            color = colors.stroke,
                            start = Offset(0f, bottomY),
                            end = Offset(size.width, bottomY),
                            strokeWidth = 1.dp.toPx()
                        )

                        if (mode == TrendChartMode.BAR) {
                            val gapPx = if (size.width / daysInMonth < 7.dp.toPx()) 2.dp.toPx() else 3.dp.toPx()
                            val barW = ((size.width - gapPx * (daysInMonth - 1)) / daysInMonth).coerceAtLeast(2f)
                            val radiusPx = min(barW / 2f, 3.dp.toPx())

                            for (i in 0 until daysInMonth) {
                                val dayNum = i + 1
                                val x = i * (barW + gapPx)
                                val isFutureDay = isFutureMonth || (todayDay > 0 && dayNum > todayDay)
                                val cents = dayAmounts[i]

                                if (isFutureDay || cents <= 0) {
                                    drawCircle(
                                        color = colors.track,
                                        radius = 1.dp.toPx(),
                                        center = Offset(x + barW / 2f, bottomY - 1.5.dp.toPx())
                                    )
                                    continue
                                }

                                val ratio = (cents.toFloat() / niceMaxCents.toFloat()).coerceIn(0f, 1f)
                                val barH = (usableH * ratio * barGrowth.value).coerceAtLeast(2.dp.toPx())
                                val topY = bottomY - barH

                                val barColor = when {
                                    i == selectedDayIndex -> colors.textPrimary
                                    dayNum == todayDay -> colors.brand
                                    avgDailyCents > 0 && cents > avgDailyCents * 1.8 -> colors.warningFill
                                    else -> colors.barNormal
                                }

                                barPath.reset()
                                barPath.addRoundRect(
                                    RoundRect(
                                        rect = Rect(x, topY, x + barW, bottomY),
                                        topLeft = CornerRadius(radiusPx, radiusPx),
                                        topRight = CornerRadius(radiusPx, radiusPx)
                                    )
                                )
                                drawPath(path = barPath, color = barColor)
                            }

                            // 虚线日均线
                            if (avgDailyCents > 0 && totalCents > 0) {
                                val avgY = bottomY - usableH * (avgDailyCents.toFloat() / niceMaxCents.toFloat()).coerceIn(0f, 1f)
                                drawLine(
                                    color = colors.textSecondary.copy(alpha = 0.6f),
                                    start = Offset(0f, avgY),
                                    end = Offset(size.width, avgY),
                                    strokeWidth = 1.dp.toPx(),
                                    pathEffect = dashEffect
                                )
                            }

                            // 选中柱垂直引导线
                            if (selectedDayIndex in 0 until daysInMonth) {
                                val selX = selectedDayIndex * (barW + gapPx) + barW / 2f
                                drawLine(
                                    color = colors.hairline,
                                    start = Offset(selX, 0f),
                                    end = Offset(selX, bottomY),
                                    strokeWidth = 1.dp.toPx()
                                )
                            }
                        } else {
                            // 累计面积折线模式
                            val lastValid = if (todayDay > 0) todayDay else if (isFutureMonth) 0 else daysInMonth
                            if (lastValid > 0 && totalCents > 0) {
                                val stepX = if (daysInMonth > 1) size.width / (daysInMonth - 1) else size.width
                                linePath.reset()
                                fillPath.reset()
                                for (i in 0 until lastValid) {
                                    val x = i * stepX
                                    val ratio = (cumulativeAmounts[i].toFloat() / niceMaxCents.toFloat()).coerceIn(0f, 1f)
                                    val y = bottomY - usableH * ratio * barGrowth.value
                                    if (i == 0) {
                                        linePath.moveTo(x, y)
                                        fillPath.moveTo(x, bottomY)
                                        fillPath.lineTo(x, y)
                                    } else {
                                        linePath.lineTo(x, y)
                                        fillPath.lineTo(x, y)
                                    }
                                    if (i == lastValid - 1) {
                                        fillPath.lineTo(x, bottomY)
                                        fillPath.close()
                                    }
                                }
                                drawPath(
                                    path = fillPath,
                                    brush = Brush.verticalGradient(
                                        colors = listOf(colors.brand.copy(alpha = 0.16f), Color.Transparent),
                                        startY = topPad,
                                        endY = bottomY
                                    )
                                )
                                drawPath(
                                    path = linePath,
                                    color = colors.brand,
                                    style = Stroke(
                                        width = 2.dp.toPx(),
                                        cap = StrokeCap.Round,
                                        join = StrokeJoin.Round
                                    )
                                )
                            }

                            // 预算虚线
                            if (budgetLimitCents > 0) {
                                val bY = bottomY - usableH * (budgetLimitCents.toFloat() / niceMaxCents.toFloat()).coerceIn(0f, 1f)
                                drawLine(
                                    color = colors.danger.copy(alpha = 0.6f),
                                    start = Offset(0f, bY),
                                    end = Offset(size.width, bY),
                                    strokeWidth = 1.dp.toPx(),
                                    pathEffect = dashEffect
                                )
                            }
                        }
                    }

                    // Y 轴刻度文字（隐私模式隐藏，严格遵循当前默认币种）
                    if (!isPrivate && totalCents > 0) {
                        Text(
                            text = AmountFormatter.formatAbsolute(
                                niceMaxCents,
                                currency = activeCurrency,
                                omitZeroDecimals = true
                            ),
                            style = LedgerTheme.typography.badge,
                            color = colors.textTertiary,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(top = 0.dp)
                        )
                        Text(
                            text = AmountFormatter.formatAbsolute(
                                niceMaxCents / 2,
                                currency = activeCurrency,
                                omitZeroDecimals = true
                            ),
                            style = LedgerTheme.typography.badge,
                            color = colors.textTertiary,
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .offset(y = (-6).dp)
                        )
                    }

                    // 空数据文案
                    if (totalCents <= 0) {
                        Text(
                            text = stringResource(R.string.dashboard_no_expense_month),
                            style = LedgerTheme.typography.bodySmall,
                            color = colors.textTertiary,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }

                    // 选中日浮层 Tooltip
                    if (selectedDayIndex in 0 until daysInMonth && totalCents > 0) {
                        val selDay = selectedDayIndex + 1
                        val selAmount = if (mode == TrendChartMode.BAR) {
                            dayAmounts[selectedDayIndex]
                        } else {
                            cumulativeAmounts[selectedDayIndex]
                        }
                        val ratioX = (selectedDayIndex + 0.5f) / daysInMonth.toFloat()
                        val tipWidthPx = with(density) { 108.dp.toPx() }
                        val clampedX = (chartWidthPx * ratioX - tipWidthPx / 2f)
                            .coerceIn(0f, (chartWidthPx - tipWidthPx).coerceAtLeast(0f))

                        Surface(
                            modifier = Modifier
                                .offset { IntOffset(clampedX.roundToInt(), 0) }
                                .width(108.dp),
                            shape = LedgerShapes.tooltip,
                            color = colors.inverseSurface,
                            shadowElevation = 0.dp,
                            tonalElevation = 0.dp
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                val tipLangTag = LedgerTheme.languageTag
                                val tipDateText = remember(selectedMonth, selDay, tipLangTag) {
                                    if (tipLangTag.startsWith("zh") || tipLangTag.startsWith("ja")) {
                                        "${selectedMonth.monthValue}月${selDay}日"
                                    } else {
                                        val date = java.time.LocalDate.of(selectedMonth.year, selectedMonth.monthValue, selDay)
                                        java.time.format.DateTimeFormatter
                                            .ofPattern("MMM d", java.util.Locale.forLanguageTag(tipLangTag))
                                            .format(date)
                                    }
                                }
                                Text(
                                    text = tipDateText,
                                    style = LedgerTheme.typography.badge,
                                    color = colors.onInverseSurface.copy(alpha = 0.72f)
                                )
                                val tipCurrency = LedgerTheme.currency
                                Text(
                                    text = if (isPrivate) {
                                        "${tipCurrency.symbol}${AmountFormatter.MASK}"
                                    } else {
                                        AmountFormatter.formatAbsolute(selAmount, currency = tipCurrency)
                                    },
                                    style = LedgerTheme.typography.cardTitle.copy(fontFeatureSettings = "tnum"),
                                    color = colors.onInverseSurface,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // X 轴日期标签（1, 5, 10, 15, 20, 25, 月末）
                val tickDays = listOf(1, 5, 10, 15, 20, 25, daysInMonth)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    tickDays.forEach { d ->
                        val isTodayLabel = d == todayDay
                        Text(
                            text = d.toString(),
                            style = LedgerTheme.typography.badge.copy(
                                fontWeight = if (isTodayLabel) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = if (isTodayLabel) colors.textPrimary else colors.textTertiary
                        )
                    }
                }
            }
        }
    }
}

private fun computeNiceMaxCents(rawCents: Int): Int {
    if (rawCents <= 0) return 10_000
    val yuan = rawCents / 100.0
    val niceSteps = doubleArrayOf(50.0, 100.0, 200.0, 300.0, 500.0, 800.0, 1000.0, 1500.0, 2000.0, 3000.0, 5000.0, 10000.0)
    for (step in niceSteps) {
        if (yuan <= step) return (step * 100).toInt()
    }
    val rounded = ceil(yuan / 2000.0) * 2000.0
    return (rounded * 100).toInt()
}
