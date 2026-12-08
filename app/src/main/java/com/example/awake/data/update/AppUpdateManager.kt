package com.example.awake.data.update

import android.content.Context
import android.content.SharedPreferences
import java.io.File
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AppUpdateState(
    val currentVersionName: String = "",
    val currentVersionCode: Int = 0,
    val checking: Boolean = false,
    val checkFailed: Boolean = false,
    val status: String? = null,
    val recentReleases: List<GitHubRelease> = emptyList(),
    val readThroughVersion: Int = 0,
    val downloading: Boolean = false,
    val downloadProgress: Float = 0f,
    val downloadRelease: GitHubRelease? = null,
    val downloadedRelease: GitHubRelease? = null,
    val downloadedFile: File? = null,
    val readyInstall: Boolean = false
) {
    val messages: List<GitHubRelease>
        get() {
            val download = downloadRelease ?: return recentReleases
            if (recentReleases.any { it.versionCode == download.versionCode }) return recentReleases
            return (recentReleases + download).sortedByDescending { it.versionCode }
        }

    val availableRelease: GitHubRelease?
        get() = messages.firstOrNull()?.takeIf {
            GitHubReleaseChecker.hasUpdate(it.versionCode, currentVersionCode)
        }

    val hasUnreadMessages: Boolean get() = messages.any(::isUnread)

    fun isUnread(release: GitHubRelease): Boolean =
        release.versionCode > maxOf(currentVersionCode, readThroughVersion)
}

/**
 * 应用级更新协调器：缓存版本消息，下载由系统任务继续执行。
 */
class AppUpdateManager internal constructor(
    context: Context,
    private val checker: GitHubReleaseChecker = GitHubReleaseChecker(),
    private val scope: CoroutineScope,
    downloadBackend: ApkDownloadBackend? = null,
    downloadStore: ApkDownloadStore? = null,
    resolveDownloadUrl: ((GitHubRelease) -> String?)? = null,
    private val launchInstaller: (Context, File) -> Unit = ApkUpdateSupport::installApk,
    messagePreferences: SharedPreferences = context.getSharedPreferences("awake_update_settings", Context.MODE_PRIVATE)
) {
    private val appContext = context.applicationContext
    private val messages = UpdateMessageStore(messagePreferences)

    private val initialPackageInfo = runCatching {
        appContext.packageManager.getPackageInfo(appContext.packageName, 0)
    }.getOrNull()

    private val _state = MutableStateFlow(
        AppUpdateState(
            currentVersionName = initialPackageInfo?.versionName.orEmpty(),
            currentVersionCode = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                initialPackageInfo?.longVersionCode?.toInt() ?: 0
            } else {
                @Suppress("DEPRECATION")
                initialPackageInfo?.versionCode ?: 0
            },
            recentReleases = messages.readReleases(),
            readThroughVersion = messages.readThroughVersion
        )
    )
    val state: StateFlow<AppUpdateState> = _state.asStateFlow()

    @Volatile private var appInForeground = false
    private val downloadDirectory = File(appContext.getExternalFilesDir(null), "updates")
    private val downloads = PersistentApkDownloader(
        backend = downloadBackend ?: SystemApkDownloadBackend(appContext),
        store = downloadStore ?: PreferencesApkDownloadStore(appContext, downloadDirectory),
        directory = downloadDirectory,
        currentVersionCode = _state.value.currentVersionCode,
        resolveUrl = resolveDownloadUrl ?: checker::resolveApkUrl,
        scope = scope
    )

    init {
        scope.launch {
            downloads.state.collect { download ->
                if (download.release == null || download.file != null && !download.readyInstall) return@collect
                _state.update {
                    it.copy(
                        downloadRelease = download.release,
                        downloading = download.downloading,
                        downloadProgress = download.progress,
                        downloadedRelease = download.release.takeIf { download.file != null },
                        downloadedFile = download.file,
                        readyInstall = download.readyInstall,
                        status = download.status
                    )
                }
                if (download.readyInstall && appInForeground) {
                    withContext(Dispatchers.Main) { installDownloaded() }
                }
            }
        }
    }

    private var launchCheckDay: LocalDate? = null

    /** 一天自动检查一次，结果从课表的消息入口查看。 */
    @Synchronized
    fun checkOnLaunch() {
        val today = LocalDate.now()
        if (launchCheckDay == today || messages.lastCheckDay == today.toString()) return
        launchCheckDay = today
        checkUpdate()
    }

    @Synchronized
    fun checkUpdate() {
        if (_state.value.checking || _state.value.downloading) return
        _state.update { it.copy(checking = true, checkFailed = false, status = null) }
        scope.launch {
            try {
                val releases = checker.fetchReleases(limit = 20)
                    .filter { it.versionCode > 0 }
                    .sortedByDescending { it.versionCode }
                    .distinctBy { it.versionCode }
                    .take(8)
                if (releases.isEmpty()) throw IOException("没有可用的版本信息")
                messages.saveReleases(releases, LocalDate.now())
                _state.update { it.copy(recentReleases = releases) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                _state.update { it.copy(checkFailed = true) }
            } finally {
                _state.update { it.copy(checking = false) }
            }
        }
    }

    @Synchronized
    fun markMessagesRead() {
        val current = _state.value
        val latest = current.availableRelease ?: return
        if (!current.isUnread(latest)) return
        messages.markReadThrough(latest.versionCode)
        _state.update { it.copy(readThroughVersion = latest.versionCode) }
    }

    fun startDownload(release: GitHubRelease) {
        downloads.start(release)
    }

    fun onAppForeground() {
        appInForeground = true
        downloads.restore()
        if (_state.value.readyInstall) installDownloaded()
    }

    fun onAppBackground() {
        appInForeground = false
    }

    @Synchronized
    fun installDownloaded() {
        if (!appInForeground) return
        val current = _state.value
        if (!current.readyInstall) return
        val file = current.downloadedFile ?: return
        if (!file.exists()) {
            _state.update { it.copy(readyInstall = false, status = "安装包不存在，请重新下载") }
            return
        }
        downloads.consumeInstall()
        _state.update { it.copy(readyInstall = false) }
        runCatching { launchInstaller(appContext, file) }
            .onSuccess {
                _state.update { it.copy(status = "已启动系统安装：请在系统弹窗中确认") }
            }
            .onFailure { error ->
                _state.update {
                    it.copy(
                        readyInstall = true,
                        status = "启动安装失败：${error.message ?: "未找到系统安装器"}。可改用浏览器下载"
                    )
                }
            }
    }

}
