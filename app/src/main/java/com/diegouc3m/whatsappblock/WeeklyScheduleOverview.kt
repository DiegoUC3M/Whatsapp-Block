package com.diegouc3m.whatsappblock

internal object WeeklyScheduleOverview {
    data class Interval(val startMinute: Int, val endMinuteExclusive: Int)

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
