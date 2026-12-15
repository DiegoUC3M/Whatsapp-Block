package com.diegouc3m.whatsappblock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    @Test fun nextStateChangeFindsSameDayTomorrowAndLaterWeekTransitions() {
        val groups = listOf(ScheduleGroup(setOf(4), listOf(TimeSlot(9, 0, 17, 0))))

        assertEquals(
            ScheduleGroup.Transition(dayOffset = 0, dayOfWeek = 4, hour = 9, minute = 0),
            nextChange(groups, 6, 8, 59)
        )
        assertEquals(
            ScheduleGroup.Transition(dayOffset = 0, dayOfWeek = 4, hour = 17, minute = 1),
            nextChange(groups, 6, 9, 0)
        )
        assertEquals(
            ScheduleGroup.Transition(dayOffset = 7, dayOfWeek = 4, hour = 9, minute = 0),
            nextChange(groups, 6, 17, 1)
        )
        assertEquals(
            ScheduleGroup.Transition(dayOffset = 1, dayOfWeek = 4, hour = 9, minute = 0),
            nextChange(groups, 5, 20, 0)
        )
        assertEquals(
            ScheduleGroup.Transition(dayOffset = 3, dayOfWeek = 4, hour = 9, minute = 0),
            nextChange(groups, 3, 12, 0)
        )
    }

    @Test fun nextStateChangeHandlesOvernightSlotsAndMergesOverlappingSlots() {
        val overnight = listOf(ScheduleGroup(setOf(4), listOf(TimeSlot(22, 0, 6, 0))))
        assertEquals(
            ScheduleGroup.Transition(dayOffset = 1, dayOfWeek = 5, hour = 6, minute = 1),
            nextChange(overnight, 6, 22, 30)
        )
        assertEquals(
            ScheduleGroup.Transition(dayOffset = 0, dayOfWeek = 5, hour = 6, minute = 1),
            nextChange(overnight, 7, 5, 30)
        )

        val overlapping = listOf(
            ScheduleGroup(setOf(4), listOf(TimeSlot(9, 0, 12, 0), TimeSlot(11, 30, 14, 0)))
        )
        assertEquals(
            ScheduleGroup.Transition(dayOffset = 0, dayOfWeek = 4, hour = 14, minute = 1),
            nextChange(overlapping, 6, 10, 0)
        )

        val allDayFriday = listOf(ScheduleGroup(setOf(4), emptyList()))
        assertEquals(
            ScheduleGroup.Transition(dayOffset = 1, dayOfWeek = 5, hour = 0, minute = 0),
            nextChange(allDayFriday, 6, 12, 0)
        )
    }

    @Test fun nextStateChangeReturnsNullWhenScheduleNeverChangesState() {
        val allDays = (0 until ScheduleGroup.DAY_COUNT).toSet()
        assertNull(nextChange(emptyList(), 6, 12, 0))
        assertNull(nextChange(listOf(ScheduleGroup(emptySet(), listOf(TimeSlot(9, 0, 17, 0)))), 6, 12, 0))
        assertNull(nextChange(listOf(ScheduleGroup(allDays, emptyList())), 6, 12, 0))
        assertNull(nextChange(listOf(ScheduleGroup(allDays, listOf(TimeSlot(0, 0, 23, 59)))), 6, 12, 0))
        assertNull(nextChange(listOf(ScheduleGroup(allDays, listOf(TimeSlot(22, 0, 21, 59)))), 6, 12, 0))
    }

    private fun active(groups: List<ScheduleGroup>, day: Int, hour: Int, minute: Int): Boolean =
        ScheduleGroup.isActiveAt(groups, utcCalendar(day, hour, minute))

    private fun nextChange(groups: List<ScheduleGroup>, day: Int, hour: Int, minute: Int): ScheduleGroup.Transition? =
        ScheduleGroup.nextStateChange(groups, utcCalendar(day, hour, minute))

    private fun utcCalendar(day: Int, hour: Int, minute: Int): Calendar =
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(2026, Calendar.NOVEMBER, day, hour, minute)
        }
}
