package com.example.awake.ui.timetable

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Card
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.awake.data.local.PeriodConfigEntity
import com.example.awake.domain.usecase.LabSessionPlanner
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * 添加实验课：以现有课程为模板，按“日期 + 节次区间”安排一组或多组实验课时段。
 * 保存成功后由调用方跳回课表并切到第一组所在周。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LabSessionEditorScreen(
    viewModel: LabSessionEditorViewModel,
    onBack: () -> Unit,
    onDone: (timetableId: Long, week: Int) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var datePickerIndex by remember { mutableStateOf<Int?>(null) }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("添加实验课") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    TextButton(
                        onClick = { viewModel.save(onDone) },
                        enabled = !state.busy && state.loaded && state.startDate != null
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
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "以「${state.sourceName}」为模板新建实验课，课表上显示为「${state.labName}」，教师与颜色沿用原课。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (state.loaded && state.startDate == null) {
                Text(
                    "这份课表还没设置开学时间。请先回课表页，用课表卡片上的编辑按钮填写「第一周周一日期」，再按日期安排实验课。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            state.entries.forEachIndexed { index, entry ->
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                        ) {
                            Text("第 ${index + 1} 组", style = MaterialTheme.typography.titleSmall)
                            if (state.entries.size > 1) {
                                IconButton(onClick = { viewModel.removeEntry(index) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "删除第 ${index + 1} 组")
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = { datePickerIndex = index },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                viewModel.describe(entry),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            PeriodPicker(
                                label = "开始节次",
                                period = entry.startPeriod,
                                periods = state.periods,
                                modifier = Modifier.weight(1f)
                            ) { viewModel.setStartPeriod(index, it) }
                            PeriodPicker(
                                label = "结束节次",
                                period = entry.endPeriod,
                                periods = state.periods,
                                modifier = Modifier.weight(1f)
                            ) { viewModel.setEndPeriod(index, it) }
                        }
                        OutlinedTextField(
                            value = entry.room,
                            onValueChange = { viewModel.setRoom(index, it) },
                            label = { Text("教室（可选）") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            OutlinedButton(onClick = viewModel::addEntry, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("添加一组时间")
            }
            state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }

    datePickerIndex?.let { index ->
        LabDatePickerDialog(
            startDate = state.startDate,
            initial = state.entries.getOrNull(index)?.date,
            onDismiss = { datePickerIndex = null },
            onConfirm = { date ->
                viewModel.setDate(index, date)
                datePickerIndex = null
            }
        )
    }
}

/** 节次选择：候选项来自该课表生效的节次配置，直接显示上课时间。 */
@Composable
private fun PeriodPicker(
    label: String,
    period: Int,
    periods: List<PeriodConfigEntity>,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val selected = periods.firstOrNull { it.period == period }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Box {
            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                Text(
                    selected?.let { "第 ${it.period} 节 ${it.startTime}" } ?: "第 $period 节",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                periods.forEach { config ->
                    DropdownMenuItem(
                        text = { Text("第 ${config.period} 节 · ${config.startTime}-${config.endTime}") },
                        onClick = {
                            onSelect(config.period)
                            expanded = false
                        }
                    )
                }
            }
        }
    }
}

/** 日期选择：限定在本学期第 1-30 周内，避免排出课表范围外的实验课。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LabDatePickerDialog(
    startDate: LocalDate?,
    initial: LocalDate?,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate) -> Unit
) {
    val selectableDates = remember(startDate) { labSelectableDates(startDate) }
    val pickerState = rememberDatePickerState(
        initialSelectedDateMillis = (initial ?: startDate ?: LocalDate.now()).toUtcMillis(),
        selectableDates = selectableDates
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val millis = pickerState.selectedDateMillis
                    if (millis == null) onDismiss() else onConfirm(millis.toUtcLocalDate())
                }
            ) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    ) {
        DatePicker(state = pickerState)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
private fun labSelectableDates(startDate: LocalDate?): SelectableDates {
    if (startDate == null) return object : SelectableDates {}
    val lastDate = startDate.plusWeeks(LabSessionPlanner.MAX_WEEK.toLong()).minusDays(1)
    return object : SelectableDates {
        override fun isSelectableDate(utcTimeMillis: Long): Boolean {
            val date = utcTimeMillis.toUtcLocalDate()
            return !date.isBefore(startDate) && !date.isAfter(lastDate)
        }

        override fun isSelectableYear(year: Int): Boolean = year in startDate.year..lastDate.year
    }
}

private fun LocalDate.toUtcMillis(): Long =
    atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

private fun Long.toUtcLocalDate(): LocalDate =
    Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()
