package com.example.awake.data.repository

import java.security.MessageDigest

/** 只描述同步会替换的课程内容；数据库 id 和显示颜色不参与比对。 */
internal data class TimetableContentRow(
    val source: String,
    val remoteKey: String,
    val name: String,
    val teacher: String,
    val room: String,
    val dayOfWeek: Int,
    val startPeriod: Int,
    val endPeriod: Int,
    val weeks: Set<Int>,
    val locked: Boolean
)

internal object TimetableSyncContent {
    fun hash(rows: List<TimetableContentRow>): String {
        // 与 CourseDao 的教务替换范围一致：实验课、手动课和旧版迁移课程会被保留。
        val remoteRows = rows.filter { it.source !in setOf("MANUAL", "MIGRATED_LEGACY") }
        if (remoteRows.isEmpty()) return "empty"
        val canonical = remoteRows
            .map { row ->
                listOf(
                    row.source, row.remoteKey, row.name, row.teacher, row.room,
                    row.dayOfWeek, row.startPeriod, row.endPeriod,
                    row.weeks.sorted().joinToString(","), row.locked
                ).joinToString("|")
            }
            .sorted()
            .joinToString("\n")
        return MessageDigest.getInstance("SHA-256")
            .digest(canonical.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }
}
