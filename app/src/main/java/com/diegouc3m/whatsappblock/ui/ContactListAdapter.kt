package com.diegouc3m.whatsappblock.ui

import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.SeekBar
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.core.widget.doOnTextChanged
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.diegouc3m.whatsappblock.R
import com.diegouc3m.whatsappblock.BlockedContactsRepository
import com.diegouc3m.whatsappblock.BlockMode
import com.diegouc3m.whatsappblock.ConsentStore
import com.diegouc3m.whatsappblock.ScheduleGroup
import com.diegouc3m.whatsappblock.SchedulePreset
import com.diegouc3m.whatsappblock.TimeSlot
import com.diegouc3m.whatsappblock.WeeklyScheduleOverview
import com.diegouc3m.whatsappblock.databinding.DialogEditQuotaBinding
import com.diegouc3m.whatsappblock.databinding.DialogEditScheduleSlotBinding
import com.diegouc3m.whatsappblock.databinding.ItemContactBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import java.util.Calendar
import java.util.Date
import java.util.concurrent.TimeUnit

class ContactListAdapter(
    private val onDelete: (String) -> Unit,
    private val onRename: (String) -> Unit,
    private val onDuplicate: (String) -> Unit,
    private val expandedContacts: MutableSet<String>,
    private val onBlockingEnabledChanged: () -> Unit,
    private val onRuleStateChanged: () -> Unit,
    private val onSummaryTick: () -> Unit
) : ListAdapter<ContactListAdapter.ContactItem, ContactListAdapter.ViewHolder>(ContactDiffCallback()) {

    private companion object {
        /** How often the expanded usage counters refresh from stored usage. */
        const val USAGE_TICK_MS = 1_000L

        /** How often visible rule summaries recheck whether each chat is blocked now. */
        const val SUMMARY_TICK_MS = 15_000L
    }

    data class ContactItem(val name: String)

    private val visibleHolders = mutableSetOf<ViewHolder>()
    private var usageUpdatesActive = true
    private val summaryHandler = Handler(Looper.getMainLooper())
    private val summaryTicker = object : Runnable {
        override fun run() {
            onSummaryTick()
            refreshRuleSummaries()
            summaryHandler.postDelayed(this, SUMMARY_TICK_MS)
        }
    }

    fun pauseUsageUpdates() {
        usageUpdatesActive = false
        summaryHandler.removeCallbacks(summaryTicker)
        visibleHolders.forEach { it.stopUsageTicker() }
    }

    fun resumeUsageUpdates() {
        usageUpdatesActive = true
        refreshRuleSummaries()
        summaryHandler.removeCallbacks(summaryTicker)
        summaryHandler.postDelayed(summaryTicker, SUMMARY_TICK_MS)
        visibleHolders.forEach { it.resumeUsageTicker() }
    }

    fun refreshRuleSummaries() {
        visibleHolders.forEach { it.refreshBoundRuleSummary() }
    }

    fun submitSortedList(list: List<ContactItem>) {
        submitList(list.sortedBy { it.name.lowercase() })
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemContactBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    override fun onViewRecycled(holder: ViewHolder) {
        visibleHolders.remove(holder)
        holder.stopUsageTicker()
        super.onViewRecycled(holder)
    }

    override fun onViewAttachedToWindow(holder: ViewHolder) {
        super.onViewAttachedToWindow(holder)
        visibleHolders.add(holder)
        holder.resumeUsageTicker()
    }

    override fun onViewDetachedFromWindow(holder: ViewHolder) {
        visibleHolders.remove(holder)
        holder.stopUsageTicker()
        super.onViewDetachedFromWindow(holder)
    }

    inner class ViewHolder(private val binding: ItemContactBinding) :
        RecyclerView.ViewHolder(binding.root) {

        private var groupAdapter: ScheduleGroupAdapter? = null
        private var usageTicker: Runnable? = null
        private var boundContact: String? = null

        fun bind(item: ContactItem) {
            val context = binding.root.context
            val name = item.name
            boundContact = name
            binding.tvContactName.text = name
            binding.btnRename.setOnClickListener { onRename(name) }
            binding.btnDelete.setOnClickListener { onDelete(name) }

            // Expand/collapse
            val isExpanded = name in expandedContacts
            binding.layoutContactSchedule.visibility = if (isExpanded) View.VISIBLE else View.GONE

            binding.btnExpandSchedule.setOnClickListener {
                if (name in expandedContacts) {
                    expandedContacts.remove(name)
                } else {
                    expandedContacts.add(name)
                }
                val pos = bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    notifyItemChanged(pos)
                }
            }

            if (!isExpanded) {
                refreshRuleSummary(name)
                stopUsageTicker()
                return
            }

            binding.btnDuplicateRule.setOnClickListener { onDuplicate(name) }

            // Blocking on/off toggle
            val blockingEnabled = BlockedContactsRepository.isContactBlockingEnabled(context, name)
            binding.switchContactBlockingEnabled.setOnCheckedChangeListener(null)
            binding.switchContactBlockingEnabled.isChecked = blockingEnabled
            binding.switchContactBlockingEnabled.setOnCheckedChangeListener { _, isChecked ->
                BlockedContactsRepository.setContactBlockingEnabled(context, name, isChecked)
                updateContactPauseControls(name)
                refreshRuleSummary(name)
                onBlockingEnabledChanged()
            }

            // Per-contact temporary pause controls
            binding.btnPauseContact.setOnClickListener { showContactTimedPauseOptions(name) }
            binding.btnResumeContact.setOnClickListener {
                BlockedContactsRepository.clearContactPause(context, name)
                updateContactPauseControls(name)
                refreshRuleSummary(name)
                onRuleStateChanged()
            }
            updateContactPauseControls(name)

            // Block mode selection
            val blockMode = BlockedContactsRepository.getContactBlockMode(context, name)
            binding.rgBlockMode.setOnCheckedChangeListener(null)
            binding.rbModeSchedule.isChecked = blockMode == BlockMode.SCHEDULE
            binding.rbModeQuota.isChecked = blockMode == BlockMode.QUOTA
            applyModeVisibility(blockMode)
            binding.rgBlockMode.setOnCheckedChangeListener { _, checkedId ->
                val mode = if (checkedId == R.id.rbModeQuota) BlockMode.QUOTA else BlockMode.SCHEDULE
                BlockedContactsRepository.setContactBlockMode(context, name, mode)
                applyModeVisibility(mode)
                refreshRuleSummary(name)
                onRuleStateChanged()
            }

            // Hourly quota controls
            val quotaMinutes = BlockedContactsRepository.getContactQuotaMinutes(context, name)
            binding.seekQuotaMinutes.setOnSeekBarChangeListener(null)
            binding.seekQuotaMinutes.max = BlockedContactsRepository.QUOTA_MAX_MINUTES
            binding.seekQuotaMinutes.progress = quotaMinutes
            binding.tvQuotaMinutes.text = context.getString(R.string.quota_minutes_label, quotaMinutes)
            binding.btnEditQuota.setOnClickListener { showQuotaEditor(name) }
            updateUsageCounters(name)
            startUsageTicker(name)
            binding.seekQuotaMinutes.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    binding.tvQuotaMinutes.text = context.getString(R.string.quota_minutes_label, progress)
                    if (fromUser) {
                        BlockedContactsRepository.setContactQuotaMinutes(context, name, progress)
                        updateUsageCounters(name)
                        refreshRuleSummary(name)
                    }
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    onRuleStateChanged()
                }
            })

            // Schedule switch
            val scheduleEnabled = BlockedContactsRepository.isContactScheduleEnabled(context, name)
            binding.switchContactSchedule.setOnCheckedChangeListener(null)
            binding.switchContactSchedule.isChecked = scheduleEnabled
            binding.layoutContactSlots.visibility = if (scheduleEnabled) View.VISIBLE else View.GONE

            binding.switchContactSchedule.setOnCheckedChangeListener { _, isChecked ->
                BlockedContactsRepository.setContactScheduleEnabled(context, name, isChecked)
                binding.layoutContactSlots.visibility = if (isChecked) View.VISIBLE else View.GONE
                refreshRuleSummary(name)
                onRuleStateChanged()
            }

            // Schedule groups RecyclerView
            if (binding.rvContactGroups.layoutManager == null) {
                binding.rvContactGroups.layoutManager = LinearLayoutManager(context)
            }
            val adapter = ScheduleGroupAdapter(
                onToggleDay = { groupIndex, day, enabled ->
                    BlockedContactsRepository.setContactScheduleGroupDay(context, name, groupIndex, day, enabled)
                    refreshGroups(name)
                },
                onAddDays = { groupIndex, days ->
                    BlockedContactsRepository.addAvailableContactScheduleGroupDays(context, name, groupIndex, days)
                    refreshGroups(name)
                },
                onMoveDay = { groupIndex -> showMoveDayPicker(name, groupIndex) },
                onAddSlot = { groupIndex ->
                    showScheduleSlotPicker(name, groupIndex, null, R.string.btn_add_slot, TimeSlot(0, 0, 23, 59)) { slot ->
                        BlockedContactsRepository.addContactScheduleGroupSlot(context, name, groupIndex, slot)
                        refreshGroups(name)
                    }
                },
                onCopySlots = { groupIndex -> showCopySlotsPicker(name, groupIndex) },
                onEditSlot = { groupIndex, slotIndex, slot ->
                    showScheduleSlotPicker(name, groupIndex, slotIndex, R.string.edit_slot_title, slot) { updatedSlot ->
                        BlockedContactsRepository.updateContactScheduleGroupSlot(
                            context, name, groupIndex, slotIndex, updatedSlot
                        )
                        refreshGroups(name)
                    }
                },
                onDeleteSlot = { groupIndex, slotIndex -> deleteScheduleSlot(name, groupIndex, slotIndex) },
                onDeleteGroup = { groupIndex -> deleteScheduleGroup(name, groupIndex) }
            )
            groupAdapter = adapter
            binding.rvContactGroups.adapter = adapter
            refreshGroups(name, notifyList = false)

            binding.btnAddContactGroup.setOnClickListener {
                BlockedContactsRepository.addContactScheduleGroup(context, name)
                refreshGroups(name)
            }
            binding.btnSchedulePresets.setOnClickListener { showSchedulePresetsPicker(name) }
            binding.btnCopyContactSchedule.setOnClickListener { showCopyContactSchedulePicker(name) }
            binding.btnWeeklySchedule.setOnClickListener { showWeeklySchedule(name) }
        }

        private fun showQuotaEditor(contact: String) {
            val context = binding.root.context
            val repository = BlockedContactsRepository
            val builder = MaterialAlertDialogBuilder(context)
            val editor = DialogEditQuotaBinding.inflate(LayoutInflater.from(builder.context))
            val input = editor.etQuotaMinutes
            input.setText(repository.getContactQuotaMinutes(context, contact).toString())
            input.doOnTextChanged { _, _, _, _ -> editor.root.error = null }
            val dialog = builder
                .setTitle(R.string.edit_quota_title)
                .setView(editor.root)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.btn_save_rule_name, null)
                .show()
            val save = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            save.setOnClickListener {
                val minutes = input.text?.toString()?.toIntOrNull()
                if (minutes == null || minutes !in 0..BlockedContactsRepository.QUOTA_MAX_MINUTES) {
                    editor.root.error = context.getString(
                        R.string.error_quota_range, BlockedContactsRepository.QUOTA_MAX_MINUTES
                    )
                    return@setOnClickListener
                }
                repository.setContactQuotaMinutes(context, contact, minutes)
                if (boundContact == contact) {
                    binding.seekQuotaMinutes.progress = minutes
                    updateUsageCounters(contact)
                    refreshRuleSummary(contact)
                }
                onRuleStateChanged()
                dialog.dismiss()
            }
            input.setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_DONE) { save.performClick(); true } else false
            }
        }

        private fun showScheduleSlotPicker(
            contact: String,
            groupIndex: Int,
            slotIndex: Int?,
            @StringRes title: Int,
            slot: TimeSlot,
            onSave: (TimeSlot) -> Unit
        ) {
            val context = binding.root.context
            val groups = BlockedContactsRepository.getContactScheduleGroups(context, contact)
            val dialog = MaterialAlertDialogBuilder(context)
            val editor = DialogEditScheduleSlotBinding.inflate(LayoutInflater.from(dialog.context))
            val start = editor.slotStartTime
            val end = editor.slotEndTime
            start.hour = slot.startHour
            start.minute = slot.startMinute
            end.hour = slot.endHour
            end.minute = slot.endMinute

            fun selectedSlot() = TimeSlot(start.hour, start.minute, end.hour, end.minute)
            fun updatePreview() {
                val selected = selectedSlot()
                val duration = selected.durationMinutes
                editor.tvSlotDuration.text = when {
                    duration < 60 -> context.getString(R.string.slot_duration_minutes, duration)
                    duration % 60 == 0 -> context.getString(R.string.slot_duration_hours, duration / 60)
                    else -> context.getString(R.string.slot_duration_hours_minutes, duration / 60, duration % 60)
                }
                editor.tvSlotOverlap.visibility =
                    if (WeeklyScheduleOverview.slotOverlapsSchedule(groups, groupIndex, slotIndex, selected)) {
                        View.VISIBLE
                    } else {
                        View.GONE
                    }
            }
            start.setOnTimeChangedListener(::updatePreview)
            end.setOnTimeChangedListener(::updatePreview)
            updatePreview()

            dialog.setTitle(title)
                .setView(editor.root)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save_slot) { _, _ ->
                    editor.root.findFocus()?.clearFocus()
                    onSave(selectedSlot())
                }
                .show()
        }

        private fun showMoveDayPicker(contact: String, groupIndex: Int) {
            val context = binding.root.context
            val repository = BlockedContactsRepository
            val groups = repository.getContactScheduleGroups(context, contact)
            val destination = groups.getOrNull(groupIndex) ?: return
            val days = groups.filterIndexed { index, _ -> index != groupIndex }
                .flatMap { it.days }.toSortedSet().toList()
            if (days.isEmpty()) return
            val dayNames = context.resources.getStringArray(R.array.schedule_day_names)

            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.move_schedule_day)
                .setItems(days.map { dayNames[it] }.toTypedArray()) { _, position ->
                    val day = days[position]
                    val message = if (destination.slots.isEmpty()) {
                        R.string.move_schedule_day_all_day_message
                    } else {
                        R.string.move_schedule_day_message
                    }
                    MaterialAlertDialogBuilder(context)
                        .setTitle(R.string.move_schedule_day_confirm_title)
                        .setMessage(context.getString(message, dayNames[day]))
                        .setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(R.string.move_schedule_day_confirm) { _, _ ->
                            repository.setContactScheduleGroupDay(context, contact, groupIndex, day, true)
                            refreshGroups(contact)
                        }
                        .show()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        private fun showCopySlotsPicker(contact: String, targetIndex: Int) {
            val context = binding.root.context
            val repository = BlockedContactsRepository
            val groups = repository.getContactScheduleGroups(context, contact)
            if (targetIndex !in groups.indices) return
            val sources = groups.withIndex().filter { (index, group) ->
                index != targetIndex && group.slots.isNotEmpty()
            }
            if (sources.isEmpty()) return

            val dayNames = context.resources.getStringArray(R.array.schedule_day_names)
            val labels = sources.map { (_, group) ->
                val days = if (group.days.isEmpty()) {
                    context.getString(R.string.copy_slots_no_days)
                } else {
                    group.days.sorted().joinToString { dayNames[it] }
                }
                val slots = group.slots.sortedBy { it.startMinutes }.joinToString { it.formatRange(context) }
                context.getString(R.string.copy_slots_source, days, slots)
            }
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.copy_slots_title)
                .setItems(labels.toTypedArray()) { _, position ->
                    repository.copyContactScheduleGroupSlots(context, contact, sources[position].index, targetIndex)
                    refreshGroups(contact)
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        private fun showSchedulePresetsPicker(contact: String) {
            val context = binding.root.context
            val repository = BlockedContactsRepository
            val presets = SchedulePreset.entries
            val labels = presets.map { preset ->
                context.getString(
                    R.string.schedule_preset_option,
                    context.getString(preset.nameRes),
                    context.getString(preset.descriptionRes)
                )
            }
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.schedule_presets_title)
                .setItems(labels.toTypedArray()) { _, position ->
                    val preset = presets[position]
                    val applyPreset = {
                        repository.setContactScheduleGroups(context, contact, preset.toScheduleGroups())
                        refreshGroups(contact)
                    }
                    if (repository.getContactScheduleGroups(context, contact).isEmpty()) {
                        applyPreset()
                    } else {
                        MaterialAlertDialogBuilder(context)
                            .setTitle(R.string.replace_schedule_title)
                            .setMessage(context.getString(
                                R.string.replace_schedule_message,
                                context.getString(preset.nameRes)
                            ))
                            .setNegativeButton(R.string.cancel, null)
                            .setPositiveButton(R.string.btn_replace_schedule) { _, _ -> applyPreset() }
                            .show()
                    }
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        private fun showCopyContactSchedulePicker(contact: String) {
            val context = binding.root.context
            val repository = BlockedContactsRepository
            val sources = repository.getScheduleCopySources(context, contact)
            val snackbarAnchor = binding.root.rootView.findViewById<View>(android.R.id.content) ?: binding.root
            if (sources.isEmpty()) {
                Snackbar.make(snackbarAnchor, R.string.copy_contact_schedule_no_sources, Snackbar.LENGTH_LONG).show()
                return
            }
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.btn_copy_contact_schedule)
                .setItems(sources.toTypedArray()) { _, position ->
                    val source = sources[position]
                    val copySchedule = {
                        val message = if (repository.copyContactSchedule(context, source, contact)) {
                            refreshGroups(contact)
                            R.string.copy_contact_schedule_success
                        } else {
                            R.string.copy_contact_schedule_error
                        }
                        Snackbar.make(snackbarAnchor, message, Snackbar.LENGTH_LONG).show()
                    }
                    if (repository.getContactScheduleGroups(context, contact).isEmpty()) {
                        copySchedule()
                    } else {
                        MaterialAlertDialogBuilder(context)
                            .setTitle(R.string.replace_schedule_title)
                            .setMessage(context.getString(R.string.copy_contact_schedule_replace, source))
                            .setNegativeButton(R.string.cancel, null)
                            .setPositiveButton(R.string.btn_replace_schedule) { _, _ -> copySchedule() }
                            .show()
                    }
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        private fun showWeeklySchedule(contact: String) {
            val context = binding.root.context
            val dayNames = context.resources.getStringArray(R.array.schedule_day_names)
            val groups = BlockedContactsRepository.getContactScheduleGroups(context, contact)
            fun formatTime(minute: Int): String =
                context.getString(R.string.weekly_schedule_time, minute / 60, minute % 60)

            val summary = WeeklyScheduleOverview.blockedIntervalsByDay(groups).mapIndexed { day, intervals ->
                val times = if (intervals.isEmpty()) {
                    context.getString(R.string.weekly_schedule_unblocked)
                } else {
                    intervals.joinToString { interval ->
                        context.getString(
                            R.string.weekly_schedule_interval,
                            formatTime(interval.startMinute),
                            formatTime(interval.endMinuteExclusive)
                        )
                    }
                }
                context.getString(R.string.weekly_schedule_day, dayNames[day], times)
            }.joinToString("\n")
            val message = if (BlockedContactsRepository.isContactBlockingEnabled(context, contact)) {
                summary
            } else {
                context.getString(R.string.weekly_schedule_rule_disabled) + "\n\n" + summary
            }

            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.weekly_schedule_title)
                .setMessage(message)
                .setPositiveButton(R.string.weekly_schedule_close, null)
                .show()
        }

        private fun deleteScheduleSlot(contact: String, groupIndex: Int, slotIndex: Int) {
            val context = binding.root.context
            val group = BlockedContactsRepository.getContactScheduleGroups(context, contact)
                .getOrNull(groupIndex) ?: return
            val delete = {
                BlockedContactsRepository.removeContactScheduleGroupSlot(context, contact, groupIndex, slotIndex)
                refreshGroups(contact)
            }
            if (group.slots.size == 1 && group.days.isNotEmpty()) {
                confirmScheduleDeletion(R.string.delete_slot_title, R.string.delete_last_slot_message,
                    R.string.delete_slot, delete)
            } else {
                delete()
            }
        }

        private fun deleteScheduleGroup(contact: String, groupIndex: Int) {
            val context = binding.root.context
            val groups = BlockedContactsRepository.getContactScheduleGroups(context, contact)
            val delete = {
                BlockedContactsRepository.removeContactScheduleGroup(context, contact, groupIndex)
                refreshGroups(contact)
            }
            if (groups.size == 1) {
                confirmScheduleDeletion(R.string.delete_group_title, R.string.delete_last_group_message,
                    R.string.delete_group, delete)
            } else {
                delete()
            }
        }

        private fun confirmScheduleDeletion(
            @StringRes title: Int,
            @StringRes message: Int,
            @StringRes positiveLabel: Int,
            delete: () -> Unit
        ) {
            MaterialAlertDialogBuilder(binding.root.context)
                .setTitle(title)
                .setMessage(message)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(positiveLabel) { _, _ -> delete() }
                .show()
        }

        private fun showContactTimedPauseOptions(contact: String) {
            val context = binding.root.context
            val options = arrayOf(
                context.getString(R.string.pause_15_minutes),
                context.getString(R.string.pause_1_hour)
            )
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.pause_contact_temporarily)
                .setItems(options) { _, choice ->
                    val durationMs = TimeUnit.MINUTES.toMillis(if (choice == 0) 15 else 60)
                    BlockedContactsRepository.pauseContactFor(context, contact, durationMs)
                    if (boundContact == contact) {
                        updateContactPauseControls(contact)
                        refreshRuleSummary(contact)
                    }
                    onRuleStateChanged()
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }

        private fun updateContactPauseControls(contact: String): Boolean {
            val context = binding.root.context
            val wasPausedVisible = binding.tvContactPausedUntil.isVisible
            val blockingEnabled = BlockedContactsRepository.isContactBlockingEnabled(context, contact)
            val now = System.currentTimeMillis()
            val pausedUntil = BlockedContactsRepository.getContactPausedUntil(context, contact)
                ?.takeIf { blockingEnabled && it > now }
            binding.btnPauseContact.isVisible = blockingEnabled && pausedUntil == null
            binding.tvContactPausedUntil.isVisible = pausedUntil != null
            binding.btnResumeContact.isVisible = pausedUntil != null
            if (pausedUntil != null) {
                val endTime = DateFormat.getTimeFormat(context).format(Date(pausedUntil))
                binding.tvContactPausedUntil.text = context.getString(R.string.contact_pause_until, endTime)
            }
            return wasPausedVisible != (pausedUntil != null)
        }

        private fun applyModeVisibility(mode: BlockMode) {
            binding.layoutModeSchedule.visibility = if (mode == BlockMode.SCHEDULE) View.VISIBLE else View.GONE
            binding.layoutContactQuota.visibility = if (mode == BlockMode.QUOTA) View.VISIBLE else View.GONE
        }

        fun refreshBoundRuleSummary() {
            boundContact?.let { contact ->
                if (contact in expandedContacts) {
                    updateContactPauseControls(contact)
                }
                refreshRuleSummary(contact)
            }
        }

        private fun refreshRuleSummary(contact: String, scheduleGroups: List<ScheduleGroup>? = null) {
            val context = binding.root.context
            val repository = BlockedContactsRepository
            if (!repository.isContactBlockingEnabled(context, contact)) {
                binding.tvRuleSummary.setText(R.string.rule_summary_disabled)
                binding.tvCollapsedQuotaRemaining.isVisible = false
                return
            }
            val blockMode = repository.getContactBlockMode(context, contact)
            val now = System.currentTimeMillis()
            val globalPaused = ConsentStore.hasConsent(context) && ConsentStore.isPaused(context, now)
            val contactPausedUntil = repository.getContactPausedUntil(context, contact)?.takeIf { it > now }
            val paused = globalPaused || contactPausedUntil != null
            val quotaMinutes = if (blockMode == BlockMode.QUOTA) {
                repository.getContactQuotaMinutes(context, contact)
            } else {
                null
            }
            val quotaRemainingMs = if (!paused && quotaMinutes != null) {
                quotaMinutes * 60_000L - repository.getContactQuotaUsedMs(context, contact)
            } else {
                null
            }
            val remainingLabel = when {
                quotaRemainingMs == null || quotaMinutes == 0 || contact in expandedContacts -> null
                quotaRemainingMs <= 0 -> context.getString(R.string.quota_exhausted_this_hour)
                else -> formatQuotaRemaining(quotaRemainingMs)
            }
            binding.tvCollapsedQuotaRemaining.isVisible = remainingLabel != null
            binding.tvCollapsedQuotaRemaining.text = remainingLabel
            val scheduleEnabled = blockMode == BlockMode.SCHEDULE && repository.isContactScheduleEnabled(context, contact)
            val groups = if (scheduleEnabled) {
                scheduleGroups ?: repository.getContactScheduleGroups(context, contact)
            } else {
                emptyList()
            }
            val state = when {
                globalPaused ->
                    context.getString(R.string.rule_state_paused)
                contactPausedUntil != null -> {
                    val endTime = DateFormat.getTimeFormat(context).format(Date(contactPausedUntil))
                    context.getString(R.string.rule_state_contact_paused_until, endTime)
                }
                scheduleEnabled -> formatScheduleState(groups, Calendar.getInstance())
                quotaRemainingMs == null || quotaRemainingMs <= 0 ->
                    context.getString(R.string.rule_state_blocked_now)
                else -> context.getString(R.string.rule_state_allowed_now)
            }
            val rule = when {
                quotaMinutes != null ->
                    context.getString(R.string.quota_minutes_label, quotaMinutes)
                !scheduleEnabled ->
                    context.getString(R.string.rule_summary_permanent)
                else -> {
                    val summary = when {
                        groups.isEmpty() -> R.string.rule_summary_permanent
                        groups.all { it.days.isEmpty() } -> R.string.rule_summary_schedule_no_days
                        else -> R.string.rule_summary_scheduled
                    }
                    context.getString(summary)
                }
            }
            binding.tvRuleSummary.text = context.getString(R.string.rule_summary_with_state, rule, state)
        }

        private fun formatScheduleState(groups: List<ScheduleGroup>, now: Calendar): String {
            val context = binding.root.context
            val blocked = ScheduleGroup.isActiveAt(groups, now)
            val transition = ScheduleGroup.nextStateChange(groups, now)
                ?: return context.getString(
                    if (blocked) R.string.rule_state_blocked_now else R.string.rule_state_allowed_now
                )
            val time = DateFormat.getTimeFormat(context).format(
                Calendar.getInstance().apply {
                    set(2026, Calendar.JANUARY, 1, transition.hour, transition.minute, 0)
                    set(Calendar.MILLISECOND, 0)
                }.time
            )
            return when (transition.dayOffset) {
                0 -> context.getString(
                    if (blocked) R.string.rule_state_blocked_until_today
                    else R.string.rule_state_allowed_until_today,
                    time
                )
                1 -> context.getString(
                    if (blocked) R.string.rule_state_blocked_until_tomorrow
                    else R.string.rule_state_allowed_until_tomorrow,
                    time
                )
                else -> {
                    val dayName = context.resources.getStringArray(R.array.schedule_day_names)[transition.dayOfWeek]
                    context.getString(
                        if (blocked) R.string.rule_state_blocked_until_day
                        else R.string.rule_state_allowed_until_day,
                        dayName,
                        time
                    )
                }
            }
        }

        private fun updateUsageCounters(contact: String) {
            val context = binding.root.context
            val repository = BlockedContactsRepository
            val now = System.currentTimeMillis()
            val usedMs = repository.getContactQuotaUsedMs(context, contact, now)
            binding.tvQuotaUsed.text = context.getString(
                R.string.quota_used_label,
                (usedMs / 60_000L).toInt(),
                ((usedMs / 1_000L) % 60L).toInt()
            )
            val quotaMs = repository.getContactQuotaMinutes(context, contact) * 60_000L
            binding.tvQuotaRemaining.text = formatQuotaRemaining(quotaMs - usedMs)
            val exhausted = quotaMs > 0L && usedMs >= quotaMs
            binding.tvQuotaRenewal.isVisible = exhausted
            if (exhausted) {
                val renewal = DateFormat.getTimeFormat(context).format(Date(repository.nextQuotaRenewal(now)))
                binding.tvQuotaRenewal.text = context.getString(R.string.quota_renewal_label, renewal)
            }
            val dailyMs = repository.getContactDailyUsedMs(context, contact)
            binding.tvDailyUsed.text = context.getString(
                R.string.daily_used_label,
                (dailyMs / 60_000L).toInt(),
                ((dailyMs / 1_000L) % 60L).toInt()
            )
        }

        private fun formatQuotaRemaining(remainingMs: Long): String {
            val remainingSeconds = (remainingMs.coerceAtLeast(0L) + 999L) / 1_000L
            return binding.root.context.getString(
                R.string.quota_remaining_label,
                (remainingSeconds / 60L).toInt(),
                (remainingSeconds % 60L).toInt()
            )
        }

        /** Starts a once-per-second refresh of the usage counters while the item is expanded. */
        private fun startUsageTicker(contact: String) {
            stopUsageTicker()
            if (!usageUpdatesActive) return
            val runnable = object : Runnable {
                override fun run() {
                    updateUsageCounters(contact)
                    if (updateContactPauseControls(contact)) {
                        refreshRuleSummary(contact)
                        onRuleStateChanged()
                    }
                    binding.root.postDelayed(this, USAGE_TICK_MS)
                }
            }
            usageTicker = runnable
            binding.root.postDelayed(runnable, USAGE_TICK_MS)
        }

        fun stopUsageTicker() {
            usageTicker?.let { binding.root.removeCallbacks(it) }
            usageTicker = null
        }

        fun resumeUsageTicker() {
            boundContact?.takeIf { it in expandedContacts }?.let { startUsageTicker(it) }
        }

        private fun refreshGroups(contact: String, notifyList: Boolean = true) {
            if (boundContact != contact) return
            val context = binding.root.context
            val groups = BlockedContactsRepository.getContactScheduleGroups(context, contact)
            groupAdapter?.submit(groups)
            refreshRuleSummary(contact, groups)
            if (notifyList) onRuleStateChanged()
        }
    }

    private class ContactDiffCallback : DiffUtil.ItemCallback<ContactItem>() {
        override fun areItemsTheSame(oldItem: ContactItem, newItem: ContactItem): Boolean {
            return oldItem.name == newItem.name
        }

        override fun areContentsTheSame(oldItem: ContactItem, newItem: ContactItem): Boolean {
            return oldItem == newItem
        }
    }
}
