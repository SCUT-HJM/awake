package com.example.awake.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.awake.data.local.AppDatabase
import com.example.awake.data.local.CourseEntity
import com.example.awake.data.local.CourseSectionEntity
import com.example.awake.data.local.CourseWeekEntity
import com.example.awake.data.remote.LoginStudentIdStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LoggedInTimetableOwnerTest {
    private lateinit var database: AppDatabase
    private lateinit var local: LocalTimetableRepository
    private lateinit var identities: LoginStudentIdStore

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        identities = LoginStudentIdStore(context)
        identities.clear("SCUT")
        identities.clear("JNU")
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        local = LocalTimetableRepository(database, identities::get)
    }

    @After
    fun tearDown() {
        database.close()
        identities.clear("SCUT")
        identities.clear("JNU")
    }

    @Test
    fun missingResponseStudentIdImportsAndSyncsUsingLoginForBothSchools() = runBlocking {
        val profile = local.ensureProfile()
        for (school in listOf("SCUT", "JNU")) {
            identities.save(school, "20****56")
            var timetable = local.createTimetable(profile.id, 2026, "3", school, school)
            val courses = listOf(CourseEntity(
                timetableId = timetable.id, source = "${school}_KB", remoteKey = "course", name = "测试课程"
            ))
            val sections = listOf(CourseSectionEntity(
                courseId = 0, source = "${school}_KB", remoteKey = "slot",
                dayOfWeek = 1, startPeriod = 1, endPeriod = 2
            ))
            repeat(2) {
                local.replaceRemoteCourses(
                    timetable, courses, sections, listOf(CourseWeekEntity(0, 1)),
                    remoteStudentId = null, remoteStudentName = null,
                    ownerConfirmed = false, contentConfirmed = false
                )
                timetable = local.getTimetable(timetable.id)
                assertEquals(school, timetable.ownerSchoolCode)
                assertEquals("20****56", timetable.ownerStudentIdMasked)
                assertEquals("测试课程", local.getAllSlots(timetable.id).single().name)
            }
        }
    }

    @Test
    fun loginIdentityTakesPriorityAndDifferentAccountCannotOverwrite() = runBlocking {
        identities.save("JNU", "20****56")
        val profile = local.ensureProfile()
        val timetable = local.createTimetable(profile.id, 2026, "3", "测试课表", "JNU")
        local.replaceRemoteCourses(
            timetable, emptyList(), emptyList(), emptyList(),
            remoteStudentId = "2023999999", remoteStudentName = null,
            ownerConfirmed = false, contentConfirmed = false
        )
        val bound = local.getTimetable(timetable.id)
        assertEquals("20****56", bound.ownerStudentIdMasked)

        identities.save("JNU", "20****78")
        val failure = runCatching {
            local.replaceRemoteCourses(
                bound, emptyList(), emptyList(), emptyList(),
                remoteStudentId = "2023123456", remoteStudentName = null,
                ownerConfirmed = true, contentConfirmed = true
            )
        }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        assertEquals("20****56", local.getTimetable(timetable.id).ownerStudentIdMasked)
    }

    @Test
    fun loginIdsPersistBySchoolAndResponseCannotReplaceLoginProfile() = runBlocking {
        identities.save("SCUT", "20****12")
        identities.save("JNU", "20****56")
        val reloaded = LoginStudentIdStore(ApplicationProvider.getApplicationContext())
        assertEquals("20****12", reloaded.get("SCUT"))
        assertEquals("20****56", reloaded.get("JNU"))
        val profile = local.saveLoggedInProfile("测试同学", "2023999999", "JNU")
        assertEquals("20****56", profile.maskedStudentId)

        identities.clear("JNU")
        assertEquals(null, reloaded.get("JNU"))
        assertEquals("20****12", reloaded.get("SCUT"))
    }

    @Test
    fun inFlightResponseUsesItsOwnSessionIdentityAfterLoginSwitch() = runBlocking {
        identities.save("SCUT", "20****78")
        val timetable = local.createTimetable(local.ensureProfile().id, 2026, "3", "请求快照测试")
        local.replaceRemoteCourses(
            timetable, emptyList(), emptyList(), emptyList(),
            remoteStudentId = null, remoteStudentName = null,
            ownerConfirmed = false, contentConfirmed = false,
            sessionStudentIdMasked = "20****56"
        )
        assertEquals("20****56", local.getTimetable(timetable.id).ownerStudentIdMasked)
    }
}
