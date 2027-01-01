package com.example.unilink.activities

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.unilink.R
import com.example.unilink.adapters.ProjectAdapter
import com.example.unilink.agents.HackathonResearcherAgent
import com.example.unilink.databinding.ActivityHackathonsHubBinding
import com.example.unilink.models.Project
import com.example.unilink.repository.ProjectRepository
import com.example.unilink.repository.UserRepository
import com.example.unilink.utils.HapticUtils
import com.example.unilink.utils.ThemeUtils
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.launch

class HackathonsHubActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHackathonsHubBinding
    private val projectRepository = ProjectRepository()
    private val userRepository = UserRepository()
    private val auth = FirebaseAuth.getInstance()
    private lateinit var hackathonAdapter: ProjectAdapter
    private var allHackathons = listOf<Project>()
    private var filteredHackathons = listOf<Project>()
    private var listenerRegistration: ListenerRegistration? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeUtils.applyTheme(this)
        super.onCreate(savedInstanceState)
        binding = ActivityHackathonsHubBinding.inflate(layoutInflater)
        setContentView(binding.root)

        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }

        setupRecyclerView()
        setupSearch()
        setupButtons()
        loadHackathons()

        // Trigger AI Hackathon Research Agent in background to sync database
        lifecycleScope.launch {
            try {
                HackathonResearcherAgent.startResearchInBackground(this@HackathonsHubActivity)
            } catch (_: Exception) {}
        }
    }

    private fun setupButtons() {
        binding.btnHeroAiMatch.setOnClickListener {
            HapticUtils.playSelection(it)
            runSmartAiMatch()
        }

        binding.btnHeroCreateTeam.setOnClickListener {
            HapticUtils.playSelection(it)
            startActivity(Intent(this, CreateTeamActivity::class.java))
        }
    }

    private fun runSmartAiMatch() {
        val uid = auth.currentUser?.uid ?: return
        val dialogView = layoutInflater.inflate(R.layout.dialog_ai_teammate_matchmaker, null)
        val dialog = androidx.appcompat.app.AlertDialog.Builder(this).setView(dialogView).create()

        val btnClose = dialogView.findViewById<android.widget.TextView>(R.id.btnCloseDialog)
        val etSkill = dialogView.findViewById<android.widget.EditText>(R.id.etTargetSkill)
        val btnRun = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnRunAiMatch)
        val progress = dialogView.findViewById<com.google.android.material.progressindicator.LinearProgressIndicator>(R.id.matchProgress)
        val resultsContainer = dialogView.findViewById<android.widget.LinearLayout>(R.id.llMatchResultsContainer)

        val chipHackathon = dialogView.findViewById<com.google.android.material.chip.Chip>(R.id.chipHackathon)
        val chipStartup = dialogView.findViewById<com.google.android.material.chip.Chip>(R.id.chipStartup)

        btnClose?.setOnClickListener { dialog.dismiss() }

        btnRun?.setOnClickListener { v ->
            HapticUtils.playSelection(v)
            val skillQuery = etSkill?.text?.toString()?.trim()?.ifEmpty { "Kotlin, AI/ML, UI/UX" } ?: "Kotlin, AI/ML, UI/UX"
            val scope = if (chipHackathon?.isChecked == true) "Hackathon 🏆" else if (chipStartup?.isChecked == true) "Startup MVP 🚀" else "Group Assignment 📚"

            progress?.visibility = View.VISIBLE
            btnRun.isEnabled = false
            btnRun.text = "Matching Skills..."

            userRepository.getUserById(uid) { user ->
                val mySkills = user?.skills?.joinToString() ?: "Kotlin, Android, AI"
                val prompt = "Act as an AI Hackathon Matchmaker. Project Scope: $scope. Skill Needed: $skillQuery. User Skills: $mySkills. Recommend top 2 teammate profiles with match score % and key reasons."

                lifecycleScope.launch {
                    val response = com.example.unilink.repository.GeminiRepository().getAiHint(prompt, true)
                    progress?.visibility = View.GONE
                    btnRun.isEnabled = true
                    btnRun.text = "Find Best Teammates ✨"

                    resultsContainer?.visibility = View.VISIBLE
                    resultsContainer?.removeAllViews()

                    val resultTv = android.widget.TextView(this@HackathonsHubActivity).apply {
                        text = response
                        setTextColor(getColor(R.color.white))
                        textSize = 13f
                        setPadding(12, 12, 12, 12)
                    }
                    resultsContainer?.addView(resultTv)
                }
            }
        }

        dialog.show()
    }

    private fun setupRecyclerView() {
        hackathonAdapter = ProjectAdapter { project, _ ->
            val eventName = project.hackathonName ?: project.displayTitle
            Toast.makeText(this, "Forming $eventName Squad... 🚀", Toast.LENGTH_SHORT).show()
            val intent = Intent(this, CreateTeamActivity::class.java).apply {
                putExtra("hackathonName", eventName)
            }
            startActivity(intent)
        }
        binding.rvHackathons.apply {
            layoutManager = LinearLayoutManager(this@HackathonsHubActivity)
            adapter = hackathonAdapter
            setHasFixedSize(true)
        }
    }

    private fun setupSearch() {
        binding.etSearchHackathons.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                applyFilter(s.toString().trim())
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun loadHackathons() {
        listenerRegistration?.remove()
        listenerRegistration = projectRepository.getHackathons { hackathons ->
            if (isFinishing || isDestroyed) return@getHackathons
            allHackathons = hackathons
            applyFilter(binding.etSearchHackathons.text.toString().trim())
        }
    }

    private fun applyFilter(query: String) {
        val q = query.lowercase()
        filteredHackathons = if (q.isEmpty()) {
            allHackathons
        } else {
            allHackathons.filter { project ->
                val title = project.displayTitle.lowercase()
                val desc = project.description?.lowercase() ?: ""
                val hackName = project.hackathonName?.lowercase() ?: ""
                val skills = project.effectiveSkills

                title.contains(q) || desc.contains(q) || hackName.contains(q) ||
                skills.any { it.lowercase().contains(q) } ||
                project.tags?.any { it.lowercase().contains(q) } == true
            }
        }

        binding.tvHackathonsCount.text = if (filteredHackathons.isNotEmpty()) {
            "🔥 ${filteredHackathons.size} LIVE HACKATHONS & TECH FESTS"
        } else {
            "🔥 LIVE HACKATHONS & TECH FESTS"
        }

        binding.llEmptyHackathons.visibility = if (filteredHackathons.isEmpty()) View.VISIBLE else View.GONE
        hackathonAdapter.submitList(filteredHackathons)
    }

    override fun onDestroy() {
        super.onDestroy()
        listenerRegistration?.remove()
    }
}
