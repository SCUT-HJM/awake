package com.example.awake

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import com.example.awake.data.widget.AwakeWidgetUpdater
import com.example.awake.data.widget.WidgetNavigation
import com.example.awake.data.widget.WidgetOpenRequest
import com.example.awake.ui.navigation.AppNavHost
import com.example.awake.ui.theme.AwakeTheme
import com.example.awake.ui.theme.LocalDarkTheme
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private val widgetOpenRequest = MutableStateFlow<WidgetOpenRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleWidgetIntent(intent)
        val container = (application as AwakeApplication).container
        container.updateManager.checkOnLaunch()
        setContent {
            val themeMode by container.themeModeFlow.collectAsState()
            AwakeTheme(themeMode = themeMode) {
                val dark = LocalDarkTheme.current
                val surfaceColor = MaterialTheme.colorScheme.surface.toArgb()
                LaunchedEffect(dark, surfaceColor) {
                    // Android 15 起系统栏透明。更早版本同步栏底色，保证图标有足够对比度。
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                        @Suppress("DEPRECATION")
                        window.statusBarColor = surfaceColor
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            @Suppress("DEPRECATION")
                            window.navigationBarColor = surfaceColor
                        }
                    }
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = !dark
                        isAppearanceLightNavigationBars = !dark
                    }
                }
                AppNavHost(
                    container = container,
                    widgetOpenRequest = widgetOpenRequest,
                    onWidgetOpenConsumed = { widgetOpenRequest.value = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleWidgetIntent(intent)
    }

    private fun handleWidgetIntent(intent: Intent?) {
        if (intent?.action != WidgetNavigation.ACTION_OPEN_WEEK) return
        widgetOpenRequest.value = WidgetOpenRequest(
            timetableId = intent.takeIf { it.hasExtra(WidgetNavigation.EXTRA_TIMETABLE_ID) }
                ?.getLongExtra(WidgetNavigation.EXTRA_TIMETABLE_ID, -1L)
                ?.takeIf { it >= 0L },
            week = intent.takeIf { it.hasExtra(WidgetNavigation.EXTRA_WEEK) }
                ?.getIntExtra(WidgetNavigation.EXTRA_WEEK, -1)
                ?.takeIf { it in 1..30 }
        )
    }

    override fun onResume() {
        super.onResume()
        (application as AwakeApplication).container.updateManager.onAppForeground()
        AwakeWidgetUpdater.requestUpdate(this, resetToCurrentWeek = false)
    }

    override fun onPause() {
        (application as AwakeApplication).container.updateManager.onAppBackground()
        super.onPause()
    }
}
