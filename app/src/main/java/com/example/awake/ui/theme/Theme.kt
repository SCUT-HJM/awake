package com.example.awake.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * 当前是否渲染深色外观（已考虑 App 内手动覆盖，不只是系统状态）。
 * 少数使用固定配色（如课表网格、卡片）的位置通过它做深浅分支。
 */
val LocalDarkTheme = staticCompositionLocalOf { false }

@Composable
fun AwakeTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit
) {
    val darkTheme = themeMode.isDark(isSystemInDarkTheme())
    CompositionLocalProvider(LocalDarkTheme provides darkTheme) {
        MaterialTheme(
            colorScheme = awakeColorScheme(darkTheme),
            typography = Typography,
            content = content
        )
    }
}
