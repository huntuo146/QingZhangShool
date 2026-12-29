package com.campusledger.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.campusledger.app.core.CurrencyCatalog
import com.campusledger.app.core.CurrencySpec
import com.campusledger.app.core.LocaleCatalog

/**
 * 轻账校园 2.0 语义色表（严格遵循 Design Spec 2.2）。
 *
 * 业务组件优先通过 `LedgerTheme.colors.xxx` 读取，确保深浅色表面层级与金融语义精确一致。
 */
@Immutable
data class LedgerColors(
    val isDark: Boolean,
    // 表面与结构
    val canvas: Color,
    val card: Color,
    val sheet: Color,
    val fieldFill: Color,
    val track: Color,
    val pressed: Color,
    val hairline: Color,
    val stroke: Color,
    val scrim: Color,
    val inverseSurface: Color,
    val onInverseSurface: Color,
    // 文字四级层级
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val textDisabled: Color,
    // 品牌主色：砚青蓝
    val brand: Color,
    val onBrand: Color,
    val brandContainer: Color,
    val onBrandContainer: Color,
    // 金融语义色
    val expense: Color,
    val income: Color,
    val incomeContainer: Color,
    val onIncomeContainer: Color,
    val budgetOk: Color,
    val warning: Color,
    val warningFill: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val danger: Color,
    val dangerContainer: Color,
    val onDangerContainer: Color,
    // 趋势柱图普通柱色 & 滑块亮面
    val barNormal: Color,
    val segmentedThumb: Color
)

val LightLedgerColors = LedgerColors(
    isDark = false,
    canvas = Color(0xFFF4F5F7),
    card = Color(0xFFFFFFFF),
    sheet = Color(0xFFFFFFFF),
    fieldFill = Color(0xFFF0F2F5),
    track = Color(0xFFE8EBEF),
    pressed = Color(0x0A14171C),
    hairline = Color(0xFFE6E8EC),
    stroke = Color(0xFFD5D8DE),
    scrim = Color(0x66000000),
    inverseSurface = Color(0xFF1E2228),
    onInverseSurface = Color(0xFFF4F5F7),
    textPrimary = Color(0xFF14171C),
    textSecondary = Color(0xFF5B6270),
    textTertiary = Color(0xFF8A909C),
    textDisabled = Color(0xFFB9BDC5),
    brand = Color(0xFF2D5B8C),
    onBrand = Color(0xFFFFFFFF),
    brandContainer = Color(0xFFE3ECF6),
    onBrandContainer = Color(0xFF173A5E),
    expense = Color(0xFF14171C),
    income = Color(0xFF1B7F53),
    incomeContainer = Color(0xFFE3F3EA),
    onIncomeContainer = Color(0xFF0E5235),
    budgetOk = Color(0xFF2D5B8C),
    warning = Color(0xFFA35F00),
    warningFill = Color(0xFFE8A33A),
    warningContainer = Color(0xFFFCF1DF),
    onWarningContainer = Color(0xFF6B3F00),
    danger = Color(0xFFC4362F),
    dangerContainer = Color(0xFFFBE7E5),
    onDangerContainer = Color(0xFF7A1D18),
    barNormal = Color(0xFFC9D3DF),
    segmentedThumb = Color(0xFFFFFFFF)
)

val DarkLedgerColors = LedgerColors(
    isDark = true,
    canvas = Color(0xFF000000),
    card = Color(0xFF15171A),
    sheet = Color(0xFF1D2024),
    fieldFill = Color(0xFF262A2F),
    track = Color(0xFF2C3036),
    pressed = Color(0x0FFFFFFF),
    hairline = Color(0xFF24272C),
    stroke = Color(0xFF3A3E45),
    scrim = Color(0xA3000000),
    inverseSurface = Color(0xFFECEEF1),
    onInverseSurface = Color(0xFF14171C),
    textPrimary = Color(0xFFECEEF1),
    textSecondary = Color(0xFFA3A9B4),
    textTertiary = Color(0xFF737A86),
    textDisabled = Color(0xFF4A4F57),
    brand = Color(0xFF8DB3DE),
    onBrand = Color(0xFF0E2A47),
    brandContainer = Color(0xFF1B3350),
    onBrandContainer = Color(0xFFD3E3F5),
    expense = Color(0xFFECEEF1),
    income = Color(0xFF5BC894),
    incomeContainer = Color(0xFF12301F),
    onIncomeContainer = Color(0xFFBFEBD2),
    budgetOk = Color(0xFF8DB3DE),
    warning = Color(0xFFF2B45A),
    warningFill = Color(0xFFE0A246),
    warningContainer = Color(0xFF3A2A10),
    onWarningContainer = Color(0xFFF8DDB0),
    danger = Color(0xFFF2877E),
    dangerContainer = Color(0xFF3B1614),
    onDangerContainer = Color(0xFFFFD9D5),
    barNormal = Color(0xFF3A4A5E),
    segmentedThumb = Color(0xFF3A3E45)
)

val LocalLedgerColors = staticCompositionLocalOf { LightLedgerColors }

/** 全局金额隐私遮挡态（OCR 微调与编辑填单页不受其影响） */
val LocalPrivacyMode = compositionLocalOf { false }

/** 全局默认显示货币 */
val LocalAppCurrency = compositionLocalOf<CurrencySpec> { CurrencyCatalog.CNY }

/** 全局当前语言 tag */
val LocalAppLanguage = compositionLocalOf { LocaleCatalog.DEFAULT_TAG }
