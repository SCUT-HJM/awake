package com.example.awake.ui.components

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.awake.data.local.CourseSlotEntity
import com.example.awake.data.local.PeriodConfigDefaults
import com.example.awake.data.local.PeriodConfigEntity
import com.example.awake.domain.parser.WeekExpressionParser
import java.time.LocalTime

internal data class ClockRange(val start: Int, val end: Int) {
    val minutes: Int get() = end - start

    companion object {
        fun parse(start: String?, end: String?): ClockRange? {
            val from = start?.let { runCatching { LocalTime.parse(it).toSecondOfDay() / 60 }.getOrNull() }
            val until = end?.let { runCatching { LocalTime.parse(it).toSecondOfDay() / 60 }.getOrNull() }
            return if (from != null && until != null && until > from) ClockRange(from, until) else null
        }
    }
}

internal fun CourseSlotEntity.examTime(): ClockRange? =
    examDate?.let { ClockRange.parse(exactStartTime, exactEndTime) }

internal data class TimetableRange(val top: Dp, val bottom: Dp) {
    val height: Dp get() = bottom - top
}

internal data class TimetableTimeRow(val period: Int, val time: ClockRange?, val range: TimetableRange)

internal data class TimetableRecess(val label: String, val range: TimetableRange)

internal class TimetableTimeAxis(
    val rows: List<TimetableTimeRow>,
    private val rowHeight: Dp
) {
    val height: Dp = rows.last().range.bottom
    val periods = rows.associate { it.period to it.range }

    private data class TimedRow(val time: ClockRange, val range: TimetableRange) {
        fun positionAt(minute: Int): Dp =
            range.top + range.height * ((minute - time.start).toFloat() / time.minutes)
    }

    private val timedRows = rows.mapNotNull { row -> row.time?.let { TimedRow(it, row.range) } }.ifEmpty {
        // 旧课表的节次全无有效时间时，用默认作息定位考试，保留原节次标签。
        rows.mapNotNull { row ->
            PeriodConfigDefaults.values.getOrNull(row.period - 1)?.let { (start, end) ->
                ClockRange.parse(start, end)?.let { TimedRow(it, row.range) }
            }
        }
    }
    private val byStart = timedRows.sortedBy { it.time.start }
    private val byEnd = timedRows.sortedBy { it.time.end }

    fun examRange(time: ClockRange): TimetableRange {
        val top = positionAt(time.start, isEnd = false)
        val bottom = positionAt(time.end, isEnd = true)
        if (bottom > top) return TimetableRange(top, maxOf(bottom, top + 2.dp))

        // 有些课间没有自己的行。在节次交界处显示考场和时间，节次位置仍由原课表决定。
        val compactHeight = 48.dp
        val anchoredTop = (top - compactHeight / 2f).coerceAtLeast(0.dp)
        return TimetableRange(anchoredTop, anchoredTop + compactHeight)
    }

    private fun positionAt(minute: Int, isEnd: Boolean): Dp {
        // 个别学校会让两个节次共用钟点，让考试从第一个匹配的节次开始并覆盖到最后一个。
        val within = if (isEnd) {
            timedRows.lastOrNull { minute > it.time.start && minute <= it.time.end }
        } else {
            timedRows.firstOrNull { minute >= it.time.start && minute < it.time.end }
        }
        if (within != null) return within.positionAt(minute)

        val before = byEnd.lastOrNull { it.time.end <= minute }
        val after = byStart.firstOrNull { it.time.start >= minute }
        if (before == null) return after?.range?.top ?: 0.dp
        if (after == null) return height + rowHeight * ((minute - before.time.end) / 45f)

        val gapMinutes = after.time.start - before.time.end
        val gapHeight = (after.range.top - before.range.bottom).coerceAtLeast(0.dp)
        return before.range.bottom + gapHeight * ((minute - before.time.end).toFloat() / gapMinutes)
    }
}

/** 节次高度只取决于课表配置。考试在已算好的节次坐标上按分钟插值。 */
internal fun buildTimetableTimeAxis(
    configs: Map<Int, PeriodConfigEntity>,
    periodCount: Int,
    rowHeight: Dp
): TimetableTimeAxis {
    var offset = 0.dp
    val rows = (1..periodCount).map { period ->
        val config = configs[period]
        val top = offset
        offset += if (config?.isEmpty == true) rowHeight / 4f else rowHeight
        TimetableTimeRow(period, ClockRange.parse(config?.startTime, config?.endTime), TimetableRange(top, offset))
    }
    return TimetableTimeAxis(rows, rowHeight)
}

internal fun TimetableTimeAxis.recesses(configs: Map<Int, PeriodConfigEntity>): List<TimetableRecess> {
    val recesses = mutableListOf<TimetableRecess>()
    var start = 0
    while (start < rows.size) {
        val first = rows[start]
        val label = configs[first.period]?.takeIf { it.isEmpty }?.emptyLabel
        if (label == null) {
            start++
            continue
        }
        var end = start + 1
        while (end < rows.size && configs[rows[end].period]?.takeIf { it.isEmpty }?.emptyLabel == label) end++
        val height = first.range.height
        val top = (first.range.top + rows[end - 1].range.bottom - height) / 2f
        recesses += TimetableRecess(label, TimetableRange(top, top + height))
        start = end
    }
    return recesses
}

internal data class GridCourse(val course: CourseSlotEntity, val range: TimetableRange)

internal fun TimetableTimeAxis.regularBlocks(courses: List<CourseSlotEntity>, week: Int): List<GridCourse> =
    selectVisibleVariants(courses.filter { it.examDate == null }, week).mapNotNull { course ->
        val start = periods[course.startPeriod] ?: return@mapNotNull null
        val end = periods[course.endPeriod] ?: return@mapNotNull null
        GridCourse(course, TimetableRange(start.top, end.bottom))
    }

internal fun TimetableTimeAxis.examBlocks(
    courses: List<CourseSlotEntity>,
    week: Int,
    totalWeeks: Int,
    currentSectionIds: Set<Long>
): List<GridCourse> = courses.mapNotNull { course ->
    val time = course.examTime() ?: return@mapNotNull null
    if (!isCourseInWeek(course, week, totalWeeks, currentSectionIds)) return@mapNotNull null
    GridCourse(course, examRange(time))
}

internal fun isCourseInWeek(
    course: CourseSlotEntity,
    week: Int,
    totalWeeks: Int,
    fallbackSectionIds: Set<Long>
): Boolean {
    val parsedWeeks = WeekExpressionParser.parse(course.rawWeekText, totalWeeks.coerceAtLeast(1)).weeks
    return if (parsedWeeks.isNotEmpty()) week in parsedWeeks else course.sectionId in fallbackSectionIds
}

/** 同一时段的周次变体优先显示最早开始、且尚未结束的版本。 */
private fun selectVisibleVariants(courses: List<CourseSlotEntity>, week: Int): List<CourseSlotEntity> =
    courses.filter { course ->
        courses.none { other ->
            other.sectionId != course.sectionId &&
                other.startPeriod <= course.endPeriod && course.startPeriod <= other.endPeriod &&
                preferredVariant(other, course) && latestWeek(other.rawWeekText) >= week
        }
    }

private fun preferredVariant(other: CourseSlotEntity, course: CourseSlotEntity): Boolean {
    val otherStart = earliestWeek(other.rawWeekText)
    val courseStart = earliestWeek(course.rawWeekText)
    return otherStart < courseStart ||
        (otherStart == courseStart && latestWeek(other.rawWeekText) > latestWeek(course.rawWeekText))
}

internal data class PositionedCourse(val block: GridCourse, val laneIndex: Int, val laneCount: Int, val groupTop: Dp)

/** 同一天内重叠的卡片并排。时段相接时可以复用同一列。 */
internal fun layoutDayCourses(courses: List<GridCourse>): List<PositionedCourse> {
    val ordered = courses.sortedWith(
        compareBy<GridCourse>({ it.range.top }, { earliestWeek(it.course.rawWeekText) }, { it.range.bottom }, { it.course.name })
    )
    val result = mutableListOf<PositionedCourse>()
    val group = mutableListOf<GridCourse>()
    var groupEnd = 0.dp

    fun flushGroup() {
        if (group.isEmpty()) return
        val laneEnds = mutableListOf<Dp>()
        val assignments = group.map { block ->
            val existing = laneEnds.indexOfFirst { it <= block.range.top }
            val lane = if (existing >= 0) existing else laneEnds.size
            if (lane == laneEnds.size) laneEnds += block.range.bottom else laneEnds[lane] = block.range.bottom
            block to lane
        }
        val groupTop = group.first().range.top
        assignments.forEach { (block, lane) ->
            result += PositionedCourse(block, lane, laneEnds.size, groupTop)
        }
        group.clear()
        groupEnd = 0.dp
    }

    ordered.forEach { block ->
        if (group.isNotEmpty() && block.range.top >= groupEnd) flushGroup()
        group += block
        groupEnd = maxOf(groupEnd, block.range.bottom)
    }
    flushGroup()
    return result
}

private val weekNumberPattern = Regex("\\d+")
private fun earliestWeek(raw: String): Int = weekNumberPattern.find(raw)?.value?.toIntOrNull() ?: Int.MAX_VALUE
private fun latestWeek(raw: String): Int = weekNumberPattern.findAll(raw).mapNotNull { it.value.toIntOrNull() }.maxOrNull() ?: 0
