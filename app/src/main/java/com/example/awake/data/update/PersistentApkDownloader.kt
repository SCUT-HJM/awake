package com.example.awake.data.update

import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

internal data class StoredApkDownload(
    val id: Long?,
    val release: GitHubRelease,
    val file: File,
    val completed: Boolean = false
)

internal interface ApkDownloadStore {
    fun read(): StoredApkDownload?
    fun save(download: StoredApkDownload)
    fun clear()
}

internal enum class ApkDownloadStatus { QUEUED, RUNNING, PAUSED, SUCCEEDED, FAILED }
internal data class ApkDownloadSnapshot(
    val status: ApkDownloadStatus,
    val downloaded: Long = 0,
    val total: Long = -1,
    val reason: String? = null
)

internal interface ApkDownloadBackend {
    fun enqueue(url: String, release: GitHubRelease, file: File): Long
    fun query(id: Long): ApkDownloadSnapshot?
    fun remove(id: Long)
}

internal data class ApkDownloadState(
    val release: GitHubRelease? = null,
    val downloading: Boolean = false,
    val progress: Float = 0f,
    val file: File? = null,
    val readyInstall: Boolean = false,
    val installRequestId: Long = 0,
    val status: String? = null
)

/** 只观察系统下载任务；取消观察或应用进程结束不取消下载，重建后按持久化 ID 接回。 */
internal class PersistentApkDownloader(
    private val backend: ApkDownloadBackend,
    private val store: ApkDownloadStore,
    private val directory: File,
    private val currentVersionCode: Int,
    private val resolveUrl: (GitHubRelease) -> String?,
    private val scope: CoroutineScope
) {
    private val _state = MutableStateFlow(ApkDownloadState())
    val state = _state.asStateFlow()
    private var observer: Job? = null
    private var installRequestId = 0L

    init {
        restore()
    }

    @Synchronized
    fun restore() {
        if (observer?.isActive == true || _state.value.file?.exists() == true) return
        val saved = store.read() ?: return
        if (saved.release.versionCode <= currentVersionCode) {
            _state.value = ApkDownloadState(downloading = true)
            observer = scope.launch {
                safely { discard(saved) }
                _state.value = ApkDownloadState()
            }
            return
        }
        _state.value = ApkDownloadState(saved.release, downloading = true, status = "正在恢复下载进度…")
        observer = scope.launch { safely { observe(saved) } }
    }

    @Synchronized
    fun start(release: GitHubRelease) {
        if (_state.value.downloading) return
        // 在启动协程前设置状态，快速重复点击也只创建一个任务。
        _state.value = ApkDownloadState(release, downloading = true, status = "正在准备下载 ${release.versionName}…")
        observer = scope.launch {
            safely {
                val saved = store.read()
                if (saved != null && saved.release.sameApkAs(release)) {
                    val snapshot = if (saved.completed) null else saved.id?.let(backend::query)
                    if (saved.completed || snapshot != null && snapshot.status != ApkDownloadStatus.FAILED) {
                        observe(saved)
                        return@safely
                    }
                }
                if (saved != null) discard(saved)
                if (!directory.exists() && !directory.mkdirs()) throw IOException("无法创建更新下载目录")
                val target = File(directory, "awake-${release.versionCode}-${release.apkSha256?.take(16) ?: "update"}.apk")
                // 同时兼容此前版本已下载的固定文件名；只有校验值一致才复用。
                if (release.apkSha256 != null) {
                    val cached = listOf(target, File(directory, "awake-update.apk")).firstOrNull { file ->
                        file.isFile && file.length() > 0 && ApkUpdateSupport.sha256(file).equals(release.apkSha256, true)
                    }
                    if (cached != null) {
                        complete(StoredApkDownload(null, release, cached, completed = true))
                        return@safely
                    }
                }
                val url = resolveUrl(release) ?: throw IOException("未找到可用的安装包地址，请在浏览器中打开 Releases 页面下载")
                if (target.exists() && !target.delete()) throw IOException("无法清理未完成的安装包")
                val id = backend.enqueue(url, release, target)
                val download = StoredApkDownload(id, release, target)
                try {
                    store.save(download)
                } catch (error: Exception) {
                    backend.remove(id)
                    throw error
                }
                observe(download)
            }
        }
    }

    fun consumeInstall() {
        _state.update { it.copy(readyInstall = false) }
    }

    private suspend fun observe(download: StoredApkDownload) {
        if (download.completed) {
            complete(download)
            return
        }
        val id = download.id ?: throw IOException("下载任务记录不完整，请重试")
        while (scope.isActive) {
            val snapshot = backend.query(id) ?: throw IOException("系统下载任务已被移除，请点击重试")
            when (snapshot.status) {
                ApkDownloadStatus.SUCCEEDED -> {
                    complete(download)
                    return
                }
                ApkDownloadStatus.FAILED -> throw IOException(snapshot.reason ?: "系统下载失败，请点击重试")
                else -> _state.update {
                    it.copy(
                        downloading = true,
                        progress = if (snapshot.total > 0) {
                            (snapshot.downloaded.toFloat() / snapshot.total).coerceIn(0f, 0.99f)
                        } else it.progress,
                        status = when (snapshot.status) {
                            ApkDownloadStatus.PAUSED -> "等待网络恢复，系统将继续下载 ${download.release.versionName}…"
                            ApkDownloadStatus.QUEUED -> "已加入系统下载队列，可切换到其他应用"
                            else -> "正在下载 ${download.release.versionName}，可切换到其他应用…"
                        }
                    )
                }
            }
            delay(1_000)
        }
    }

    private fun complete(download: StoredApkDownload) {
        _state.update { it.copy(progress = 1f, status = "正在校验文件完整性…") }
        try {
            ApkUpdateSupport.verifyApk(download.file, download.release.apkSha256)
        } catch (error: Exception) {
            discard(download)
            throw error
        }
        store.save(download.copy(completed = true))
        _state.value = ApkDownloadState(
            release = download.release, progress = 1f, file = download.file, readyInstall = true,
            // 连续点击安装时，即使 StateFlow 合并了中间状态，也必须交付新的一次请求。
            installRequestId = ++installRequestId,
            status = "下载完成，返回应用后可继续安装"
        )
    }

    private fun discard(download: StoredApkDownload) {
        download.id?.let(backend::remove)
        download.file.delete()
        store.clear()
    }

    private suspend fun safely(block: suspend () -> Unit) {
        try {
            block()
        } catch (cancelled: CancellationException) {
            // 应用退出只停止进度观察，不删除任务或截断文件。
            throw cancelled
        } catch (error: Exception) {
            _state.update {
                it.copy(downloading = false, readyInstall = false, status = "下载失败：${error.message ?: "网络异常"}")
            }
        }
    }
}

internal fun GitHubRelease.sameApkAs(other: GitHubRelease): Boolean =
    versionCode == other.versionCode && versionName == other.versionName &&
        apkSha256?.lowercase() == other.apkSha256?.lowercase()
