package com.example.unilink.activities

import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.example.unilink.databinding.ActivitySubmitProjectBinding
import com.example.unilink.models.HackathonSubmission
import com.example.unilink.repository.ProjectRepository
import com.example.unilink.utils.HapticUtils
import com.example.unilink.utils.ThemeUtils
import com.google.firebase.auth.FirebaseAuth

class SubmitProjectActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySubmitProjectBinding
    private val projectRepository = ProjectRepository()
    private val auth = FirebaseAuth.getInstance()
    private var hackathonId = ""
    private var teamId = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeUtils.applyTheme(this)
        super.onCreate(savedInstanceState)
        binding = ActivitySubmitProjectBinding.inflate(layoutInflater)
        setContentView(binding.root)

        hackathonId = intent.getStringExtra("hackathonId") ?: "sample_evt_1"
        teamId = intent.getStringExtra("teamId") ?: "team_1"

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }

        binding.btnSubmitProject.setOnClickListener {
            HapticUtils.playSelection(it)
            submitProject()
        }
    }

    private fun submitProject() {
        val title = binding.etProjectTitle.text.toString().trim()
        val tagline = binding.etTagline.text.toString().trim()
        val demoUrl = binding.etDemoUrl.text.toString().trim()
        val githubUrl = binding.etGithubUrl.text.toString().trim()
        val videoUrl = binding.etVideoUrl.text.toString().trim()

        if (title.isEmpty()) {
            Toast.makeText(this, "Enter a project title", Toast.LENGTH_SHORT).show()
            return
        }
        if (githubUrl.isEmpty() && demoUrl.isEmpty()) {
            Toast.makeText(this, "Provide a Live Demo or GitHub URL", Toast.LENGTH_SHORT).show()
            return
        }

        binding.btnSubmitProject.isEnabled = false
        binding.btnSubmitProject.text = "Submitting Project..."

        val user = auth.currentUser
        val submission = HackathonSubmission(
            hackathonId = hackathonId,
            teamId = teamId,
            projectTitle = title,
            tagline = tagline,
            demoUrl = demoUrl,
            githubUrl = githubUrl,
            videoUrl = videoUrl,
            submittedByName = user?.displayName ?: "Campus Developer"
        )

        projectRepository.submitHackathonProject(submission) { success ->
            binding.btnSubmitProject.isEnabled = true
            binding.btnSubmitProject.text = "Submit Hackathon Project 🚀"
            if (success) {
                Toast.makeText(this, "Project Submitted Successfully! 🚀", Toast.LENGTH_LONG).show()
                finish()
            } else {
                Toast.makeText(this, "Failed to submit project. Try again.", Toast.LENGTH_SHORT).show()
            }
        }
    }
}
