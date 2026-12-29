package com.campusledger.app.ui.components

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.campusledger.app.R
import com.campusledger.app.core.AmountFormatter
import com.campusledger.app.core.AppStrings
import com.campusledger.app.core.CurrencySpec
import com.campusledger.app.core.LocaleCatalog
import com.campusledger.app.core.MoneyFormat
import com.campusledger.app.ui.theme.LedgerShapes
import com.campusledger.app.ui.theme.LedgerSpacing
import com.campusledger.app.ui.theme.LedgerTheme
import java.time.YearMonth
import java.time.format.DateTimeFormatter

fun formatLocalizedYearMonth(yearMonth: YearMonth, languageTag: String): String {
    val norm = LocaleCatalog.normalizeTag(languageTag)
    return if (norm.startsWith("zh") || norm == LocaleCatalog.TAG_JA) {
        "${yearMonth.year}年${yearMonth.monthValue}月"
    } else {
        val locale = LocaleCatalog.toJavaLocale(norm)
        yearMonth.format(DateTimeFormatter.ofPattern("MMM yyyy", locale))
    }
}

const val MIN_SELECTABLE_YEAR: Int = 1970
const val MAX_SELECTABLE_YEAR: Int = 2099
val MIN_SELECTABLE_MONTH: YearMonth = YearMonth.of(MIN_SELECTABLE_YEAR, 1)
val MAX_SELECTABLE_MONTH: YearMonth = YearMonth.of(MAX_SELECTABLE_YEAR, 12)

internal fun clampSelectableMonth(
    month: YearMonth,
    minMonth: YearMonth = MIN_SELECTABLE_MONTH,
    maxMonth: YearMonth = MAX_SELECTABLE_MONTH
): YearMonth = when {
    month.isBefore(minMonth) -> minMonth
    month.isAfter(maxMonth) -> maxMonth
    else -> month
}

internal fun canStepToPrevMonth(
    selectedMonth: YearMonth,
    minMonth: YearMonth = MIN_SELECTABLE_MONTH
): Boolean = selectedMonth.isAfter(minMonth)

internal fun canStepToNextMonth(
    selectedMonth: YearMonth,
    maxMonth: YearMonth = MAX_SELECTABLE_MONTH
): Boolean = selectedMonth.isBefore(maxMonth)

/**
 * 2.0 月份切换栏（Spec 3.3）：
 * `‹  2026年12月 ▾  ›` + 非当前月右侧显示「回到本月」
 * 点击年月弹出 12 宫格月份选择 Sheet，年份上限默认支持至 2099 年 12 月。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonthSwitcherBar(
    selectedMonth: YearMonth,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onSelectMonth: (YearMonth) -> Unit,
    modifier: Modifier = Modifier,
    maxMonth: YearMonth = MAX_SELECTABLE_MONTH
) {
    val colors = LedgerTheme.colors
    val currentMonth = YearMonth.now()
    val effectiveMaxMonth = if (currentMonth.isAfter(maxMonth)) currentMonth else maxMonth
    val isCurrentMonth = selectedMonth == currentMonth
    val canGoPrev = canStepToPrevMonth(selectedMonth)
    val canGoNext = canStepToNextMonth(selectedMonth, effectiveMaxMonth)
    var showPicker by remember { mutableStateOf(false) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onPrevMonth,
            enabled = canGoPrev,
            modifier = Modifier.size(40.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ChevronLeft,
                contentDescription = stringResource(R.string.month_prev_desc),
                tint = if (canGoPrev) colors.textSecondary else colors.textDisabled,
                modifier = Modifier.size(20.dp)
            )
        }

        Row(
            modifier = Modifier
                .clip(LedgerShapes.sm)
                .clickable { showPicker = true }
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = formatLocalizedYearMonth(selectedMonth, LedgerTheme.languageTag),
                style = LedgerTheme.typography.cardTitle.copy(fontFeatureSettings = "tnum"),
                color = colors.textPrimary
            )
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = stringResource(R.string.month_picker_title),
                tint = colors.textSecondary,
                modifier = Modifier.size(18.dp)
            )
        }

        IconButton(
            onClick = onNextMonth,
            enabled = canGoNext,
            modifier = Modifier.size(40.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = if (canGoNext) colors.textSecondary else colors.textDisabled,
                modifier = Modifier.size(20.dp)
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        if (!isCurrentMonth) {
            TextButton(
                onClick = { onSelectMonth(currentMonth) },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = stringResource(R.string.month_back_to_current),
                    style = LedgerTheme.typography.chip,
                    color = colors.brand
                )
            }
        }
    }

    if (showPicker) {
        MonthPickerSheet(
            selectedMonth = selectedMonth,
            maxMonth = effectiveMaxMonth,
            onSelect = { ym ->
                showPicker = false
                onSelectMonth(ym)
            },
            onDismiss = { showPicker = false }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MonthPickerSheet(
    selectedMonth: YearMonth,
    maxMonth: YearMonth,
    onSelect: (YearMonth) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LedgerTheme.colors
    var displayYear by remember(selectedMonth) {
        mutableIntStateOf(selectedMonth.year.coerceIn(MIN_SELECTABLE_YEAR, maxMonth.year))
    }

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
                .padding(bottom = LedgerSpacing.s20),
            verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)
        ) {
            LedgerSheetPickerHeader(title = stringResource(R.string.month_picker_title), onClose = onDismiss)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = { displayYear -= 1 },
                    enabled = displayYear > MIN_SELECTABLE_YEAR
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronLeft,
                        contentDescription = null,
                        tint = if (displayYear > MIN_SELECTABLE_YEAR) colors.textSecondary else colors.textDisabled
                    )
                }
                Text(
                    text = displayYear.toString(),
                    style = LedgerTheme.typography.sectionTitle.copy(fontFeatureSettings = "tnum"),
                    color = colors.textPrimary
                )
                IconButton(
                    onClick = { displayYear += 1 },
                    enabled = displayYear < maxMonth.year
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = if (displayYear < maxMonth.year) colors.textSecondary else colors.textDisabled
                    )
                }
            }

            val sheetLangTag = LedgerTheme.languageTag
            val monthLocale = remember(sheetLangTag) {
                LocaleCatalog.toJavaLocale(sheetLangTag)
            }
            val isCjk = sheetLangTag.startsWith("zh") || sheetLangTag == LocaleCatalog.TAG_JA
            Column(verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s8)) {
                for (row in 0 until 3) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(LedgerSpacing.s8)
                    ) {
                        for (col in 1..4) {
                            val monthNum = row * 4 + col
                            val candidate = YearMonth.of(displayYear, monthNum)
                            val isSelected = candidate == selectedMonth
                            val isOutOfRange = candidate.isAfter(maxMonth) || candidate.isBefore(MIN_SELECTABLE_MONTH)
                            val monthCellLabel = if (isCjk) {
                                "${monthNum}月"
                            } else {
                                candidate.format(DateTimeFormatter.ofPattern("MMM", monthLocale))
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                                    .clip(LedgerShapes.md)
                                    .background(
                                        when {
                                            isSelected -> colors.inverseSurface
                                            else -> colors.fieldFill
                                        }
                                    )
                                    .clickable(enabled = !isOutOfRange) { onSelect(candidate) },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = monthCellLabel,
                                    style = LedgerTheme.typography.chip.copy(
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = when {
                                        isSelected -> colors.onInverseSurface
                                        isOutOfRange -> colors.textDisabled
                                        else -> colors.textPrimary
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 预算设置 BottomSheet（Spec 4.2.4，洞察页与设置页共用）：
 * 居中大金额输入 + 快捷金额 Pill + 预警阈值 Segmented + 保存按钮
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BudgetSettingSheet(
    monthLabel: String,
    initialBudgetCents: Int,
    initialWarningPercent: Int,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (limitCents: Int, warningPercent: Int) -> Unit
) {
    val colors = LedgerTheme.colors
    val currency = LedgerTheme.currency
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var amountText by remember(initialBudgetCents, currency.code) {
        mutableStateOf(
            if (initialBudgetCents > 0) {
                MoneyFormat.formatCents(initialBudgetCents, withSymbol = false, currency = currency)
                    .removeSuffix(".00")
            } else {
                ""
            }
        )
    }
    var warningPercent by remember(initialWarningPercent) { mutableIntStateOf(initialWarningPercent) }
    var focused by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    val presets = remember(currency.code) { buildBudgetPresets(currency) }
    val placeholderMajor = remember(currency.code) {
        (currency.defaultBudgetCents / 100L).toString()
    }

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
                .padding(bottom = LedgerSpacing.s20),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s16)
        ) {
            LedgerSheetPickerHeader(
                title = "${stringResource(R.string.settings_monthly_budget)} · $monthLabel",
                onClose = onDismiss
            )

            // 居中大金额输入
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = currency.symbol,
                        style = LedgerTheme.typography.heroCurrency,
                        color = colors.textSecondary,
                        modifier = Modifier.alignByBaseline()
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    BasicTextField(
                        value = amountText,
                        onValueChange = { raw ->
                            val clean = if (currency.isZeroDecimal) {
                                raw.filter { it.isDigit() }.take(10)
                            } else {
                                raw.filter { it.isDigit() || it == '.' }.take(10)
                            }
                            amountText = clean
                            errorText = null
                        },
                        singleLine = true,
                        textStyle = LedgerTheme.typography.heroAmount.copy(
                            color = colors.textPrimary,
                            textAlign = TextAlign.Center
                        ),
                        cursorBrush = SolidColor(colors.brand),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = if (currency.isZeroDecimal) KeyboardType.Number else KeyboardType.Decimal
                        ),
                        modifier = Modifier
                            .width(200.dp)
                            .alignByBaseline()
                            .onFocusChanged { focused = it.isFocused },
                        decorationBox = { inner ->
                            Box(contentAlignment = Alignment.Center) {
                                if (amountText.isEmpty()) {
                                    Text(
                                        text = placeholderMajor,
                                        style = LedgerTheme.typography.heroAmount,
                                        color = colors.textDisabled
                                    )
                                }
                                inner()
                            }
                        }
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .width(210.dp)
                        .height(if (focused) 1.5.dp else 1.dp)
                        .background(if (focused) colors.brand else colors.stroke)
                )
                if (!errorText.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = errorText.orEmpty(),
                        style = LedgerTheme.typography.caption,
                        color = colors.danger
                    )
                }
            }

            // 快捷金额（按当前币种量级生成）
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                presets.forEach { (raw, display) ->
                    FilterPill(
                        label = display,
                        selected = amountText == raw,
                        onClick = {
                            amountText = raw
                            errorText = null
                        }
                    )
                }
            }

            // 预警阈值
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(LedgerSpacing.s8)
            ) {
                Text(
                    text = stringResource(R.string.settings_warning_threshold),
                    style = LedgerTheme.typography.groupHeader,
                    color = colors.textSecondary
                )
                SegmentedControl(
                    options = listOf(70 to "70%", 80 to "80%", 90 to "90%"),
                    selected = warningPercent,
                    onSelect = { warningPercent = it },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            LedgerPrimaryButton(
                text = stringResource(R.string.common_save),
                loading = isSaving,
                height = 52.dp,
                onClick = {
                    val cents = MoneyFormat.parseAmountToIntCents(amountText, currency)
                    if (cents == null || cents <= 0) {
                        errorText = if (currency.isZeroDecimal) {
                            com.campusledger.app.core.AppStrings.get(R.string.bills_amount_hint_0dec, "请输入正整数金额")
                        } else {
                            com.campusledger.app.core.AppStrings.get(R.string.bill_err_invalid_amount, "请输入大于 0 的金额，最多两位小数")
                        }
                    } else {
                        onSave(cents, warningPercent)
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private fun buildBudgetPresets(currency: CurrencySpec): List<Pair<String, String>> {
    val baseMajor = (currency.defaultBudgetCents / 100L).coerceAtLeast(100L)
    val rawMajors = when (currency.code) {
        "CNY", "HKD", "MOP" -> listOf(1000L, 1500L, 2000L, 2500L, 3000L)
        "TWD" -> listOf(5000L, 8000L, 10000L, 15000L, 20000L)
        "JPY" -> listOf(50000L, 80000L, 100000L, 120000L, 150000L)
        "KRW" -> listOf(400000L, 600000L, 800000L, 1000000L, 1200000L)
        "USD", "EUR", "GBP", "CHF", "SGD", "AUD", "CAD", "NZD" -> listOf(300L, 500L, 800L, 1000L, 1500L)
        else -> listOf(
            (baseMajor * 6) / 10,
            baseMajor,
            (baseMajor * 13) / 10,
            (baseMajor * 16) / 10,
            baseMajor * 2
        ).map { it.coerceAtLeast(10L) }.distinct()
    }
    return rawMajors.map { major ->
        major.toString() to AmountFormatter.formatAbsolute(
            cents = major * 100L,
            currency = currency,
            omitZeroDecimals = true
        )
    }
}
