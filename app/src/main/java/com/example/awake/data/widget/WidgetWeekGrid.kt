package com.example.awake.data.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.unit.Dp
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
import kotlin.math.roundToInt

internal data class WidgetDimensions(val width: Int, val height: Int) {
    fun rowHeight(fontScale: Float): Dp {
        // 预留顶栏、日期和底边距。尽可能排完整数节，较矮的组件仍允许滚动。
        val available = height - 112 - (40 * (fontScale - 1).coerceAtLeast(0f)).roundToInt()
        if (available < 90) return 50.dp
        val minimum = (40 * fontScale).coerceIn(44f, 72f)
        val rows = (available / maxOf(50f, minimum)).roundToInt().coerceAtLeast(1)
        return (available.toFloat() / rows).coerceIn(minimum, maxOf(56f, minimum)).dp
    }
}

internal fun widgetDimensions(context: Context, id: Int): WidgetDimensions {
    val options = AppWidgetManager.getInstance(context).getAppWidgetOptions(id)
    val config = context.resources.configuration
    val landscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE
    val width = options.getInt(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH
        else AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
    val height = options.getInt(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT
        else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
    return WidgetDimensions(width.takeIf { it > 0 } ?: config.screenWidthDp, height)
}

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
    currentSectionIds: Set<Long>,
    rowHeight: Dp = 50.dp
): List<WidgetGridSegment> {
    val periodCount = maxOf(
        PeriodConfigDefaults.periodCount,
        configs.keys.maxOrNull() ?: 0,
        courses.filter { it.examDate == null }.maxOfOrNull { it.endPeriod } ?: 0
    )
    val axis = buildTimetableTimeAxis(configs, periodCount, rowHeight)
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
