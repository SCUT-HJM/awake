package com.example.awake.ui.timetable

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.awake.data.local.TimetableEntity
import com.example.awake.data.widget.parseTimetableDate
import com.example.awake.ui.components.GridLegend
import kotlin.math.roundToInt

@Composable
internal fun TimetableControlSheet(
    week: Int,
    tables: List<TimetableEntity>,
    selectedId: Long?,
    selectedTimetable: TimetableEntity?,
    courseCount: Int,
    actualCurrentWeek: Int?,
    onWeekChange: (Int) -> Unit,
    onTimetableChange: (Long) -> Unit,
    onRename: (Long, String) -> Unit,
    onEditStartDate: (Long, String) -> Unit,
    onDelete: (Long) -> Unit,
    onCreateTimetable: () -> Unit,
    onClose: () -> Unit
) {
    var renameId by rememberSaveable { mutableStateOf<Long?>(null) }
    var deleteId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editDateId by rememberSaveable { mutableStateOf<Long?>(null) }

    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "课表选项",
                modifier = Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold
            )
            TextButton(onClick = onClose) { Text("完成") }
        }

        if (selectedTimetable != null) {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Column(
                        Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("当前课表", style = MaterialTheme.typography.labelMedium)
                        Text(selectedTimetable.label, style = MaterialTheme.typography.titleLarge)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .clickable(role = Role.Button, onClickLabel = "修改开学时间") {
                                editDateId = selectedTimetable.id
                            }
                            .heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "第一周周一　${selectedTimetable.startDate ?: "未设置"}",
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Icon(Icons.Default.Edit, contentDescription = null)
                    }
                }
            }
            WeekControls(week, actualCurrentWeek, courseCount, onWeekChange)
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "我的课表",
                modifier = Modifier.weight(1f).semantics { heading() },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            TextButton(onClick = onCreateTimetable) {
                Icon(Icons.Default.Add, contentDescription = null)
                Text("创建课表")
            }
        }
        if (tables.isEmpty()) {
            Text(
                "还没有课表。创建后即可切换学期和周次。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Column(Modifier.selectableGroup()) {
                    tables.forEachIndexed { index, table ->
                        key(table.id) {
                            if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                            TimetableChoice(
                                label = table.label,
                                selected = table.id == selectedId,
                                onSelect = { if (table.id != selectedId) onTimetableChange(table.id) },
                                onRename = { renameId = table.id },
                                onDelete = { deleteId = table.id }
                            )
                        }
                    }
                }
            }
            Text("课表图例", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            GridLegend()
        }
    }

    tables.find { it.id == renameId }?.let { target ->
        var name by rememberSaveable(target.id) { mutableStateOf(target.label) }
        AlertDialog(
            onDismissRequest = { renameId = null },
            title = { Text("重命名课表") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("课表名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            dismissButton = { TextButton(onClick = { renameId = null }) { Text("取消") } },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    onRename(target.id, name.trim())
                    renameId = null
                }) { Text("保存") }
            }
        )
    }
    tables.find { it.id == editDateId }?.let { target ->
        var date by rememberSaveable(target.id) { mutableStateOf(target.startDate.orEmpty()) }
        // 兼容旧的非补零输入，但不接受解析器自动校正到月底的日期。
        val validDate = remember(date) {
            parseTimetableDate(date)?.let { it.dayOfMonth == date.trim().substringAfterLast('-').toIntOrNull() } == true
        }
        AlertDialog(
            onDismissRequest = { editDateId = null },
            title = { Text("修改开学时间") },
            text = {
                OutlinedTextField(
                    value = date,
                    onValueChange = { date = it },
                    label = { Text("第一周周一日期") },
                    placeholder = { Text("yyyy-MM-dd") },
                    supportingText = {
                        Text(if (date.isNotBlank() && !validDate) "请输入有效日期，例如 2026-08-31" else "课表会根据这个日期计算周次")
                    },
                    isError = date.isNotBlank() && !validDate,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            dismissButton = { TextButton(onClick = { editDateId = null }) { Text("取消") } },
            confirmButton = {
                TextButton(enabled = validDate, onClick = {
                    onEditStartDate(target.id, date.trim())
                    editDateId = null
                }) { Text("保存") }
            }
        )
    }
    tables.find { it.id == deleteId }?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteId = null },
            title = { Text("删除课表？") },
            text = { Text("将删除“${target.label}”及其中的课程数据，此操作不可撤销。") },
            dismissButton = { TextButton(onClick = { deleteId = null }) { Text("取消") } },
            confirmButton = {
                TextButton(onClick = {
                    onDelete(target.id)
                    deleteId = null
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            }
        )
    }
}

@Composable
private fun WeekControls(week: Int, actualWeek: Int?, courseCount: Int, onWeekChange: (Int) -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "第 $week 周" + if (week == actualWeek) " · 本周" else "",
                    modifier = Modifier.semantics { heading() },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text("这一周有 $courseCount 次课", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (actualWeek != null && week != actualWeek) {
                TextButton(onClick = { onWeekChange(actualWeek) }) { Text("回到本周") }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            IconButton(onClick = { onWeekChange(week - 1) }, enabled = week > 1) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "上一周")
            }
            Slider(
                value = week.toFloat(),
                onValueChange = { onWeekChange(it.roundToInt()) },
                valueRange = 1f..30f,
                steps = 28,
                modifier = Modifier.weight(1f).semantics {
                    contentDescription = "切换周次"
                    stateDescription = "第 $week 周"
                }
            )
            IconButton(onClick = { onWeekChange(week + 1) }, enabled = week < 30) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "下一周")
            }
        }
    }
}

@Composable
private fun TimetableChoice(
    label: String,
    selected: Boolean,
    onSelect: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            modifier = Modifier.weight(1f).selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
                .heightIn(min = 56.dp).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            RadioButton(selected = selected, onClick = null)
            Text(label, style = MaterialTheme.typography.bodyLarge)
        }
        Box {
            IconButton(onClick = { menuOpen = true }) {
                Icon(Icons.Default.MoreVert, contentDescription = "管理课表，$label")
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("重命名课表") },
                    leadingIcon = { Icon(Icons.Default.Edit, contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onRename()
                    }
                )
                DropdownMenuItem(
                    text = { Text("删除课表", color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                    onClick = {
                        menuOpen = false
                        onDelete()
                    }
                )
            }
        }
    }
}
