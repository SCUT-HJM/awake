package com.example.awake.ui.importterm

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

private fun List<ImportCourseOption>.courseCount() = distinctBy { it.masterKey }.size

@Composable
internal fun ImportActionBar(
    staged: List<ImportTermOption>,
    status: String?,
    showSources: Boolean,
    busy: Boolean,
    enabled: Boolean,
    onAction: () -> Unit
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            status?.let {
                Text(
                    it,
                    modifier = Modifier.heightIn(max = 72.dp).verticalScroll(rememberScrollState()),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (staged.isNotEmpty()) {
                val count = staged.sumOf { term -> term.courses.filter { it.selected }.courseCount() }
                val action = when {
                    busy -> "处理中…"
                    showSources -> "返回核对"
                    else -> "导入课表"
                }
                Button(onClick = onAction, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                    if (!busy && !showSources && staged.singleOrNull()?.isBlank == true) {
                        Text("保存空课表")
                    } else {
                        Text("$action · ${staged.size} 份 · $count 门课程")
                    }
                }
            }
        }
    }
}

private enum class CourseFilter { ALL, UNRESOLVED }

@Composable
internal fun CourseSelectionSection(
    term: ImportTermOption,
    enabled: Boolean,
    onRetry: () -> Unit,
    onToggleAll: () -> Unit,
    onToggleCourse: (String) -> Unit
) {
    var filter by rememberSaveable(term.key) { mutableStateOf<CourseFilter?>(null) }
    val selected = term.courses.filter { it.selected }.courseCount()
    val unresolved = term.courses.filter { it.day !in 1..7 }
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("课程核对", style = MaterialTheme.typography.titleMedium)
                    if (term.previewed) {
                        Text(
                            "已选 $selected / ${term.courses.courseCount()} 门",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (term.previewed && term.courses.isNotEmpty()) {
                    TextButton(onClick = onToggleAll, enabled = enabled) {
                        Text(if (term.courses.all { it.selected }) "取消全选" else "全选")
                    }
                }
            }
            when {
                term.previewError != null -> {
                    Text(term.previewError, color = MaterialTheme.colorScheme.error)
                    OutlinedButton(onClick = onRetry, enabled = enabled) { Text("重新获取课程") }
                }
                !term.previewed -> Text("正在获取课程…")
                term.courses.isEmpty() -> Text("这个学期没有获取到课程。")
                else -> {
                    if (unresolved.isNotEmpty()) {
                        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.tertiaryContainer) {
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .clickable(enabled = enabled, role = Role.Button) { filter = CourseFilter.UNRESOLVED }
                                    .heightIn(min = 48.dp).padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("查看 ${unresolved.courseCount()} 门待核对课程", style = MaterialTheme.typography.titleSmall)
                                    Text("上课星期未解析，可在列表中手动勾选。", style = MaterialTheme.typography.bodySmall)
                                }
                                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = { filter = CourseFilter.ALL },
                        enabled = enabled,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("查看全部课程") }
                }
            }
        }
    }
    filter?.let { activeFilter ->
        val onlyUnresolved = activeFilter == CourseFilter.UNRESOLVED
        val visible = if (onlyUnresolved) unresolved else term.courses
        AlertDialog(
            onDismissRequest = { filter = null },
            title = { Text(if (onlyUnresolved) "待核对课程" else "全部课程") },
            text = {
                // 为长列表留出独立滚动区域，完成按钮始终可见。
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp)) {
                    items(visible, key = { it.remoteKey }) { course ->
                        Row(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .toggleable(value = course.selected, enabled = enabled, role = Role.Checkbox) {
                                    onToggleCourse(course.remoteKey)
                                }
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = course.selected, onCheckedChange = null, enabled = enabled)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(course.name, style = MaterialTheme.typography.bodyLarge)
                                Text(course.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        HorizontalDivider()
                    }
                }
            },
            dismissButton = if (unresolved.isEmpty()) null else ({
                TextButton(onClick = {
                    filter = if (onlyUnresolved) CourseFilter.ALL else CourseFilter.UNRESOLVED
                }) { Text(if (onlyUnresolved) "查看全部" else "只看待核对") }
            }),
            confirmButton = { TextButton(onClick = { filter = null }) { Text("完成") } }
        )
    }
}
