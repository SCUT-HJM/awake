package com.example.awake.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.awake.data.local.AppDatabase
import com.example.awake.data.local.CourseEntity
import com.example.awake.data.local.CourseSectionEntity
import com.example.awake.data.local.CourseSlotEntity
import com.example.awake.data.local.CourseWeekEntity
import com.example.awake.data.local.TimetableEntity
import com.example.awake.domain.model.CourseIdentity
import com.example.awake.domain.usecase.LabSessionSpec
import com.example.awake.domain.usecase.LabSessionUseCase
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** 实验课接口的落库行为：来源隔离、单周共存、幂等、批量原子、删除与提醒。 */
@RunWith(AndroidJUnit4::class)
class LabSessionUseCaseTest {
    private lateinit var database: AppDatabase
    private lateinit var local: LocalTimetableRepository
    private lateinit var scheduler: FakeReminderScheduler
    private lateinit var settings: ReminderSettingsStore
    private lateinit var useCase: LabSessionUseCase

    /** 2026-08-31 是周一（第 1 周起点）。 */
    private val termStart = LocalDate.of(2026, 8, 31)

    /** 第 9 周周三。 */
    private val labDate = LocalDate.of(2026, 10, 28)

    /** 第 10 周周三，与 labDate 同星期。 */
    private val nextLabDate = LocalDate.of(2026, 11, 4)

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        local = LocalTimetableRepository(database)
        scheduler = FakeReminderScheduler()
        settings = ReminderSettingsStore(context).also { it.setEnabled(false) }
        useCase = LabSessionUseCase(
            local = local,
            reminderCoordinator = ReminderCoordinator(
                local = local,
                scheduler = scheduler,
                settings = settings,
                selection = TimetableSelectionStore(context)
            )
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    private suspend fun newTimetable(startDate: LocalDate = termStart): TimetableEntity {
        val profile = local.ensureProfile()
        val created = local.findOrCreateTimetable(profile.id, 2026, "3", "实验课测试")
        local.updateTimetable(created.copy(startDate = startDate.toString(), totalWeeks = 30))
        return local.getTimetable(created.id)
    }

    /** 模拟教务导入的远程课程（SCUT_KB），用于验证实验课不受同步清理影响。 */
    private suspend fun newRemoteSourceCourse(
        timetable: TimetableEntity,
        name: String = "机器学习",
        teacher: String = "张老师"
    ): Long {
        val courseId = database.courseDao().insertCourse(
            CourseEntity(
                timetableId = timetable.id,
                source = "SCUT_KB",
                remoteKey = "remote-$name",
                name = name,
                teacher = teacher,
                color = 0xFF4F6BED.toInt()
            )
        )
        val sectionId = database.courseDao().insertSection(
            CourseSectionEntity(
                courseId = courseId,
                source = "SCUT_KB",
                remoteKey = "remote-$name-1",
                dayOfWeek = 3,
                startPeriod = 3,
                endPeriod = 4,
                room = "A101",
                rawWeekText = "1-16"
            )
        )
        database.courseDao().insertWeeks((1..16).map { CourseWeekEntity(sectionId, it) })
        return courseId
    }

    private suspend fun labSlots(timetableId: Long): List<CourseSlotEntity> =
        local.getAllSlots(timetableId).filter { it.name.endsWith("（实验）") }

    private suspend fun labCourseId(timetableId: Long): Long? = local.findMasterIdOrNull(
        timetableId,
        "MANUAL",
        CourseIdentity.masterKey("MANUAL", "机器学习（实验）", null, "张老师")
    )

    @Test
    fun differentDatesOnSameWeekdayCoexist() = runBlocking {
        val timetable = newTimetable()
        val sourceId = newRemoteSourceCourse(timetable)

        useCase.add(
            sourceId,
            listOf(
                LabSessionSpec(labDate, 1, 4, "实验楼 A302"),
                LabSessionSpec(nextLabDate, 1, 4, "实验楼 A302")
            )
        )

        val slots = labSlots(timetable.id)
        assertEquals(2, slots.size)
        assertEquals(1, slots.map { it.courseId }.distinct().size)
        assertEquals(listOf(9, 10), slots.flatMap { slot ->
            database.courseDao().getWeeks(slot.sectionId).map { it.weekNumber }
        }.sorted())
    }

    @Test
    fun repeatedAddOfSameSpecKeepsOneSection() = runBlocking {
        val timetable = newTimetable()
        val sourceId = newRemoteSourceCourse(timetable)
        val spec = LabSessionSpec(labDate, 1, 4)

        val first = useCase.add(sourceId, listOf(spec))
        val second = useCase.add(sourceId, listOf(spec))

        assertEquals(first.courseId, second.courseId)
        assertEquals(first.sectionIds, second.sectionIds)
        assertEquals(1, labSlots(timetable.id).size)
        assertEquals(
            listOf(9),
            database.courseDao().getWeeks(first.sectionIds.single()).map { it.weekNumber }
        )
    }

    @Test
    fun labCourseKeepsSourceTeacherAndColor() = runBlocking {
        val timetable = newTimetable()
        val sourceId = newRemoteSourceCourse(timetable)

        useCase.add(sourceId, listOf(LabSessionSpec(labDate, 1, 4, "实验楼 A302")))

        val slot = labSlots(timetable.id).single()
        assertEquals("机器学习（实验）", slot.name)
        assertEquals("张老师", slot.teacher)
        assertEquals("实验楼 A302", slot.room)
        assertEquals(0xFF4F6BED.toInt(), slot.color)
        assertEquals(3, slot.dayOfWeek)
    }

    @Test
    fun labSurvivesRemoteSync() = runBlocking {
        val timetable = newTimetable()
        val sourceId = newRemoteSourceCourse(timetable)
        useCase.add(sourceId, listOf(LabSessionSpec(labDate, 1, 4)))

        // 教务重新同步：远程课程整删重建，MANUAL 的实验课必须保留。
        local.replaceRemoteCourses(
            timetable = timetable,
            courses = listOf(
                CourseEntity(
                    timetableId = timetable.id,
                    source = "SCUT_KB",
                    remoteKey = CourseIdentity.masterKey("SCUT_KB", "机器学习", null, "张老师"),
                    name = "机器学习",
                    teacher = "张老师"
                )
            ),
            sections = listOf(
                CourseSectionEntity(
                    courseId = 0,
                    source = "SCUT_KB",
                    remoteKey = "remote-new",
                    dayOfWeek = 3,
                    startPeriod = 3,
                    endPeriod = 4,
                    room = "A101",
                    rawWeekText = "1-16"
                )
            ),
            weeks = (1..16).map { CourseWeekEntity(0, it) },
            remoteStudentId = "2023123456",
            remoteStudentName = "张三",
            ownerConfirmed = true,
            contentConfirmed = true
        )

        val slots = local.getAllSlots(timetable.id)
        assertTrue("实验课应在同步后保留", slots.any { it.name == "机器学习（实验）" && it.source == "MANUAL" })
        assertTrue("远程课程应已刷新", slots.any { it.source == "SCUT_KB" })
    }

    @Test
    fun removeDeletesOnlyThatDateAndCleansUpMaster() = runBlocking {
        val timetable = newTimetable()
        val sourceId = newRemoteSourceCourse(timetable)
        useCase.add(
            sourceId,
            listOf(
                LabSessionSpec(labDate, 1, 4),
                LabSessionSpec(labDate, 5, 8),
                LabSessionSpec(nextLabDate, 1, 4)
            )
        )
        assertEquals(3, labSlots(timetable.id).size)

        assertEquals(2, useCase.remove(sourceId, labDate))
        val remaining = labSlots(timetable.id)
        assertEquals(1, remaining.size)
        assertEquals(listOf(10), database.courseDao().getWeeks(remaining.single().sectionId).map { it.weekNumber })

        assertEquals(1, useCase.remove(sourceId, nextLabDate))
        assertTrue(labSlots(timetable.id).isEmpty())
        assertNull("没有剩余时段时主记录应一并删除", labCourseId(timetable.id))
        assertEquals("重复删除返回 0", 0, useCase.remove(sourceId, nextLabDate))
    }

    @Test
    fun invalidBatchWritesNothing() = runBlocking {
        val timetable = newTimetable()
        val sourceId = newRemoteSourceCourse(timetable)

        try {
            useCase.add(
                sourceId,
                listOf(
                    LabSessionSpec(labDate, 1, 4),
                    LabSessionSpec(nextLabDate, 9, 5)
                )
            )
            fail("非法批量应当抛 IllegalArgumentException")
        } catch (expected: IllegalArgumentException) {
            // 预期：整体失败
        }

        assertTrue(labSlots(timetable.id).isEmpty())
        assertNull(labCourseId(timetable.id))
    }

    @Test
    fun addReschedulesReminders() = runBlocking {
        settings.setEnabled(true)
        val start = LocalDate.now().with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY))
        val date = start.plusWeeks(8).plusDays(2)
        val timetable = newTimetable(startDate = start)
        val sourceId = newRemoteSourceCourse(timetable)

        useCase.add(sourceId, listOf(LabSessionSpec(date, 1, 4)))

        assertTrue(
            "实验课写入后应排入当天提醒",
            scheduler.scheduled.any { it.triggerAt.toLocalDate() == date }
        )
    }

    @Test
    fun lateLabExtendsTimetableAndSchedulesItsReminder() = runBlocking {
        settings.setEnabled(true)
        val start = LocalDate.now().with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY))
        val timetable = newTimetable(startDate = start)
        local.updateTimetable(timetable.copy(totalWeeks = 20))
        val sourceId = newRemoteSourceCourse(timetable)
        val date = start.plusWeeks(24).plusDays(2)
        useCase.add(sourceId, listOf(LabSessionSpec(date, 1, 4)))
        assertEquals(25, local.getTimetable(timetable.id).totalWeeks)
        assertTrue(scheduler.scheduled.any { it.triggerAt.toLocalDate() == date })
    }
}
