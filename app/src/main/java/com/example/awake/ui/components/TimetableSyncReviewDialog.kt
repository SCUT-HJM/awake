package com.example.awake.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.awake.data.repository.TimetableContentRow
import com.example.awake.data.repository.TimetableSlotChange
import com.example.awake.data.repository.TimetableSyncConfirmationRequest
import com.example.awake.domain.parser.WeekSelection

@Composable
internal fun TimetableSyncReviewDialog(
    request: TimetableSyncConfirmationRequest,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val groups = remember(request.changes) {
        listOf(
            "调整" to request.changes.filter { it.before != null && it.after != null },
            "新增" to request.changes.filter { it.before == null },
            "移除" to request.changes.filter { it.after == null }
        ).filter { (_, changes) -> changes.isNotEmpty() }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (request.contentRequired) "核对教务课表" else "确认课表归属") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (request.timetableLabel.isNotBlank()) {
                    item { Text(request.timetableLabel, style = MaterialTheme.typography.titleMedium) }
                }
                if (request.ownerRequired) {
                    item {
                        val account = listOfNotNull(request.ownerStudentName, request.ownerStudentIdMasked)
                            .joinToString(" · ").ifBlank { "未知账号" }
                        Text("这份旧课表尚未绑定账号。请确认课表属于当前登录的 $account。")
                    }
                }
                if (request.contentRequired) {
                    item {
                        val count = request.changes.size
                        Text(
                            (if (count > 0) "共 $count 处教务时段变化。" else "教务课程有变化。") +
                                "请按「现有 → 教务」核对。确认后采用新安排，手动添加的课程、实验课和考试会保留。"
                        )
                    }
                    groups.forEach { (label, changes) ->
                        item {
                            Text(
                                "${label} · ${changes.size} 个时段",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.semantics { heading() }
                            )
                        }
                        items(changes) { change -> SlotChangeCard(change) }
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
        confirmButton = { Button(onClick = onConfirm) { Text(confirmLabel) } }
    )
}

@Composable
private fun SlotChangeCard(change: TimetableSlotChange) {
    val old = change.before
    val new = change.after
    val slot = change.slot
    Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(slot.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
            if (slot.className.isNotBlank()) Text("教学班 ${slot.className}", style = MaterialTheme.typography.bodySmall)
            if (old != null && new != null) {
                val differences = changedFields(old, new)
                val context = buildList {
                    if (old.timeText() == new.timeText()) add(slot.timeText())
                    if (old.weeks == new.weeks) add(slot.weeksText())
                    if (old.teacher == new.teacher && slot.teacher.isNotBlank()) add(slot.teacher)
                    if (old.room == new.room && slot.room.isNotBlank()) add(slot.room)
                }.joinToString(" · ")
                if (context.isNotEmpty()) Text(context, style = MaterialTheme.typography.bodySmall)
                if (differences.isEmpty()) {
                    Text("教务时段标识已更新", style = MaterialTheme.typography.bodyMedium)
                } else {
                    differences.forEach { (field, before, after) ->
                        Text("$field　$before → $after", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            } else {
                Text("${slot.timeText()} · ${slot.weeksText()}", style = MaterialTheme.typography.bodyMedium)
                Text(
                    "地点 ${slot.room.ifBlank { "未提供" }} · 教师 ${slot.teacher.ifBlank { "未提供" }}",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

private fun changedFields(old: TimetableContentRow, new: TimetableContentRow): List<Triple<String, String, String>> =
    buildList {
        fun compare(label: String, before: String, after: String) {
            if (before != after) add(Triple(label, before.ifBlank { "未提供" }, after.ifBlank { "未提供" }))
        }
        compare("课程名称", old.name, new.name)
        compare("教学班", old.className, new.className)
        compare("时间", old.timeText(), new.timeText())
        compare("周次", old.weeksText(), new.weeksText())
        compare("地点", old.room, new.room)
        compare("教师", old.teacher, new.teacher)
        compare("编辑状态", old.editState(), new.editState())
    }

private fun TimetableContentRow.editState() = if (locked) "本地已编辑" else "教务原始安排"

private fun TimetableContentRow.timeText(): String {
    val day = "一二三四五六日".getOrNull(dayOfWeek - 1)?.let { "周$it" } ?: "星期 $dayOfWeek"
    val periods = if (startPeriod == endPeriod) "$startPeriod" else "$startPeriod–$endPeriod"
    return "$day 第 ${periods} 节"
}

private fun TimetableContentRow.weeksText() = WeekSelection.format(weeks, weeks.maxOrNull() ?: 30)
    .takeIf { it.isNotEmpty() }?.let { "第 ${it} 周" } ?: "周次未提供"
