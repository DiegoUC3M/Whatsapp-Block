package com.diegouc3m.whatsappblock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class SchedulePresetTest {
    private val weekdays = setOf(0, 1, 2, 3, 4)

    @Test
    fun workHoursBlocksOnWeekdaysFromNineToEighteen() {
        val groups = SchedulePreset.WORK_HOURS.toScheduleGroups()

        assertEquals(listOf(ScheduleGroup(weekdays, listOf(TimeSlot(9, 0, 18, 0)))), groups)
        assertFalse(active(groups, 5, 8, 59))
        assertTrue(active(groups, 5, 9, 0))
        assertTrue(active(groups, 9, 18, 0))
        assertFalse(active(groups, 9, 18, 1))
        assertFalse(active(groups, 10, 9, 0))
    }

    @Test
    fun nightRestBlocksOvernightEveryDayIncludingSundayIntoMonday() {
        val groups = SchedulePreset.NIGHT_REST.toScheduleGroups()

        assertEquals(listOf(ScheduleGroup((0..6).toSet(), listOf(TimeSlot(22, 0, 7, 0)))), groups)
        assertFalse(active(groups, 11, 21, 59))
        assertTrue(active(groups, 11, 22, 0))
        assertTrue(active(groups, 12, 0, 0))
        assertTrue(active(groups, 12, 7, 0))
        assertFalse(active(groups, 12, 7, 1))
    }

    @Test
    fun studyMorningsBlocksOnWeekdaysFromEightToFourteen() {
        val groups = SchedulePreset.STUDY_MORNINGS.toScheduleGroups()

        assertEquals(listOf(ScheduleGroup(weekdays, listOf(TimeSlot(8, 0, 14, 0)))), groups)
        assertFalse(active(groups, 5, 7, 59))
        assertTrue(active(groups, 5, 8, 0))
        assertTrue(active(groups, 9, 14, 0))
        assertFalse(active(groups, 9, 14, 1))
        assertFalse(active(groups, 10, 8, 0))
    }

    @Test
    fun weekdaysAllDayBlocksThroughFridayNightButNotOnTheWeekend() {
        val groups = SchedulePreset.WEEKDAYS_ALL_DAY.toScheduleGroups()

        assertEquals(listOf(ScheduleGroup(weekdays, emptyList())), groups)
        assertTrue(active(groups, 5, 0, 0))
        assertTrue(active(groups, 9, 23, 59))
        assertFalse(active(groups, 10, 0, 0))
        assertFalse(active(groups, 11, 23, 59))
        assertTrue(active(groups, 12, 0, 0))
    }

    private fun active(groups: List<ScheduleGroup>, dayOfMonth: Int, hour: Int, minute: Int): Boolean {
        val now = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(2026, Calendar.JANUARY, dayOfMonth, hour, minute)
        }
        return ScheduleGroup.isActiveAt(groups, now)
    }
}
