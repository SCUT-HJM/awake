package com.example.awake.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.example.awake.data.local.CourseSlotEntity
import com.example.awake.data.repository.TimetableDisplaySettingsStore
import com.example.awake.ui.components.TimetableRange
import com.example.awake.ui.components.WeekGridCourseCard
import com.example.awake.ui.theme.LocalDarkTheme
import com.example.awake.ui.theme.timetableBackground
import kotlin.math.roundToInt

private val examples = run {
    val lesson = CourseSlotEntity(
        sectionId = 1, courseId = 1, timetableId = 0, source = "MANUAL",
        name = "大学物理", teacher = "陈老师", room = "A201", dayOfWeek = 1,
        startPeriod = 1, endPeriod = 2, color = 0xFF4778E8.toInt(), rawWeekText = "1-16"
    )
    listOf(
        lesson,
        lesson.copy(name = "软件工程", room = "A4102", teacher = "吴老师", color = 0xFFC758CA.toInt()),
        lesson.copy(name = "数据结构", room = "B203", color = 0xFFD99616.toInt(),
            exactStartTime = "14:00", exactEndTime = "16:00", examDate = "2026-12-28"),
        lesson.copy(name = "生物信息学", teacher = "杨老师", room = "A101", color = 0xFF249F9B.toInt(), rawWeekText = "2-16")
    )
}

@Composable
internal fun CourseDisplayPreview(
    count: Int, showName: Boolean, showTeacher: Boolean, showRoom: Boolean, showOthers: Boolean
) {
    val screen = LocalConfiguration.current
    val height = ((screen.screenHeightDp - 144).toFloat() / count).coerceIn(44f, 82f).dp * 2
    val width = ((screen.screenWidthDp - 54).dp / 7).coerceIn(42.dp, 72.dp)
    Surface(shape = MaterialTheme.shapes.large, color = timetableBackground(LocalDarkTheme.current)) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Text("课程卡片预览", style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary)
            // 固定示例区高度，避免调节滑杆时控件跟着手指上下跳动。
            BoxWithConstraints(Modifier.fillMaxWidth().height(168.dp), contentAlignment = Alignment.Center) {
                val slot = minOf(width, maxWidth / examples.size)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    examples.forEachIndexed { index, course ->
                        val current = index != examples.lastIndex
                        if (current || showOthers) {
                            WeekGridCourseCard(
                                course = course, range = TimetableRange(0.dp, height), columnWidth = slot - 3.dp,
                                isCurrentWeek = current, showCourseName = showName, showTeacher = showTeacher,
                                showRoom = showRoom, onClick = null
                            )
                        } else Spacer(Modifier.width(slot - 3.dp))
                    }
                }
            }
            Text(
                if (!showName && !showRoom && !showTeacher) "已隐藏课程文字，点开课程仍可查看详情。"
                else "示例课表 · 窄卡片优先保留课名和地点",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun PeriodDensitySetting(count: Int, onChange: (Int) -> Unit) {
    val min = TimetableDisplaySettingsStore.MIN_PERIODS_PER_SCREEN
    val max = TimetableDisplaySettingsStore.MAX_PERIODS_PER_SCREEN
    SettingsGroup("每屏显示节数 · 仅应用内") {
        Column(Modifier.padding(16.dp)) {
            Text("每屏约 $count 节", style = MaterialTheme.typography.titleMedium)
            Slider(
                value = count.toFloat(), valueRange = min.toFloat()..max.toFloat(), steps = max - min - 1,
                onValueChange = { if (it.roundToInt() != count) onChange(it.roundToInt()) },
                modifier = Modifier.semantics { stateDescription = "每屏约 $count 节" }
            )
            Text("节数越少，卡片越高。桌面小组件随尺寸自动调整。",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
