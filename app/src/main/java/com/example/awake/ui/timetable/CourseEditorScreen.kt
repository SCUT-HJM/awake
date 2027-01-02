package com.example.awake.ui.timetable

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CourseEditorScreen(viewModel: CourseEditorViewModel, onBack: () -> Unit, onDone: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val title = when {
        state.sectionId > 0 -> "编辑时段"
        state.masterId > 0 -> "添加时段"
        else -> "添加课程"
    }
    val nameMissing = state.error != null && state.name.isBlank()
    val scroll = rememberScrollState()
    androidx.compose.runtime.LaunchedEffect(nameMissing) {
        if (nameMissing) scroll.animateScrollTo(0)
    }
    val hint = when {
        state.sectionId > 0 -> "修改课程名称会影响整门课，时间和教室只改当前时段。"
        state.masterId > 0 -> "为这门课添加另一组上课时间和地点。"
        else -> "同名且教师相同的课程会合并为一门课。"
    }
    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    TextButton(
                        onClick = { viewModel.save(onDone) },
                        enabled = !state.busy && state.periods.isNotEmpty()
                    ) {
                        if (state.busy) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        } else {
                            Text("保存")
                        }
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .padding(horizontal = 18.dp, vertical = 12.dp)
                .verticalScroll(scroll),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.periods.isEmpty()) {
                if (state.error != null) Text(state.error.orEmpty(), color = MaterialTheme.colorScheme.error)
                else CircularProgressIndicator(modifier = Modifier.size(24.dp))
                return@Column
            }
            Text("课程信息", style = MaterialTheme.typography.titleMedium)
            Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(
                value = state.name,
                onValueChange = viewModel::setName,
                label = { Text("课程名称") },
                isError = nameMissing,
                supportingText = if (nameMissing) ({ Text(state.error.orEmpty()) }) else null,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            OutlinedTextField(
                value = state.teacher,
                onValueChange = viewModel::setTeacher,
                label = { Text("教师（可选）") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            OutlinedTextField(
                value = state.room,
                onValueChange = viewModel::setRoom,
                label = { Text("教室（可选）") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
            Text(
                "${weekdayLabels.getOrNull(state.dayOfWeek - 1).orEmpty()} · ${periodRange(state.startPeriod, state.endPeriod)}",
                style = MaterialTheme.typography.titleMedium
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                weekdayLabels.forEachIndexed { index, label ->
                    FilterChip(selected = state.dayOfWeek == index + 1, onClick = { viewModel.setDay(index + 1) }, label = { Text(label) })
                }
            }
            PeriodRangePicker(state.periods, state.startPeriod, state.endPeriod, viewModel::setStart, viewModel::setEnd)
            OutlinedButton(
                onClick = { viewModel.setWeekDialogVisible(true) },
                modifier = Modifier.fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Text(
                    "选择上课周次 · ${state.weeks}"
                )
            }
            if (state.showWeekDialog) {
                com.example.awake.ui.components.WeekPickerDialog(
                    initial = viewModel.selectedWeeks(),
                    onDismiss = { viewModel.setWeekDialogVisible(false) },
                    onConfirm = viewModel::applyWeekSelection
                )
            }
            if (!nameMissing) state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}
