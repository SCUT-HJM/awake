package com.example.awake.data.repository

import java.security.MessageDigest

/** 只描述同步会替换的课程内容；数据库 id 和显示颜色不参与比对。 */
data class TimetableContentRow(
    val source: String,
    val remoteKey: String,
    val name: String,
    val teacher: String,
    val room: String,
    val dayOfWeek: Int,
    val startPeriod: Int,
    val endPeriod: Int,
    val weeks: Set<Int>,
    val locked: Boolean,
    val className: String = ""
)

data class TimetableSlotChange(val before: TimetableContentRow?, val after: TimetableContentRow?) {
    val slot = requireNotNull(after ?: before)
}

internal object TimetableSyncContent {
    private fun academicRows(rows: List<TimetableContentRow>) =
        rows.filter { it.source != "MANUAL" && it.source != "MIGRATED_LEGACY" }

    fun hash(rows: List<TimetableContentRow>): String {
        // 与 CourseDao 的教务替换范围一致：实验课、手动课和旧版迁移课程会被保留。
        val remoteRows = academicRows(rows)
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

    fun changes(local: List<TimetableContentRow>, incoming: List<TimetableContentRow>): List<TimetableSlotChange> {
        // 先按指纹使用的字段抵消相同时段，保留重复记录的数量。
        val incomingByContent = academicRows(incoming).groupBy { it.copy(className = "") }
            .mapValues { (_, rows) -> ArrayDeque(rows) }
        val previous = academicRows(local).filterNot { old ->
            incomingByContent[old.copy(className = "")]?.removeFirstOrNull() != null
        }.toMutableList()
        val remaining = incomingByContent.values.flatten().toMutableList()
        val changes = mutableListOf<TimetableSlotChange>()

        fun pairUnique(key: (TimetableContentRow) -> List<Any>?) {
            val incomingGroups = remaining.groupBy(key)
            for ((identity, oldRows) in previous.groupBy(key)) {
                if (identity == null) continue
                val old = oldRows.singleOrNull() ?: continue
                val new = incomingGroups[identity]?.singleOrNull() ?: continue
                changes += TimetableSlotChange(old, new)
                previous.remove(old)
                remaining.remove(new)
            }
        }

        // 教务时段键可能随地点、周次等内容一起变化。只匹配两端唯一的候选。
        pairUnique { if (it.remoteKey.isBlank()) null else listOf(it.source, it.remoteKey) }
        pairUnique { listOf(it.source, it.name, it.className, it.teacher, it.dayOfWeek, it.startPeriod, it.endPeriod) }
        pairUnique { listOf(it.source, it.name, it.className, it.dayOfWeek, it.startPeriod, it.endPeriod) }
        pairUnique { listOf(it.source, it.name, it.className, it.teacher, it.room, it.weeks) }
        pairUnique { listOf(it.source, it.name, it.className) }
        changes += previous.map { TimetableSlotChange(it, null) }
        changes += remaining.map { TimetableSlotChange(null, it) }
        return changes.sortedWith(compareBy({ it.slot.name }, { it.slot.dayOfWeek }, { it.slot.startPeriod }))
    }
}
