package com.example.awake.ui.timetable

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.awake.ui.importterm.ImportMethod
import com.example.awake.ui.settings.CourseDisplayPreview
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TimetableDisplayTest {
    @get:Rule val compose = createComposeRule()

    @Test fun creationActionsAreIndependentAndDoNotOfferOverwrite() {
        val choices = mutableListOf<ImportMethod>()
        compose.setContent {
            TimetableSources("还没有课表", onChoose = { choices.add(it) })
        }
        compose.onNodeWithText("覆盖当前课表").assertDoesNotExist()
        compose.onNodeWithText("从教务导入").performClick()
        compose.onNodeWithText("粘贴分享课表").performClick()
        compose.onNodeWithText("新建空课表").performClick()
        compose.runOnIdle { assertEquals(listOf(ImportMethod.SCHOOL, ImportMethod.JSON, ImportMethod.BLANK), choices) }
    }

    @Test fun previewReactsToVisibilitySettings() {
        val enabled = mutableStateOf(true)
        compose.setContent {
            CourseDisplayPreview(9, showName = enabled.value, showTeacher = enabled.value,
                showRoom = enabled.value, showOthers = enabled.value)
        }
        compose.onNodeWithText("A201").assertExists()
        compose.onNodeWithText("A101").assertExists()
        compose.runOnIdle { enabled.value = false }
        compose.onNodeWithText("A201").assertDoesNotExist()
        compose.onNodeWithText("A101").assertDoesNotExist()
        compose.onNodeWithText("考").assertExists()
    }
}
