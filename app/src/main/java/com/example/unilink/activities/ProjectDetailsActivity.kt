package com.example.unilink.activities

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.launch
import coil.load
import com.example.unilink.R
import com.example.unilink.adapters.LeaderboardAdapter
import com.example.unilink.databinding.ActivityProjectDetailsBinding
import com.example.unilink.models.Project
import com.example.unilink.repository.ProjectRepository
import com.example.unilink.repository.UserRepository
import com.example.unilink.utils.CampusLink
import com.example.unilink.utils.ThemeUtils
import com.google.android.material.chip.Chip
import com.google.firebase.auth.FirebaseAuth

class ProjectDetailsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityProjectDetailsBinding
    private val projectRepository = ProjectRepository()
    private val userRepository = UserRepository()
    private val storageRepository = com.example.unilink.repository.StorageRepository()
    private val auth = FirebaseAuth.getInstance()

    private var projectId: String? = null
    private var project: Project? = null
    private var bannerVersion = 0
    private var memberLoadVersion = 0

    private val pickBannerLauncher = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            val id = projectId ?: return@let
            Toast.makeText(this, "Uploading banner...", Toast.LENGTH_SHORT).show()
            storageRepository.uploadTeamBanner(id, it) { url ->
                if (isFinishing || isDestroyed) return@uploadTeamBanner
                if (url != null) {
                    bannerVersion++
                    binding.ivProjectBanner.load(url)
                    Toast.makeText(this, "Banner updated!", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, R.string.team_banner_failed, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeUtils.applyTheme(this)
        super.onCreate(savedInstanceState)
        binding = ActivityProjectDetailsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val baseButtonMargin = (24 * resources.displayMetrics.density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.projectDetailsRoot) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.toolbar.updatePadding(top = bars.top)
            (binding.btnMainAction.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                lp.bottomMargin = baseButtonMargin + bars.bottom
                binding.btnMainAction.layoutParams = lp
            }
            binding.projectDetailsScroll.updatePadding(bottom = bars.bottom)
            insets
        }

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }

        projectId = intent.getStringExtra("projectId")

        // Initialize RecyclerView layoutManager and empty adapter immediately to prevent "No adapter attached" warning
        binding.rvMembers.layoutManager = LinearLayoutManager(this)
        binding.rvMembers.adapter = LeaderboardAdapter(emptyList()) {}

        binding.btnTeamChat.visibility = View.GONE
        loadProjectDetails()

        binding.btnShare.setOnClickListener {
            val id = projectId ?: return@setOnClickListener
            val shareUrl = runCatching { CampusLink.teamWebUrl(id) }.getOrNull() ?: return@setOnClickListener
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, "Join my project team on Newton's Lobby: $shareUrl")
            }
            startActivity(Intent.createChooser(intent, "Share Team"))
        }

        binding.btnOpenOnWeb.setOnClickListener { openTeamOnWebsite() }

        binding.btnWorldIdBoost.setOnClickListener {
            val id = projectId ?: return@setOnClickListener
            val title = project?.displayTitle ?: "Student Prototype"
            showWorldIdTrustSheet(id, title)
        }

        binding.btnArkivWeb3Ledger.setOnClickListener {
            val id = projectId ?: "project_1"
            val title = project?.displayTitle ?: "Student Project"
            val canonicalUrl = runCatching { CampusLink.teamWebUrl(id) }.getOrDefault(CampusLink.teamsWebUrl())
            lifecycleScope.launch {
                val service = com.example.unilink.repository.ArkivDatabaseService()
                val entity = service.createEntityOnArkivChain("posts", title, canonicalUrl, 30)
                val explorerUrl = service.getArkivExplorerUrl(entity.txHash)
                Toast.makeText(this@ProjectDetailsActivity, "🌐 Arkiv DB-Chain Entity: ${entity.txHash.take(16)}...", Toast.LENGTH_LONG).show()
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(explorerUrl)))
                } catch (_: Exception) {}
            }
        }

        binding.btnChainlinkCre.setOnClickListener {
            val id = projectId ?: return@setOnClickListener
            val title = project?.displayTitle ?: "Student Prototype"
            val author = project?.ownerId ?: "author_uid"

            Toast.makeText(this, "⬡ Initiating Chainlink CRE Runtime Environment...", Toast.LENGTH_SHORT).show()
            lifecycleScope.launch {
                val creService = com.example.unilink.chainlink.ChainlinkCreService()
                val response = creService.triggerCreWorkflow(
                    com.example.unilink.chainlink.CreWorkflowTriggerRequest(id, title, author)
                )
                val msg = "⬡ CRE Workflow Success!\nCode Score: ${response.aiCodeScore}/100\nGrant: \$${response.grantAmountUsdc} USDC (${response.grantWeight})\nTx: ${response.evmTxHash.take(18)}..."
                androidx.appcompat.app.AlertDialog.Builder(this@ProjectDetailsActivity)
                    .setTitle("Chainlink CRE Workflow Executed ⬡")
                    .setMessage(msg)
                    .setPositiveButton("OK") { d, _ -> d.dismiss() }
                    .show()
            }
        }
    }

    private fun openTeamOnWebsite() {
        val id = projectId ?: return
        val webUrl = runCatching { CampusLink.teamWebUrl(id) }.getOrDefault(CampusLink.teamsWebUrl())
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(webUrl)))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.shared_teams_browser_unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    private fun openWorkspaceChat(target: Project) {
        val intent = Intent(this, ChatActivity::class.java).apply {
            putExtra("chatId", target.projectId)
            putExtra("chatName", target.displayTitle)
            putExtra("isGroup", true)
            putExtra("isProjectSync", true)
        }
        startActivity(intent)
    }

    private fun showComposeBottomSheet(content: @androidx.compose.runtime.Composable (com.google.android.material.bottomsheet.BottomSheetDialog) -> Unit) {
        val dialog = com.google.android.material.bottomsheet.BottomSheetDialog(this)
        dialog.window?.decorView?.let { decor ->
            decor.setViewTreeLifecycleOwner(this)
            decor.setViewTreeViewModelStoreOwner(this)
            decor.setViewTreeSavedStateRegistryOwner(this)
        }
        val composeView = androidx.compose.ui.platform.ComposeView(this).apply {
            setViewTreeLifecycleOwner(this@ProjectDetailsActivity)
            setViewTreeViewModelStoreOwner(this@ProjectDetailsActivity)
            setViewTreeSavedStateRegistryOwner(this@ProjectDetailsActivity)
            setContent { content(dialog) }
        }
        dialog.setContentView(composeView)
        dialog.findViewById<View>(com.google.android.material.R.id.container)?.let { container ->
            container.setViewTreeLifecycleOwner(this)
            container.setViewTreeViewModelStoreOwner(this)
            container.setViewTreeSavedStateRegistryOwner(this)
        }
        dialog.show()
    }

    private fun showWorldIdTrustSheet(id: String, title: String) {
        showComposeBottomSheet { dialog ->
            val viewModel = com.example.unilink.worldid.NewtonsLobbyTrustViewModel(application)
            com.example.unilink.worldid.NewtonsLobbyTrustSheet(
                projectId = id,
                projectTitle = title,
                viewModel = viewModel,
                onClose = { dialog.dismiss() }
            )
        }
    }

    private fun loadProjectDetails() {
        val id = projectId ?: return

        val version = ++bannerVersion
        projectRepository.getProjectById(id) { foundProject ->
            if (isFinishing || isDestroyed) return@getProjectById
            if (foundProject != null) {
                project = foundProject
                updateUI(foundProject)
                val viewer = auth.currentUser?.uid
                if (viewer != null && viewer in foundProject.members) {
                    storageRepository.teamBanner(id, foundProject.ownerId.orEmpty()) { url ->
                        if (url != null && !isFinishing && !isDestroyed && version == bannerVersion) {
                            binding.ivProjectBanner.load(url)
                        }
                    }
                }
            } else {
                Toast.makeText(this, "Project not found", Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }

    private fun updateUI(project: Project) {
        binding.tvTitle.text = project.displayTitle
        binding.tvDescription.text = project.description ?: ""
        binding.tvStatus.text = project.status ?: "Open"
        binding.tvTeamSize.text = "${project.members.size} / ${project.effectiveMaxMembers} members"

        when (project.source) {
            "newtonslobby" -> {
                binding.tvSourceBadge.text = getString(R.string.project_source_web)
                binding.tvSourceBadge.visibility = View.VISIBLE
            }
            "unilink_web_platform" -> {
                binding.tvSourceBadge.text = getString(R.string.project_source_web_event)
                binding.tvSourceBadge.visibility = View.VISIBLE
            }
            else -> binding.tvSourceBadge.visibility = View.GONE
        }

        // Skills (honor both Android skillsRequired and website skills)
        binding.cgSkills.removeAllViews()
        project.effectiveSkills.forEach { skill ->
            val chip = Chip(this).apply {
                text = skill
                isClickable = false
                setChipBackgroundColorResource(R.color.bg_card)
                setTextColor(ThemeUtils.getTextPrimaryColor(this@ProjectDetailsActivity))
            }
            binding.cgSkills.addView(chip)
        }

        // Members List with lifecycle guard and stable order
        binding.rvMembers.layoutManager = LinearLayoutManager(this)
        val members = project.members
        val currentMemberLoad = ++memberLoadVersion
        if (members.isEmpty()) {
            binding.rvMembers.adapter = LeaderboardAdapter(emptyList()) {}
        } else {
            val loadedById = mutableMapOf<String, com.example.unilink.models.User>()
            var loadedCount = 0
            members.forEach { memberId ->
                userRepository.getUserById(memberId) { user ->
                    if (isFinishing || isDestroyed || currentMemberLoad != memberLoadVersion) return@getUserById
                    user?.let { loadedById[memberId] = it }
                    loadedCount++
                    if (loadedCount == members.size) {
                        val ordered = members.mapNotNull { loadedById[it] }
                        binding.rvMembers.adapter = LeaderboardAdapter(ordered) { clickedMember ->
                            val intent = Intent(this, ProfileActivity::class.java).apply {
                                putExtra("userId", clickedMember.uid)
                            }
                            startActivity(intent)
                        }
                    }
                }
            }
        }

        // Main Action Button & Team Chat visibility
        val currentUid = auth.currentUser?.uid ?: return
        val isMember = project.members.contains(currentUid)
        val isOwner = project.ownerId == currentUid

        if (isMember || isOwner) {
            binding.btnTeamChat.visibility = View.VISIBLE
            binding.btnTeamChat.setOnClickListener { openWorkspaceChat(project) }
        } else {
            binding.btnTeamChat.visibility = View.GONE
            binding.btnTeamChat.setOnClickListener(null)
        }

        binding.btnMainAction.isEnabled = true
        if (isOwner) {
            binding.btnMainAction.text = "Project Dashboard (Owner)"
            binding.btnMainAction.setOnClickListener {
                val options = arrayOf(
                    "Open Team Chat",
                    "Open on newtonslobby.com",
                    "Change Team Banner",
                    "Mark as Completed",
                    "Delete Project"
                )
                androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle("Owner Controls")
                    .setItems(options) { _, which ->
                        when (which) {
                            0 -> openWorkspaceChat(project)
                            1 -> openTeamOnWebsite()
                            2 -> pickBannerLauncher.launch("image/*")
                            3 -> projectRepository.completeProject(project.projectId) { loadProjectDetails() }
                            4 -> confirmDeleteProject(project)
                        }
                    }
                    .show()
            }
        } else if (isMember) {
            binding.btnMainAction.text = "Open Workspace Chat"
            binding.btnMainAction.setOnClickListener { openWorkspaceChat(project) }
        } else if (project.members.size >= project.effectiveMaxMembers) {
            binding.btnMainAction.text = "Team Full"
            binding.btnMainAction.isEnabled = false
        } else {
            binding.btnMainAction.text = "Join Team"
            binding.btnMainAction.setOnClickListener {
                binding.btnMainAction.isEnabled = false
                projectRepository.joinProject(project.projectId) { success ->
                    if (isFinishing || isDestroyed) return@joinProject
                    if (success) {
                        Toast.makeText(this, "Joined successfully!", Toast.LENGTH_SHORT).show()
                        loadProjectDetails()
                    } else {
                        binding.btnMainAction.isEnabled = true
                        Toast.makeText(this, R.string.shared_teams_join_failed, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun confirmDeleteProject(target: Project) {
        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(R.string.project_delete_title)
            .setMessage(R.string.project_delete_message)
            .setPositiveButton(R.string.project_delete_confirm) { _, _ ->
                projectRepository.deleteProject(target.projectId) { deleted ->
                    if (isFinishing || isDestroyed) return@deleteProject
                    if (deleted) {
                        Toast.makeText(this, R.string.project_deleted, Toast.LENGTH_SHORT).show()
                        finish()
                    } else {
                        Toast.makeText(this, R.string.project_delete_failed, Toast.LENGTH_LONG).show()
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }
}
