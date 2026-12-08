package com.example.awake.domain.usecase

import com.example.awake.data.local.PeriodConfigEntity
import java.time.LocalDate
import java.time.LocalTime

data class ExamSessionSpec(
    val date: LocalDate,
    val startTime: LocalTime,
    val endTime: LocalTime,
    val room: String = ""
) {
    init {
        require(startTime.second == 0 && startTime.nano == 0 && endTime.second == 0 && endTime.nano == 0) {
            "考试时间请精确到分钟"
        }
        require(startTime < endTime) { "考试结束时间必须晚于开始时间" }
    }
}

/** 节次仅供仍以节次为单位的兼容字段使用，考试按自己的时刻表显示。 */
internal fun ExamSessionSpec.displayPeriods(configs: List<PeriodConfigEntity>): IntRange {
    val ranges = configs.mapNotNull { config ->
        val start = runCatching { LocalTime.parse(config.startTime) }.getOrNull() ?: return@mapNotNull null
        val end = runCatching { LocalTime.parse(config.endTime) }.getOrNull() ?: return@mapNotNull null
        if (end <= start) return@mapNotNull null
        Triple(config.period, start, end)
    }
    val overlaps = ranges.filter { (_, start, end) -> start < endTime && end > startTime }
    if (overlaps.isNotEmpty()) return overlaps.minOf { it.first }..overlaps.maxOf { it.first }
    val nearest = ranges.minByOrNull { (_, start, end) ->
        maxOf(start.toSecondOfDay() - endTime.toSecondOfDay(), startTime.toSecondOfDay() - end.toSecondOfDay())
    }?.first ?: 1
    return nearest..nearest
}
