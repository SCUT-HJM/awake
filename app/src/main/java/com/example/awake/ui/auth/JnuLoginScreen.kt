package com.example.awake.ui.auth

import android.webkit.WebView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.viewinterop.AndroidView
import com.example.awake.data.remote.JnuAuthRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
fun JnuLoginScreen(auth: JnuAuthRepository, onAuthenticated: () -> Unit, onBack: () -> Unit) {
    var webView by remember { mutableStateOf<WebView?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var status by remember(attempt) { mutableStateOf("正在打开暨南大学登录页…") }
    var failed by remember(attempt) { mutableStateOf(false) }

    // 扫码登录可能只改变页面内容，不触发 onPageFinished。
    LaunchedEffect(webView, failed) {
        val view = webView ?: return@LaunchedEffect
        if (failed) return@LaunchedEffect
        while (isActive) {
            delay(750)
            auth.confirmCurrentPage(view, onAuthenticated, onFailure = {})
        }
    }

    SchoolLoginLayout(
        title = "暨南大学登录",
        status = status,
        failed = failed,
        actionLabel = if (failed) "重新打开登录页" else "重新检查登录状态",
        actionEnabled = webView != null,
        onAction = {
            if (failed) attempt++ else webView?.let {
                auth.confirmCurrentPage(it, onAuthenticated, onFailure = { reason -> status = reason })
            }
        },
        onBack = onBack
    ) { modifier ->
        key(attempt) {
            AndroidView(
                modifier = modifier,
                factory = { context ->
                    WebView(context).also { view ->
                        webView = view
                        auth.attach(view,
                            onStatus = { if (!failed) status = it },
                            onFailure = { failed = true; status = it },
                            onAuthenticated = onAuthenticated
                        )
                    }
                },
                onRelease = { released ->
                    if (webView === released) {
                        webView = null
                        auth.cancel(released)
                    }
                    released.destroy()
                }
            )
        }
    }
}
