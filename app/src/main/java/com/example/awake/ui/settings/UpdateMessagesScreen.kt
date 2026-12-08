package com.example.awake.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.awake.data.update.AppUpdateState
import com.example.awake.data.update.GitHubRelease
import com.example.awake.data.update.GitHubReleaseChecker
import com.example.awake.data.update.sameApkAs
import kotlinx.coroutines.launch

private const val RELEASES_PAGE = "https://github.com/${GitHubReleaseChecker.DEFAULT_REPO}/releases"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun UpdateMessagesScreen(
    state: AppUpdateState,
    onCheck: () -> Unit,
    onMarkAllRead: () -> Unit,
    onDownload: (GitHubRelease) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val messages = state.messages
    val latest = messages.firstOrNull()
    val available = state.availableRelease
    var expandedVersion by rememberSaveable { mutableStateOf<Int?>(null) }

    fun openInBrowser(url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        runCatching { context.startActivity(Intent.createChooser(intent, "打开发布页")) }
            .onFailure { scope.launch { snackbar.showSnackbar("无法打开浏览器") } }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("消息", fontWeight = FontWeight.Bold) },
                actions = {
                    TextButton(enabled = state.hasUnreadMessages, onClick = onMarkAllRead) { Text("全部已读") }
                    IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "关闭消息") }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            UpdateActions(state, onDownload, ::openInBrowser)
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
                contentPadding = PaddingValues(start = 18.dp, top = 4.dp, end = 18.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("当前版本", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                val version = state.currentVersionName.ifBlank { "Awake" }
                                val upToDate = latest != null && available == null && !state.checkFailed && !state.checking
                                Text(if (upToDate) "$version · 已是最新版本" else version, style = MaterialTheme.typography.titleMedium)
                            }
                            TextButton(onClick = onCheck, enabled = !state.checking && !state.downloading) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text("检查更新", modifier = Modifier.padding(start = 6.dp))
                            }
                        }
                        if (state.checking) {
                            Text(
                                "正在检查更新…", style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                            )
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        } else if (state.checkFailed) {
                            Text(
                                if (latest == null) "暂时无法获取发布说明，点「检查更新」重试。"
                                else "暂时无法检查更新，已显示上次获取的发布说明。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                            )
                        }
                    }
                }
                if (latest == null) {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = MaterialTheme.shapes.large,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("暂无更新消息", style = MaterialTheme.typography.titleMedium)
                                TextButton(onClick = { openInBrowser(RELEASES_PAGE) }) { Text("查看 GitHub 发布页") }
                            }
                        }
                    }
                }
                items(messages, key = { it.versionCode }) { release ->
                    val expanded = release.versionCode == (expandedVersion ?: latest?.versionCode)
                    ReleaseMessage(
                        release = release,
                        status = when (release.versionCode) {
                            state.currentVersionCode -> "已安装"
                            available?.versionCode -> "可更新"
                            else -> null
                        },
                        unread = state.isUnread(release),
                        expanded = expanded,
                        onToggle = { expandedVersion = if (expanded) 0 else release.versionCode },
                        onOpenRelease = { openInBrowser(release.pageUrl.ifBlank { RELEASES_PAGE }) }
                    )
                }
            }
        }
    }
}

@Composable
private fun ReleaseMessage(
    release: GitHubRelease,
    status: String?,
    unread: Boolean,
    expanded: Boolean,
    onToggle: () -> Unit,
    onOpenRelease: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = colors.surfaceContainerLowest,
        border = BorderStroke(1.dp, if (unread) colors.primary.copy(alpha = 0.55f) else colors.outlineVariant)
    ) {
        Column {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onToggle)
                    .semantics { stateDescription = if (expanded) "已展开" else "已折叠" }
                    .heightIn(min = 72.dp)
                    .background(if (unread) colors.primaryContainer.copy(alpha = 0.38f) else colors.surfaceContainerLow)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(shape = MaterialTheme.shapes.medium, color = colors.primaryContainer) {
                    Icon(
                        Icons.Default.SystemUpdate,
                        contentDescription = null,
                        modifier = Modifier.padding(9.dp).size(20.dp),
                        tint = colors.onPrimaryContainer
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("Awake ${release.versionName}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    val day = release.publishedAt?.take(10)?.takeIf { it.matches(ReleaseDay) }
                    listOfNotNull(status, day).joinToString(" · ").takeIf { it.isNotEmpty() }?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
                if (unread) Text("未读", style = MaterialTheme.typography.labelMedium, color = colors.primary)
                Icon(
                    if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            if (expanded) {
                HorizontalDivider(color = colors.outlineVariant)
                Column(Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 4.dp)) {
                    ReleaseNotes(release)
                    TextButton(onClick = onOpenRelease) { Text("查看发布页") }
                }
            }
        }
    }
}

@Composable
private fun UpdateActions(state: AppUpdateState, onDownload: (GitHubRelease) -> Unit, onOpenBrowser: (String) -> Unit) {
    val available = state.availableRelease
    if (available == null && !state.downloading && state.status == null) return
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Box(contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(start = 18.dp, top = 10.dp, end = 18.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val progress = state.downloadProgress.takeIf { state.downloading && it > 0f }
                state.status?.let {
                    Text(
                        it, style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    )
                }
                if (state.downloading) {
                    if (progress == null) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    } else {
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        Text("${(progress * 100).toInt()}%", modifier = Modifier.align(Alignment.End), style = MaterialTheme.typography.labelMedium)
                    }
                } else if (available != null) {
                    val hasFile = state.downloadedFile != null && state.downloadedRelease?.sameApkAs(available) == true
                    Button(
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.checking,
                        onClick = { onDownload(available) }
                    ) { Text(if (hasFile) "安装已下载的版本" else "下载并安装 ${available.versionName}") }
                    TextButton(
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                        onClick = { onOpenBrowser(available.apkUrl ?: available.pageUrl.ifBlank { RELEASES_PAGE }) }
                    ) { Text("改用浏览器下载") }
                }
            }
        }
    }
}

@Composable
private fun ReleaseNotes(release: GitHubRelease) {
    val lines = remember(release) {
        val source = release.notes.lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
        val versionTitle = Heading.matchEntire(source.firstOrNull().orEmpty())?.groupValues?.get(1)
            ?.trim()?.removePrefix("Awake ")?.removePrefix("v")
        if (versionTitle == release.versionName.removePrefix("v")) source.drop(1) else source
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        lines.forEach { line ->
            val sectionTitle = Heading.matchEntire(line)?.groupValues?.get(1)
            val bullet = Bullet.matchEntire(line)?.groupValues?.get(1)
            when {
                sectionTitle != null -> Text(
                    noteText(sectionTitle),
                    modifier = Modifier.padding(top = 4.dp).semantics { heading() },
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                bullet != null -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("•", color = MaterialTheme.colorScheme.primary)
                    Text(noteText(bullet), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                }
                else -> Text(noteText(line), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private val Heading = Regex("""#{1,6}\s+(.+)""")
private val Bullet = Regex("""[-*•]\s+(.+)""")
private val ReleaseDay = Regex("""\d{4}-\d{2}-\d{2}""")
private val InlineLink = Regex("""\[([^\]]+)]\([^)]*\)""")
private val InlineStyle = Regex("""\*\*([^*]+)\*\*|`([^`]+)`""")

private fun noteText(line: String) = buildAnnotatedString {
    val content = InlineLink.replace(line) { it.groupValues[1] }
    var position = 0
    InlineStyle.findAll(content).forEach { style ->
        append(content.substring(position, style.range.first))
        if (style.groups[1] != null) {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(style.groupValues[1]) }
        } else {
            withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(style.groupValues[2]) }
        }
        position = style.range.last + 1
    }
    append(content.substring(position))
}
