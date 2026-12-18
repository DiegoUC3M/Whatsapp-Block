package com.diegouc3m.whatsappblock

import android.content.Context
import android.content.SharedPreferences
import java.time.ZoneId
import java.util.Calendar

/**
 * Represents a time slot with start and end times in hours and minutes.
 * Serialized as "HH:MM-HH:MM" for storage.
 */
data class TimeSlot(
    val startHour: Int,
    val startMinute: Int,
    val endHour: Int,
    val endMinute: Int
) {
    fun serialize(): String = String.format("%02d:%02d-%02d:%02d", startHour, startMinute, endHour, endMinute)

    internal val startMinutes: Int get() = startHour * 60 + startMinute
    internal val endMinutes: Int get() = endHour * 60 + endMinute
    internal val spansMidnight: Boolean get() = endMinutes < startMinutes
    internal val durationMinutes: Int
        get() = endMinutes - startMinutes + (if (spansMidnight) 24 * 60 else 0) + 1

    internal fun includesOnStartDay(minute: Int): Boolean =
        minute >= startMinutes && (spansMidnight || minute <= endMinutes)

    internal fun includesOnFollowingDay(minute: Int): Boolean =
        spansMidnight && minute <= endMinutes

    companion object {
        fun deserialize(s: String): TimeSlot? {
            val parts = s.split("-")
            if (parts.size != 2) return null
            val start = parts[0].split(":")
            val end = parts[1].split(":")
            if (start.size != 2 || end.size != 2) return null
            return try {
                TimeSlot(start[0].toInt(), start[1].toInt(), end[0].toInt(), end[1].toInt())
            } catch (e: NumberFormatException) {
                null
            }
        }
    }
}

/**
 * A group of weekdays that share the same set of time slots.
 *
 * Days are stored as indices 0..6 where 0 = Monday and 6 = Sunday.
 * A given weekday must belong to at most one group within a contact's schedule.
 */
data class ScheduleGroup(
    val days: Set<Int>,
    val slots: List<TimeSlot>
) {
    fun serialize(): String {
        val daysPart = days.sorted().joinToString(DAY_SEPARATOR) { it.toString() }
        val slotsPart = slots.joinToString(SLOT_SEPARATOR) { it.serialize() }
        return "$daysPart$DAY_SLOT_SEPARATOR$slotsPart"
    }

    internal data class Transition(
        val dayOffset: Int,
        val dayOfWeek: Int,
        val hour: Int,
        val minute: Int
    )

    companion object {
        const val DAY_SEPARATOR = ","
        const val SLOT_SEPARATOR = "|"
        const val DAY_SLOT_SEPARATOR = "#"

        /** Number of weekdays. Index 0 = Monday … 6 = Sunday. */
        const val DAY_COUNT = 7
        internal const val MINUTES_PER_DAY = 24 * 60

        fun deserialize(s: String): ScheduleGroup {
            val parts = s.split(DAY_SLOT_SEPARATOR, limit = 2)
            val daysPart = parts.getOrNull(0).orEmpty()
            val slotsPart = parts.getOrNull(1).orEmpty()

            val days = if (daysPart.isBlank()) {
                emptySet()
            } else {
                daysPart.split(DAY_SEPARATOR)
                    .mapNotNull { it.trim().toIntOrNull() }
                    .filter { it in 0 until DAY_COUNT }
                    .toSet()
            }

            val slots = if (slotsPart.isBlank()) {
                emptyList()
            } else {
                slotsPart.split(SLOT_SEPARATOR).mapNotNull { TimeSlot.deserialize(it) }
            }

            return ScheduleGroup(days, slots)
        }

        internal fun isActiveAt(groups: List<ScheduleGroup>, now: Calendar): Boolean {
            if (groups.isEmpty()) return true
            val today = weekdayIndex(now)
            val minute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
            return isActiveAt(groups, today, minute)
        }

        internal fun nextStateChange(groups: List<ScheduleGroup>, now: Calendar): Transition? {
            if (groups.isEmpty() || groups.all { it.days.isEmpty() }) return null
            val today = weekdayIndex(now)
            val currentMinute = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)
            val activeNow = isActiveAt(groups, today, currentMinute)

            for (dayOffset in 0..DAY_COUNT) {
                val day = (today + dayOffset) % DAY_COUNT
                for (minute in candidateMinutes(groups, day)) {
                    if (dayOffset == 0 && minute <= currentMinute) continue
                    if (dayOffset == DAY_COUNT && minute >= currentMinute) break
                    if (isActiveAt(groups, day, minute) != activeNow) {
                        return Transition(dayOffset, day, minute / 60, minute % 60)
                    }
                }
            }
            return null
        }

        private fun weekdayIndex(now: Calendar): Int =
            (now.get(Calendar.DAY_OF_WEEK) - Calendar.MONDAY + DAY_COUNT) % DAY_COUNT

        internal fun isActiveAt(groups: List<ScheduleGroup>, day: Int, minute: Int): Boolean {
            if (groups.isEmpty()) return true
            val yesterday = (day + DAY_COUNT - 1) % DAY_COUNT

            val todayGroup = groups.firstOrNull { day in it.days }
            if (todayGroup != null &&
                (todayGroup.slots.isEmpty() || todayGroup.slots.any { it.includesOnStartDay(minute) })
            ) return true

            val yesterdayGroup = groups.firstOrNull { yesterday in it.days }
            return yesterdayGroup?.slots?.any { it.includesOnFollowingDay(minute) } == true
        }

        internal fun candidateMinutes(groups: List<ScheduleGroup>, day: Int): List<Int> {
            val minutes = sortedSetOf(0)
            val yesterday = (day + DAY_COUNT - 1) % DAY_COUNT
            groups.firstOrNull { day in it.days }?.slots?.forEach { slot ->
                if (slot.startMinutes in 0 until MINUTES_PER_DAY) {
                    minutes.add(slot.startMinutes)
                }
                if (!slot.spansMidnight && slot.endMinutes + 1 in 0 until MINUTES_PER_DAY) {
                    minutes.add(slot.endMinutes + 1)
                }
            }
            groups.firstOrNull { yesterday in it.days }?.slots?.forEach { slot ->
                if (slot.spansMidnight && slot.endMinutes + 1 in 0 until MINUTES_PER_DAY) {
                    minutes.add(slot.endMinutes + 1)
                }
            }
            return minutes.toList()
        }
    }
}

/**
 * How blocking applies to a contact.
 *  - [SCHEDULE]: the existing behaviour — blocked permanently or within configured schedule groups.
 *  - [QUOTA]: the contact can be chatted with for a limited number of minutes each clock hour;
 *    once the quota is spent, blocking applies until the next hour starts.
 */
enum class BlockMode {
    SCHEDULE,
    QUOTA
}

object BlockedContactsRepository {

    private const val PREFS_NAME = "whatsapp_blocker_prefs"
    private const val KEY_CONTACTS = "blocked_contacts"
    private const val MAX_CONTACT_NAME_LENGTH = 100
    private const val KEY_PENDING_AVATAR_ENROLLMENT_CONTACT = "pending_avatar_enrollment_contact"

    // Per-contact schedule key prefixes
    private const val KEY_PREFIX_SCHEDULE_ENABLED = "contact_schedule_enabled_"
    private const val KEY_PREFIX_SCHEDULE_SLOTS = "contact_schedule_slots_"
    private const val KEY_PREFIX_SCHEDULE_GROUPS = "contact_schedule_groups_"
    private const val KEY_PREFIX_AVATAR_HASHES = "contact_avatar_hashes_"
    private const val KEY_PREFIX_BLOCKING_ENABLED = "contact_blocking_enabled_"
    private const val KEY_PREFIX_BLOCK_MODE = "contact_block_mode_"
    private const val KEY_PREFIX_QUOTA_MINUTES = "contact_quota_minutes_"
    private const val KEY_PREFIX_QUOTA_USED_MS = "contact_quota_used_ms_"
    private const val KEY_PREFIX_QUOTA_HOUR_STAMP = "contact_quota_hour_stamp_"
    private const val KEY_PREFIX_DAILY_USED_MS = "contact_daily_used_ms_"
    private const val KEY_PREFIX_DAILY_DAY_STAMP = "contact_daily_day_stamp_"
    private const val KEY_PREFIX_PAUSED_UNTIL = "contact_paused_until_"

    private val ruleSettingKeyPrefixes = listOf(
        KEY_PREFIX_SCHEDULE_ENABLED,
        KEY_PREFIX_SCHEDULE_SLOTS,
        KEY_PREFIX_SCHEDULE_GROUPS,
        KEY_PREFIX_BLOCKING_ENABLED,
        KEY_PREFIX_BLOCK_MODE,
        KEY_PREFIX_QUOTA_MINUTES
    )

    private val ruleKeyPrefixes = ruleSettingKeyPrefixes + listOf(
        KEY_PREFIX_QUOTA_USED_MS,
        KEY_PREFIX_QUOTA_HOUR_STAMP,
        KEY_PREFIX_DAILY_USED_MS,
        KEY_PREFIX_DAILY_DAY_STAMP,
        KEY_PREFIX_PAUSED_UNTIL
    )

    internal enum class AddResult {
        SUCCESS, EMPTY_NAME, NAME_TOO_LONG, DUPLICATE_NAME
    }

    internal enum class RenameResult {
        SUCCESS, EMPTY_NAME, NAME_TOO_LONG, DUPLICATE_NAME, RULE_NOT_FOUND
    }

    internal enum class DuplicateResult {
        SUCCESS, EMPTY_NAME, NAME_TOO_LONG, DUPLICATE_NAME, RULE_NOT_FOUND
    }

    private const val BLOCK_MODE_SCHEDULE = "schedule"
    private const val BLOCK_MODE_QUOTA = "quota"

    /** Maximum number of allowed minutes per hour for the quota block mode. */
    const val QUOTA_MAX_MINUTES = 50

    private const val GROUP_SEPARATOR = ";"

    // Legacy global schedule keys (for migration)
    private const val KEY_SCHEDULE_ENABLED_LEGACY = "schedule_enabled"
    private const val KEY_SCHEDULE_SLOTS_LEGACY = "schedule_slots"
    private const val KEY_SCHEDULE_SLOTS_ORDERED_LEGACY = "schedule_slots_ordered"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getBlockedContacts(context: Context): Set<String> {
        return prefs(context).getStringSet(KEY_CONTACTS, emptySet()) ?: emptySet()
    }

    fun addContact(context: Context, name: String): Boolean =
        addContactWithResult(context, name) == AddResult.SUCCESS

    internal fun addContactWithResult(context: Context, name: String): AddResult {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return AddResult.EMPTY_NAME
        if (trimmed.length > MAX_CONTACT_NAME_LENGTH) return AddResult.NAME_TOO_LONG
        val current = getBlockedContacts(context)
        if (current.any { it.equals(trimmed, ignoreCase = true) }) return AddResult.DUPLICATE_NAME
        prefs(context).edit().putStringSet(KEY_CONTACTS, current + trimmed).apply()
        return AddResult.SUCCESS
    }

    internal fun renameContact(context: Context, oldName: String, newName: String): RenameResult {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return RenameResult.EMPTY_NAME
        if (trimmed.length > MAX_CONTACT_NAME_LENGTH) return RenameResult.NAME_TOO_LONG
        val contacts = getBlockedContacts(context)
        if (oldName !in contacts) return RenameResult.RULE_NOT_FOUND
        if (trimmed == oldName) return RenameResult.SUCCESS
        if (contacts.any { it != oldName && it.equals(trimmed, ignoreCase = true) }) {
            return RenameResult.DUPLICATE_NAME
        }

        val preferences = prefs(context)
        val values = preferences.all
        val editor = preferences.edit().putStringSet(KEY_CONTACTS, contacts - oldName + trimmed)
        ruleKeyPrefixes.forEach { prefix ->
            val oldKey = prefix + oldName
            editor.writeRuleValue(prefix + trimmed, values[oldKey])
            editor.remove(oldKey)
        }
        val oldAvatarKey = KEY_PREFIX_AVATAR_HASHES + oldName
        editor
            .putStringSet(KEY_PREFIX_AVATAR_HASHES + trimmed, preferences.getStringSet(oldAvatarKey, null))
            .remove(oldAvatarKey)
        if (values[KEY_PENDING_AVATAR_ENROLLMENT_CONTACT] == oldName) {
            editor.putString(KEY_PENDING_AVATAR_ENROLLMENT_CONTACT, trimmed)
        }
        editor.apply()
        return RenameResult.SUCCESS
    }

    internal fun duplicateContact(context: Context, sourceName: String, newName: String): DuplicateResult {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return DuplicateResult.EMPTY_NAME
        if (trimmed.length > MAX_CONTACT_NAME_LENGTH) return DuplicateResult.NAME_TOO_LONG
        val contacts = getBlockedContacts(context)
        if (sourceName !in contacts) return DuplicateResult.RULE_NOT_FOUND
        if (contacts.any { it.equals(trimmed, ignoreCase = true) }) return DuplicateResult.DUPLICATE_NAME

        val preferences = prefs(context)
        val values = preferences.all
        val editor = preferences.edit().putStringSet(KEY_CONTACTS, contacts + trimmed)
        ruleSettingKeyPrefixes.forEach { prefix ->
            editor.writeRuleValue(prefix + trimmed, values[prefix + sourceName])
        }
        editor.apply()
        return DuplicateResult.SUCCESS
    }

    private fun SharedPreferences.Editor.writeRuleValue(key: String, value: Any?) {
        when (value) {
            is Boolean -> putBoolean(key, value)
            is String -> putString(key, value)
            is Int -> putInt(key, value)
            is Long -> putLong(key, value)
            else -> remove(key)
        }
    }

    fun removeContact(context: Context, name: String) {
        val current = getBlockedContacts(context).toMutableSet()
        current.remove(name)
        val editor = prefs(context).edit()
            .putStringSet(KEY_CONTACTS, current)
            .remove(KEY_PREFIX_AVATAR_HASHES + name)
        ruleKeyPrefixes.forEach { editor.remove(it + name) }
        editor.apply()
    }

    /** Erases data from the removed screenshot/avatar feature on upgrade. */
    fun removeLegacyAvatarData(context: Context) {
        val p = prefs(context)
        val keys = p.all.keys.filter {
            it == KEY_PENDING_AVATAR_ENROLLMENT_CONTACT || it.startsWith(KEY_PREFIX_AVATAR_HASHES)
        }
        if (keys.isEmpty()) return
        val editor = p.edit()
        keys.forEach { editor.remove(it) }
        editor.apply()
    }

    /** Deletes all configured names, rules and usage counters on this device. */
    fun clearAll(context: Context) {
        prefs(context).edit().clear().commit()
    }

    // --- Per-Contact Blocking Toggle ---

    /** Returns whether blocking is enabled at all for this contact (default true). */
    fun isContactBlockingEnabled(context: Context, contact: String): Boolean {
        return prefs(context).getBoolean(KEY_PREFIX_BLOCKING_ENABLED + contact, true)
    }

    fun setContactBlockingEnabled(context: Context, contact: String, enabled: Boolean) {
        val editor = prefs(context).edit().putBoolean(KEY_PREFIX_BLOCKING_ENABLED + contact, enabled)
        if (!enabled) editor.remove(KEY_PREFIX_PAUSED_UNTIL + contact)
        editor.apply()
    }

    // --- Per-Contact Timed Pause ---

    fun getContactPausedUntil(context: Context, contact: String): Long? =
        prefs(context).getLong(KEY_PREFIX_PAUSED_UNTIL + contact, 0L).takeIf { it > 0L }

    fun isContactPaused(context: Context, contact: String, now: Long = System.currentTimeMillis()): Boolean =
        getContactPausedUntil(context, contact)?.let { now < it } == true

    fun pauseContactFor(
        context: Context,
        contact: String,
        durationMs: Long,
        now: Long = System.currentTimeMillis()
    ) {
        if (durationMs <= 0L || contact !in getBlockedContacts(context)) return
        prefs(context).edit()
            .putLong(KEY_PREFIX_PAUSED_UNTIL + contact, now + durationMs)
            .apply()
    }

    fun clearContactPause(context: Context, contact: String) {
        prefs(context).edit().remove(KEY_PREFIX_PAUSED_UNTIL + contact).apply()
    }

    internal fun clearExpiredContactPauses(
        context: Context,
        now: Long = System.currentTimeMillis()
    ): Boolean {
        val p = prefs(context)
        val expiredKeys = getBlockedContacts(context).mapNotNull { contact ->
            val until = p.getLong(KEY_PREFIX_PAUSED_UNTIL + contact, 0L)
            if (until in 1..now) KEY_PREFIX_PAUSED_UNTIL + contact else null
        }
        if (expiredKeys.isEmpty()) return false
        val editor = p.edit()
        expiredKeys.forEach { editor.remove(it) }
        editor.apply()
        return true
    }

    internal fun nextContactPauseExpiry(
        context: Context,
        now: Long = System.currentTimeMillis()
    ): Long? = getBlockedContacts(context)
        .filter { isContactBlockingEnabled(context, it) }
        .mapNotNull { getContactPausedUntil(context, it)?.takeIf { until -> until > now } }
        .minOrNull()

    // --- Per-Contact Block Mode ---

    fun getContactBlockMode(context: Context, contact: String): BlockMode {
        return when (prefs(context).getString(KEY_PREFIX_BLOCK_MODE + contact, BLOCK_MODE_SCHEDULE)) {
            BLOCK_MODE_QUOTA -> BlockMode.QUOTA
            else -> BlockMode.SCHEDULE
        }
    }

    fun setContactBlockMode(context: Context, contact: String, mode: BlockMode) {
        val value = if (mode == BlockMode.QUOTA) BLOCK_MODE_QUOTA else BLOCK_MODE_SCHEDULE
        prefs(context).edit().putString(KEY_PREFIX_BLOCK_MODE + contact, value).apply()
    }

    // --- Per-Contact Hourly Quota ---

    /** Allowed chat minutes per clock hour for the quota mode (0..QUOTA_MAX_MINUTES). */
    fun getContactQuotaMinutes(context: Context, contact: String): Int {
        return prefs(context).getInt(KEY_PREFIX_QUOTA_MINUTES + contact, 0)
            .coerceIn(0, QUOTA_MAX_MINUTES)
    }

    fun setContactQuotaMinutes(context: Context, contact: String, minutes: Int) {
        prefs(context).edit()
            .putInt(KEY_PREFIX_QUOTA_MINUTES + contact, minutes.coerceIn(0, QUOTA_MAX_MINUTES))
            .apply()
    }

    /**
     * Milliseconds of chat time already used within the current clock hour.
     * The counter automatically resets to 0 when the clock hour changes
     * (e.g. going from 19:59 to 20:00).
     */
    fun getContactQuotaUsedMs(context: Context, contact: String, atMillis: Long = System.currentTimeMillis()): Long {
        val p = prefs(context)
        val storedStamp = p.getLong(KEY_PREFIX_QUOTA_HOUR_STAMP + contact, -1L)
        if (storedStamp != currentHourStamp(atMillis)) return 0L
        return p.getLong(KEY_PREFIX_QUOTA_USED_MS + contact, 0L).coerceAtLeast(0L)
    }

    /**
     * Adds chat time to the current hour's usage counter (resetting it first if the hour
     * changed) and to the current day's total usage counter (resetting it first if the
     * day changed).
     */
    fun addContactQuotaUsage(
        context: Context,
        contact: String,
        deltaMs: Long,
        atMillis: Long = System.currentTimeMillis()
    ) {
        if (deltaMs <= 0 || contact !in getBlockedContacts(context)) return
        val p = prefs(context)
        val hour = currentHourStamp(atMillis)
        val day = currentDayStamp(atMillis)
        val used = if (p.getLong(KEY_PREFIX_QUOTA_HOUR_STAMP + contact, -1L) == hour) {
            p.getLong(KEY_PREFIX_QUOTA_USED_MS + contact, 0L).coerceAtLeast(0L)
        } else 0L
        val dailyUsed = if (p.getLong(KEY_PREFIX_DAILY_DAY_STAMP + contact, -1L) == day) {
            p.getLong(KEY_PREFIX_DAILY_USED_MS + contact, 0L).coerceAtLeast(0L)
        } else 0L
        p.edit()
            .putLong(KEY_PREFIX_QUOTA_USED_MS + contact, used + deltaMs)
            .putLong(KEY_PREFIX_QUOTA_HOUR_STAMP + contact, hour)
            .putLong(KEY_PREFIX_DAILY_USED_MS + contact, dailyUsed + deltaMs)
            .putLong(KEY_PREFIX_DAILY_DAY_STAMP + contact, day)
            .apply()
    }

    /**
     * Total milliseconds of chat time used today for this contact.
     * The counter automatically resets to 0 when the local calendar day changes.
     */
    fun getContactDailyUsedMs(context: Context, contact: String): Long {
        val p = prefs(context)
        val storedStamp = p.getLong(KEY_PREFIX_DAILY_DAY_STAMP + contact, -1L)
        if (storedStamp != currentDayStamp()) return 0L
        return p.getLong(KEY_PREFIX_DAILY_USED_MS + contact, 0L).coerceAtLeast(0L)
    }

    /** True if the contact's allowed minutes for the current hour have been used up. */
    fun isContactQuotaExceeded(context: Context, contact: String): Boolean {
        val quotaMs = getContactQuotaMinutes(context, contact) * 60_000L
        return getContactQuotaUsedMs(context, contact) >= quotaMs
    }

    internal fun nextQuotaRenewal(atMillis: Long): Long {
        val zone = ZoneId.systemDefault()
        val stamp = currentHourStamp(atMillis)
        var boundary = QuotaClock.nextLocalHourBoundary(atMillis, zone)
        // A backward offset change can repeat the same local hour without resetting its quota.
        while (currentHourStamp(boundary) == stamp) {
            boundary = QuotaClock.nextLocalHourBoundary(boundary, zone)
        }
        return boundary
    }

    /** Identifies the local clock hour, including the day but not its UTC offset. */
    private fun currentHourStamp(atMillis: Long): Long {
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = atMillis }
        return cal.get(java.util.Calendar.YEAR) * 100_000L +
            cal.get(java.util.Calendar.DAY_OF_YEAR) * 100L +
            cal.get(java.util.Calendar.HOUR_OF_DAY)
    }

    /** Identifies the current local calendar day (changes exactly at midnight). */
    private fun currentDayStamp(atMillis: Long = System.currentTimeMillis()): Long {
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = atMillis }
        return cal.get(java.util.Calendar.YEAR) * 1_000L +
            cal.get(java.util.Calendar.DAY_OF_YEAR)
    }

    // --- Per-Contact Schedule ---

    fun isContactScheduleEnabled(context: Context, contact: String): Boolean {
        return prefs(context).getBoolean(KEY_PREFIX_SCHEDULE_ENABLED + contact, false)
    }

    fun setContactScheduleEnabled(context: Context, contact: String, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_PREFIX_SCHEDULE_ENABLED + contact, enabled).apply()
    }

    // --- Per-Contact Schedule Groups ---

    /**
     * Returns the schedule groups configured for the contact.
     * Each group bundles a set of weekdays with a list of time slots.
     */
    fun getContactScheduleGroups(context: Context, contact: String): List<ScheduleGroup> {
        val raw = prefs(context).getString(KEY_PREFIX_SCHEDULE_GROUPS + contact, null)
            ?: return emptyList()
        if (raw.isEmpty()) return emptyList()
        return raw.split(GROUP_SEPARATOR)
            .filter { it.isNotEmpty() }
            .map { ScheduleGroup.deserialize(it) }
    }

    fun setContactScheduleGroups(context: Context, contact: String, groups: List<ScheduleGroup>) {
        val serialized = groups.joinToString(GROUP_SEPARATOR) { it.serialize() }
        prefs(context).edit()
            .putString(KEY_PREFIX_SCHEDULE_GROUPS + contact, serialized)
            .apply()
    }

    internal fun getScheduleCopySources(context: Context, target: String): List<String> =
        getBlockedContacts(context)
            .filter { it != target && getConfiguredSchedule(context, it) != null }
            .sortedBy { it.lowercase() }

    internal fun copyContactSchedule(context: Context, source: String, target: String): Boolean {
        val contacts = getBlockedContacts(context)
        if (source == target || source !in contacts || target !in contacts) return false
        val groups = getConfiguredSchedule(context, source) ?: return false
        val normalized = groups.map { group ->
            group.copy(slots = group.slots.distinctBy { it.startMinutes to it.endMinutes }.sortedBy { it.startMinutes })
        }
        setContactScheduleGroups(context, target, normalized)
        return true
    }

    private fun getConfiguredSchedule(context: Context, contact: String): List<ScheduleGroup>? =
        getContactScheduleGroups(context, contact).takeIf { groups -> groups.any { it.days.isNotEmpty() } }

    /** Adds a new empty schedule group (no days, no slots) for the contact. */
    fun addContactScheduleGroup(context: Context, contact: String) {
        val current = getContactScheduleGroups(context, contact).toMutableList()
        current.add(ScheduleGroup(emptySet(), emptyList()))
        setContactScheduleGroups(context, contact, current)
    }

    /** Removes the schedule group at the given index. */
    fun removeContactScheduleGroup(context: Context, contact: String, groupIndex: Int) {
        val current = getContactScheduleGroups(context, contact).toMutableList()
        if (groupIndex in current.indices) {
            current.removeAt(groupIndex)
            setContactScheduleGroups(context, contact, current)
        }
    }

    /**
     * Toggles a weekday for the group at [groupIndex].
     * Enforces that a weekday belongs to at most one group: enabling a day removes
     * it from every other group first.
     */
    fun setContactScheduleGroupDay(
        context: Context,
        contact: String,
        groupIndex: Int,
        day: Int,
        enabled: Boolean
    ) {
        val current = getContactScheduleGroups(context, contact).toMutableList()
        if (groupIndex !in current.indices || day !in 0 until ScheduleGroup.DAY_COUNT) return

        val updated = current.mapIndexed { index, group ->
            val days = group.days.toMutableSet()
            if (index == groupIndex) {
                if (enabled) days.add(day) else days.remove(day)
            } else if (enabled) {
                // Ensure uniqueness: a day can only live in one group.
                days.remove(day)
            }
            group.copy(days = days)
        }
        setContactScheduleGroups(context, contact, updated)
    }

    fun addAvailableContactScheduleGroupDays(
        context: Context,
        contact: String,
        groupIndex: Int,
        days: IntRange
    ) {
        val groups = getContactScheduleGroups(context, contact).toMutableList()
        val group = groups.getOrNull(groupIndex) ?: return
        val additions = days.filter { day ->
            day in 0 until ScheduleGroup.DAY_COUNT && groups.none { day in it.days }
        }
        if (additions.isEmpty()) return
        groups[groupIndex] = group.copy(days = group.days + additions)
        setContactScheduleGroups(context, contact, groups)
    }

    /** Adds a time slot to the group at [groupIndex]. */
    fun addContactScheduleGroupSlot(context: Context, contact: String, groupIndex: Int, slot: TimeSlot) {
        updateGroupSlots(context, contact, groupIndex) { it.add(slot) }
    }

    internal fun copyContactScheduleGroupSlots(
        context: Context,
        contact: String,
        sourceIndex: Int,
        targetIndex: Int
    ) {
        if (sourceIndex == targetIndex) return
        val groups = getContactScheduleGroups(context, contact).toMutableList()
        val source = groups.getOrNull(sourceIndex) ?: return
        val target = groups.getOrNull(targetIndex) ?: return
        if (source.slots.isEmpty()) return

        val merged = (target.slots + source.slots)
            .distinctBy { it.startMinutes to it.endMinutes }
            .sortedBy { it.startMinutes }
        if (merged == target.slots) return
        groups[targetIndex] = target.copy(slots = merged)
        setContactScheduleGroups(context, contact, groups)
    }

    /** Replaces the slot at [slotIndex] within the group at [groupIndex]. */
    fun updateContactScheduleGroupSlot(
        context: Context,
        contact: String,
        groupIndex: Int,
        slotIndex: Int,
        slot: TimeSlot
    ) {
        updateGroupSlots(context, contact, groupIndex) {
            if (slotIndex in it.indices) it[slotIndex] = slot
        }
    }

    /** Removes the slot at [slotIndex] within the group at [groupIndex]. */
    fun removeContactScheduleGroupSlot(context: Context, contact: String, groupIndex: Int, slotIndex: Int) {
        updateGroupSlots(context, contact, groupIndex) {
            if (slotIndex in it.indices) it.removeAt(slotIndex)
        }
    }

    private inline fun updateGroupSlots(
        context: Context,
        contact: String,
        groupIndex: Int,
        mutate: (MutableList<TimeSlot>) -> Unit
    ) {
        val current = getContactScheduleGroups(context, contact).toMutableList()
        if (groupIndex !in current.indices) return
        val slots = current[groupIndex].slots.toMutableList()
        mutate(slots)
        current[groupIndex] = current[groupIndex].copy(slots = slots)
        setContactScheduleGroups(context, contact, current)
    }

    /**
     * Returns true if blocking should be active right now for the given contact.
     * If schedule is disabled for the contact, always returns true (blocking always active).
     * If schedule is enabled:
     *   - No groups configured = always active.
     *   - A selected weekday with no slots is active all day.
     *   - Slots start on their selected weekdays. Overnight slots remain active
     *     through their end time on the following day.
     */
    fun isWithinScheduleForContact(context: Context, contact: String): Boolean {
        if (!isContactScheduleEnabled(context, contact)) return true
        return ScheduleGroup.isActiveAt(getContactScheduleGroups(context, contact), Calendar.getInstance())
    }

    /** True if the contact's enabled rule would send its open chat back right now. */
    fun isContactBlockedNow(context: Context, contact: String): Boolean {
        if (!isContactBlockingEnabled(context, contact) || isContactPaused(context, contact)) return false
        return when (getContactBlockMode(context, contact)) {
            BlockMode.SCHEDULE -> isWithinScheduleForContact(context, contact)
            BlockMode.QUOTA -> isContactQuotaExceeded(context, contact)
        }
    }

    /**
     * Migrates legacy schedule data to the per-contact group model.
     * Should be called once on app startup. Handles two levels of legacy data:
     *   1. The old global schedule (applied to all contacts).
     *   2. The old per-contact flat slot list (converted to a single all-days group).
     */
    fun migrateGlobalScheduleIfNeeded(context: Context) {
        migrateLegacyGlobalSchedule(context)
        migrateLegacyPerContactSlots(context)
    }

    private fun migrateLegacyGlobalSchedule(context: Context) {
        val p = prefs(context)
        // Check if legacy global schedule exists
        if (!p.contains(KEY_SCHEDULE_ENABLED_LEGACY) &&
            !p.contains(KEY_SCHEDULE_SLOTS_ORDERED_LEGACY) &&
            !p.contains(KEY_SCHEDULE_SLOTS_LEGACY)) {
            return // Nothing to migrate
        }

        val globalEnabled = p.getBoolean(KEY_SCHEDULE_ENABLED_LEGACY, false)
        val globalSlots = getGlobalSlotsLegacy(context)
        val contacts = getBlockedContacts(context)

        val editor = p.edit()
        // Apply global schedule to each contact that doesn't already have per-contact config
        for (contact in contacts) {
            if (!p.contains(KEY_PREFIX_SCHEDULE_ENABLED + contact)) {
                editor.putBoolean(KEY_PREFIX_SCHEDULE_ENABLED + contact, globalEnabled)
                if (globalSlots.isNotEmpty()) {
                    val serialized = globalSlots.joinToString(ScheduleGroup.SLOT_SEPARATOR) { it.serialize() }
                    editor.putString(KEY_PREFIX_SCHEDULE_SLOTS + contact, serialized)
                }
            }
        }
        // Remove legacy keys
        editor.remove(KEY_SCHEDULE_ENABLED_LEGACY)
        editor.remove(KEY_SCHEDULE_SLOTS_LEGACY)
        editor.remove(KEY_SCHEDULE_SLOTS_ORDERED_LEGACY)
        editor.apply()
    }

    private fun migrateLegacyPerContactSlots(context: Context) {
        val p = prefs(context)
        val allDays = (0 until ScheduleGroup.DAY_COUNT).toSet()
        val editor = p.edit()
        var changed = false

        for (contact in getBlockedContacts(context)) {
            val slotsKey = KEY_PREFIX_SCHEDULE_SLOTS + contact
            if (!p.contains(slotsKey)) continue
            // Only migrate if no group config already exists for this contact.
            if (!p.contains(KEY_PREFIX_SCHEDULE_GROUPS + contact)) {
                val slots = getLegacyContactSlots(context, contact)
                if (slots.isNotEmpty()) {
                    val group = ScheduleGroup(allDays, slots)
                    editor.putString(KEY_PREFIX_SCHEDULE_GROUPS + contact, group.serialize())
                }
            }
            editor.remove(slotsKey)
            changed = true
        }

        if (changed) editor.apply()
    }

    private fun getLegacyContactSlots(context: Context, contact: String): List<TimeSlot> {
        val raw = prefs(context).getString(KEY_PREFIX_SCHEDULE_SLOTS + contact, null)
            ?: return emptyList()
        if (raw.isEmpty()) return emptyList()
        return raw.split(ScheduleGroup.SLOT_SEPARATOR).mapNotNull { TimeSlot.deserialize(it) }
    }

    private fun getGlobalSlotsLegacy(context: Context): List<TimeSlot> {
        val p = prefs(context)
        val ordered = p.getString(KEY_SCHEDULE_SLOTS_ORDERED_LEGACY, null)
        if (ordered != null) {
            if (ordered.isEmpty()) return emptyList()
            return ordered.split(ScheduleGroup.SLOT_SEPARATOR).mapNotNull { TimeSlot.deserialize(it) }
        }
        val raw = p.getStringSet(KEY_SCHEDULE_SLOTS_LEGACY, emptySet()) ?: emptySet()
        return raw.mapNotNull { TimeSlot.deserialize(it) }
    }

    fun registerListener(context: Context, listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs(context).registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterListener(context: Context, listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs(context).unregisterOnSharedPreferenceChangeListener(listener)
    }
}
