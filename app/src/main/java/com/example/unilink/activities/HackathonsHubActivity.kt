package com.example.unilink.activities

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Menu
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.unilink.R
import com.example.unilink.adapters.HackathonEventAdapter
import com.example.unilink.databinding.ActivityHackathonsHubBinding
import com.example.unilink.databinding.DialogCampusEventDossierBinding
import com.example.unilink.models.HackathonEvent
import com.example.unilink.models.HackathonEventLogic
import com.example.unilink.repository.GeminiRepository
import com.example.unilink.repository.HackathonEventRepository
import com.example.unilink.repository.UserRepository
import com.example.unilink.utils.CampusLink
import com.example.unilink.utils.HapticUtils
import com.example.unilink.utils.ThemeUtils
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.chip.Chip
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.launch
import java.util.Locale

class HackathonsHubActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHackathonsHubBinding
    private lateinit var repository: HackathonEventRepository
    private val userRepository = UserRepository()
    private val auth = FirebaseAuth.getInstance()
    private lateinit var adapter: HackathonEventAdapter

    private var allEvents: List<HackathonEvent> = emptyList()
    private var selectedRegion: String = "all"
    private var selectedMode: String = "all"
    private var selectedCategory: String = "all"
    private var listenerRegistration: ListenerRegistration? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeUtils.applyTheme(this)
        super.onCreate(savedInstanceState)
        binding = ActivityHackathonsHubBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }

        repository = HackathonEventRepository(this)
        setupList()
        setupHeroButtons()
        setupSearchAndFilters()
        subscribeToEvents()
    }

    private fun setupHeroButtons() {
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

        val chipHackathon = dialogView.findViewById<Chip>(R.id.chipHackathon)
        val chipStartup = dialogView.findViewById<Chip>(R.id.chipStartup)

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
                    val response = GeminiRepository().getAiHint(prompt, true)
                    if (isFinishing || isDestroyed) return@launch
                    progress?.visibility = View.GONE
                    btnRun.isEnabled = true
                    btnRun.text = "Find Best Teammates ✨"

                    resultsContainer?.visibility = View.VISIBLE
                    resultsContainer?.removeAllViews()

                    val resultTv = android.widget.TextView(this@HackathonsHubActivity).apply {
                        text = response
                        setTextColor(ThemeUtils.getTextPrimaryColor(this@HackathonsHubActivity))
                        textSize = 13f
                        setPadding(12, 12, 12, 12)
                    }
                    resultsContainer?.addView(resultTv)
                }
            }
        }

        dialog.show()
    }

    private fun setupList() {
        adapter = HackathonEventAdapter(
            onDossierClick = { showDossierSheet(it) },
            onStartTeamClick = { startTeamForEvent(it) }
        )
        binding.rvHackathons.apply {
            layoutManager = LinearLayoutManager(this@HackathonsHubActivity)
            adapter = this@HackathonsHubActivity.adapter
            isNestedScrollingEnabled = false
        }
    }

    private fun setupSearchAndFilters() {
        binding.etSearchHackathons.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                applyFilters()
            }
            override fun afterTextChanged(s: Editable?) {}
        })

        // Keep region mutually exclusive across chipRegionIndia / chipRegionGlobal
        binding.chipRegionIndia.setOnCheckedChangeListener { _, checked ->
            if (checked) binding.chipRegionGlobal.isChecked = false
            selectedRegion = when {
                binding.chipRegionIndia.isChecked -> "india"
                binding.chipRegionGlobal.isChecked -> "global"
                else -> "all"
            }
            applyFilters()
        }
        binding.chipRegionGlobal.setOnCheckedChangeListener { _, checked ->
            if (checked) binding.chipRegionIndia.isChecked = false
            selectedRegion = when {
                binding.chipRegionIndia.isChecked -> "india"
                binding.chipRegionGlobal.isChecked -> "global"
                else -> "all"
            }
            applyFilters()
        }

        // Keep mode mutually exclusive across chipModeOnline / chipModeInPerson
        binding.chipModeOnline.setOnCheckedChangeListener { _, checked ->
            if (checked) binding.chipModeInPerson.isChecked = false
            selectedMode = when {
                binding.chipModeOnline.isChecked -> "online"
                binding.chipModeInPerson.isChecked -> "in-person"
                else -> "all"
            }
            applyFilters()
        }
        binding.chipModeInPerson.setOnCheckedChangeListener { _, checked ->
            if (checked) binding.chipModeOnline.isChecked = false
            selectedMode = when {
                binding.chipModeOnline.isChecked -> "online"
                binding.chipModeInPerson.isChecked -> "in-person"
                else -> "all"
            }
            applyFilters()
        }

        binding.cgCategory.setOnCheckedStateChangeListener { _, checkedIds ->
            selectedCategory = when (checkedIds.firstOrNull()) {
                binding.chipCatAi.id -> "ai"
                binding.chipCatAlgo.id -> "algo"
                binding.chipCatGov.id -> "gov"
                binding.chipCatWeb3.id -> "web3"
                binding.chipCatCyber.id -> "cyber"
                binding.chipCatSpace.id -> "space"
                else -> "all"
            }
            applyFilters()
        }

        binding.btnClearFilters.setOnClickListener {
            binding.etSearchHackathons.setText("")
            binding.chipRegionIndia.isChecked = false
            binding.chipRegionGlobal.isChecked = false
            binding.chipModeOnline.isChecked = false
            binding.chipModeInPerson.isChecked = false
            binding.chipCatAll.isChecked = true
            selectedRegion = "all"
            selectedMode = "all"
            selectedCategory = "all"
            applyFilters()
        }
    }

    private fun subscribeToEvents() {
        listenerRegistration?.remove()
        binding.tvSyncStatus.setOnClickListener(null)
        listenerRegistration = repository.observeEvents { feed ->
            if (isFinishing || isDestroyed) return@observeEvents
            allEvents = feed.events
            binding.tvSyncStatus.text = when {
                feed.syncError -> getString(R.string.hackathons_sync_error)
                feed.liveCount > 0 -> getString(R.string.hackathons_sync_live, feed.liveCount, feed.events.size)
                else -> getString(R.string.hackathons_sync_fallback, feed.events.size)
            }
            binding.tvSyncStatus.setOnClickListener(
                if (feed.syncError) View.OnClickListener { subscribeToEvents() } else null
            )
            renderSpotlight(HackathonEventLogic.pickSpotlight(allEvents))
            applyFilters()
        }
    }

    private fun renderSpotlight(event: HackathonEvent?) {
        if (event == null) {
            binding.cardSpotlight.visibility = View.GONE
            return
        }
        binding.cardSpotlight.visibility = View.VISIBLE
        binding.tvSpotlightTitle.text = event.title
        binding.tvSpotlightSummary.text = event.description.ifBlank { event.headline }
        binding.tvSpotlightPrize.text = if (event.prizePool.isNotBlank()) "Prize: ${event.prizePool}" else event.organizer
        val days = HackathonEventLogic.daysUntilDeadline(event.deadline, System.currentTimeMillis())
        binding.tvSpotlightCountdown.text = when {
            days == null -> ""
            days <= 0 -> getString(R.string.hackathons_ends_today)
            else -> getString(R.string.hackathons_days_left, days)
        }
        binding.btnSpotlightDossier.setOnClickListener { showDossierSheet(event) }
        binding.btnSpotlightStartTeam.setOnClickListener { startTeamForEvent(event) }
    }

    private fun applyFilters() {
        val query = binding.etSearchHackathons.text?.toString().orEmpty()
        val filtered = HackathonEventLogic.filter(
            events = allEvents,
            query = query,
            region = selectedRegion,
            category = selectedCategory,
            mode = selectedMode
        )
        binding.tvHackathonsCount.text = "${filtered.size} UPCOMING EVENTS"
        binding.llEmptyHackathons.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
        binding.rvHackathons.visibility = if (filtered.isEmpty()) View.GONE else View.VISIBLE
        adapter.submitList(filtered)
    }

    private fun showDossierSheet(event: HackathonEvent) {
        val dialog = BottomSheetDialog(this)
        val d = DialogCampusEventDossierBinding.inflate(layoutInflater)
        dialog.setContentView(d.root)

        d.tvDossierLive.visibility = if (event.isLive) View.VISIBLE else View.GONE
        d.tvDossierMeta.text = listOf(event.region, event.category, event.mode)
            .filter { it.isNotBlank() }
            .joinToString(" • ") { it.uppercase(Locale.ROOT) }
        val days = HackathonEventLogic.daysUntilDeadline(event.deadline, System.currentTimeMillis())
        d.tvDossierCountdown.text = when {
            days == null -> event.deadline
            days <= 0 -> getString(R.string.hackathons_ends_today)
            else -> getString(R.string.hackathons_days_left, days)
        }
        d.tvDossierTitle.text = event.title
        d.tvDossierOrganizer.text = event.organizer.ifBlank { event.headline }
        if (event.prizePool.isNotBlank()) {
            d.tvDossierPrize.text = "Prize Pool: ${event.prizePool}"
            d.tvDossierPrize.visibility = View.VISIBLE
        } else {
            d.tvDossierPrize.visibility = View.GONE
        }
        d.tvDossierSummary.text = event.description.ifBlank { event.headline }

        if (event.tracks.isNotEmpty()) {
            d.tvDossierTracksLabel.visibility = View.VISIBLE
            d.tvDossierTracks.visibility = View.VISIBLE
            d.tvDossierTracks.text = event.tracks.joinToString("\n\n") { "• $it" }
        }

        if (event.techStack.isNotEmpty()) {
            d.tvDossierStackLabel.visibility = View.VISIBLE
            d.cgDossierStack.visibility = View.VISIBLE
            event.techStack.forEach { tech ->
                val chip = Chip(this).apply {
                    text = tech
                    isClickable = false
                    setChipBackgroundColorResource(R.color.bg_card)
                    setTextColor(ThemeUtils.getTextPrimaryColor(this@HackathonsHubActivity))
                }
                d.cgDossierStack.addView(chip)
            }
        }

        d.btnDossierStartTeam.setOnClickListener {
            dialog.dismiss()
            startTeamForEvent(event)
        }

        val safePortal = HackathonEventLogic.safeEventUrl(event.url)
        d.btnDossierPortal.setOnClickListener {
            if (safePortal == null) {
                Toast.makeText(this, R.string.hackathons_portal_unavailable, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            openExternalUrl(safePortal)
        }

        d.btnDossierShare.setOnClickListener {
            val link = safePortal ?: CampusLink.hackathonsWebUrl()
            val text = "${event.title}\n${event.organizer}\n$link"
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }, event.title))
        }

        dialog.show()
    }

    private fun startTeamForEvent(event: HackathonEvent) {
        val intent = Intent(this, CreateTeamActivity::class.java).apply {
            putExtra("hackathonName", event.title)
            if (event.techStack.isNotEmpty()) {
                putExtra("suggestedSkills", event.techStack.take(5).joinToString(", "))
            }
        }
        startActivity(intent)
    }

    private fun openExternalUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.shared_teams_browser_unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(R.string.hackathons_open_web).setOnMenuItemClickListener {
            openExternalUrl(CampusLink.hackathonsWebUrl())
            true
        }
        return true
    }

    override fun onDestroy() {
        listenerRegistration?.remove()
        listenerRegistration = null
        super.onDestroy()
    }
}
