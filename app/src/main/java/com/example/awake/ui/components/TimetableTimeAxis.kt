package com.example.awake.ui.components

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.awake.data.local.CourseSlotEntity
import com.example.awake.data.local.PeriodConfigDefaults
import com.example.awake.data.local.PeriodConfigEntity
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
