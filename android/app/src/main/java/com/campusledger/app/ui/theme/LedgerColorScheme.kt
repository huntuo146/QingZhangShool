package com.campusledger.app.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Material 3 ColorScheme 映射表（Spec 2.2.7）：
 * - `surfaceTint = Color.Transparent` 彻底关闭 M3 染色抬升
 * - `secondaryContainer` 映射到 `fieldFill`，消除原生 M3 默认彩色药丸感
 */
val LedgerLightColorScheme = lightColorScheme(
    primary = Color(0xFF2D5B8C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE3ECF6),
    onPrimaryContainer = Color(0xFF173A5E),
    secondary = Color(0xFF5B6270),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFF0F2F5),
    onSecondaryContainer = Color(0xFF14171C),
    tertiary = Color(0xFF1B7F53),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE3F3EA),
    onTertiaryContainer = Color(0xFF0E5235),
    error = Color(0xFFC4362F),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFBE7E5),
    onErrorContainer = Color(0xFF7A1D18),
    background = Color(0xFFF4F5F7),
    onBackground = Color(0xFF14171C),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF14171C),
    surfaceVariant = Color(0xFFF0F2F5),
    onSurfaceVariant = Color(0xFF5B6270),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF0F2F5),
    surfaceContainerHigh = Color(0xFFE8EBEF),
    surfaceContainerHighest = Color(0xFFDFE3E8),
    surfaceDim = Color(0xFFE6E8EC),
    surfaceBright = Color(0xFFFFFFFF),
    outline = Color(0xFFD5D8DE),
    outlineVariant = Color(0xFFE6E8EC),
    inverseSurface = Color(0xFF1E2228),
    inverseOnSurface = Color(0xFFF4F5F7),
    inversePrimary = Color(0xFF8DB3DE),
    surfaceTint = Color.Transparent,
    scrim = Color(0xFF000000)
)

val LedgerDarkColorScheme = darkColorScheme(
    primary = Color(0xFF8DB3DE),
    onPrimary = Color(0xFF0E2A47),
    primaryContainer = Color(0xFF1B3350),
    onPrimaryContainer = Color(0xFFD3E3F5),
    secondary = Color(0xFFA3A9B4),
    onSecondary = Color(0xFF14171C),
    secondaryContainer = Color(0xFF262A2F),
    onSecondaryContainer = Color(0xFFECEEF1),
    tertiary = Color(0xFF5BC894),
    onTertiary = Color(0xFF0A2416),
    tertiaryContainer = Color(0xFF12301F),
    onTertiaryContainer = Color(0xFFBFEBD2),
    error = Color(0xFFF2877E),
    onError = Color(0xFF3B0A07),
    errorContainer = Color(0xFF3B1614),
    onErrorContainer = Color(0xFFFFD9D5),
    background = Color(0xFF000000),
    onBackground = Color(0xFFECEEF1),
    surface = Color(0xFF15171A),
    onSurface = Color(0xFFECEEF1),
    surfaceVariant = Color(0xFF262A2F),
    onSurfaceVariant = Color(0xFFA3A9B4),
    surfaceContainerLowest = Color(0xFF0B0C0E),
    surfaceContainerLow = Color(0xFF15171A),
    surfaceContainer = Color(0xFF1D2024),
    surfaceContainerHigh = Color(0xFF262A2F),
    surfaceContainerHighest = Color(0xFF30343A),
    surfaceDim = Color(0xFF000000),
    surfaceBright = Color(0xFF2C3036),
    outline = Color(0xFF3A3E45),
    outlineVariant = Color(0xFF24272C),
    inverseSurface = Color(0xFFECEEF1),
    inverseOnSurface = Color(0xFF14171C),
    inversePrimary = Color(0xFF2D5B8C),
    surfaceTint = Color.Transparent,
    scrim = Color(0xFF000000)
)
