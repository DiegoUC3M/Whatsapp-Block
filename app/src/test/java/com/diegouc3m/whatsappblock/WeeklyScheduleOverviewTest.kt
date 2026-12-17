package com.diegouc3m.whatsappblock

import com.diegouc3m.whatsappblock.WeeklyScheduleOverview.Interval
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WeeklyScheduleOverviewTest {
    @Test
    fun noGroupsBlocksEveryDayFromMidnightToMidnight() {
        assertEquals(List(7) { listOf(Interval(0, 1440)) }, overview(emptyList()))
    }

    @Test
    fun normalSlotsIncludeTheConfiguredEndMinuteAndLeaveGapsUnblocked() {
        val week = overview(listOf(ScheduleGroup(setOf(0, 4), listOf(
            TimeSlot(14, 0, 14, 0), TimeSlot(9, 0, 9, 59)
        ))))

        val blocked = listOf(Interval(540, 600), Interval(840, 841))
        assertEquals(listOf(blocked, emptyList(), emptyList(), emptyList(), blocked, emptyList(), emptyList()), week)
    }

    @Test
    fun overnightBlocksTheFollowingDayAndWrapsSundayIntoMonday() {
        val week = overview(listOf(ScheduleGroup(setOf(1, 6), listOf(TimeSlot(22, 0, 7, 0)))))

        val evening = listOf(Interval(1320, 1440))
        val morning = listOf(Interval(0, 421))
        assertEquals(listOf(morning, evening, morning, emptyList(), emptyList(), emptyList(), evening), week)
    }

    @Test
    fun mergesOverlapFromPreviousDayAndAdjacentLocalSlots() {
        val week = overview(listOf(
            ScheduleGroup(setOf(6), listOf(TimeSlot(22, 0, 7, 0))),
            ScheduleGroup(setOf(0), listOf(TimeSlot(6, 30, 7, 59), TimeSlot(8, 0, 8, 29)))
        ))

        assertEquals(listOf(Interval(0, 510)), week[0])
        assertEquals(listOf(Interval(1320, 1440)), week[6])
    }

    @Test
    fun selectedDayWithoutSlotsOrWithFullDaySlotBlocksOnlyThatDay() {
        val week = overview(listOf(
            ScheduleGroup(setOf(2), emptyList()),
            ScheduleGroup(setOf(4), listOf(TimeSlot(0, 0, 23, 59)))
        ))

        val fullDay = listOf(Interval(0, 1440))
        assertEquals(listOf(emptyList(), emptyList(), fullDay, emptyList(), fullDay, emptyList(), emptyList()), week)
    }

    @Test
    fun groupsWithoutSelectedDaysLeaveEveryDayUnblocked() {
        val week = overview(listOf(ScheduleGroup(emptySet(), listOf(TimeSlot(22, 0, 7, 0)))))

        assertEquals(List(7) { emptyList<Interval>() }, week)
    }

    @Test
    fun overlapExcludesTheEditedSlotButIncludesSharedEndMinutes() {
        val slot = TimeSlot(9, 0, 10, 0)
        val groups = listOf(ScheduleGroup(setOf(0), listOf(slot)))

        assertFalse(WeeklyScheduleOverview.slotOverlapsSchedule(groups, 0, 0, slot))
        assertTrue(WeeklyScheduleOverview.slotOverlapsSchedule(groups, 0, null, slot))
        assertTrue(WeeklyScheduleOverview.slotOverlapsSchedule(groups, 0, null, TimeSlot(10, 0, 11, 0)))
        assertFalse(WeeklyScheduleOverview.slotOverlapsSchedule(groups, 0, null, TimeSlot(10, 1, 11, 0)))
    }

    @Test
    fun overlapIncludesOvernightSpillInBothDirectionsAcrossTheWeekBoundary() {
        val sundayNight = TimeSlot(22, 0, 6, 0)
        val mondayMorning = TimeSlot(6, 0, 9, 0)
        val groups = listOf(
            ScheduleGroup(setOf(6), listOf(sundayNight)),
            ScheduleGroup(setOf(0), listOf(mondayMorning))
        )

        assertTrue(WeeklyScheduleOverview.slotOverlapsSchedule(groups, 0, 0, sundayNight))
        assertTrue(WeeklyScheduleOverview.slotOverlapsSchedule(groups, 1, 0, mondayMorning))
    }

    @Test
    fun overlapsAnAllDayBlockButDoesNotTreatTheTargetGroupAsAllDay() {
        val mondayNight = TimeSlot(22, 0, 6, 0)
        val groups = listOf(
            ScheduleGroup(setOf(0), emptyList()),
            ScheduleGroup(setOf(1), emptyList()),
            ScheduleGroup(emptySet(), emptyList())
        )

        assertFalse(WeeklyScheduleOverview.slotOverlapsSchedule(groups, 0, null, TimeSlot(9, 0, 10, 0)))
        assertTrue(WeeklyScheduleOverview.slotOverlapsSchedule(groups, 0, null, mondayNight))
        assertFalse(WeeklyScheduleOverview.slotOverlapsSchedule(groups, 2, null, mondayNight))
    }

    private fun overview(groups: List<ScheduleGroup>) = WeeklyScheduleOverview.blockedIntervalsByDay(groups)
}
