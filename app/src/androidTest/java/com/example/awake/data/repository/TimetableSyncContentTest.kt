package com.example.awake.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.awake.data.local.AppDatabase
import com.example.awake.data.local.CourseEntity
import com.example.awake.data.local.CourseSectionEntity
import com.example.awake.data.local.CourseWeekEntity
import com.example.awake.data.local.TimetableEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TimetableSyncContentTest {
    private lateinit var database: AppDatabase
    private lateinit var local: LocalTimetableRepository
    private lateinit var timetable: TimetableEntity

    @Before
    fun setUp() = runBlocking {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java
        ).build()
        local = LocalTimetableRepository(database) { "20****56" }
        timetable = local.createTimetable(local.ensureProfile().id, 2026, "3", "测试课表")
        sync()
        timetable = local.getTimetable(timetable.id)
    }

    @After
    fun tearDown() {
        database.close()
    }

    private suspend fun sync(
        room: String = "A101",
        confirmation: TimetableSyncConfirmationRequest? = null
    ) {
        local.replaceRemoteCourses(
            timetable = local.getTimetable(timetable.id),
            courses = listOf(CourseEntity(
                timetableId = timetable.id, source = "SCUT_KB", remoteKey = "course", name = "测试课程"
            )),
            sections = listOf(CourseSectionEntity(
                courseId = 0, source = "SCUT_KB", remoteKey = "slot",
                dayOfWeek = 1, startPeriod = 1, endPeriod = 2, room = room, rawWeekText = "1-3"
            )),
            weeks = (1..3).map { CourseWeekEntity(0, it) },
            remoteStudentId = null, remoteStudentName = null,
            ownerConfirmed = false, contentConfirmed = false,
            confirmation = confirmation
        )
    }

    private suspend fun addLab() {
        local.insertManualCourse(
            CourseEntity(timetableId = timetable.id, source = "MANUAL", remoteKey = "lab", name = "测试课程（实验）"),
            CourseSectionEntity(courseId = 0, source = "MANUAL", remoteKey = "lab-slot",
                dayOfWeek = 3, startPeriod = 1, endPeriod = 4, rawWeekText = "9"),
            setOf(9)
        )
    }

    private suspend fun requireConfirmation(
        room: String,
        previous: TimetableSyncConfirmationRequest? = null
    ): TimetableSyncConfirmationRequest {
        val failure = runCatching { sync(room, previous) }.exceptionOrNull()
        assertTrue("课表差异应等待核对，实际为 $failure", failure is TimetableSyncConfirmationRequired)
        return (failure as TimetableSyncConfirmationRequired).request.also {
            assertTrue(it.contentRequired)
            assertFalse(it.ownerRequired)
        }
    }

    @Test
    fun addingLabDoesNotAskAndLabSurvivesRepeatedSync() = runBlocking {
        addLab()
        repeat(2) { sync() }
        assertEquals(setOf("测试课程", "测试课程（实验）"), local.getAllSlots(timetable.id).map { it.name }.toSet())
    }

    @Test
    fun differencesAskBeforeReplacingAndConfirmationAppliesOnce() = runBlocking {
        addLab()
        val before = local.getTimetable(timetable.id)
        val request = requireConfirmation("A102")
        assertEquals(before, local.getTimetable(timetable.id))
        assertEquals("A101", local.getAllSlots(timetable.id).single { it.source == "SCUT_KB" }.room)
        sync("A102", request)
        sync("A102")
        assertEquals("A102", local.getAllSlots(timetable.id).single { it.source == "SCUT_KB" }.room)
        assertTrue(local.getAllSlots(timetable.id).any { it.name.endsWith("（实验）") })
    }

    @Test
    fun localEditToRemoteCourseStillRequiresConfirmation() = runBlocking {
        val slot = local.getAllSlots(timetable.id).single()
        local.updateSection(local.getSectionOrNull(slot.sectionId)!!.copy(room = "本地修改的教室"))
        requireConfirmation("A101")
        assertEquals("本地修改的教室", local.getAllSlots(timetable.id).single().room)
    }

    @Test
    fun freshResponseChangingDuringConfirmationRequiresNewCheck() = runBlocking {
        val firstRequest = requireConfirmation("A102")
        val secondRequest = requireConfirmation("A103", firstRequest)
        assertNotEquals(firstRequest.contentFingerprint, secondRequest.contentFingerprint)
        assertEquals("A101", local.getAllSlots(timetable.id).single().room)
        sync("A103", secondRequest)
        assertEquals("A103", local.getAllSlots(timetable.id).single().room)
    }

    @Test
    fun oldWholeTableFingerprintsDoNotAskWhenCurrentRemoteCoursesMatch() = runBlocking {
        addLab()
        local.updateTimetable(timetable.copy(
            syncConfirmedLocalHash = "old-hash-including-lab", syncConfirmedRemoteHash = "old-response-hash"
        ))
        sync()
        assertEquals(2, local.getAllSlots(timetable.id).size)
    }

    @Test
    fun oldConfirmationDoesNotAuthorizeAnotherTimetable() = runBlocking {
        val request = requireConfirmation("A102")
        val another = local.createTimetable(local.ensureProfile().id, 2026, "12", "另一份课表")
        timetable = another
        sync()
        requireConfirmation("A102", request)
        assertEquals("A101", local.getAllSlots(timetable.id).single().room)
    }
}
