package com.example.awake.ui.timetable

import android.content.Context
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.awake.data.local.AppDatabase
import com.example.awake.data.local.CourseEntity
import com.example.awake.data.local.CourseSectionEntity
import com.example.awake.data.local.CourseWeekEntity
import com.example.awake.data.repository.FakeReminderScheduler
import com.example.awake.data.repository.LocalTimetableRepository
import com.example.awake.data.repository.ReminderCoordinator
import com.example.awake.data.repository.ReminderSettingsStore
import com.example.awake.data.repository.TimetableSelectionStore
import com.example.awake.domain.usecase.LabSessionUseCase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** “添加实验课”界面的渲染与基本交互。 */
@RunWith(AndroidJUnit4::class)
class LabSessionEditorScreenTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var database: AppDatabase
    private lateinit var local: LocalTimetableRepository
    private lateinit var useCase: LabSessionUseCase

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        local = LocalTimetableRepository(database)
        val settings = ReminderSettingsStore(context).also { it.setEnabled(false) }
        useCase = LabSessionUseCase(
            local = local,
            reminderCoordinator = ReminderCoordinator(
                local = local,
                scheduler = FakeReminderScheduler(),
                settings = settings,
                selection = TimetableSelectionStore(context)
            )
        )
    }

    @After
    fun tearDown() {
        database.close()
    }

    /** 建立一份课表 + 一门课程；startDate 为空时不带开学时间，用于验证保存被禁用。 */
    private fun seedCourse(startDate: String?): Long = runBlocking {
        val profile = local.ensureProfile()
        val timetable = local.findOrCreateTimetable(profile.id, 2026, "3", "实验课测试")
        if (startDate != null) {
            local.updateTimetable(timetable.copy(startDate = startDate, totalWeeks = 30))
        }
        val courseId = database.courseDao().insertCourse(
            CourseEntity(
                timetableId = timetable.id,
                source = "SCUT_KB",
                remoteKey = "remote-机器学习",
                name = "机器学习",
                teacher = "张老师"
            )
        )
        val sectionId = database.courseDao().insertSection(
            CourseSectionEntity(
                courseId = courseId,
                source = "SCUT_KB",
                remoteKey = "remote-机器学习-1",
                dayOfWeek = 3,
                startPeriod = 1,
                endPeriod = 4,
                room = "A101",
                rawWeekText = "1-16"
            )
        )
        database.courseDao().insertWeeks(listOf(CourseWeekEntity(sectionId, 1)))
        courseId
    }

    private fun showScreen(courseId: Long) {
        val viewModel = LabSessionEditorViewModel(local, useCase, courseId)
        compose.setContent {
            LabSessionEditorScreen(
                viewModel = viewModel,
                onBack = {},
                onDone = { _, _ -> }
            )
        }
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText("第 1 组").fetchSemanticsNodes().isNotEmpty()
        }
    }

    @Test
    fun showsTemplateAndDefaultGroup() {
        showScreen(seedCourse(startDate = "2026-08-31"))

        compose.onNodeWithText("添加实验课").assertExists()
        compose.onNodeWithText("第 1 组").assertExists()
        // 默认沿用原课第一个时段的节次，并显示该课表的节次时间。
        compose.onNodeWithText("第 1 节 08:50").assertExists()
        compose.onNodeWithText("第 4 节 12:15").assertExists()
        compose.onNodeWithText("点击选择日期").assertExists()
    }

    @Test
    fun addsAndRemovesGroup() {
        showScreen(seedCourse(startDate = "2026-08-31"))

        compose.onNodeWithText("添加一组时间").performClick()
        compose.onNodeWithText("第 2 组").assertExists()

        compose.onNodeWithContentDescription("删除第 2 组").performClick()
        compose.onNodeWithText("第 2 组").assertDoesNotExist()
    }

    @Test
    fun saveIsDisabledWithoutTermStartDate() {
        showScreen(seedCourse(startDate = null))

        compose.onNodeWithText("保存").assertIsNotEnabled()
        // 没有开学时间时，日期按钮退回提示文案而不是“点击选择日期”。
        assertTrue(
            compose.onAllNodesWithText("课表还没设置开学时间").fetchSemanticsNodes().isNotEmpty()
        )
    }
}
