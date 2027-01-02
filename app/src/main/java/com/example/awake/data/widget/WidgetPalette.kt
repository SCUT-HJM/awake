package com.example.awake.data.widget

import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.graphics.toArgb
import com.example.awake.data.repository.ThemeModeStore
import com.example.awake.ui.components.cardColors
import com.example.awake.ui.components.paletteForAccent
import com.example.awake.ui.theme.awakeColorScheme

/** 每次刷新按当前深浅模式取色，和应用内课表使用同一套主题与课程配色。 */
internal class WidgetPalette(val dark: Boolean) {
    private val theme = awakeColorScheme(dark)
    val primary = theme.primary.toArgb()
    val onPrimary = theme.onPrimary.toArgb()
    val textPrimary = theme.onSurface.toArgb()
    val textSecondary = theme.onSurfaceVariant.toArgb()
    val emptyPeriodBackground = if (dark) 0xFF2B2930.toInt() else 0xFFE1E7F5.toInt()

    data class CardColors(val fill: Int, val border: Int, val text: Int)

    fun card(color: Int, exam: Boolean, isCurrent: Boolean): CardColors {
        val colors = cardColors(paletteForAccent(color, dark), dark, exam, isCurrent)
        return CardColors(colors.fill.toArgb(), colors.border.toArgb(), colors.text.toArgb())
    }

    companion object {
        fun from(context: Context): WidgetPalette {
            val nightMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            val dark = ThemeModeStore(context).read().isDark(nightMode == Configuration.UI_MODE_NIGHT_YES)
            return WidgetPalette(dark)
        }
    }
}
