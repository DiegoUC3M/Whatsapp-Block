package com.diegouc3m.whatsappblock

import androidx.annotation.StringRes

enum class SchedulePreset(
    @StringRes val nameRes: Int,
    @StringRes val descriptionRes: Int,
    private val days: Set<Int>,
    private val slots: List<TimeSlot>
) {
    WORK_HOURS(
        R.string.schedule_preset_work_hours_name,
        R.string.schedule_preset_work_hours_description,
        setOf(0, 1, 2, 3, 4),
        listOf(TimeSlot(9, 0, 18, 0))
    ),
    NIGHT_REST(
        R.string.schedule_preset_night_rest_name,
        R.string.schedule_preset_night_rest_description,
        setOf(0, 1, 2, 3, 4, 5, 6),
        listOf(TimeSlot(22, 0, 7, 0))
    ),
    STUDY_MORNINGS(
        R.string.schedule_preset_study_mornings_name,
        R.string.schedule_preset_study_mornings_description,
        setOf(0, 1, 2, 3, 4),
        listOf(TimeSlot(8, 0, 14, 0))
    ),
    WEEKDAYS_ALL_DAY(
        R.string.schedule_preset_weekdays_all_day_name,
        R.string.schedule_preset_weekdays_all_day_description,
        setOf(0, 1, 2, 3, 4),
        emptyList()
    );

    fun toScheduleGroups(): List<ScheduleGroup> = listOf(ScheduleGroup(days, slots))
}
