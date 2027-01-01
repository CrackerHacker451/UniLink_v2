package com.example.unilink.activities

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.unilink.R
import com.example.unilink.databinding.ActivityCreateTeamBinding
import com.example.unilink.repository.GeminiRepository
import com.example.unilink.repository.ProjectRepository
import com.example.unilink.utils.ThemeUtils
import kotlinx.coroutines.launch

class CreateTeamActivity : AppCompatActivity() {

    private lateinit var binding: ActivityCreateTeamBinding
    private val projectRepository = ProjectRepository()
    private var prefillHackathonName: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeUtils.applyTheme(this)
        super.onCreate(savedInstanceState)
        binding = ActivityCreateTeamBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.root.fitForm()
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { onBackPressedDispatcher.onBackPressed() }

        prefillHackathonName = intent.getStringExtra("hackathonName")?.trim()?.takeIf { it.isNotEmpty() }?.take(140)
        if (savedInstanceState == null && prefillHackathonName != null) {
            binding.toolbar.subtitle = getString(R.string.create_team_for_hackathon, prefillHackathonName)
            if (binding.etTags.text.isNullOrBlank()) {
                binding.etTags.setText("hackathon")
            }
            val suggestedSkills = intent.getStringExtra("suggestedSkills")?.trim()
            if (!suggestedSkills.isNullOrEmpty() && binding.etRequiredSkills.text.isNullOrBlank()) {
                binding.etRequiredSkills.setText(suggestedSkills)
            }
        } else if (prefillHackathonName != null) {
            binding.toolbar.subtitle = getString(R.string.create_team_for_hackathon, prefillHackathonName)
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

    private fun showComposeBottomSheet(content: @androidx.compose.runtime.Composable (com.google.android.material.bottomsheet.BottomSheetDialog) -> Unit) {
        val dialog = com.google.android.material.bottomsheet.BottomSheetDialog(this)
        val composeView = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                content(dialog)
            }
        }
        dialog.setContentView(composeView)

        dialog.findViewById<android.view.View>(com.google.android.material.R.id.container)?.let { container ->
            container.setViewTreeLifecycleOwner(this)
            container.setViewTreeViewModelStoreOwner(this)
            container.setViewTreeSavedStateRegistryOwner(this)
        }

        dialog.show()
    }

    private fun showSelfieCheckTeamGate(onVerified: () -> Unit) {
        showComposeBottomSheet { dialog ->
            val viewModel = com.example.unilink.worldid.NewtonsLobbyTrustViewModel(application)
            viewModel.resetState()
            com.example.unilink.worldid.NewtonsLobbyTrustSheet(
                projectId = "team_gate_${System.currentTimeMillis()}",
                projectTitle = "Team Creation Gate",
                tier = com.example.unilink.worldid.CredentialTier.SELFIE_CHECK,
                viewModel = viewModel,
                onVerifiedSuccess = {
                    dialog.dismiss()
                    onVerified()
                },
                onClose = { dialog.dismiss() }
            )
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

        showSelfieCheckTeamGate {
            binding.btnCreateTeam.isEnabled = false
            projectRepository.createProject(
                title = title,
                description = description,
                skills = skills,
                tags = tags,
                maxTeamSize = teamSize,
                hackathonName = prefillHackathonName
            ) { success ->
                if (success) {
                    Toast.makeText(this, getString(R.string.team_created_success), Toast.LENGTH_SHORT).show()
                    finish()
                } else {
                    binding.btnCreateTeam.isEnabled = true
                    Toast.makeText(this, getString(R.string.team_created_failed), Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
}
