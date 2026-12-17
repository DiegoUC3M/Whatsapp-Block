package com.diegouc3m.whatsappblock

internal object WeeklyScheduleOverview {
    data class Interval(val startMinute: Int, val endMinuteExclusive: Int)

    fun slotOverlapsSchedule(
        groups: List<ScheduleGroup>,
        groupIndex: Int,
        editedSlotIndex: Int?,
        slot: TimeSlot
    ): Boolean {
        val targetGroup = groups.getOrNull(groupIndex) ?: return false
        if (targetGroup.days.isEmpty()) return false
        val otherGroups = groups.mapIndexedNotNull { index, group ->
            if (index != groupIndex) group else {
                val otherSlots = group.slots.filterIndexed { slotIndex, _ -> slotIndex != editedSlotIndex }
                group.copy(slots = otherSlots).takeIf { otherSlots.isNotEmpty() }
            }
        }
        if (otherGroups.isEmpty()) return false

        val proposed = blockedIntervalsByDay(listOf(targetGroup.copy(slots = listOf(slot))))
        val existing = blockedIntervalsByDay(otherGroups)
        return proposed.indices.any { day ->
            proposed[day].any { p ->
                existing[day].any { e ->
                    p.startMinute < e.endMinuteExclusive && e.startMinute < p.endMinuteExclusive
                }
            }
        }
    }

    fun blockedIntervalsByDay(groups: List<ScheduleGroup>): List<List<Interval>> =
        List(ScheduleGroup.DAY_COUNT) { day ->
            buildList {
                var start: Int? = null
                for (minute in ScheduleGroup.candidateMinutes(groups, day)) {
                    if (ScheduleGroup.isActiveAt(groups, day, minute)) {
                        if (start == null) start = minute
                    } else {
                        start?.let { add(Interval(it, minute)) }
                        start = null
                    }
                }
                start?.let { add(Interval(it, ScheduleGroup.MINUTES_PER_DAY)) }
            }
        }
}
