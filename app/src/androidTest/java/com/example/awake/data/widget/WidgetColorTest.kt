package com.example.awake.data.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Parcel
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RemoteViews
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.graphics.ColorUtils
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.awake.R
import com.example.awake.data.repository.ThemeModeStore
import com.example.awake.ui.components.paletteForAccent
import com.example.awake.ui.theme.AwakeTheme
import com.example.awake.ui.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WidgetColorTest {
    @get:Rule val compose = createComposeRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun lightThemeKeepsAwakeColorsAcrossSystemPalettes() {
        lateinit var colors: ColorScheme
        compose.setContent {
            AwakeTheme(ThemeMode.LIGHT) { colors = MaterialTheme.colorScheme }
        }
        compose.runOnIdle {
            assertEquals(0xFF4D5C92.toInt(), colors.primary.toArgb())
            assertEquals(0xFFF9F8FE.toInt(), colors.background.toArgb())
            assertEquals(0xFFF4F3F9.toInt(), colors.surfaceContainerLow.toArgb())
            val palette = WidgetPalette(dark = false)
            assertEquals(colors.primary.toArgb(), palette.primary)
            assertEquals(colors.tertiary.toArgb(), palette.card(0, exam = true, isCurrent = true).border)
            assertEquals(colors.onSurface.toArgb(), palette.textPrimary)
        }
    }

    @Test
    fun systemModeRecognizesNightAndRespectsOverrides() {
        val prefs = ThemeModeStore(context)
        val previous = prefs.read()
        fun configuration(mode: Int) = context.createConfigurationContext(Configuration().apply {
            uiMode = Configuration.UI_MODE_TYPE_NORMAL or mode
        })
        val day = configuration(Configuration.UI_MODE_NIGHT_NO)
        val night = configuration(Configuration.UI_MODE_NIGHT_YES)
        try {
            prefs.write(ThemeMode.SYSTEM)
            assertEquals(true, WidgetPalette.from(night).dark)
            assertEquals(false, WidgetPalette.from(day).dark)
            prefs.write(ThemeMode.LIGHT)
            assertEquals(false, WidgetPalette.from(night).dark)
            prefs.write(ThemeMode.DARK)
            assertEquals(true, WidgetPalette.from(day).dark)
        } finally {
            prefs.write(previous)
        }
    }

    @Test
    fun adjacentCardsKeepTheirOwnFillWhenHostReusesDrawables() = compose.runOnIdle {
        val parent = FrameLayout(context)
        val layout = RemoteViews(context.packageName, R.layout.widget_grid_card)
        val first = layout.apply(context, parent)
        val second = layout.apply(context, parent)
        val firstFill = first.findViewById<ImageView>(R.id.widget_grid_card_fill)
        val secondFill = second.findViewById<ImageView>(R.id.widget_grid_card_fill)
        // 模拟桌面复用布局中的同一个底图，绘制时两张卡已经全部绑定完成。
        val cached = context.getDrawable(R.drawable.widget_grid_card_fill)
        firstFill.setImageDrawable(cached)
        secondFill.setImageDrawable(cached)
        val palette = WidgetPalette(dark = false)
        val blue = palette.card(0xFF4778E8.toInt(), exam = false, isCurrent = true)
        val green = palette.card(0xFF719A2C.toInt(), exam = false, isCurrent = true)
        widgetCardViews(context, blue, exam = false).reapply(context, first)
        widgetCardViews(context, green, exam = false).reapply(context, second)
        assertEquals(0xFFCCDCFF.toInt(), firstFill.centerPixel())
        assertEquals(0xFFECFFCC.toInt(), secondFill.centerPixel())
    }

    @Test
    fun coursesRetainTheirColorsAfterRemoteViewsTransport() = compose.runOnIdle {
        val accents = listOf(0xFF4778E8.toInt(), 0xFFD99616.toInt(), 0xFF719A2C.toInt())
        for (dark in listOf(false, true)) {
            val palette = WidgetPalette(dark)
            val row = RemoteViews(context.packageName, R.layout.widget_grid_layer)
            for (accent in accents) {
                val colors = palette.card(accent, exam = false, isCurrent = true)
                row.addView(R.id.widget_grid_layer, widgetCardViews(context, colors, exam = false))
            }
            val parcel = Parcel.obtain()
            val received = try {
                row.writeToParcel(parcel, 0)
                parcel.setDataPosition(0)
                RemoteViews.CREATOR.createFromParcel(parcel)
            } finally {
                parcel.recycle()
            }
            val views = received.apply(context, FrameLayout(context)) as LinearLayout
            accents.forEachIndexed { index, accent ->
                val fill = views.getChildAt(index).findViewById<ImageView>(R.id.widget_grid_card_fill)
                assertEquals(paletteForAccent(accent, dark).background.toArgb(), fill.centerPixel())
            }
        }
    }

    @Test
    fun currentAndOtherWeeksKeepReadableTextInBothThemes() {
        for (dark in listOf(false, true)) {
            val palette = WidgetPalette(dark)
            for (hue in 0 until 360 step 15) {
                val color = android.graphics.Color.HSVToColor(floatArrayOf(hue.toFloat(), 1f, 1f))
                for (current in listOf(false, true)) {
                    val card = palette.card(color, exam = false, isCurrent = current)
                    val contrast = ColorUtils.calculateContrast(card.text, card.fill)
                    assertTrue("dark=$dark hue=$hue current=$current contrast=$contrast", contrast >= 4.5)
                }
            }
        }
    }

    private fun ImageView.centerPixel(): Int {
        layout(0, 0, 96, 160)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        draw(Canvas(bitmap))
        return bitmap.getPixel(width / 2, height / 2)
    }
}
