package com.campusledger.app.ui.dashboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.compose.ui.res.stringResource
import com.campusledger.app.R
import com.campusledger.app.core.AmountFormatter
import com.campusledger.app.core.CategoryLocalization
import com.campusledger.app.core.CurrencyCatalog
import com.campusledger.app.data.remote.dto.AIReportOut
import com.campusledger.app.data.remote.dto.PeriodAnalyticsOut
import com.campusledger.app.data.remote.dto.PeriodMonthPoint
import com.campusledger.app.ui.ai.AiPresets
import com.campusledger.app.ui.components.BannerTone
import com.campusledger.app.ui.components.FilterPill
import com.campusledger.app.ui.components.FormattedAmountText
import com.campusledger.app.ui.components.LedgerBadge
import com.campusledger.app.ui.components.LedgerBanner
import com.campusledger.app.ui.components.LedgerCardContent
import com.campusledger.app.ui.components.LedgerEmptyState
import com.campusledger.app.ui.components.LedgerHairlineDivider
import com.campusledger.app.ui.components.LedgerOutlineButton
import com.campusledger.app.ui.components.LedgerPrimaryButton
import com.campusledger.app.ui.components.LedgerProgressBar
import com.campusledger.app.ui.components.SkeletonBox
import com.campusledger.app.ui.planning.PlanningFormatters
import com.campusledger.app.ui.theme.ChartPalette
import com.campusledger.app.ui.theme.LedgerShapes
import com.campusledger.app.ui.theme.LedgerSpacing
import com.campusledger.app.ui.theme.LedgerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

private val PERIOD_ORDERED_LIST_PATTERN = Regex("^(\\d+)[.)]\\s+(.*)$")

/**
 * 洞察页「学期 / 年度账单总结 + AI 期间复盘」（Wave 2A 功能 #7）：
 * 独立文件承载非月度模式下的全部内容：
 * 1. 周期选择器（年份 ← 2026年 →，学期模式额外提供春季 / 秋季芯片）
 * 2. 核心总览卡（总支出 / 总收入 / 净结余 / 共 N 笔）
 * 3. 月度支出柱状图（纯 Compose Canvas，无第三方图表库，最高月高亮）
 * 4. 消费亮点卡（最大单笔、单日最高、拿铁因子）
 * 5. 分类支出 Top 列表 + 高频消费商户 Top 5
 * 6. 一键 AI 期间复盘（报告直排、复制全文、FileProvider 分享 .md）
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PeriodSummaryContent(
    mode: InsightMode,
    year: Int,
    semester: String,
    analytics: PeriodAnalyticsOut?,
    isLoading: Boolean,
    errorMessage: String?,
    report: AIReportOut?,
    isGeneratingReport: Boolean,
    reportError: String?,
    hasApiKey: Boolean,
    onPrevYear: () -> Unit,
    onNextYear: () -> Unit,
    onSelectSemester: (String) -> Unit,
    onRetry: () -> Unit,
    onGenerateReport: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val normalizedSemester = PlanningFormatters.normalizeSemester(semester)
    val isYearMode = mode == InsightMode.YEAR

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)
    ) {
        // 1) 周期选择器
        PeriodSelectorCard(
            isYearMode = isYearMode,
            year = year,
            semester = normalizedSemester,
            periodLabel = analytics?.periodLabel.orEmpty(),
            onPrevYear = onPrevYear,
            onNextYear = onNextYear,
            onSelectSemester = onSelectSemester
        )

        errorMessage?.let { message ->
            LedgerBanner(
                title = message,
                tone = BannerTone.Danger,
                actionLabel = stringResource(R.string.retry),
                onAction = onRetry
            )
        }

        when {
            isLoading && analytics == null -> PeriodSummarySkeleton()

            analytics == null -> {
                if (!isLoading && errorMessage == null) {
                    LedgerCardContent {
                        LedgerEmptyState(
                            icon = Icons.Rounded.QueryStats,
                            title = stringResource(
                                if (isYearMode) R.string.period_empty_year_title else R.string.period_empty_semester_title
                            ),
                            subtitle = stringResource(R.string.period_empty_sub),
                            primaryActionText = stringResource(R.string.period_reload_btn),
                            onPrimaryAction = onRetry
                        )
                    }
                }
            }

            analytics.transactionCount == 0 &&
                analytics.totalExpenseCents == 0L &&
                analytics.totalIncomeCents == 0L -> {
                PeriodOverviewCard(analytics = analytics)
                LedgerCardContent {
                    LedgerEmptyState(
                        icon = Icons.Rounded.QueryStats,
                        title = stringResource(R.string.period_no_bills_title),
                        subtitle = stringResource(R.string.period_no_bills_sub),
                        primaryActionText = stringResource(R.string.period_refresh_btn),
                        onPrimaryAction = onRetry
                    )
                }
            }

            else -> {
                PeriodOverviewCard(analytics = analytics)
                PeriodMonthlyBarCard(analytics = analytics)
                PeriodHighlightsCard(analytics = analytics)
                PeriodCategoryTopCard(analytics = analytics)
                PeriodTopMerchantsCard(analytics = analytics)
            }
        }

        if (analytics != null) {
            PeriodAiReviewSection(
                report = report,
                isGenerating = isGeneratingReport,
                errorMessage = reportError,
                hasApiKey = hasApiKey,
                onGenerate = onGenerateReport,
                onShowSnackbar = onShowSnackbar
            )
        }
    }
}

// ---------------- 周期选择器 ----------------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PeriodSelectorCard(
    isYearMode: Boolean,
    year: Int,
    semester: String,
    periodLabel: String,
    onPrevYear: () -> Unit,
    onNextYear: () -> Unit,
    onSelectSemester: (String) -> Unit
) {
    val colors = LedgerTheme.colors
    val canGoPrev = year > PlanningFormatters.MIN_PERIOD_YEAR
    val canGoNext = year < PlanningFormatters.MAX_PERIOD_YEAR

    LedgerCardContent(contentPadding = PaddingValues(LedgerSpacing.s16)) {
        Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(
                        if (isYearMode) R.string.period_year_summary_title else R.string.period_semester_summary_title
                    ),
                    style = LedgerTheme.typography.cardTitle,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                if (periodLabel.isNotBlank()) {
                    Text(
                        text = periodLabel,
                        style = LedgerTheme.typography.caption,
                        color = colors.textTertiary
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = onPrevYear,
                    enabled = canGoPrev,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronLeft,
                        contentDescription = stringResource(R.string.period_prev_year_desc),
                        tint = if (canGoPrev) colors.textSecondary else colors.textDisabled,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.period_year_display_fmt, year),
                    style = LedgerTheme.typography.sectionTitle.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum"
                    ),
                    color = colors.textPrimary
                )
                IconButton(
                    onClick = onNextYear,
                    enabled = canGoNext,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = stringResource(R.string.period_next_year_desc),
                        tint = if (canGoNext) colors.textSecondary else colors.textDisabled,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (!isYearMode) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        PlanningFormatters.SEMESTER_SPRING,
                        PlanningFormatters.SEMESTER_FALL
                    ).forEach { id ->
                        FilterPill(
                            label = PlanningFormatters.semesterLabel(id),
                            selected = semester == id,
                            height = 34.dp,
                            onClick = { onSelectSemester(id) }
                        )
                    }
                }
            }
        }
    }
}

// ---------------- 核心总览卡 ----------------

@Composable
private fun PeriodOverviewCard(analytics: PeriodAnalyticsOut) {
    val colors = LedgerTheme.colors
    val netCents = analytics.netBalanceCents

    LedgerCardContent {
        Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.period_total_expense),
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textSecondary
                )
                FormattedAmountText(
                    cents = PlanningFormatters.toIntCents(analytics.totalExpenseCents),
                    style = LedgerTheme.typography.cardAmount,
                    color = colors.textPrimary,
                    omitZeroDecimals = true
                )
            }

            Row(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.period_total_income),
                        style = LedgerTheme.typography.caption,
                        color = colors.textSecondary
                    )
                    FormattedAmountText(
                        cents = PlanningFormatters.toIntCents(analytics.totalIncomeCents),
                        style = LedgerTheme.typography.statAmount,
                        color = colors.income,
                        showPlus = analytics.totalIncomeCents > 0L,
                        omitZeroDecimals = true
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = stringResource(R.string.period_net_balance),
                        style = LedgerTheme.typography.caption,
                        color = colors.textSecondary
                    )
                    FormattedAmountText(
                        cents = PlanningFormatters.toIntCents(netCents),
                        style = LedgerTheme.typography.statAmount,
                        color = if (netCents < 0L) colors.danger else colors.textPrimary,
                        omitZeroDecimals = true
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                LedgerBadge(
                    text = stringResource(R.string.period_bill_count_fmt, analytics.transactionCount),
                    containerColor = colors.fieldFill,
                    contentColor = colors.textSecondary
                )
                if (analytics.startMonth.isNotBlank() && analytics.endMonth.isNotBlank()) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${analytics.startMonth} ~ ${analytics.endMonth}",
                        style = LedgerTheme.typography.caption,
                        color = colors.textTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (analytics.otherCurrencyTotals.isNotEmpty()) {
                val isPrivate = LedgerTheme.isPrivacyMode
                val otherText = analytics.otherCurrencyTotals.mapNotNull { item ->
                    val spec = CurrencyCatalog.resolve(item.currency)
                    val cents = if (item.expenseCents > 0L) item.expenseCents else item.incomeCents
                    when {
                        cents <= 0L -> null
                        isPrivate -> "${spec.symbol}${AmountFormatter.MASK}"
                        else -> AmountFormatter.formatAbsolute(cents, currency = spec, omitZeroDecimals = true)
                    }
                }.joinToString(" · ")
                if (otherText.isNotEmpty()) {
                    LedgerBanner(
                        title = stringResource(R.string.dashboard_other_currencies_fmt, otherText),
                        tone = BannerTone.Info
                    )
                }
            }
        }
    }
}

// ---------------- 月度支出柱状图 ----------------

@Composable
private fun PeriodMonthlyBarCard(analytics: PeriodAnalyticsOut) {
    val colors = LedgerTheme.colors
    val isPrivate = LedgerTheme.isPrivacyMode
    val activeCurrency = LedgerTheme.currency
    val series = analytics.monthlySeries
    val peak = series.maxByOrNull { it.expenseCents }

    LedgerCardContent {
        Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.period_monthly_spending),
                    style = LedgerTheme.typography.cardTitle,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                if (peak != null && peak.expenseCents > 0L) {
                    val peakAmount = if (isPrivate) {
                        "${activeCurrency.symbol}${AmountFormatter.MASK}"
                    } else {
                        AmountFormatter.formatAbsolute(
                            peak.expenseCents,
                            currency = activeCurrency,
                            omitZeroDecimals = true
                        )
                    }
                    Text(
                        text = stringResource(
                            R.string.period_peak_month_fmt,
                            PlanningFormatters.shortMonthLabel(peak.yearMonth),
                            peakAmount
                        ),
                        style = LedgerTheme.typography.caption,
                        color = colors.textSecondary
                    )
                }
            }

            if (series.isEmpty()) {
                Text(
                    text = stringResource(R.string.period_no_monthly_data),
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textTertiary
                )
            } else {
                MonthlyBarChart(
                    series = series,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/**
 * 纯 Compose Canvas 月度支出柱状图：
 * - 每月一根圆角柱，高度按期间内最高支出月份归一
 * - 最高月使用 `brand` 主题蓝高亮，其余月份使用 `barNormal`
 * - 6 个月（学期）显示全部月份标签，12 个月（年度）偶数月 + 最高月显示标签
 */
@Composable
private fun MonthlyBarChart(
    series: List<PeriodMonthPoint>,
    modifier: Modifier = Modifier
) {
    val colors = LedgerTheme.colors
    val maxCents = series.maxOfOrNull { it.expenseCents } ?: 0L
    val maxIndex = if (maxCents > 0L) {
        series.indexOfFirst { it.expenseCents == maxCents }
    } else {
        -1
    }

    Column(modifier = modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
        ) {
            val count = series.size
            if (count <= 0) return@Canvas

            val topPad = 14.dp.toPx()
            val bottomY = size.height - 2.dp.toPx()
            val usableH = (bottomY - topPad).coerceAtLeast(1f)

            // 两条水平网格线 + 1dp 基线
            drawLine(
                color = colors.hairline,
                start = Offset(0f, topPad),
                end = Offset(size.width, topPad),
                strokeWidth = 0.5.dp.toPx()
            )
            drawLine(
                color = colors.hairline,
                start = Offset(0f, topPad + usableH / 2f),
                end = Offset(size.width, topPad + usableH / 2f),
                strokeWidth = 0.5.dp.toPx()
            )
            drawLine(
                color = colors.stroke,
                start = Offset(0f, bottomY),
                end = Offset(size.width, bottomY),
                strokeWidth = 1.dp.toPx()
            )

            val slot = size.width / count
            val barW = (slot * 0.52f)
                .coerceAtLeast(4.dp.toPx())
                .coerceAtMost(28.dp.toPx())
            val radius = CornerRadius(4.dp.toPx(), 4.dp.toPx())

            series.forEachIndexed { index, point ->
                val x = slot * index + (slot - barW) / 2f
                val cents = point.expenseCents.coerceAtLeast(0L)
                if (cents <= 0L) {
                    drawCircle(
                        color = colors.track,
                        radius = 1.5.dp.toPx(),
                        center = Offset(x + barW / 2f, bottomY - 2.dp.toPx())
                    )
                } else {
                    val ratio = if (maxCents > 0L) {
                        (cents.toDouble() / maxCents.toDouble()).toFloat()
                    } else {
                        0f
                    }
                    val barH = (usableH * ratio.coerceIn(0f, 1f)).coerceAtLeast(3.dp.toPx())
                    val topY = bottomY - barH
                    drawRoundRect(
                        color = if (index == maxIndex) colors.brand else colors.barNormal,
                        topLeft = Offset(x, topY),
                        size = Size(barW, barH),
                        cornerRadius = radius
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            series.forEachIndexed { index, point ->
                val isPeak = index == maxIndex
                val fullLabel = PlanningFormatters.shortMonthLabel(point.yearMonth)
                val shortLabel = fullLabel.removeSuffix("月")
                val label = when {
                    series.size <= 6 -> fullLabel
                    isPeak || index % 2 == 0 -> shortLabel
                    else -> ""
                }
                Text(
                    text = label,
                    style = LedgerTheme.typography.badge.copy(
                        fontWeight = if (isPeak) FontWeight.SemiBold else FontWeight.Normal
                    ),
                    color = if (isPeak) colors.brand else colors.textTertiary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

// ---------------- 消费亮点卡 ----------------

@Composable
private fun PeriodHighlightsCard(analytics: PeriodAnalyticsOut) {
    val colors = LedgerTheme.colors
    val context = LocalContext.current
    val maxBill = analytics.maxExpenseBill
    val maxDay = analytics.mostExpensiveDay
    val latte = analytics.latteFactor
    val latteCount = latte.takeoutCount + latte.drinkSnackCount

    LedgerCardContent {
        Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)) {
            Text(
                text = stringResource(R.string.period_highlights_title),
                style = LedgerTheme.typography.cardTitle,
                color = colors.textPrimary
            )

            // 最大单笔支出
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.period_max_single_bill),
                    style = LedgerTheme.typography.caption,
                    color = colors.textSecondary
                )
                if (maxBill != null && maxBill.amountCents > 0L) {
                    val fallbackCat = if (maxBill.category.isBlank()) {
                        stringResource(R.string.cat_uncategorized)
                    } else {
                        CategoryLocalization.displayCategory(context, maxBill.category)
                    }
                    val title = listOf(maxBill.merchant.trim(), maxBill.itemDesc.trim())
                        .filter { it.isNotEmpty() }
                        .joinToString(" · ")
                        .ifBlank { fallbackCat }
                    Text(
                        text = title,
                        style = LedgerTheme.typography.listTitle,
                        color = colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (maxBill.occurredAt.isNotBlank()) {
                            Text(
                                text = maxBill.occurredAt.take(10),
                                style = LedgerTheme.typography.caption,
                                color = colors.textTertiary
                            )
                        }
                        FormattedAmountText(
                            cents = PlanningFormatters.toIntCents(maxBill.amountCents),
                            style = LedgerTheme.typography.statAmount,
                            color = colors.textPrimary,
                            omitZeroDecimals = true
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.period_no_large_bills),
                        style = LedgerTheme.typography.bodySmall,
                        color = colors.textTertiary
                    )
                }
            }

            LedgerHairlineDivider()

            // 单日最高支出日
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.period_max_day_title),
                    style = LedgerTheme.typography.caption,
                    color = colors.textSecondary
                )
                if (maxDay != null && maxDay.amountCents > 0L) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = maxDay.date.ifBlank { stringResource(R.string.period_unknown_date) },
                            style = LedgerTheme.typography.listTitle,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        FormattedAmountText(
                            cents = PlanningFormatters.toIntCents(maxDay.amountCents),
                            style = LedgerTheme.typography.statAmount,
                            color = colors.textPrimary,
                            omitZeroDecimals = true
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.period_no_daily_records),
                        style = LedgerTheme.typography.bodySmall,
                        color = colors.textTertiary
                    )
                }
            }

            LedgerHairlineDivider()

            // 拿铁因子（小额高频）
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.dashboard_latte_factor),
                    style = LedgerTheme.typography.caption,
                    color = colors.textSecondary
                )
                if (latteCount > 0 || latte.combinedCents > 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.dashboard_count_items_fmt, latteCount),
                                style = LedgerTheme.typography.listTitle.copy(fontFeatureSettings = "tnum"),
                                color = colors.textPrimary
                            )
                            Text(
                                text = stringResource(
                                    R.string.period_latte_breakdown_fmt,
                                    latte.takeoutCount,
                                    latte.drinkSnackCount
                                ),
                                style = LedgerTheme.typography.caption,
                                color = colors.textTertiary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        FormattedAmountText(
                            cents = latte.combinedCents,
                            style = LedgerTheme.typography.statAmount,
                            color = colors.textPrimary,
                            omitZeroDecimals = true
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.period_latte_empty),
                        style = LedgerTheme.typography.bodySmall,
                        color = colors.textTertiary
                    )
                }
            }
        }
    }
}

// ---------------- 分类支出 Top 列表 ----------------

@Composable
private fun PeriodCategoryTopCard(analytics: PeriodAnalyticsOut) {
    val colors = LedgerTheme.colors
    val context = LocalContext.current
    val topCategories = analytics.categoryBreakdown
        .filter { it.amountCents > 0 }
        .sortedByDescending { it.amountCents }
        .take(5)
    val totalExpense = if (analytics.totalExpenseCents > 0L) {
        analytics.totalExpenseCents
    } else {
        topCategories.sumOf { it.amountCents.toLong() }
    }

    LedgerCardContent {
        Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.period_top_categories_fmt, topCategories.size),
                    style = LedgerTheme.typography.cardTitle,
                    color = colors.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = stringResource(R.string.period_share_of_total),
                    style = LedgerTheme.typography.caption,
                    color = colors.textTertiary
                )
            }

            if (topCategories.isEmpty()) {
                Text(
                    text = stringResource(R.string.period_no_category_data),
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textTertiary
                )
            } else {
                topCategories.forEachIndexed { index, item ->
                    val ratio = if (totalExpense > 0L) {
                        item.amountCents.toDouble() / totalExpense.toDouble()
                    } else {
                        0.0
                    }
                    val percent = (ratio * 100.0).roundToInt().coerceIn(0, 100)
                    val barColor = ChartPalette.colorForCategory(
                        category = item.category,
                        isDark = colors.isDark
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(barColor)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (item.category.isBlank()) {
                                    stringResource(R.string.cat_uncategorized)
                                } else {
                                    CategoryLocalization.displayCategory(context, item.category)
                                },
                                style = LedgerTheme.typography.listTitle,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            FormattedAmountText(
                                cents = item.amountCents,
                                style = LedgerTheme.typography.bodySmall,
                                color = colors.textPrimary,
                                omitZeroDecimals = true
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "$percent%",
                                style = LedgerTheme.typography.caption.copy(fontFeatureSettings = "tnum"),
                                color = colors.textSecondary,
                                textAlign = TextAlign.End,
                                modifier = Modifier.width(38.dp)
                            )
                        }
                        LedgerProgressBar(
                            progress = ratio.toFloat(),
                            color = barColor,
                            height = 6.dp
                        )
                    }
                    if (index < topCategories.lastIndex) {
                        Spacer(modifier = Modifier.height(2.dp))
                    }
                }
            }
        }
    }
}

// ---------------- 高频消费商户 Top 5 ----------------

@Composable
private fun PeriodTopMerchantsCard(analytics: PeriodAnalyticsOut) {
    val colors = LedgerTheme.colors
    val merchants = analytics.topMerchants
        .filter { it.merchant.isNotBlank() }
        .sortedByDescending { it.amountCents }
        .take(5)

    LedgerCardContent {
        Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)) {
            Text(
                text = stringResource(R.string.period_top_merchants_title),
                style = LedgerTheme.typography.cardTitle,
                color = colors.textPrimary
            )

            if (merchants.isEmpty()) {
                Text(
                    text = stringResource(R.string.period_no_merchant_data),
                    style = LedgerTheme.typography.bodySmall,
                    color = colors.textTertiary
                )
            } else {
                merchants.forEachIndexed { index, item ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(colors.fieldFill),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${index + 1}",
                                style = LedgerTheme.typography.badge,
                                color = colors.textSecondary
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = item.merchant,
                                style = LedgerTheme.typography.listTitle,
                                color = colors.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(R.string.dashboard_count_items_fmt, item.count),
                                style = LedgerTheme.typography.caption,
                                color = colors.textTertiary
                            )
                        }
                        FormattedAmountText(
                            cents = PlanningFormatters.toIntCents(item.amountCents),
                            style = LedgerTheme.typography.listAmount,
                            color = colors.textPrimary,
                            omitZeroDecimals = true
                        )
                    }
                    if (index < merchants.lastIndex) {
                        LedgerHairlineDivider()
                    }
                }
            }
        }
    }
}

// ---------------- 一键 AI 期间复盘 ----------------

@Composable
private fun PeriodAiReviewSection(
    report: AIReportOut?,
    isGenerating: Boolean,
    errorMessage: String?,
    hasApiKey: Boolean,
    onGenerate: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LedgerTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)
    ) {
        errorMessage?.let { message ->
            LedgerBanner(
                title = message,
                tone = BannerTone.Danger,
                actionLabel = stringResource(R.string.retry),
                onAction = onGenerate
            )
        }

        if (report != null) {
            val isPrivate = LedgerTheme.isPrivacyMode
            val maskedMarkdown = remember(report.reportMarkdown, isPrivate) {
                AmountFormatter.maskYuanInText(report.reportMarkdown, isPrivate)
            }
            LedgerCardContent {
                Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s8)) {
                    Text(
                        text = report.title.trim().ifBlank { stringResource(R.string.period_ai_review_title) },
                        style = LedgerTheme.typography.cardAmount,
                        color = colors.textPrimary
                    )
                    Text(
                        text = "${AiPresets.personaLabel(report.persona)} · " +
                            "${report.modelName.trim().ifBlank { stringResource(R.string.ai_offline_btn) }} · " +
                            report.createdAt.take(16).replace("T", " "),
                        style = LedgerTheme.typography.caption,
                        color = colors.textTertiary
                    )

                    Spacer(modifier = Modifier.height(2.dp))

                    if (maskedMarkdown.isBlank()) {
                        LedgerBanner(
                            title = stringResource(R.string.period_ai_empty_body),
                            tone = BannerTone.Warning
                        )
                    } else {
                        PeriodReportMarkdown(markdown = maskedMarkdown)
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)
                    ) {
                        LedgerOutlineButton(
                            text = stringResource(R.string.ai_copy_full_btn),
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(
                                    ClipData.newPlainText("campus_ledger_ai_period", report.reportMarkdown)
                                )
                                onShowSnackbar(context.getString(R.string.ai_report_copied))
                            },
                            height = 42.dp,
                            modifier = Modifier.weight(1f)
                        )
                        LedgerOutlineButton(
                            text = stringResource(R.string.ai_share_report_btn),
                            onClick = {
                                scope.launch {
                                    val sharedFile = withContext(Dispatchers.IO) {
                                        runCatching {
                                            val exportsDir = File(context.cacheDir, "exports")
                                            if (!exportsDir.exists()) exportsDir.mkdirs()
                                            val file = File(exportsDir, "ai_period_report_${report.id}.md")
                                            file.writeText(report.reportMarkdown, Charsets.UTF_8)
                                            file
                                        }.getOrNull()
                                    }
                                    when {
                                        sharedFile == null -> onShowSnackbar(context.getString(R.string.ai_share_file_failed))
                                        !sharePeriodReportFile(
                                            context = context,
                                            file = sharedFile,
                                            title = report.title.trim().ifBlank { context.getString(R.string.period_ai_review_title) }
                                        ) -> onShowSnackbar(context.getString(R.string.ai_share_launch_failed))
                                    }
                                }
                            },
                            height = 42.dp,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Text(
                        text = stringResource(R.string.period_ai_saved_hint),
                        style = LedgerTheme.typography.caption,
                        color = colors.textTertiary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        if (!hasApiKey) {
            Text(
                text = stringResource(R.string.ai_no_key_footer),
                style = LedgerTheme.typography.caption,
                color = colors.textTertiary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }

        LedgerPrimaryButton(
            text = stringResource(
                when {
                    isGenerating -> R.string.period_ai_generating
                    report != null -> R.string.period_ai_regenerate
                    else -> R.string.period_ai_generate
                }
            ),
            loading = isGenerating,
            height = 52.dp,
            onClick = onGenerate,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

// ---------------- 报告 Markdown 直排（与 AiAdvisorScreen 阅读体验一致） ----------------

@Composable
private fun PeriodReportMarkdown(
    markdown: String,
    modifier: Modifier = Modifier
) {
    val colors = LedgerTheme.colors
    val lines = remember(markdown) { markdown.lines() }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        lines.forEach { rawLine ->
            val trimmed = rawLine.trim()
            when {
                trimmed.isEmpty() -> Spacer(modifier = Modifier.height(4.dp))

                trimmed == "---" || trimmed == "***" -> {
                    LedgerHairlineDivider(modifier = Modifier.padding(vertical = 6.dp))
                }

                trimmed.startsWith("### ") -> {
                    Text(
                        text = parsePeriodInlineBold(trimmed.removePrefix("### ")),
                        style = LedgerTheme.typography.reportH3,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }

                trimmed.startsWith("## ") -> {
                    Text(
                        text = parsePeriodInlineBold(trimmed.removePrefix("## ")),
                        style = LedgerTheme.typography.reportH2,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(top = 10.dp)
                    )
                }

                trimmed.startsWith("# ") -> {
                    Text(
                        text = parsePeriodInlineBold(trimmed.removePrefix("# ")),
                        style = LedgerTheme.typography.reportH1,
                        color = colors.textPrimary,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                }

                trimmed.startsWith("> ") -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(topEnd = 10.dp, bottomEnd = 10.dp))
                            .background(colors.brandContainer.copy(alpha = 0.5f))
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .heightIn(min = 44.dp)
                                .background(colors.brand)
                        )
                        Text(
                            text = parsePeriodInlineBold(trimmed.removePrefix("> ")),
                            style = LedgerTheme.typography.reportBody,
                            color = colors.textPrimary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        )
                    }
                }

                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 10.dp, end = 10.dp)
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(colors.textTertiary)
                        )
                        Text(
                            text = parsePeriodInlineBold(trimmed.drop(2)),
                            style = LedgerTheme.typography.reportBody,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                PERIOD_ORDERED_LIST_PATTERN.matches(trimmed) -> {
                    val match = PERIOD_ORDERED_LIST_PATTERN.find(trimmed)
                    val num = match?.groupValues?.getOrNull(1).orEmpty()
                    val body = match?.groupValues?.getOrNull(2).orEmpty()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = "$num.",
                            style = LedgerTheme.typography.reportBody,
                            color = colors.textSecondary,
                            modifier = Modifier.width(24.dp)
                        )
                        Text(
                            text = parsePeriodInlineBold(body),
                            style = LedgerTheme.typography.reportBody,
                            color = colors.textPrimary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                else -> {
                    Text(
                        text = parsePeriodInlineBold(trimmed),
                        style = LedgerTheme.typography.reportBody,
                        color = colors.textPrimary
                    )
                }
            }
        }
    }
}

private fun parsePeriodInlineBold(raw: String): AnnotatedString = buildAnnotatedString {
    var cursor = 0
    while (cursor < raw.length) {
        val start = raw.indexOf("**", cursor)
        if (start < 0) {
            append(raw.substring(cursor))
            break
        }
        val end = raw.indexOf("**", start + 2)
        if (end < 0) {
            append(raw.substring(cursor))
            break
        }
        append(raw.substring(cursor, start))
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
            append(raw.substring(start + 2, end))
        }
        cursor = end + 2
    }
}

/** 将期间复盘 Markdown 文件通过 FileProvider 交给系统分享面板；调起失败返回 false */
private fun sharePeriodReportFile(context: Context, file: File, title: String): Boolean = runCatching {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/markdown"
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, title)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(shareIntent, context.getString(R.string.period_share_chooser)))
    true
}.getOrDefault(false)

// ---------------- 骨架屏 ----------------

@Composable
private fun PeriodSummarySkeleton() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s12)
    ) {
        SkeletonBox(
            modifier = Modifier
                .fillMaxWidth()
                .height(96.dp),
            shape = LedgerShapes.lg
        )
        SkeletonBox(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp),
            shape = LedgerShapes.lg
        )
        SkeletonBox(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp),
            shape = LedgerShapes.lg
        )
        SkeletonBox(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp),
            shape = LedgerShapes.lg
        )
    }
}
