package com.example.awake.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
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
import com.example.awake.data.widget.validTermDate
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale

@Composable
internal fun TermStartField(value: String, onChange: (String) -> Unit, enabled: Boolean = true) {
    var open by rememberSaveable { mutableStateOf(false) }
    val date = remember(value) { validTermDate(value) }
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text("第一周周一") },
        placeholder = { Text("yyyy-MM-dd") },
        supportingText = {
            Text(when {
                date == null -> "请输入有效日期，例如 2026-08-31"
                date.dayOfWeek != DayOfWeek.MONDAY -> "这一天不是周一，请核对开学日期"
                else -> "课表会根据这个日期计算周次"
            })
        },
        trailingIcon = {
            IconButton(onClick = { open = true }, enabled = enabled) {
                Icon(Icons.Default.CalendarToday, contentDescription = "选择开学日期")
            }
        },
        isError = date == null,
        singleLine = true,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth()
    )
    if (open) {
        TimetableDatePickerDialog(
            initial = date,
            mondaysOnly = true,
            onDismiss = { open = false },
            onConfirm = {
                onChange(it.toString())
                open = false
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TimetableDatePickerDialog(
    initial: LocalDate?,
    firstDay: LocalDate = LocalDate.of(1900, 1, 1),
    lastDay: LocalDate = LocalDate.of(2100, 12, 31),
    mondaysOnly: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate) -> Unit
) {
    val selectableDates = remember(firstDay, lastDay, mondaysOnly) {
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                val date = utcTimeMillis.toUtcLocalDate()
                return date in firstDay..lastDay && (!mondaysOnly || date.dayOfWeek == DayOfWeek.MONDAY)
            }

            override fun isSelectableYear(year: Int): Boolean = year in firstDay.year..lastDay.year
        }
    }
    val initialDate = initial ?: LocalDate.now()
    val displayedDate = initialDate.coerceIn(firstDay, lastDay)
    val configuration = LocalConfiguration.current
    val chineseConfiguration = remember(configuration) {
        Configuration(configuration).apply { setLocale(Locale.SIMPLIFIED_CHINESE) }
    }

    CompositionLocalProvider(LocalConfiguration provides chineseConfiguration) {
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = initialDate.toUtcMillis().takeIf(selectableDates::isSelectableDate),
            initialDisplayedMonthMillis = displayedDate.toUtcMillis(),
            yearRange = firstDay.year..lastDay.year,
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

private fun LocalDate.toUtcMillis(): Long =
    atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

private fun Long.toUtcLocalDate(): LocalDate =
    Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()
