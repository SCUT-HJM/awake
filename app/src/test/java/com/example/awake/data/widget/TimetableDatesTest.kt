package com.example.awake.data.widget

import com.example.awake.data.local.TimetableEntity
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimetableDatesTest {
    private val monday = LocalDate.of(2026, 12, 28)
    private val term = TimetableEntity(
        profileId = 1, label = "跨年", xnm = 2026, xqm = "3", startDate = monday.toString(), totalWeeks = 2
    )

    @Test fun firstAndLastPageAreNotNecessarilyThisWeek() {
        assertEquals(1, currentWeekOf(term, monday.minusDays(1)))
        assertNull(weekContainingToday(term, monday.minusDays(1)))
        assertEquals(1, weekContainingToday(term, monday.plusDays(6)))
        assertEquals(2, weekContainingToday(term, monday.plusDays(7)))
        assertEquals(2, weekContainingToday(term, monday.plusDays(13)))
        assertNull(weekContainingToday(term, monday.plusWeeks(2)))
        assertNull(weekContainingToday(term.copy(startDate = null), monday))
    }

    @Test fun dateEditorAcceptsLegacyInputAndRejectsInvalidCalendarDates() {
        assertEquals(LocalDate.of(2026, 9, 7), validTermDate(" 2026-9-7 "))
        assertEquals(LocalDate.of(2028, 2, 29), validTermDate("2028-02-29"))
        assertNull(validTermDate("2026-02-29"))
        assertNull(validTermDate("2026-04-31"))
        assertNull(validTermDate(""))
    }
}
