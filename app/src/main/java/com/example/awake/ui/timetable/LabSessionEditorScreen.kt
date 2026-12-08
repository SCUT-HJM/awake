package com.example.awake.ui.timetable

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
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
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.awake.domain.usecase.LabSessionPlanner
import com.example.awake.domain.usecase.SessionKind
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LabSessionEditorScreen(
    viewModel: LabSessionEditorViewModel,
    onBack: () -> Unit,
    onDone: (timetableId: Long, week: Int) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val isExam = viewModel.kind == SessionKind.EXAM
    var datePickerIndex by rememberSaveable { mutableStateOf<Int?>(null) }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = { Text("添加${viewModel.kind.label}") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    TextButton(
                        onClick = { viewModel.save(onDone) },
                        enabled = !state.busy && state.loaded && state.startDate != null &&
                            (!isExam || state.entries.all {
                                it.date != null && it.startTime != null && it.endTime != null && !it.hasInvalidTimeRange
                            })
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
            if (!state.loaded) {
                CircularProgressIndicator(modifier = Modifier.size(24.dp))
                return@Column
            }
            if (state.sourceName.isNotBlank()) {
                Text(state.sessionName, style = MaterialTheme.typography.headlineSmall)
                Text("沿用「${state.sourceName}」的教师与颜色", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                return@Column
            }
            if (state.loaded && state.startDate == null) {
                Text(
                    "请先到课表选项中编辑开学日期，再选择${viewModel.kind.label}日期。",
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
                            modifier = Modifier.fillMaxWidth(),
                            enabled = state.startDate != null
                        ) {
                            Text(entry.date?.toString() ?: if (state.startDate == null) "课表还没设置开学时间" else "点击选择日期")
                        }
                        if (entry.date != null) {
                            Text(viewModel.describe(entry), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        if (isExam) {
                            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                ExamTimeField(
                                    label = "开始时间",
                                    value = entry.startTime,
                                    initial = LocalTime.of(9, 0),
                                    onSelect = { viewModel.setStartTime(index, it) },
                                    modifier = Modifier.weight(1f)
                                )
                                val start = entry.startTime ?: LocalTime.of(9, 0)
                                val suggestedEnd = minOf(start.toSecondOfDay() + 2 * 3600, 23 * 3600 + 59 * 60)
                                ExamTimeField(
                                    label = "结束时间",
                                    value = entry.endTime,
                                    initial = LocalTime.ofSecondOfDay(suggestedEnd.toLong()),
                                    onSelect = { viewModel.setEndTime(index, it) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            if (entry.hasInvalidTimeRange) {
                                Text("结束时间须晚于开始时间", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                            }
                        } else {
                            PeriodRangePicker(
                                periods = state.periods,
                                start = entry.startPeriod,
                                end = entry.endPeriod,
                                onStart = { viewModel.setStartPeriod(index, it) },
                                onEnd = { viewModel.setEndPeriod(index, it) }
                            )
                        }
                        OutlinedTextField(
                            value = entry.room,
                            onValueChange = { viewModel.setRoom(index, it) },
                            label = { Text(if (isExam) "考场（可选）" else "教室（可选）") },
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
        val startDate = state.startDate ?: return@let
        LabDatePickerDialog(
            startDate = startDate,
            initial = state.entries.getOrNull(index)?.date,
            onDismiss = { datePickerIndex = null },
            onConfirm = { date ->
                viewModel.setDate(index, date)
                datePickerIndex = null
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExamTimeField(
    label: String,
    value: LocalTime?,
    initial: LocalTime,
    onSelect: (LocalTime) -> Unit,
    modifier: Modifier = Modifier
) {
    var open by rememberSaveable { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = modifier) {
        Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(value?.toString() ?: "选择时间", style = MaterialTheme.typography.titleMedium)
        }
    }
    if (open) {
        val time = value ?: initial
        val picker = rememberTimePickerState(initialHour = time.hour, initialMinute = time.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(label) },
            text = { TimeInput(state = picker) },
            confirmButton = {
                TextButton(onClick = {
                    onSelect(LocalTime.of(picker.hour, picker.minute))
                    open = false
                }) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text("取消") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LabDatePickerDialog(
    startDate: LocalDate,
    initial: LocalDate?,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate) -> Unit
) {
    val selectableDates = remember(startDate) { labSelectableDates(startDate) }
    val initialDateMillis = (initial ?: LocalDate.now()).toUtcMillis()
    val configuration = LocalConfiguration.current
    val chineseConfiguration = remember(configuration) {
        Configuration(configuration).apply { setLocale(Locale.SIMPLIFIED_CHINESE) }
    }

    CompositionLocalProvider(LocalConfiguration provides chineseConfiguration) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = initialDateMillis.takeIf(selectableDates::isSelectableDate),
            initialDisplayedMonthMillis = initialDateMillis,
            selectableDates = selectableDates
        )
        DatePickerDialog(
            onDismissRequest = onDismiss,
            confirmButton = {
                val selectedDate = pickerState.selectedDateMillis?.takeIf(selectableDates::isSelectableDate)
                TextButton(
                    onClick = { selectedDate?.let { onConfirm(it.toUtcLocalDate()) } },
                    enabled = selectedDate != null
                ) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
        ) {
            // 弹窗有自己的 Compose 根节点，需要在内容中提供中文配置和资源。
            val context = LocalContext.current
            val chineseContext = remember(context, chineseConfiguration) {
                context.createConfigurationContext(chineseConfiguration)
            }
            CompositionLocalProvider(
                LocalConfiguration provides chineseConfiguration,
                LocalContext provides chineseContext
            ) {
                DatePicker(state = pickerState)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
private fun labSelectableDates(startDate: LocalDate): SelectableDates {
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
