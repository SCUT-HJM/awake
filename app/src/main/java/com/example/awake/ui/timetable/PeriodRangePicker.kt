package com.example.awake.ui.timetable

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.awake.data.local.PeriodConfigEntity

@Composable
internal fun PeriodRangePicker(
    periods: List<PeriodConfigEntity>,
    start: Int,
    end: Int,
    onStart: (Int) -> Unit,
    onEnd: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        PeriodPicker("开始节次", start, periods, true, onStart)
        PeriodPicker("结束节次", end, periods.filter { it.period >= start }, false, onEnd)
    }
}

@Composable
private fun PeriodPicker(
    label: String,
    period: Int,
    periods: List<PeriodConfigEntity>,
    start: Boolean,
    onSelect: (Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val current = periods.find { it.period == period }
    val time = (if (start) current?.startTime else current?.endTime).orEmpty().ifBlank { "原节次" }
    Box {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                Text("第 $period 节 $time", style = MaterialTheme.typography.bodyMedium)
                Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(20.dp))
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            periods.forEach { config ->
                val times = if (config.startTime.isBlank()) "原节次" else "${config.startTime}–${config.endTime}"
                DropdownMenuItem(
                    text = { Text("第 ${config.period} 节 · $times") },
                    trailingIcon = if (config.period == period) {
                        { Icon(Icons.Default.Check, contentDescription = "已选") }
                    } else null,
                    onClick = {
                        expanded = false
                        onSelect(config.period)
                    }
                )
            }
        }
    }
}
