package com.campusledger.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** 校园主色：青绿 / 翡翠 */
val CampusGreen = Color(0xFF0F9D8C)
val CampusGreenDeep = Color(0xFF0A6E62)
val CampusTealMint = Color(0xFF1FBFA8)

/** 页面背景与卡片：偏冷的干净白，长时间看不刺眼 */
val CampusBackground = Color(0xFFF5FAF8)
val CampusSurface = Color(0xFFFFFFFF)
val CampusSurfaceMuted = Color(0xFFE8F4F1)
val CampusOutline = Color(0xFFBFD8D3)
val CampusOnSurface = Color(0xFF14211F)
val CampusOnSurfaceMuted = Color(0xFF4A5C58)
val CampusAmountRed = Color(0xFFB3261E)

private val CampusLedgerLightColorScheme = lightColorScheme(
    primary = CampusGreen,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB7EFE6),
    onPrimaryContainer = Color(0xFF00201B),
    secondary = CampusTealMint,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD2F3EC),
    onSecondaryContainer = Color(0xFF06231E),
    tertiary = CampusGreenDeep,
    onTertiary = Color.White,
    background = CampusBackground,
    onBackground = CampusOnSurface,
    surface = CampusSurface,
    onSurface = CampusOnSurface,
    surfaceVariant = CampusSurfaceMuted,
    onSurfaceVariant = CampusOnSurfaceMuted,
    surfaceTint = CampusGreen,
    outline = CampusOutline,
    outlineVariant = Color(0xFFDCEBE7),
    error = CampusAmountRed,
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B)
)

private val CampusLedgerDarkColorScheme = darkColorScheme(
    primary = Color(0xFF4AD9C2),
    onPrimary = Color(0xFF003730),
    primaryContainer = Color(0xFF005046),
    onPrimaryContainer = Color(0xFFB7EFE6),
    secondary = Color(0xFF83D5C5),
    onSecondary = Color(0xFF003730),
    secondaryContainer = Color(0xFF1A4B43),
    onSecondaryContainer = Color(0xFFCFF2EA),
    tertiary = Color(0xFF6DD4C0),
    onTertiary = Color(0xFF003730),
    background = Color(0xFF0F1716),
    onBackground = Color(0xFFE2ECE9),
    surface = Color(0xFF172220),
    onSurface = Color(0xFFE2ECE9),
    surfaceVariant = Color(0xFF233330),
    onSurfaceVariant = Color(0xFFB2C5C0),
    surfaceTint = Color(0xFF4AD9C2),
    outline = Color(0xFF3E524E),
    outlineVariant = Color(0xFF293A37),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC)
)

private val CampusLedgerShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

/**
 * 轻账校园 Material 3 主题（支持跟随系统 / 浅色 / 深色）。
 */
@Composable
fun CampusLedgerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) CampusLedgerDarkColorScheme else CampusLedgerLightColorScheme,
        typography = Typography(),
        shapes = CampusLedgerShapes,
        content = content
    )
}
