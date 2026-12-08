package com.example.awake.data.update

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * 版本更新的下载、完整性校验与安装启动。
 *
 * - 下载到 App 私有外部存储（updates/），无需存储权限；
 * - 下载完成后用 Release 约定的 apk-sha256 做完整性校验，不匹配则丢弃；
 * - 通过 FileProvider + 系统安装器启动安装（用户仍需在系统弹窗确认，
 *   普通应用无法静默安装）。
 */
object ApkUpdateSupport {

    /** 校验已完成的系统下载；不能把未完成文件当作安装包复用。 */
    fun verifyApk(target: File, expectedSha256: String?) {
        if (!target.isFile || target.length() == 0L) throw IOException("安装包不存在或尚未下载完成，请重试")
        val actual = sha256(target)
        if (expectedSha256 != null && !expectedSha256.equals(actual, ignoreCase = true)) {
            throw IOException("下载文件校验失败（SHA-256 不匹配），请稍后重试")
        }
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** 用系统安装器安装已下载的 APK（用户需确认；返回是否成功发起）。 */
    fun installApk(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    }
}
