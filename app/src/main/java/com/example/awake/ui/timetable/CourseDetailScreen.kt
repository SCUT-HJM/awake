package com.example.awake.ui.timetable

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Assignment
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.awake.data.local.CourseEntity
import com.example.awake.data.local.CourseSectionEntity
import com.example.awake.domain.model.DefaultCourseColors
import com.example.awake.domain.model.randomCourseColor
import com.example.awake.domain.parser.WeekExpressionParser
import com.example.awake.domain.parser.WeekSelection
import com.example.awake.domain.usecase.SessionKind
import java.time.LocalDate

internal fun periodRange(start: Int, end: Int) =
    if (start == end) "第 ${start} 节" else "第 ${start}–${end} 节"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CourseDetailScreen(
    viewModel: CourseDetailViewModel,
    onBack: () -> Unit,
    selectedSectionId: Long = -1,
    onEditSection: (Long) -> Unit = {},
    onAddSection: (timetableId: Long, masterId: Long) -> Unit = { _, _ -> },
    onAddSession: (courseId: Long, sectionId: Long, kind: SessionKind) -> Unit
) {
    val course by viewModel.course.collectAsStateWithLifecycle()
    val sections by viewModel.sections.collectAsStateWithLifecycle()
    val relatedSessions by viewModel.relatedSessions.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf(false) }
    var deletingCourse by rememberSaveable { mutableStateOf(false) }
    var deletingSection by rememberSaveable { mutableStateOf<Long?>(null) }
    Scaffold(topBar = {
        CenterAlignedTopAppBar(
            title = { Text("课程详情") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "返回") } },
            actions = { TextButton(onClick = { editing = true }, enabled = course != null) { Text("编辑课程") } }
        )
    }) { padding ->
        val current = course ?: run {
            Text("暂无课程信息", modifier = Modifier.padding(padding).padding(16.dp))
            return@Scaffold
        }
        val selected = sections.find { it.id == selectedSectionId }
        val examsOnly = sections.isNotEmpty() && sections.all { it.examDate != null }
        val remainingSections = sections.filterNot { it.id == selectedSectionId }
        val exams = (remainingSections + relatedSessions.sections)
            .filter { it.examDate != null }
            .sortedWith(compareBy(CourseSectionEntity::examDate, CourseSectionEntity::exactStartTime, CourseSectionEntity::exactEndTime))
        val onDeleteSection: (Long) -> Unit = { deletingSection = it }
        Column(
            modifier = Modifier.padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(current.name, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
            selected?.let {
                SectionCard(it, highlighted = true, onEdit = { onEditSection(it.id) }, onDelete = { deletingSection = it.id })
            }
            if (current.teacher.isNotBlank() && current.teacher != selected?.teacher) {
                Text(current.teacher, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val availableKinds = if (examsOnly) listOf(SessionKind.EXAM) else SessionKind.entries
                availableKinds.forEach { kind ->
                    FilledTonalButton(
                        onClick = { onAddSession(current.id, selected?.id ?: -1L, kind) },
                        modifier = Modifier.weight(1f),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                    ) {
                        Icon(if (kind == SessionKind.EXAM) Icons.AutoMirrored.Filled.Assignment else Icons.Default.Science,
                            contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("添加${kind.label}", modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
            SectionGroup(
                title = SessionKind.LAB.label,
                sections = relatedSessions.sections.filter { it.examDate == null },
                onEdit = onEditSection,
                onDelete = onDeleteSection,
                termStart = relatedSessions.termStart
            )
            SectionGroup(
                title = if (examsOnly && selected == null) "考试时间" else SessionKind.EXAM.label,
                sections = exams,
                onEdit = onEditSection,
                onDelete = onDeleteSection
            )
            SectionGroup(
                title = if (selected != null) "其他时段" else "上课时段",
                sections = remainingSections.filter { it.examDate == null },
                onEdit = onEditSection,
                onDelete = onDeleteSection
            )
            if (!examsOnly) {
                OutlinedButton(onClick = { onAddSection(current.timetableId, current.id) }, modifier = Modifier.fillMaxWidth()) {
                    Text("添加时段")
                }
            }
            TextButton(onClick = { deletingCourse = true }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                Text("删除课程")
            }
        }
        if (editing) {
            CourseMasterEditor(current, { editing = false }) {
                viewModel.saveMaster(it) { editing = false }
            }
        }
        if (deletingCourse || deletingSection != null) {
            fun dismiss() {
                deletingCourse = false
                deletingSection = null
            }
            AlertDialog(
                onDismissRequest = ::dismiss,
                title = { Text(if (deletingCourse) "删除整门课程？" else "删除这个时段？") },
                text = {
                    Text(when {
                        deletingCourse && relatedSessions.sections.isNotEmpty() && !examsOnly ->
                            "将从课表移除「${current.name}」的上课时段。"
                        deletingCourse -> "将从课表移除「${current.name}」及其全部时段。"
                        else -> "「${current.name}」的其他时段会保留。"
                    })
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (deletingCourse) viewModel.deleteMaster(onBack)
                        else deletingSection?.let { viewModel.deleteSection(it) {} }
                        dismiss()
                    }) { Text("删除", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = { TextButton(onClick = ::dismiss) { Text("取消") } }
            )
        }
    }
}

@Composable
private fun SectionGroup(
    title: String,
    sections: List<CourseSectionEntity>,
    onEdit: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    termStart: LocalDate? = null
) {
    if (sections.isEmpty()) return
    Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
    sections.forEach { section ->
        SectionCard(
            section = section,
            highlighted = false,
            onEdit = { onEdit(section.id) },
            onDelete = { onDelete(section.id) },
            termStart = termStart
        )
    }
}

@Composable
private fun SectionCard(
    section: CourseSectionEntity,
    highlighted: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    termStart: LocalDate? = null
) {
    Surface(
        modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large,
        color = if (highlighted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val examDate = section.examDate
            val weekday = weekdayLabels.getOrNull(section.dayOfWeek - 1).orEmpty()
            val parsedWeeks = remember(section.rawWeekText) { WeekExpressionParser.parse(section.rawWeekText) }
            val singleWeek = parsedWeeks.weeks.singleOrNull()
            val labDate = if (termStart != null && singleWeek != null && weekday.isNotEmpty()) {
                termStart.plusWeeks(singleWeek - 1L).plusDays(section.dayOfWeek - 1L)
            } else null
            val day = listOfNotNull(examDate ?: labDate?.toString(), weekday.takeIf { it.isNotEmpty() }).joinToString(" ")
            val time = if (examDate != null) "$day · ${section.exactStartTime}–${section.exactEndTime}"
                else "$day · ${periodRange(section.startPeriod, section.endPeriod)}"
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (highlighted) {
                        Text(if (examDate != null) "考试时间" else "当前时段", style = MaterialTheme.typography.labelLarge)
                    }
                    Text(time, style = MaterialTheme.typography.titleMedium)
                    Text(
                        section.room.ifBlank { if (examDate != null) "考场待定" else "教室待定" },
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
                Box {
                    var menuOpen by remember(section.id) { mutableStateOf(false) }
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "管理时段，$time")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("删除时段", color = MaterialTheme.colorScheme.error) },
                            onClick = {
                                menuOpen = false
                                onDelete()
                            }
                        )
                    }
                }
            }
            if (section.teacher.isNotBlank()) Text(section.teacher, style = MaterialTheme.typography.bodyMedium)
            if (section.rawWeekText.isNotBlank()) {
                val weeks = if (parsedWeeks.warning == null) "第 ${WeekSelection.format(parsedWeeks.weeks)} 周" else section.rawWeekText
                Text(weeks, style = MaterialTheme.typography.bodyMedium)
            }
            if (examDate == null) TextButton(onClick = onEdit) { Text("编辑时段") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CourseMasterEditor(current: CourseEntity, onDismiss: () -> Unit, onSave: (CourseEntity) -> Unit) {
    var name by rememberSaveable(current.id) { mutableStateOf(current.name) }
    var teacher by rememberSaveable(current.id) { mutableStateOf(current.teacher) }
    var color by rememberSaveable(current.id) { mutableStateOf(current.color or 0xff000000.toInt()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑课程") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("课程名称") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(teacher, { teacher = it }, label = { Text("教师") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("课程颜色", style = MaterialTheme.typography.titleSmall)
                FlowRow {
                    DefaultCourseColors.forEachIndexed { index, choice ->
                        Box(
                            Modifier.size(48.dp)
                                .selectable(selected = choice == color, role = Role.RadioButton, onClick = { color = choice })
                                .semantics { contentDescription = "颜色 ${index + 1}" },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                Modifier.size(30.dp).background(Color(choice), CircleShape)
                                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                if (choice == color) Icon(
                                    Icons.Default.Check, contentDescription = null,
                                    tint = if (Color(choice).luminance() > 0.179f) Color.Black else Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                    IconButton(onClick = { color = randomCourseColor() }) { Icon(Icons.Default.Shuffle, "随机取色") }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(24.dp).background(Color(color), CircleShape).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
                    Text("RGB 颜色值", style = MaterialTheme.typography.labelLarge)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("R" to 16, "G" to 8, "B" to 0).forEach { (label, shift) ->
                        val channel = (color shr shift) and 255
                        var input by remember(channel) { mutableStateOf(channel.toString()) }
                        RgbChannelField(label, input, Modifier.weight(1f)) {
                            input = it
                            it.toIntOrNull()?.let { value -> color = withRgbChannel(color, shift, value.coerceIn(0, 255)) }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(current.copy(name = name.trim(), teacher = teacher.trim(), color = color)) },
                enabled = name.isNotBlank()
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )
}

/** 单个 RGB 通道输入框：仅允许数字，最多 3 位；为空时不改通道值。 */
@Composable
private fun RgbChannelField(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    onChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = { raw -> onChange(raw.filter(Char::isDigit).take(3)) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier
    )
}

/** 替换 ARGB 颜色中某个信道（shift=16 红 / 8 绿 / 0 蓝），保留其余位（含透明度）。 */
private fun withRgbChannel(color: Int, shift: Int, value: Int): Int =
    (color and (0xFF shl shift).inv()) or (value shl shift)
