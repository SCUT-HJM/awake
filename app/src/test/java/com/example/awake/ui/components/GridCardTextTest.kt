package com.example.awake.ui.components

import org.junit.Assert.*
import org.junit.Test

class GridCardTextTest {
    private val fits: (String) -> Boolean = { it.length <= 5 }

    @Test fun keepsTheRoomIdentifierWhenTheFullCampusDoesNotFit() {
        assertEquals("A4102", shortLocation("校本部 第二教学楼 A4102", fits))
        assertEquals("A305", shortLocation("番禺校区A305", fits))
        assertEquals("二教 A4102", shortLocation("校本部 第二教学楼 A4102") { it.length <= 8 })
        assertEquals("三教 A4102", shortLocation("校本部 第三教学楼 A4102") { it.length <= 8 })
        assertEquals("", shortLocation("校本部 第二教学楼 A4102") { it.length <= 3 })
        assertEquals("东操场", shortLocation("东操场", fits))
        assertEquals("校本部 A4102", shortLocation("校本部 A4102") { true })
        assertEquals("音乐…剧场", shortLocation("音乐学院小剧场", fits))
    }

    @Test fun wrapsWordsAndBalancesTheLastChineseCharacter() {
        assertEquals(listOf("软件项", "目管理"), titleRows("软件项目管理", 3) { it.length <= 3 })
        assertEquals(listOf("生物信", "息学"), titleRows("生物信息学", 2) { it.length <= 4 })
        assertEquals(listOf("Machine", "Learning"), titleRows("Machine Learning", 3) { it.length <= 8 })
        assertEquals(listOf("Mach…", "Lear…"), titleRows("Machine Learning", 3, fits))
    }

    @Test fun extremeWidthsPreserveWordInitialsAndHideIncompleteRooms() {
        val narrow: (String) -> Boolean = { it.sumOf { ch -> if (ch == '…') 2L else 1L } <= 2L }
        assertEquals(listOf("ML"), titleRows("Machine Learning", 3, narrow))
        assertNull(gridCardText(4, "课", "A201", null, false, null, null, true, null, narrow, narrow).room)
    }

    @Test fun shortExamKeepsItsNameAndFitsBothClocksIfTheirMeasuredHeightAllows() {
        fun exam(lines: Int) = gridCardText(
            lines, "大学物理", "A305", null, true, "09:00", "10:10", true, null, { it.length <= 2 }, fits
        )
        assertEquals(listOf("大学", "物理"), exam(5).title)
        assertEquals("A305", exam(5).room)
        assertNull(exam(5).end)
        val measured = cardLineBudget(180, 32, 25, fitsBothClocks = true)
        assertEquals(listOf("大学", "物理"), exam(measured).title)
        assertEquals("10:10", exam(measured).end)
        assertEquals(5, cardLineBudget(180, 32, 25, fitsBothClocks = false))
    }

    @Test fun narrowExamsNeverDisplayHalfAClock() {
        fun exam(rows: Int, width: Int) = gridCardText(
            rows, "软工", "B203", "吴老师", true, "10:05", "11:45", true, null, fits, { it.length <= width }
        )
        assertEquals(GridCardText("考", listOf("软工"), "10:05"), exam(3, 5))
        assertEquals("B203", exam(4, 5).room)
        assertNull(exam(4, 5).teacher)
        assertNull(exam(6, 4).start)
        assertNull(exam(6, 4).end)
        assertEquals("11:45", exam(5, 5).end)
    }

    @Test fun onlyShortRegularCardsIncludeTheExtraTeacherLine() {
        fun teacher(name: String?, current: Boolean = true, exam: Boolean = false) = gridCardText(
            10, name, null, "陈老师", exam, "09:00", "11:00", current, null, fits, fits
        ).teacher
        assertEquals("陈老师", teacher("物理"))
        assertNull(teacher("物理", exam = true))
        assertNull(teacher("物理", current = false))
        assertNull(teacher("软件项目管理"))
        assertEquals("陈老师", teacher(null))
    }

    @Test fun respectsHiddenFieldsAndRowBudget() {
        assertEquals(GridCardText(), gridCardText(4, null, null, null, false, null, null, true, null, fits, fits))
        val card = gridCardText(3, "体育", "东操场", "张老师", false, null, null, false, "单周", fits, fits)
        assertEquals(GridCardText("非本周", listOf("体育"), room = "东操场"), card)
    }
}
