package com.example.awake.data.widget

import com.example.awake.data.local.CourseSlotEntity
import com.example.awake.data.local.PeriodConfigDefaults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetWeekGridTest {
    private val periods = PeriodConfigDefaults.entities().associateBy { it.period }
    private val lesson = CourseSlotEntity(
        sectionId = 1,
        courseId = 1,
        timetableId = 1,
        source = "MANUAL",
        name = "大学物理",
        teacher = "",
        room = "A201",
        dayOfWeek = 1,
        startPeriod = 1,
        endPeriod = 2,
        color = 0,
        rawWeekText = "1-16"
    )
    private val morningExam = lesson.copy(
        sectionId = 2,
        courseId = 2,
        name = "大学物理（考试）",
        room = "A305",
        startPeriod = 0,
        endPeriod = 0,
        rawWeekText = "1",
        examDate = "2026-12-21",
        exactStartTime = "09:00",
        exactEndTime = "10:10"
    )

    @Test
    fun resizeLeavesRoomForChromeAndWholeRows() {
        assertEquals(50f, WidgetDimensions(360, 0).rowHeight(1f).value, 0.01f)
        assertEquals(51f, WidgetDimensions(360, 520).rowHeight(1f).value, 0.01f)
        assertTrue(WidgetDimensions(360, 520).rowHeight(1.5f).value >= 60)
    }

    @Test
    fun examUsesMinuteOffsetsAndSharesTheDayWithAnOverlappingLesson() {
        val normalGrid = buildWidgetWeekSegments(periods, listOf(lesson), 1, 16, setOf(1))
        val examGrid = buildWidgetWeekSegments(periods, listOf(lesson, morningExam), 1, 16, setOf(1, 2))
        val band = examGrid.single { it.courses.isNotEmpty() }
        val lessonPlacement = band.courses.single { it.block.course == lesson }
        val examPlacement = band.courses.single { it.block.course == morningExam }

        assertEquals(normalGrid.flatMap { it.periods }, examGrid.flatMap { it.periods })
        assertEquals(50f * 10 / 45, examPlacement.block.range.top.value, 0.01f)
        assertEquals(50f + 50f * 30 / 45, examPlacement.block.range.bottom.value, 0.01f)
        assertEquals(2, examPlacement.laneCount)
        assertEquals(2, lessonPlacement.laneCount)
        assertTrue(lessonPlacement.laneIndex < examPlacement.laneIndex)
    }

    @Test
    fun lateExamExtendsScrollableContentWithoutAddingPeriodsOrAppearingInOtherWeeks() {
        val lateExam = morningExam.copy(
            dayOfWeek = 5,
            examDate = "2026-12-25",
            exactStartTime = "22:05",
            exactEndTime = "23:50"
        )
        val thisWeek = buildWidgetWeekSegments(periods, listOf(lateExam), 1, 16, setOf(2))
        val nextWeek = buildWidgetWeekSegments(periods, listOf(lateExam), 2, 16, emptySet())
        val renderedPeriods = thisWeek.flatMap { it.periods }
        val afterHours = thisWeek.last()
        val placement = afterHours.courses.single()

        assertEquals(nextWeek.flatMap { it.periods }, renderedPeriods)
        assertEquals(5, placement.block.course.dayOfWeek)
        assertTrue(placement.block.range.top > renderedPeriods.last().range.bottom)
        assertEquals(placement.block.range.bottom, afterHours.range.bottom)
        assertFalse(nextWeek.any { it.courses.isNotEmpty() })
    }
}
