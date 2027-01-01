package com.example.unilink.adapters

import android.content.res.ColorStateList
import android.graphics.Color
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.unilink.R
import com.example.unilink.databinding.ItemCampusEventBinding
import com.example.unilink.models.HackathonEvent
import com.example.unilink.models.HackathonEventLogic

class HackathonEventAdapter(
    private val onDossierClick: (HackathonEvent) -> Unit,
    private val onStartTeamClick: (HackathonEvent) -> Unit
) : ListAdapter<HackathonEvent, HackathonEventAdapter.EventViewHolder>(DiffCallback()) {

    class EventViewHolder(val binding: ItemCampusEventBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): EventViewHolder {
        val binding = ItemCampusEventBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return EventViewHolder(binding)
    }

    override fun onBindViewHolder(holder: EventViewHolder, position: Int) {
        val event = getItem(position)
        val ctx = holder.itemView.context
        val b = holder.binding

        b.tvEventLiveBadge.visibility = if (event.isLive) View.VISIBLE else View.GONE
        b.tvEventMode.text = event.mode.ifBlank { "Online / Hybrid" }
        b.tvEventTitle.text = event.title
        b.tvEventOrganizer.text = event.organizer.ifBlank { event.headline }
        b.tvEventSummary.text = event.description.ifBlank { event.headline }

        val days = HackathonEventLogic.daysUntilDeadline(event.deadline, System.currentTimeMillis())
        if (days != null) {
            b.tvEventCountdown.visibility = View.VISIBLE
            b.tvEventCountdown.text = if (days <= 0) {
                ctx.getString(R.string.hackathons_ends_today)
            } else {
                ctx.getString(R.string.hackathons_days_left, days)
            }
            val urgent = days <= 14
            b.tvEventCountdown.backgroundTintList = ColorStateList.valueOf(
                Color.parseColor(if (urgent) "#26F59E0B" else "#1A38BDF8")
            )
            b.tvEventCountdown.setTextColor(
                Color.parseColor(if (urgent) "#F59E0B" else "#38BDF8")
            )
        } else {
            b.tvEventCountdown.visibility = View.GONE
        }

        if (event.prizePool.isNotBlank()) {
            b.tvEventPrize.visibility = View.VISIBLE
            b.tvEventPrize.text = "Prize: ${event.prizePool}"
        } else {
            b.tvEventPrize.visibility = View.GONE
        }

        if (event.techStack.isNotEmpty()) {
            b.tvEventStack.visibility = View.VISIBLE
            b.tvEventStack.text = event.techStack.take(5).joinToString(" • ")
        } else {
            b.tvEventStack.visibility = View.GONE
        }

        b.btnEventDossier.setOnClickListener { onDossierClick(event) }
        b.btnEventStartTeam.setOnClickListener { onStartTeamClick(event) }
        holder.itemView.setOnClickListener { onDossierClick(event) }
    }

    private class DiffCallback : DiffUtil.ItemCallback<HackathonEvent>() {
        override fun areItemsTheSame(oldItem: HackathonEvent, newItem: HackathonEvent): Boolean =
            oldItem.id.ifBlank { oldItem.title } == newItem.id.ifBlank { newItem.title } &&
                oldItem.isLive == newItem.isLive

        override fun areContentsTheSame(oldItem: HackathonEvent, newItem: HackathonEvent): Boolean =
            oldItem == newItem
    }
}
