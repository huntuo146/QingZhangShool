package com.campusledger.app.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.campusledger.app.core.CurrencyCatalog
import com.campusledger.app.core.CurrencySpec
import com.campusledger.app.core.LocaleCatalog

/** 语义化主题访问入口：`LedgerTheme.colors` / `LedgerTheme.typography` / `LedgerTheme.isPrivacyMode` / `LedgerTheme.layout` / `LedgerTheme.currency` */
object LedgerTheme {
    val colors: LedgerColors
        @Composable
        @ReadOnlyComposable
        get() = LocalLedgerColors.current

    val typography: LedgerTypography
        @Composable
        @ReadOnlyComposable
        get() = LocalLedgerTypography.current

    val isPrivacyMode: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalPrivacyMode.current

    val layout: LedgerLayoutSpec
        @Composable
        @ReadOnlyComposable
        get() = LocalLedgerLayout.current

    val currency: CurrencySpec
        @Composable
        @ReadOnlyComposable
        get() = LocalAppCurrency.current

    val languageTag: String
        @Composable
        @ReadOnlyComposable
        get() = LocalAppLanguage.current
}

@Composable
private fun animateThemeColor(target: Color): Color {
    val color by animateColorAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = LedgerMotion.MEDIUM_MS),
        label = "themeColor"
    )
    return color
}

/**
 * 轻账校园 2.0 主题入口：
 * - 同时提供 `LocalLedgerColors`、`LocalLedgerTypography` 与 `LocalPrivacyMode`
 * - 主题切换时关键表面与文字色做 250ms 平滑过渡，无闪白
 * - 底层 `MaterialTheme` 映射 `LedgerLightColorScheme` / `LedgerDarkColorScheme`（关闭 tonal 染色）
 */
@Composable
fun CampusLedgerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    privacyMode: Boolean = false,
    currency: CurrencySpec = CurrencyCatalog.CNY,
    languageTag: String = LocaleCatalog.DEFAULT_TAG,
    content: @Composable () -> Unit
) {
    val target = if (darkTheme) DarkLedgerColors else LightLedgerColors
    val animatedColors = LedgerColors(
        isDark = darkTheme,
        canvas = animateThemeColor(target.canvas),
        card = animateThemeColor(target.card),
        sheet = animateThemeColor(target.sheet),
        fieldFill = animateThemeColor(target.fieldFill),
        track = animateThemeColor(target.track),
        pressed = target.pressed,
        hairline = animateThemeColor(target.hairline),
        stroke = animateThemeColor(target.stroke),
        scrim = target.scrim,
        inverseSurface = animateThemeColor(target.inverseSurface),
        onInverseSurface = animateThemeColor(target.onInverseSurface),
        textPrimary = animateThemeColor(target.textPrimary),
        textSecondary = animateThemeColor(target.textSecondary),
        textTertiary = animateThemeColor(target.textTertiary),
        textDisabled = animateThemeColor(target.textDisabled),
        brand = animateThemeColor(target.brand),
        onBrand = animateThemeColor(target.onBrand),
        brandContainer = animateThemeColor(target.brandContainer),
        onBrandContainer = animateThemeColor(target.onBrandContainer),
        expense = animateThemeColor(target.expense),
        income = animateThemeColor(target.income),
        incomeContainer = animateThemeColor(target.incomeContainer),
        onIncomeContainer = animateThemeColor(target.onIncomeContainer),
        budgetOk = animateThemeColor(target.budgetOk),
        warning = animateThemeColor(target.warning),
        warningFill = animateThemeColor(target.warningFill),
        warningContainer = animateThemeColor(target.warningContainer),
        onWarningContainer = animateThemeColor(target.onWarningContainer),
        danger = animateThemeColor(target.danger),
        dangerContainer = animateThemeColor(target.dangerContainer),
        onDangerContainer = animateThemeColor(target.onDangerContainer),
        barNormal = animateThemeColor(target.barNormal),
        segmentedThumb = animateThemeColor(target.segmentedThumb)
    )

    val colorScheme = if (darkTheme) LedgerDarkColorScheme else LedgerLightColorScheme

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val widthDp = maxWidth.value.toInt()
        val heightDp = maxHeight.value.toInt()
        val layoutSpec = remember(widthDp, heightDp) {
            LedgerLayoutSpec.fromWindowSize(widthDp = widthDp, heightDp = heightDp)
        }

        CompositionLocalProvider(
            LocalLedgerColors provides animatedColors,
            LocalLedgerTypography provides DefaultLedgerTypography,
            LocalPrivacyMode provides privacyMode,
            LocalLedgerLayout provides layoutSpec,
            LocalAppCurrency provides currency,
            LocalAppLanguage provides languageTag
        ) {
            MaterialTheme(
                colorScheme = colorScheme,
                typography = LedgerMaterialTypography,
                shapes = LedgerMaterialShapes,
                content = content
            )
        }
    }
}
