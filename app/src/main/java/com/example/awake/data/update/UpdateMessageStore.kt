package com.example.awake.data.update

import android.content.SharedPreferences
import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONObject

internal class UpdateMessageStore(private val preferences: SharedPreferences) {
    val readThroughVersion: Int get() = preferences.getInt("read_through_version", 0)
    val lastCheckDay: String? get() = preferences.getString("last_release_check_day", null)

    fun readReleases(): List<GitHubRelease> = runCatching {
        val body = JSONArray(preferences.getString("release_messages", "[]"))
        List(body.length()) { index ->
            val release = body.getJSONObject(index)
            GitHubRelease(
                versionName = release.getString("name"),
                versionCode = release.getInt("code"),
                apkSha256 = release.optString("sha256").takeIf { it.isNotBlank() },
                apkUrl = release.optString("apk").takeIf { it.isNotBlank() },
                pageUrl = release.getString("page"),
                notes = release.getString("notes"),
                publishedAt = release.optString("date").takeIf { it.isNotBlank() }
            )
        }
    }.getOrDefault(emptyList())

    fun saveReleases(releases: List<GitHubRelease>, today: LocalDate) {
        val body = JSONArray()
        releases.forEach { release ->
            body.put(JSONObject().apply {
                put("name", release.versionName)
                put("code", release.versionCode)
                put("sha256", release.apkSha256)
                put("apk", release.apkUrl)
                put("page", release.pageUrl)
                put("notes", release.notes)
                put("date", release.publishedAt)
            })
        }
        preferences.edit().putString("release_messages", body.toString())
            .putString("last_release_check_day", today.toString()).apply()
    }

    fun markReadThrough(versionCode: Int) {
        preferences.edit().putInt("read_through_version", versionCode).apply()
    }
}
