package com.diegouc3m.whatsappblock.ui

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.diegouc3m.whatsappblock.R
import com.diegouc3m.whatsappblock.TimeSlot
import com.diegouc3m.whatsappblock.databinding.ItemScheduleSlotBinding

class ScheduleSlotAdapter(
    private val onEdit: (Int, TimeSlot) -> Unit,
    private val onDelete: (Int) -> Unit
) : ListAdapter<TimeSlot, ScheduleSlotAdapter.ViewHolder>(SlotDiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = ItemScheduleSlotBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(getItem(position))
    }

    inner class ViewHolder(private val binding: ItemScheduleSlotBinding) :
        RecyclerView.ViewHolder(binding.root) {

        init {
            binding.btnEditSlot.setOnClickListener {
                val pos = bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    onEdit(pos, getItem(pos))
                }
            }
            binding.btnDeleteSlot.setOnClickListener {
                val pos = bindingAdapterPosition
                if (pos != RecyclerView.NO_POSITION) {
                    onDelete(pos)
                }
            }
        }

        fun bind(slot: TimeSlot) {
            val context = binding.root.context
            val range = context.getString(
                R.string.slot_time_range, slot.startHour, slot.startMinute, slot.endHour, slot.endMinute
            )
            binding.btnEditSlot.text = range
            binding.btnEditSlot.contentDescription = context.getString(R.string.edit_slot_description, range)
        }
    }

    private class SlotDiffCallback : DiffUtil.ItemCallback<TimeSlot>() {
        override fun areItemsTheSame(oldItem: TimeSlot, newItem: TimeSlot) = oldItem == newItem
        override fun areContentsTheSame(oldItem: TimeSlot, newItem: TimeSlot) = oldItem == newItem
    }
}
