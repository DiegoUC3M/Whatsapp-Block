package com.diegouc3m.whatsappblock.ui

import android.content.Context
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.diegouc3m.whatsappblock.R
import com.diegouc3m.whatsappblock.TimeSlot
import com.diegouc3m.whatsappblock.databinding.ItemScheduleSlotBinding

internal fun TimeSlot.formatRange(context: Context): String =
    context.getString(R.string.slot_time_range, startHour, startMinute, endHour, endMinute)

class ScheduleSlotAdapter(
    private val onEdit: (Int, TimeSlot) -> Unit,
    private val onDelete: (Int) -> Unit
) : ListAdapter<IndexedValue<TimeSlot>, ScheduleSlotAdapter.ViewHolder>(SlotDiffCallback()) {

    fun submitSlots(slots: List<TimeSlot>) {
        submitList(slots.withIndex().sortedBy { it.value.startMinutes })
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemScheduleSlotBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position).value)
    }

    inner class ViewHolder(private val binding: ItemScheduleSlotBinding) :
        RecyclerView.ViewHolder(binding.root) {

        init {
            binding.btnEditSlot.setOnClickListener {
                val pos = bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    val (slotIndex, slot) = getItem(pos)
                    onEdit(slotIndex, slot)
                }
            }
            binding.btnDeleteSlot.setOnClickListener {
                val pos = bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    onDelete(getItem(pos).index)
                }
            }
        }

        fun bind(slot: TimeSlot) {
            val context = binding.root.context
            val range = slot.formatRange(context)
            binding.btnEditSlot.text = range
            binding.btnEditSlot.contentDescription = context.getString(R.string.edit_slot_description, range)
            binding.tvSlotOvernight.isVisible = slot.spansMidnight
        }
    }

    private class SlotDiffCallback : DiffUtil.ItemCallback<IndexedValue<TimeSlot>>() {
        override fun areItemsTheSame(oldItem: IndexedValue<TimeSlot>, newItem: IndexedValue<TimeSlot>) =
            oldItem.value == newItem.value

        override fun areContentsTheSame(oldItem: IndexedValue<TimeSlot>, newItem: IndexedValue<TimeSlot>) =
            oldItem == newItem
    }
}
