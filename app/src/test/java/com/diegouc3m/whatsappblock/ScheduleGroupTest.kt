package com.diegouc3m.whatsappblock

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class ScheduleGroupTest {
    @Test fun overnightSlotStartsOnSelectedDayAndEndsTheNextMorning() {
        val groups = listOf(ScheduleGroup(setOf(4), listOf(TimeSlot(22, 0, 6, 0))))

        assertFalse(active(groups, 6, 5, 59))
        assertFalse(active(groups, 6, 21, 59))
        assertTrue(active(groups, 6, 22, 0))
        assertTrue(active(groups, 7, 0, 0))
        assertTrue(active(groups, 7, 6, 0))
        assertFalse(active(groups, 7, 6, 1))
        assertFalse(active(groups, 7, 22, 0))
    }

    @Test fun sundayOvernightSlotCarriesIntoMondayAlongsideMondaysOwnSlot() {
        val groups = listOf(
            ScheduleGroup(setOf(6), listOf(TimeSlot(22, 0, 6, 0))),
            ScheduleGroup(setOf(0), listOf(TimeSlot(9, 0, 10, 0)))
        )

        assertTrue(active(groups, 9, 5, 0))
        assertFalse(active(groups, 9, 8, 59))
        assertTrue(active(groups, 9, 9, 0))
        assertTrue(active(groups, 9, 10, 0))
        assertFalse(active(groups, 9, 10, 1))
        assertFalse(active(groups, 10, 9, 30))
    }

    @Test fun selectedDayWithoutSlotsBlocksAllDayButDoesNotCarryOver() {
        val groups = listOf(ScheduleGroup(setOf(4), emptyList()))

        assertTrue(active(groups, 6, 0, 0))
        assertTrue(active(groups, 6, 23, 59))
        assertFalse(active(groups, 7, 0, 0))
    }

    @Test fun noGroupsStillBlocksAllDayButAGroupWithNoSelectedDaysDoesNot() {
        assertTrue(active(emptyList(), 6, 12, 0))
        val groups = listOf(ScheduleGroup(emptySet(), listOf(TimeSlot(22, 0, 6, 0))))
        assertFalse(active(groups, 6, 23, 0))
        assertFalse(active(groups, 7, 0, 0))
    }

    private fun active(groups: List<ScheduleGroup>, day: Int, hour: Int, minute: Int): Boolean {
        val now = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(2026, Calendar.NOVEMBER, day, hour, minute)
        }
        return ScheduleGroup.isActiveAt(groups, now)
    }
}
