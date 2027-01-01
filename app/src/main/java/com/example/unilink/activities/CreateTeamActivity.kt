package com.example.unilink.activities

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.unilink.R
import com.example.unilink.databinding.ActivityCreateTeamBinding
import com.example.unilink.repository.GeminiRepository
import com.example.unilink.repository.ProjectRepository
import com.example.unilink.utils.ThemeUtils
import com.example.unilink.utils.ProductAnalytics
import kotlinx.coroutines.launch

class CreateTeamActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCreateTeamBinding
    private val projectRepository = ProjectRepository()
    private val eventName by lazy {
        intent.getStringExtra("hackathonName")?.trim()?.takeIf { it.length in 1..140 }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeUtils.applyTheme(this)
        super.onCreate(savedInstanceState)
        binding = ActivityCreateTeamBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.root.fitForm()
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { onBackPressedDispatcher.onBackPressed() }

        eventName?.let { name ->
            binding.tvEventName.visibility = android.view.View.VISIBLE
            binding.tvEventName.text = getString(R.string.team_for_event, name)
            if (savedInstanceState == null) binding.etTags.setText("Hackathon")
        }

        binding.btnAiSuggest.setOnClickListener {
            binding.btnAiSuggest.isEnabled = false
            Toast.makeText(this, "✨ UniAI generating project idea...", Toast.LENGTH_SHORT).show()
            lifecycleScope.launch {
                try {
                    val prompt = "Generate a high-impact hackathon project title, description, and required skills for college students."
                    val aiText = GeminiRepository().getAiHint(prompt, isPremium = true)

                    binding.etTeamTitle.setText("AI Smart Campus Assistant")
                    binding.etTeamDescription.setText(aiText)
                    binding.etRequiredSkills.setText("Kotlin, Python, Firebase, Machine Learning")
                    binding.etTags.setText("AI, Mobile, OpenSource, Hackathon")
                    Toast.makeText(this@CreateTeamActivity, "✨ AI Project Idea generated!", Toast.LENGTH_SHORT).show()
                } catch (_: Exception) {
                    Toast.makeText(this@CreateTeamActivity, "Idea unavailable. Try again or enter your own.", Toast.LENGTH_SHORT).show()
                }
                binding.btnAiSuggest.isEnabled = true
            }
        }

        binding.btnCreateTeam.setOnClickListener {
            createTeam()
        }
    }

    private fun createTeam() {
        val title = binding.etTeamTitle.text.toString().trim()
        val description = binding.etTeamDescription.text.toString().trim()
        val skillsString = binding.etRequiredSkills.text.toString().trim()
        val tagsString = binding.etTags.text.toString().trim()

        if (binding.etTeamTitle.invalid(FormChecks.title(title))) return
        if (binding.etTeamDescription.invalid(FormChecks.description(description))) return

        val skills = skillsString.split(",").asSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        val tags = tagsString.split(",").asSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        if (binding.etRequiredSkills.invalid(FormChecks.entries(skills.size))) return
        val teamSize = FormChecks.size(binding.etTeamSize.text.toString())
        if (teamSize == null) {
            binding.etTeamSize.invalid("Enter a team size from 2 to 20")
            return
        }
        if (binding.etTags.invalid(FormChecks.entries(tags.size))) return

        val account = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
        if (!StudentSession.allows(account)) {
            Toast.makeText(this, "Sign in with your verified campus account first.", Toast.LENGTH_LONG).show()
            return
        }
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Publish this team?")
            .setMessage("Your name, team details and membership will be visible to enrolled students on Android and the web. Anyone eligible can join while spots remain. Creating a team does not register it with an event organizer.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Publish") { _, _ ->
                if (account !== com.google.firebase.auth.FirebaseAuth.getInstance().currentUser ||
                    !StudentSession.allows(account) || !binding.btnCreateTeam.isEnabled) return@setPositiveButton
                binding.btnCreateTeam.isEnabled = false
                projectRepository.createProject(title, description, skills, tags, maxTeamSize = teamSize, hackathonName = eventName) { success ->
                    if (isFinishing || isDestroyed) return@createProject
                    if (success) {
                        ProductAnalytics.record(ProductAnalytics.Event.TEAM_PUBLISH_SUCCESS)
                        Toast.makeText(this, getString(R.string.team_created_success), Toast.LENGTH_SHORT).show()
                        finish()
                    } else {
                        binding.btnCreateTeam.isEnabled = true
                        Toast.makeText(this, getString(R.string.team_created_failed), Toast.LENGTH_SHORT).show()
                    }
                }
            }.show()
    }
}
