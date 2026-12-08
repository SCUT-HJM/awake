package com.example.awake.ui.auth

import android.webkit.WebView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.awake.data.remote.ScutAccessMode

@Composable
fun AuthScreen(
    viewModel: AuthViewModel,
    onAuthenticated: () -> Unit,
    onBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val mode = state.selectedMode
    var webView by remember { mutableStateOf<WebView?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(webView, mode) {
        webView?.let { viewModel.attach(it, mode, onAuthenticated) }
    }
    SchoolLoginLayout(
        title = "华南理工大学登录",
        status = state.status,
        failed = state.entryFailed,
        actionLabel = when {
            state.entryFailed -> if (mode == ScutAccessMode.DIRECT) "重试直连" else "重试 WebVPN"
            state.confirming -> "正在检查…"
            else -> "重新检查登录状态"
        },
        onAction = {
            if (state.entryFailed) attempt++ else viewModel.confirmCurrentPage(onAuthenticated)
        },
        actionEnabled = webView != null && !state.confirming,
        onBack = onBack,
        accessModes = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ScutAccessMode.entries.forEach { option ->
                    FilterChip(
                        selected = mode == option,
                        onClick = { viewModel.selectMode(option) },
                        label = { Text(if (option == ScutAccessMode.DIRECT) "校园网直连" else "WebVPN") }
                    )
                }
            }
        }
    ) { modifier ->
        key(attempt) {
            AndroidView(
                modifier = modifier,
                factory = { context -> WebView(context).also { webView = it } },
                onRelease = { released ->
                    if (webView === released) webView = null
                    viewModel.cancel(released)
                    released.destroy()
                }
            )
        }
    }
}
