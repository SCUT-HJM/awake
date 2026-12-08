package com.example.awake.data.update

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import java.io.File
import java.io.IOException
import org.json.JSONObject

internal class SystemApkDownloadBackend(context: Context) : ApkDownloadBackend {
    private val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    override fun enqueue(url: String, release: GitHubRelease, file: File): Long = manager.enqueue(
        DownloadManager.Request(Uri.parse(url))
            .setTitle("Awake ${release.versionName} 更新")
            .setDescription("可返回 Awake 查看进度与安装")
            .setMimeType("application/vnd.android.package-archive")
            // 完成后由 App 校验再交给安装器，避免通知直接打开尚未校验的文件。
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationUri(Uri.fromFile(file))
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(false)
    )

    override fun query(id: Long): ApkDownloadSnapshot? =
        manager.query(DownloadManager.Query().setFilterById(id))?.use { cursor ->
            if (!cursor.moveToFirst()) return@use null
            val status = when (cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))) {
                DownloadManager.STATUS_PENDING -> ApkDownloadStatus.QUEUED
                DownloadManager.STATUS_RUNNING -> ApkDownloadStatus.RUNNING
                DownloadManager.STATUS_PAUSED -> ApkDownloadStatus.PAUSED
                DownloadManager.STATUS_SUCCESSFUL -> ApkDownloadStatus.SUCCEEDED
                else -> ApkDownloadStatus.FAILED
            }
            val reason = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
            ApkDownloadSnapshot(
                status = status,
                downloaded = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
                reason = if (status == ApkDownloadStatus.FAILED) "系统下载失败（$reason），请点击重试" else null
            )
        }

    override fun remove(id: Long) { manager.remove(id) }
}

internal class PreferencesApkDownloadStore(
    context: Context,
    private val directory: File,
    preferencesName: String = "awake_apk_download"
) : ApkDownloadStore {
    private val preferences = context.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)

    override fun read(): StoredApkDownload? {
        val raw = preferences.getString("download", null) ?: return null
        return runCatching {
            val json = JSONObject(raw)
            val name = json.getString("fileName")
            require(File(name).name == name && name.endsWith(".apk"))
            StoredApkDownload(
                id = if (json.isNull("id")) null else json.getLong("id"),
                file = File(directory, name),
                completed = json.optBoolean("completed"),
                release = GitHubRelease(
                    versionName = json.getString("versionName"), versionCode = json.getInt("versionCode"),
                    apkSha256 = json.optString("apkSha256").takeIf { it.isNotBlank() },
                    apkUrl = json.optString("apkUrl").takeIf { it.isNotBlank() },
                    pageUrl = json.getString("pageUrl"), notes = json.optString("notes"),
                    publishedAt = json.optString("publishedAt").takeIf { it.isNotBlank() }
                )
            )
        }.getOrNull()
    }

    override fun save(download: StoredApkDownload) {
        val release = download.release
        val json = JSONObject().apply {
            put("id", download.id ?: JSONObject.NULL)
            put("fileName", download.file.name)
            put("completed", download.completed)
            put("versionName", release.versionName)
            put("versionCode", release.versionCode)
            put("apkSha256", release.apkSha256.orEmpty())
            put("apkUrl", release.apkUrl.orEmpty())
            put("pageUrl", release.pageUrl)
            put("notes", release.notes)
            put("publishedAt", release.publishedAt.orEmpty())
        }
        if (!preferences.edit().putString("download", json.toString()).commit()) {
            throw IOException("无法保存更新下载任务")
        }
    }

    override fun clear() {
        if (!preferences.edit().remove("download").commit()) throw IOException("无法清理更新下载记录")
    }
}
