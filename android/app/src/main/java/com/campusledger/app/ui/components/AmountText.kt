package com.campusledger.app.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import com.campusledger.app.core.AmountFormatter
import com.campusledger.app.core.CurrencySpec
import com.campusledger.app.ui.theme.LedgerMotion
import com.campusledger.app.ui.theme.LedgerTheme

/**
 * 洞察页三段式 Hero 金额（Spec 2.3）：
 * `<symbol>` + `3,284` + `.50`（0 位小数币种自动省略小数段）
 * - 自动按基线对齐
 * - 超宽时 40sp -> 36sp -> 32sp -> 28sp 逐级降级，不换行、不省略
 * - 隐私模式 150ms Crossfade 为 `<symbol>****`
 */
@Composable
fun HeroAmountText(
    cents: Long,
    modifier: Modifier = Modifier,
    primaryColor: Color = LedgerTheme.colors.textPrimary,
    secondaryColor: Color = LedgerTheme.colors.textSecondary,
    ignorePrivacy: Boolean = false,
    currency: CurrencySpec = LedgerTheme.currency
) {
    val isPrivate = !ignorePrivacy && LedgerTheme.isPrivacyMode
    val typo = LedgerTheme.typography
    val parts = remember(cents, currency.code) { AmountFormatter.splitHeroParts(cents, currency) }
    val sizeSteps = remember { listOf(40, 36, 32, 28) }
    var sizeIndex by remember(cents, isPrivate, currency.code) { mutableIntStateOf(0) }
    val heroSizeSp = sizeSteps[sizeIndex]
    val decimalSizeSp = when (heroSizeSp) {
        40 -> 24
        36 -> 21
        32 -> 19
        else -> 17
    }
    val currencySizeSp = when (heroSizeSp) {
        40 -> 22
        36 -> 20
        32 -> 18
        else -> 16
    }

    Crossfade(
        targetState = isPrivate,
        animationSpec = tween(durationMillis = LedgerMotion.SHORT_MS),
        label = "heroPrivacy",
        modifier = modifier
    ) { masked ->
        if (masked) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "${parts.sign}${currency.symbol}",
                    style = typo.heroCurrency.copy(fontSize = currencySizeSp.sp),
                    color = secondaryColor,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.alignByBaseline()
                )
                Text(
                    text = AmountFormatter.MASK,
                    style = typo.heroAmount.copy(fontSize = heroSizeSp.sp),
                    color = primaryColor,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.alignByBaseline()
                )
            }
        } else {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = "${parts.sign}${currency.symbol}",
                    style = typo.heroCurrency.copy(fontSize = currencySizeSp.sp),
                    color = secondaryColor,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.alignByBaseline()
                )
                Text(
                    text = parts.integerPart,
                    style = typo.heroAmount.copy(fontSize = heroSizeSp.sp),
                    color = primaryColor,
                    maxLines = 1,
                    softWrap = false,
                    onTextLayout = { result ->
                        if (result.hasVisualOverflow && sizeIndex < sizeSteps.lastIndex) {
                            sizeIndex += 1
                        }
                    },
                    modifier = Modifier.alignByBaseline()
                )
                if (parts.decimalPart.isNotEmpty()) {
                    Text(
                        text = parts.decimalPart,
                        style = typo.heroDecimal.copy(fontSize = decimalSizeSp.sp),
                        color = secondaryColor,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.alignByBaseline()
                    )
                }
            }
        }
    }
}

@Composable
fun HeroAmountText(
    cents: Int,
    modifier: Modifier = Modifier,
    primaryColor: Color = LedgerTheme.colors.textPrimary,
    secondaryColor: Color = LedgerTheme.colors.textSecondary,
    ignorePrivacy: Boolean = false,
    currency: CurrencySpec = LedgerTheme.currency
) {
    HeroAmountText(
        cents = cents.toLong(),
        modifier = modifier,
        primaryColor = primaryColor,
        secondaryColor = secondaryColor,
        ignorePrivacy = ignorePrivacy,
        currency = currency
    )
}

/** 通用金额文本（支持千分位、正负号、整元省略、多货币与自动遵循隐私遮挡） */
@Composable
fun FormattedAmountText(
    cents: Long,
    modifier: Modifier = Modifier,
    style: TextStyle = LedgerTheme.typography.statAmount,
    color: Color = LedgerTheme.colors.textPrimary,
    withSymbol: Boolean = true,
    showPlus: Boolean = false,
    omitZeroDecimals: Boolean = false,
    textDecoration: TextDecoration? = null,
    ignorePrivacy: Boolean = false,
    currency: CurrencySpec = LedgerTheme.currency
) {
    val isPrivate = !ignorePrivacy && LedgerTheme.isPrivacyMode
    val text = AmountFormatter.formatSigned(
        cents = cents,
        withSymbol = withSymbol,
        showPlus = showPlus,
        omitZeroDecimals = omitZeroDecimals,
        privacyMode = isPrivate,
        currency = currency
    )
    Crossfade(
        targetState = text,
        animationSpec = tween(durationMillis = LedgerMotion.SHORT_MS),
        label = "amountPrivacy",
        modifier = modifier
    ) { rendered ->
        Text(
            text = rendered,
            style = style,
            color = color,
            textDecoration = textDecoration,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun FormattedAmountText(
    cents: Int,
    modifier: Modifier = Modifier,
    style: TextStyle = LedgerTheme.typography.statAmount,
    color: Color = LedgerTheme.colors.textPrimary,
    withSymbol: Boolean = true,
    showPlus: Boolean = false,
    omitZeroDecimals: Boolean = false,
    textDecoration: TextDecoration? = null,
    ignorePrivacy: Boolean = false,
    currency: CurrencySpec = LedgerTheme.currency
) {
    FormattedAmountText(
        cents = cents.toLong(),
        modifier = modifier,
        style = style,
        color = color,
        withSymbol = withSymbol,
        showPlus = showPlus,
        omitZeroDecimals = omitZeroDecimals,
        textDecoration = textDecoration,
        ignorePrivacy = ignorePrivacy,
        currency = currency
    )
}

/** 单笔收支金额（支出 = 中性墨色 + `−`，收入 = 绿色 + `+`，支持单笔自定义币种） */
@Composable
fun TransactionAmountText(
    cents: Long,
    direction: String,
    modifier: Modifier = Modifier,
    withSymbol: Boolean = false,
    style: TextStyle = LedgerTheme.typography.listAmount,
    ignorePrivacy: Boolean = false,
    currency: CurrencySpec = LedgerTheme.currency
) {
    val colors = LedgerTheme.colors
    val isPrivate = !ignorePrivacy && LedgerTheme.isPrivacyMode
    val textColor = if (direction == "income") colors.income else colors.expense
    val text = AmountFormatter.formatTransaction(
        cents = cents,
        direction = direction,
        withSymbol = withSymbol,
        privacyMode = isPrivate,
        currency = currency
    )
    Crossfade(
        targetState = text,
        animationSpec = tween(durationMillis = LedgerMotion.SHORT_MS),
        label = "txAmountPrivacy",
        modifier = modifier
    ) { rendered ->
        Text(
            text = rendered,
            style = style,
            color = textColor,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
fun TransactionAmountText(
    cents: Int,
    direction: String,
    modifier: Modifier = Modifier,
    withSymbol: Boolean = false,
    style: TextStyle = LedgerTheme.typography.listAmount,
    ignorePrivacy: Boolean = false,
    currency: CurrencySpec = LedgerTheme.currency
) {
    TransactionAmountText(
        cents = cents.toLong(),
        direction = direction,
        modifier = modifier,
        withSymbol = withSymbol,
        style = style,
        ignorePrivacy = ignorePrivacy,
        currency = currency
    )
}
