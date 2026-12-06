package com.campusledger.app.ui.dashboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.campusledger.app.core.MoneyFormat
import com.campusledger.app.data.remote.dto.CategoryShareOut
import com.campusledger.app.data.remote.dto.DailySpendPoint
import kotlin.math.roundToInt

/** 10 色校园调和色板（青绿为主，暖色点缀） */
private val ChartPalette = listOf(
    androidx.compose.ui.graphics.Color(0xFF0F9D8C),
    androidx.compose.ui.graphics.Color(0xFF1FBFA8),
    androidx.compose.ui.graphics.Color(0xFF4CB8E8),
    androidx.compose.ui.graphics.Color(0xFF6C8AE4),
    androidx.compose.ui.graphics.Color(0xFF9B7BE0),
    androidx.compose.ui.graphics.Color(0xFFE06C9F),
    androidx.compose.ui.graphics.Color(0xFFF2854A),
    androidx.compose.ui.graphics.Color(0xFFF2B84A),
    androidx.compose.ui.graphics.Color(0xFF8FBF4A),
    androidx.compose.ui.graphics.Color(0xFF6E9A96)
)

/**
 * 分类支出甜甜圈环图 + 图例。
 *
 * 空数据或金额为 0 时展示占位文案，绝不出现除零。
 */
@Composable
fun CategoryDonutChart(
    items: List<CategoryShareOut>,
    totalExpenseCents: Int,
    modifier: Modifier = Modifier
) {
    val totalCents = if (totalExpenseCents > 0) totalExpenseCents else items.sumOf { it.amountCents }

    if (items.isEmpty() || totalCents <= 0) {
        ChartPlaceholder(text = "本月暂无支出分类数据", modifier = modifier)
        return
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(150.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(150.dp)) {
                val strokePx = 22.dp.toPx()
                val diameter = size.minDimension - strokePx
                val topLeft = Offset((size.width - diameter) / 2f, (size.height - diameter) / 2f)
                val arcSize = Size(diameter, diameter)

                var startAngle = -90f
                items.forEachIndexed { index, item ->
                    val sweep = 360f * (item.amountCents.toFloat() / totalCents.toFloat())
                    if (sweep <= 0f) return@forEachIndexed
                    drawArc(
                        color = ChartPalette[index % ChartPalette.size],
                        startAngle = startAngle,
                        sweepAngle = sweep,
                        useCenter = false,
                        topLeft = topLeft,
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Butt)
                    )
                    startAngle += sweep
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "总支出",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = MoneyFormat.formatCents(totalCents),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        Spacer(modifier = Modifier.width(16.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items.forEachIndexed { index, item ->
                val percent = (item.amountCents.toFloat() / totalCents.toFloat() * 100f).roundToInt()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(
                                color = ChartPalette[index % ChartPalette.size],
                                shape = CircleShape
                            )
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.category,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "${item.count} 笔 · $percent%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = MoneyFormat.formatCents(item.amountCents),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * 每日支出：柱状 + 折线 + 顶点圆点。
 *
 * `points.size == 1` 时步长退化为居中绘制，不会出现 `size - 1 == 0` 除零。
 */
@Composable
fun DailyTrendChart(
    points: List<DailySpendPoint>,
    modifier: Modifier = Modifier
) {
    val maxCents = points.maxOfOrNull { it.amountCents } ?: 0

    if (points.isEmpty() || maxCents <= 0) {
        ChartPlaceholder(text = "本月暂无每日支出趋势", modifier = modifier)
        return
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "峰值：${MoneyFormat.formatCents(maxCents)}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Medium
        )
        Spacer(modifier = Modifier.height(8.dp))

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp)
        ) {
            val count = points.size
            val stepX = if (count > 1) size.width / (count - 1).toFloat() else 0f
            val barWidth = (size.width / count.toFloat() * 0.45f).coerceAtLeast(2.dp.toPx())
            val maxValue = maxCents.toFloat()

            fun xFor(index: Int): Float =
                if (count > 1) index * stepX else size.width / 2f

            fun yFor(amountCents: Int): Float =
                size.height - size.height * (amountCents.toFloat() / maxValue)

            // 柱状
            points.forEachIndexed { index, point ->
                val x = xFor(index)
                drawLine(
                    color = androidx.compose.ui.graphics.Color(0x334CB8E8),
                    start = Offset(x, size.height),
                    end = Offset(x, yFor(point.amountCents)),
                    strokeWidth = barWidth,
                    cap = StrokeCap.Round
                )
            }

            // 折线
            if (count > 1) {
                val path = Path()
                points.forEachIndexed { index, point ->
                    val x = xFor(index)
                    val y = yFor(point.amountCents)
                    if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(
                    path = path,
                    color = androidx.compose.ui.graphics.Color(0xFF0F9D8C),
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // 顶点圆点
            points.forEachIndexed { index, point ->
                drawCircle(
                    color = androidx.compose.ui.graphics.Color(0xFF0F9D8C),
                    radius = 3.dp.toPx(),
                    center = Offset(xFor(index), yFor(point.amountCents))
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = points.first().date.takeLast(5),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = points[points.size / 2].date.takeLast(5),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = points.last().date.takeLast(5),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ChartPlaceholder(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(120.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
    }
}
