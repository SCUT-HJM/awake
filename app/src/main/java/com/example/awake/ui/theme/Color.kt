package com.example.awake.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

// 应用和桌面小组件共用固定色板。跟随系统只切换明暗，不读取壁纸配色。
private val LightColors = lightColorScheme(
    primary = Color(0xFF4D5C92),
    primaryContainer = Color(0xFFDCE2FF),
    onPrimaryContainer = Color(0xFF06174B),
    inversePrimary = Color(0xFFB6C4FF),
    secondary = Color(0xFF595E72),
    secondaryContainer = Color(0xFFDEE2F9),
    onSecondaryContainer = Color(0xFF161B2C),
    tertiary = Color(0xFF745470),
    tertiaryContainer = Color(0xFFFFD7F5),
    onTertiaryContainer = Color(0xFF2B122A),
    background = Color(0xFFF9F8FE),
    surface = Color(0xFFF9F8FE),
    onBackground = Color(0xFF1C1B1F),
    onSurface = Color(0xFF1C1B1F),
    onSurfaceVariant = Color(0xFF49454F),
    surfaceVariant = Color(0xFFE2E2ED),
    surfaceBright = Color(0xFFF9F8FE),
    surfaceContainerLow = Color(0xFFF4F3F9),
    surfaceContainer = Color(0xFFEEEDF5),
    surfaceContainerHigh = Color(0xFFE8E7EF),
    surfaceContainerHighest = Color(0xFFE2E2ED)
)

private val DarkColors = darkColorScheme(
    primary = LightColors.inversePrimary,
    onPrimary = Color(0xFF1C2D60),
    primaryContainer = Color(0xFF354478),
    onPrimaryContainer = LightColors.primaryContainer,
    inversePrimary = LightColors.primary,
    secondary = Color(0xFFC2C6DD),
    onSecondary = Color(0xFF2B3042),
    secondaryContainer = Color(0xFF414659),
    onSecondaryContainer = LightColors.secondaryContainer,
    tertiary = Color(0xFFE2BADA),
    onTertiary = Color(0xFF422740),
    tertiaryContainer = Color(0xFF5A3D58),
    onTertiaryContainer = LightColors.tertiaryContainer,
    background = Color(0xFF1C1B1F),
    surface = Color(0xFF1C1B1F),
    surfaceContainerLow = Color(0xFF25242B),
    surfaceContainer = Color(0xFF2B2930),
    surfaceContainerHigh = Color(0xFF333139),
    surfaceContainerHighest = Color(0xFF3A3841),
    onBackground = Color(0xFFE6E1E5),
    onSurface = Color(0xFFE6E1E5),
    onSurfaceVariant = Color(0xFFCAC4D0)
)

internal fun awakeColorScheme(dark: Boolean) = if (dark) DarkColors else LightColors

internal fun timetableBackground(dark: Boolean) =
    if (dark) DarkColors.background else Color(0xFFE9ECF8)
