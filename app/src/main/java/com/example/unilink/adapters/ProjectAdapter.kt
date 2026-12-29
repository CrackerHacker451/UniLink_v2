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
import com.example.unilink.databinding.ItemProjectBinding
import com.example.unilink.models.Project
import com.example.unilink.utils.ImageLoaderUtils
import com.google.firebase.auth.FirebaseAuth

class ProjectAdapter(
    private val onActionClick: (Project, String) -> Unit
) : ListAdapter<Project, ProjectAdapter.ProjectViewHolder>(ProjectDiffCallback()) {

    class ProjectViewHolder(val binding: ItemProjectBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ProjectViewHolder {
        val binding = ItemProjectBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ProjectViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ProjectViewHolder, position: Int) {
        val project = getItem(position)
        val currentUid = FirebaseAuth.getInstance().currentUser?.uid

        holder.binding.tvProjectTitle.text = project.displayTitle
        holder.binding.tvProjectDescription.text = project.description ?: ""
        holder.binding.tvProgressPercent.text = "${project.progress}%"
        holder.binding.projectProgress.progress = project.progress
        holder.binding.tvTeamCount.text = "${project.members.size}/${project.effectiveMaxMembers}"

        // Owner/Lead display
        val leadName = if (!project.ownerName.isNullOrBlank()) project.ownerName else "Project Lead"
        holder.binding.tvOwnerName.text = "Lead: $leadName"
        ImageLoaderUtils.loadSmartImage(
            imageView = holder.binding.ivOwnerAvatar,
            url = null,
            placeholderRes = R.drawable.ic_profile_placeholder,
            isCircle = true,
            fallbackName = leadName
        )

        // Website Source Badge
        if (project.source == "newtonslobby") {
            holder.binding.tvSourceBadge.visibility = View.VISIBLE
        } else {
            holder.binding.tvSourceBadge.visibility = View.GONE
        }

        // Show Skills
        val skills = if (!project.skillsRequired.isNullOrEmpty()) project.skillsRequired!! else project.skills ?: emptyList()
        if (!skills.isNullOrEmpty()) {
            holder.binding.tvProjectSkills.visibility = View.VISIBLE
            holder.binding.tvProjectSkills.text = "⚡ STACK: ${skills.joinToString(" • ")}"
        } else if (!project.tags.isNullOrEmpty()) {
            holder.binding.tvProjectSkills.visibility = View.VISIBLE
            holder.binding.tvProjectSkills.text = "⚡ TAGS: ${project.tags!!.joinToString(" • ")}"
        } else {
            holder.binding.tvProjectSkills.visibility = View.GONE
        }

        // Boosted Badge logic
        val isBoosted = project.boostUntil != null && project.boostUntil!!.after(java.util.Date())
        if (isBoosted) {
            holder.binding.tvProjectStatus.setBackgroundResource(R.drawable.bg_boosted_badge)
            holder.binding.tvProjectStatus.backgroundTintList = null
            holder.binding.tvProjectStatus.text = "⚡ BOOSTED"
            holder.binding.tvProjectStatus.setTextColor(Color.WHITE)
        } else {
            holder.binding.tvProjectStatus.setBackgroundResource(R.drawable.bg_tag)
            holder.binding.tvProjectStatus.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#1A22C55E"))
            holder.binding.tvProjectStatus.text = project.status ?: "Open"
            holder.binding.tvProjectStatus.setTextColor(Color.parseColor("#22C55E"))
        }

        val isOwner = project.ownerId == currentUid
        val isMember = project.members.contains(currentUid)
        val memberCount = project.members.size
        val isHackathon = project.tags?.any { it.lowercase().contains("hackathon") || it.lowercase().contains("event") } == true || project.hackathonName != null

        when {
            project.status == "Completed" -> {
                holder.binding.btnOpen.text = "View Archive 📄"
                holder.binding.btnOpen.isEnabled = true
                holder.binding.btnOpen.alpha = 0.85f
            }
            isOwner -> {
                holder.binding.btnOpen.text = "Manage Project ⚙️"
                holder.binding.btnOpen.isEnabled = true
                holder.binding.btnOpen.alpha = 1.0f
            }
            isMember -> {
                holder.binding.btnOpen.text = "Open Workspace 💬"
                holder.binding.btnOpen.isEnabled = true
                holder.binding.btnOpen.alpha = 1.0f
            }
            memberCount >= project.effectiveMaxMembers -> {
                holder.binding.btnOpen.text = "Team Full 🔒"
                holder.binding.btnOpen.isEnabled = false
                holder.binding.btnOpen.alpha = 0.5f
            }
            isHackathon -> {
                holder.binding.btnOpen.text = "Join Squad ⚡"
                holder.binding.btnOpen.isEnabled = true
                holder.binding.btnOpen.alpha = 1.0f
            }
            else -> {
                holder.binding.btnOpen.text = "Join Team 👥"
                holder.binding.btnOpen.isEnabled = true
                holder.binding.btnOpen.alpha = 1.0f
            }
        }

        holder.binding.btnOpen.setOnClickListener {
            val action = when {
                project.status == "Completed" -> "view"
                isOwner -> "manage"
                isMember -> "open"
                else -> "join"
            }
            onActionClick(project, action)
        }

        holder.itemView.setOnClickListener {
            onActionClick(project, if (isOwner) "manage" else "open")
        }

        // Entrance animation
        holder.itemView.alpha = 0f
        holder.itemView.translationY = 40f
        holder.itemView.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(350)
            .setStartDelay((position % 6).toLong() * 40)
            .start()
    }

    class ProjectDiffCallback : DiffUtil.ItemCallback<Project>() {
        override fun areItemsTheSame(oldItem: Project, newItem: Project): Boolean {
            return oldItem.projectId == newItem.projectId
        }

        override fun areContentsTheSame(oldItem: Project, newItem: Project): Boolean {
            return oldItem == newItem
        }
    }
}
