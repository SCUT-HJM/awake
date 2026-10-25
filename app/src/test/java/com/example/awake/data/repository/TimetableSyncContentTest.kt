package com.example.awake.data.repository

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class TimetableSyncContentTest {
    private val course = TimetableContentRow(
        source = "SCUT_KB", remoteKey = "course-slot", name = "测试课程", teacher = "教师甲",
        room = "A101", dayOfWeek = 1, startPeriod = 1, endPeriod = 2,
        weeks = setOf(1, 2, 3), locked = false
    )

    @Test
    fun addingEditingOrRemovingIndependentLabDoesNotChangeRemoteContent() {
        val lab = course.copy(source = "MANUAL", name = "测试课程（实验）", weeks = setOf(9))
        val expected = TimetableSyncContent.hash(listOf(course))
        assertEquals(expected, TimetableSyncContent.hash(listOf(course, lab)))
        assertEquals(expected, TimetableSyncContent.hash(listOf(lab.copy(room = "实验楼", weeks = setOf(10)), course)))
        assertEquals(expected, TimetableSyncContent.hash(listOf(course)))
    }

    @Test
    fun migratedLocalCoursesAreAlsoPreservedOutsideComparison() {
        val legacy = course.copy(source = "MIGRATED_LEGACY", name = "旧版课程")
        assertEquals(
            TimetableSyncContent.hash(listOf(course)),
            TimetableSyncContent.hash(listOf(course, legacy))
        )
        assertEquals("empty", TimetableSyncContent.hash(listOf(legacy, course.copy(source = "MANUAL"))))
    }

    @Test
    fun differencesInRemoteCourseDetailsAreDetectedForBothSchools() {
        for (source in listOf("SCUT_KB", "JNU_KB")) {
            val original = course.copy(source = source)
            val expected = TimetableSyncContent.hash(listOf(original))
            val changes = listOf(
                original.copy(name = "新课程名"),
                original.copy(teacher = "教师乙"),
                original.copy(room = "A102"),
                original.copy(dayOfWeek = 2),
                original.copy(startPeriod = 2),
                original.copy(endPeriod = 3),
                original.copy(weeks = setOf(1, 3)),
                original.copy(locked = true)
            )
            changes.forEach { changed ->
                assertNotEquals("未识别教务课程变化：$changed", expected, TimetableSyncContent.hash(listOf(changed)))
            }
        }
    }

    @Test
    fun addingOrRemovingRemoteCoursesChangesContent() {
        val original = TimetableSyncContent.hash(listOf(course))
        assertNotEquals(original, TimetableSyncContent.hash(emptyList()))
        assertNotEquals(original, TimetableSyncContent.hash(listOf(course, course.copy(remoteKey = "other", name = "另一门课程"))))
    }

    @Test
    fun responseOrderAndWeekOrderDoNotCountAsDifferences() {
        val other = course.copy(remoteKey = "other", name = "另一门课程")
        assertEquals(
            TimetableSyncContent.hash(listOf(course, other)),
            TimetableSyncContent.hash(listOf(other, course.copy(weeks = linkedSetOf(3, 1, 2))))
        )
    }

    @Test
    fun otherwiseIdenticalSlotsWithDifferentWeeksHaveStableOrder() {
        val first = course.copy(weeks = setOf(1))
        val second = course.copy(weeks = setOf(2))
        assertEquals(TimetableSyncContent.hash(listOf(first, second)), TimetableSyncContent.hash(listOf(second, first)))
    }
}
