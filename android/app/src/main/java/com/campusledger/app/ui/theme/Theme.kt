package com.campusledger.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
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

private val CampusLedgerShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

/**
 * 轻账校园 Material 3 浅色主题。
 *
 * 仅使用 Material 3 内置的 [lightColorScheme]，不启用动态取色，
 * 保证任意 Android 版本（minSdk 26）观感一致。
 */
@Composable
fun CampusLedgerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CampusLedgerLightColorScheme,
        typography = Typography(),
        shapes = CampusLedgerShapes,
        content = content
    )
}
