package com.example.awake.data.widget

import androidx.compose.ui.unit.dp
import com.example.awake.data.local.CourseSlotEntity
import com.example.awake.data.local.PeriodConfigDefaults
import com.example.awake.data.local.PeriodConfigEntity
import com.example.awake.ui.components.PositionedCourse
import com.example.awake.ui.components.TimetableRange
import com.example.awake.ui.components.TimetableRecess
import com.example.awake.ui.components.TimetableTimeRow
import com.example.awake.ui.components.buildTimetableTimeAxis
import com.example.awake.ui.components.examBlocks
import com.example.awake.ui.components.layoutDayCourses
import com.example.awake.ui.components.recesses
import com.example.awake.ui.components.regularBlocks

internal data class WidgetGridSegment(
    val range: TimetableRange,
    val periods: List<TimetableTimeRow>,
    val recesses: List<TimetableRecess>,
    val courses: List<PositionedCourse>
)

/** 小组件列表只在没有卡片跨过的节次交界分行。滚动时每张课程卡仍是一个整体。 */
internal fun buildWidgetWeekSegments(
    configs: Map<Int, PeriodConfigEntity>,
    courses: List<CourseSlotEntity>,
    week: Int,
    totalWeeks: Int,
    currentSectionIds: Set<Long>
): List<WidgetGridSegment> {
    val periodCount = maxOf(
        PeriodConfigDefaults.periodCount,
        configs.keys.maxOrNull() ?: 0,
        courses.filter { it.examDate == null }.maxOfOrNull { it.endPeriod } ?: 0
    )
    val axis = buildTimetableTimeAxis(configs, periodCount, 50.dp)
    val examsByDay = axis.examBlocks(courses, week, totalWeeks, currentSectionIds).groupBy { it.course.dayOfWeek }
    val coursesByDay = courses.groupBy { it.dayOfWeek }
    val placements = (1..7).flatMap { day ->
        layoutDayCourses(axis.regularBlocks(coursesByDay[day].orEmpty(), week) + examsByDay[day].orEmpty())
    }
    val recesses = axis.recesses(configs)
    val occupied = placements.map { it.block.range } + recesses.map { it.range }
    val height = maxOf(axis.height, occupied.maxOfOrNull { it.bottom } ?: 0.dp)
    val boundaries = (axis.rows.map { it.range.top } + axis.height + height)
        .distinct().filter { y -> occupied.none { it.top < y && y < it.bottom } }

    return boundaries.zipWithNext { top, bottom ->
        WidgetGridSegment(
            range = TimetableRange(top, bottom),
            periods = axis.rows.filter { it.range.top >= top && it.range.top < bottom },
            recesses = recesses.filter { it.range.top >= top && it.range.top < bottom },
            courses = placements.filter { it.block.range.top >= top && it.block.range.top < bottom }
        )
    }
}
