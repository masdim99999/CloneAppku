package com.geminispace.cloner.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.geminispace.cloner.R
import com.geminispace.cloner.data.GeminiSlot
import com.geminispace.cloner.databinding.ItemSlotBinding

class SlotAdapter(
    private val onOpenClick: (GeminiSlot) -> Unit,
    private val onFreezeClick: (GeminiSlot) -> Unit,
    private val onMoreClick: (GeminiSlot, View) -> Unit
) : RecyclerView.Adapter<SlotAdapter.SlotViewHolder>() {

    private var slots: List<GeminiSlot> = emptyList()
    private var runningIds: Set<Int> = emptySet()

    fun submitData(newSlots: List<GeminiSlot>, activeIds: Set<Int>) {
        slots = newSlots
        runningIds = activeIds
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SlotViewHolder {
        val binding = ItemSlotBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return SlotViewHolder(binding)
    }

    override fun onBindViewHolder(holder: SlotViewHolder, position: Int) {
        holder.bind(slots[position])
    }

    override fun getItemCount(): Int = slots.size

    inner class SlotViewHolder(private val binding: ItemSlotBinding) :
        RecyclerView.ViewHolder(binding.root) {

        fun bind(slot: GeminiSlot) {
            val isRunning = slot.id in runningIds
            val ctx = binding.root.context

            binding.tvSlotBadge.text = "#${slot.id}"
            binding.tvSlotName.text = slot.name

            val statusText = buildString {
                append(if (isRunning) "● Aktif di RAM" else "○ Beku (0 MB)")
                if (slot.autoFreeze) append(" • Auto-Freeze ${slot.freezeDelaySec}d")
                if (slot.requireLock) append(" • Terkunci")
            }
            binding.tvSlotStatus.text = statusText
            binding.tvSlotStatus.setTextColor(
                ContextCompat.getColor(
                    ctx,
                    if (isRunning) R.color.status_active else R.color.status_frozen
                )
            )

            binding.btnFreezeSlot.isEnabled = isRunning
            binding.btnFreezeSlot.alpha = if (isRunning) 1.0f else 0.4f

            binding.root.setOnClickListener { onOpenClick(slot) }
            binding.btnFreezeSlot.setOnClickListener { onFreezeClick(slot) }
            binding.btnMoreSlot.setOnClickListener { onMoreClick(slot, it) }
        }
    }
}
