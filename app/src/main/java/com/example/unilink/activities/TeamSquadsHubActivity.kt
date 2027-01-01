package com.example.unilink.activities

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Menu
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.unilink.R
import com.example.unilink.adapters.ProjectAdapter
import com.example.unilink.databinding.ActivityTeamSquadsHubBinding
import com.google.firebase.firestore.ListenerRegistration
import com.example.unilink.repository.ProjectRepository
import com.example.unilink.utils.ThemeUtils

class TeamSquadsHubActivity : AppCompatActivity() {

    private lateinit var binding: ActivityTeamSquadsHubBinding
    private val projectRepository = ProjectRepository()
    private lateinit var projectAdapter: ProjectAdapter
    private val eventName by lazy { intent.getStringExtra("hackathonName")?.takeIf { it.length in 1..140 } }
    private var teamListener: ListenerRegistration? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeUtils.applyTheme(this)
        super.onCreate(savedInstanceState)
        binding = ActivityTeamSquadsHubBinding.inflate(layoutInflater)
        setContentView(binding.root)

        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }

        eventName?.let {
            supportActionBar?.title = "Event teams"
            supportActionBar?.subtitle = null
            binding.tvTeamsHeading.text = getString(R.string.team_for_event, it)
        }
        binding.btnCreateTeamSmall.setOnClickListener {
            startActivity(Intent(this, CreateTeamActivity::class.java).putExtra("hackathonName", eventName))
        }
        binding.btnOpenTeamsWeb.setOnClickListener { openTeamsOnWebsite() }

        setupRecyclerView()
    }

    private fun openTeamsOnWebsite() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(com.example.unilink.utils.CampusLink.teamsWebUrl())))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.shared_teams_browser_unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    private fun setupRecyclerView() {
        projectAdapter = ProjectAdapter { project, action ->
            if (action == "join") {
                Toast.makeText(this, "Joining ${project.displayTitle}... 🚀", Toast.LENGTH_SHORT).show()
                projectRepository.joinProject(project.projectId) { joined ->
                    if (isFinishing || isDestroyed) return@joinProject
                    if (!joined) {
                        Toast.makeText(this, R.string.shared_teams_join_failed, Toast.LENGTH_LONG).show()
                        return@joinProject
                    }
                    val intent = Intent(this, ProjectDetailsActivity::class.java).apply {
                        putExtra("projectId", project.projectId)
                    }
                    startActivity(intent)
                }
            } else {
                val intent = Intent(this, ProjectDetailsActivity::class.java).apply {
                    putExtra("projectId", project.projectId)
                }
                startActivity(intent)
            }
        }

        binding.rvTeamsHub.apply {
            layoutManager = LinearLayoutManager(this@TeamSquadsHubActivity)
            adapter = projectAdapter
            setHasFixedSize(true)
        }
    }

    private fun subscribeToTeams() {
        teamListener?.remove()
        binding.teamEmptyState.setText(R.string.shared_teams_loading)
        binding.teamEmptyState.visibility = View.VISIBLE
        binding.teamEmptyState.setOnClickListener(null)
        projectAdapter.submitList(emptyList())
        teamListener = projectRepository.getAllProjects(
            hackathonName = eventName,
            onError = {
                projectAdapter.submitList(emptyList())
                binding.teamEmptyState.text = "${getString(R.string.shared_teams_unavailable)} Tap to retry."
                binding.teamEmptyState.visibility = View.VISIBLE
                binding.teamEmptyState.setOnClickListener { subscribeToTeams() }
            },
            onResult = { projects ->
                val openTeams = projects.filterNot { it.status.equals("Completed", ignoreCase = true) }
                projectAdapter.submitList(openTeams)
                binding.teamEmptyState.text = if (eventName == null) getString(R.string.shared_teams_empty)
                    else "No teams yet. Create the first one for this event."
                binding.teamEmptyState.visibility = if (openTeams.isEmpty()) View.VISIBLE else View.GONE
                binding.teamEmptyState.setOnClickListener(null)
            }
        )
    }

    override fun onStart() {
        super.onStart()
        subscribeToTeams()
    }

    override fun onStop() {
        teamListener?.remove()
        teamListener = null
        super.onStop()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(R.string.shared_teams_open_website).setOnMenuItemClickListener {
            openTeamsOnWebsite()
            true
        }
        return true
    }
}
