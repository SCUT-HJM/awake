package com.example.awake.domain.usecase

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** 2026-08-31 是周一，作为第 1 周起点；2026-10-28 是第 9 周周三。 */
private val TERM_START: LocalDate = LocalDate.of(2026, 8, 31)
private const val MAX_PERIOD = 11

class LabSessionPlannerTest {

    private fun plan(
        startDate: LocalDate? = TERM_START,
        maxPeriod: Int = MAX_PERIOD,
        specs: List<LabSessionSpec>
    ) = LabSessionPlanner.plan(startDate = startDate, maxPeriod = maxPeriod, specs = specs)

    @Test
    fun october28MapsToWeek9Wednesday() {
        val plan = plan(specs = listOf(LabSessionSpec(LocalDate.of(2026, 10, 28), 1, 4))).single()

        assertEquals(9, plan.weekNumber)
        assertEquals(3, plan.dayOfWeek)
        assertEquals(LocalDate.of(2026, 10, 28), plan.date)
    }

    @Test
    fun multiplePeriodsOnSameDayProduceMultiplePlans() {
        val plans = plan(
            specs = listOf(
                LabSessionSpec(LocalDate.of(2026, 10, 28), 1, 4),
                LabSessionSpec(LocalDate.of(2026, 10, 28), 5, 8)
            )
        )

        assertEquals(2, plans.size)
        assertEquals(listOf(1 to 4, 5 to 8), plans.map { it.startPeriod to it.endPeriod })
        assertTrue(plans.all { it.weekNumber == 9 && it.dayOfWeek == 3 })
    }

    @Test
    fun sameWeekdayDifferentDatesStayIndependent() {
        val plans = plan(
            specs = listOf(
                LabSessionSpec(LocalDate.of(2026, 10, 28), 1, 4),
                LabSessionSpec(LocalDate.of(2026, 11, 4), 1, 4)
            )
        )

        assertEquals(2, plans.size)
        assertEquals(listOf(9, 10), plans.map { it.weekNumber })
        assertTrue(plans.all { it.dayOfWeek == 3 })
    }

    @Test
    fun roomIsTrimmedAndDefaultEmpty() {
        val plans = plan(
            specs = listOf(
                LabSessionSpec(LocalDate.of(2026, 10, 28), 1, 4, room = "  实验楼 A302  "),
                LabSessionSpec(LocalDate.of(2026, 10, 28), 5, 8)
            )
        )

        assertEquals("实验楼 A302", plans[0].room)
        assertEquals("", plans[1].room)
    }

    @Test
    fun identicalSpecsAreDeduplicated() {
        val plans = plan(
            specs = listOf(
                LabSessionSpec(LocalDate.of(2026, 10, 28), 1, 4),
                LabSessionSpec(LocalDate.of(2026, 10, 28), 1, 4)
            )
        )

        assertEquals(1, plans.size)
    }

    @Test
    fun week30IsAllowedButWeek31IsNot() {
        val lastWeek = plan(specs = listOf(LabSessionSpec(TERM_START.plusWeeks(29), 1, 2))).single()
        assertEquals(30, lastWeek.weekNumber)

        expectError("已超出第 30 周") {
            plan(specs = listOf(LabSessionSpec(TERM_START.plusWeeks(30), 1, 2)))
        }
    }

    @Test
    fun rejectsEmptySpecs() {
        expectError("至少要安排一个实验时段") { plan(specs = emptyList()) }
    }

    @Test
    fun rejectsMissingStartDate() {
        expectError("课表未设置起始日期") {
            plan(startDate = null, specs = listOf(LabSessionSpec(LocalDate.of(2026, 10, 28), 1, 4)))
        }
    }

    @Test
    fun rejectsDateBeforeStartDate() {
        expectError("早于课表起始日期") {
            plan(specs = listOf(LabSessionSpec(LocalDate.of(2026, 8, 30), 1, 4)))
        }
    }

    @Test
    fun rejectsPeriodsOutsideConfiguredRange() {
        expectError("节次必须在 1-11 之间") {
            plan(specs = listOf(LabSessionSpec(LocalDate.of(2026, 10, 28), 1, 12)))
        }
        expectError("节次必须在 1-11 之间") {
            plan(specs = listOf(LabSessionSpec(LocalDate.of(2026, 10, 28), 0, 4)))
        }
    }

    @Test
    fun rejectsStartPeriodAfterEndPeriod() {
        expectError("结束节次不能早于开始节次") {
            plan(specs = listOf(LabSessionSpec(LocalDate.of(2026, 10, 28), 6, 5)))
        }
    }

    @Test
    fun labCourseNameAppendsSuffixOnce() {
        assertEquals("机器学习（实验）", LabSessionPlanner.labCourseName("机器学习"))
        assertEquals("机器学习（实验）", LabSessionPlanner.labCourseName("机器学习（实验）"))
        assertEquals("机器学习（实验）", LabSessionPlanner.labCourseName("  机器学习  "))
    }

    private fun expectError(expectedMessagePart: String, block: () -> Unit) {
        try {
            block()
            fail("应当抛出 IllegalArgumentException：$expectedMessagePart")
        } catch (error: IllegalArgumentException) {
            assertTrue(
                "期望错误信息包含「$expectedMessagePart」，实际为「${error.message}」",
                error.message.orEmpty().contains(expectedMessagePart)
            )
        }
    }
}
