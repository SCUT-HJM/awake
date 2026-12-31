package com.example.awake.data.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.example.awake.data.repository.ThemeModeStore
import com.example.awake.ui.components.paletteForAccent
import com.example.awake.ui.theme.awakeColorScheme
import com.example.awake.ui.theme.timetableBackground

/** 每次刷新按当前深浅模式取色，和应用内课表使用同一套主题与课程配色。 */
internal class WidgetPalette(val dark: Boolean) {
    private val theme = awakeColorScheme(dark)
    val primary = theme.primary.toArgb()
    val textPrimary = theme.onSurface.toArgb()
    val textSecondary = theme.onSurfaceVariant.toArgb()
    val emptyPeriodBackground = if (dark) 0xFF2B2930.toInt() else 0xFFE1E7F5.toInt()
    private val surface = timetableBackground(dark).toArgb()

    data class CardColors(val fill: Int, val border: Int, val text: Int)

    fun card(color: Int, exam: Boolean, isCurrent: Boolean): CardColors {
        val palette = paletteForAccent(color, dark)
        val fill = palette.background.toArgb()
        val border = if (exam) theme.tertiary.toArgb() else blend(palette.accent.toArgb(), 0.75f, fill)
        // RemoteViews 中逐层预混非本周课程的透明度，与应用内整卡 alpha 一致。
        fun visible(argb: Int) = if (isCurrent) argb else blend(argb, 0.42f, surface)
        return CardColors(visible(fill), visible(border), visible(textPrimary))
    }

    private fun blend(fg: Int, alpha: Float, bg: Int): Int {
        val r = (Color.red(fg) * alpha + Color.red(bg) * (1 - alpha)).toInt()
        val g = (Color.green(fg) * alpha + Color.green(bg) * (1 - alpha)).toInt()
        val b = (Color.blue(fg) * alpha + Color.blue(bg) * (1 - alpha)).toInt()
        return Color.rgb(r, g, b)
    }

    companion object {
        fun from(context: Context): WidgetPalette {
            val nightMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            val dark = ThemeModeStore(context).read().isDark(nightMode == Configuration.UI_MODE_NIGHT_YES)
            return WidgetPalette(dark)
        }
    }
}
