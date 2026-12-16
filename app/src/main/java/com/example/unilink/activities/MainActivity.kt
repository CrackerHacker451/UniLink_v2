package com.example.unilink.activities

import android.content.Intent
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.example.unilink.R
import com.example.unilink.databinding.ActivityMainBinding
import com.example.unilink.fragments.HomeFragment
import com.example.unilink.fragments.MessagesFragment
import com.example.unilink.fragments.ProjectsFragment
import com.example.unilink.fragments.SearchFragment
import com.example.unilink.repository.UserRepository
import com.example.unilink.utils.LocationHelper
import com.example.unilink.utils.ThemeUtils
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val auth = FirebaseAuth.getInstance()
    private val userRepository = UserRepository()
    private var activeFragment: Fragment? = null
    private var appliedThemeName: String = ""
    private var unreadChatListener: com.google.firebase.firestore.ListenerRegistration? = null
    private var lastLocationRefresh = 0L
    private var aiDialog: BottomSheetDialog? = null

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { permissions ->
        val granted = (permissions[android.Manifest.permission.ACCESS_FINE_LOCATION] == true) ||
                      (permissions[android.Manifest.permission.ACCESS_COARSE_LOCATION] == true)
        if (granted) {
            fetchAndSaveUserLocation()
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            android.util.Log.d("MainActivity", "POST_NOTIFICATIONS permission granted!")
        } else {
            android.util.Log.w("MainActivity", "POST_NOTIFICATIONS permission denied.")
        }
    }

    private fun requestNotificationPermission() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                notificationPermissionLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        try {
            ThemeUtils.applyTheme(this)
            appliedThemeName = ThemeUtils.getSelectedTheme(this)
        } catch (_: Exception) {}
        super.onCreate(savedInstanceState)

        if (auth.currentUser != null && ThemeUtils.isAppLockEnabled(this) && !ThemeUtils.isBiometricSessionPassed()) {
            startActivity(com.example.unilink.utils.CampusLink.forward(intent, Intent(this, SplashActivity::class.java)))
            finish()
            return
        }
        if (auth.currentUser == null) {
            startActivity(com.example.unilink.utils.CampusLink.forward(intent, Intent(this, LoginActivity::class.java)))
            finish()
            return
        }

        requestNotificationPermission()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        updateBottomNavThemeColors()
        if (ThemeUtils.isGlacierTheme(this)) {
            com.example.unilink.utils.GlacierDecoration.apply(binding.navCard, 20f)
            com.example.unilink.utils.GlacierDecoration.apply(binding.fabUniAI, 24f)
            com.example.unilink.utils.GlacierDecoration.apply(binding.fabCreate, 24f)
        }
        // A deliberate local theme selection must not be replaced by a stale profile read.
        val themeAtLaunch = ThemeUtils.getSelectedTheme(this)

        ViewCompat.setOnApplyWindowInsetsListener(binding.mainRoot) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val lp = binding.navCard.layoutParams as android.view.ViewGroup.MarginLayoutParams
            lp.bottomMargin = 0
            binding.navCard.setContentPadding(systemBars.left, 0, systemBars.right, systemBars.bottom)
            lp.height = (64 * resources.displayMetrics.density).toInt() + systemBars.bottom
            binding.navCard.layoutParams = lp
            insets
        }

        ViewCompat.setOnApplyWindowInsetsListener(binding.bottomNavigation) { v, insets ->
            v.setPadding(0, 0, 0, 0)
            insets
        }

        userRepository.getCurrentUser { user ->
            if (isFinishing || isDestroyed) return@getCurrentUser
            val isPro = user?.isPremium ?: false
            binding.auraParticles.setPremiumMode(isPro)

            val localTheme = ThemeUtils.getSelectedTheme(this)
            val remoteTheme = user?.appTheme

            if (!remoteTheme.isNullOrEmpty() && remoteTheme != localTheme && localTheme == themeAtLaunch && !ThemeUtils.hasLocalThemeSelection(this)) {
                ThemeUtils.applyRemoteTheme(this, remoteTheme)
                recreate()
            }
        }

        setupNavigation(savedInstanceState)
        setupClickListeners()

        // Background AI Hackathon Research Agent
        lifecycleScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            com.example.unilink.agents.HackathonResearcherAgent.startResearchInBackground(this@MainActivity)
        }
        // Application lifecycle owns presence; avoid competing writes during activity transitions.
        checkAndRequestPermissions()
        com.example.unilink.services.FcmService.subscribeToGlobalUpdates()
        refreshFcmTokenOnLaunch()
        checkForAppUpdates()
        openNotificationInbox(intent)
        openCampusDestination(intent)
    }

    private fun openCampusDestination(source: Intent) {
        if (auth.currentUser == null || !::binding.isInitialized) return
        if (ThemeUtils.isAppLockEnabled(this) && !ThemeUtils.isBiometricSessionPassed()) {
            startActivity(com.example.unilink.utils.CampusLink.forward(source, Intent(this, SplashActivity::class.java)))
            finish()
            return
        }
        val route = com.example.unilink.utils.CampusLink.consume(source) ?: return
        when (route) {
            "teams" -> startActivity(Intent(this, TeamSquadsHubActivity::class.java))
            "clubs" -> startActivity(Intent(this, ClubsActivity::class.java))
            "notifications" -> startActivity(Intent(this, NotificationsActivity::class.java))
            "messages" -> openMainTab(R.id.nav_messages)
            else -> when {
                route.startsWith("team/") -> startActivity(Intent(this, ProjectDetailsActivity::class.java)
                    .putExtra("projectId", route.removePrefix("team/")))
                route.startsWith("chat/") -> openSharedChat(route.removePrefix("chat/"))
                route.startsWith("live/") -> startActivity(Intent(this, LiveStreamActivity::class.java)
                    .putExtra("channelId", route.removePrefix("live/")))
            }
        }
    }

    private fun openSharedChat(chatId: String) {
        val uid = auth.currentUser?.uid ?: return
        com.google.firebase.firestore.FirebaseFirestore.getInstance()
            .collection("chats").document(chatId)
            .get(com.google.firebase.firestore.Source.SERVER)
            .addOnCompleteListener(this) { task ->
                if (isFinishing || isDestroyed || auth.currentUser?.uid != uid) return@addOnCompleteListener
                if (ThemeUtils.isAppLockEnabled(this) && !ThemeUtils.isBiometricSessionPassed()) return@addOnCompleteListener
                val doc = if (task.isSuccessful) task.result else null
                val participants = (doc?.get("participants") as? List<*>)?.filterIsInstance<String>().orEmpty()
                val group = doc?.getBoolean("isGroup") == true
                val peer = participants.firstOrNull { it != uid }
                if (doc?.exists() != true || uid !in participants || (!group && (peer == null || participants.distinct().size != 2))) {
                    android.widget.Toast.makeText(this, "Conversation unavailable", android.widget.Toast.LENGTH_SHORT).show()
                    return@addOnCompleteListener
                }
                startActivity(Intent(this, ChatActivity::class.java)
                    .putExtra("chatId", chatId)
                    .putExtra("isGroup", group)
                    .putExtra("chatName", if (group) doc.getString("groupName") ?: "Group chat" else "Chat")
                    .putExtra("receiverId", if (group) "" else peer))
            }
    }

    private fun refreshFcmTokenOnLaunch() {
        com.example.unilink.services.FcmService.refreshToken()
    }

    private fun openNotificationInbox(intent: Intent) {
        if (intent.getBooleanExtra("openNotifications", false)) {
            intent.removeExtra("openNotifications")
            startActivity(Intent(this, NotificationsActivity::class.java))
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (auth.currentUser != null) {
            openCampusDestination(intent)
            if (!isFinishing) openNotificationInbox(intent)
        } else if (com.example.unilink.utils.CampusLink.destination(intent) != null) {
            startActivity(com.example.unilink.utils.CampusLink.forward(intent, Intent(this, LoginActivity::class.java)))
            finish()
        }
    }

    private fun checkAndRequestPermissions() {
        if (!LocationHelper.hasLocationPermission(this)) {
            locationPermissionLauncher.launch(
                arrayOf(
                    android.Manifest.permission.ACCESS_FINE_LOCATION,
                    android.Manifest.permission.ACCESS_COARSE_LOCATION,
                ),
            )
        } else {
            fetchAndSaveUserLocation()
        }

    }

    private fun fetchAndSaveUserLocation() {
        if (!LocationHelper.hasLocationPermission(this)) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (lastLocationRefresh != 0L && now - lastLocationRefresh < 300000L) return
        lastLocationRefresh = now
        LocationHelper.getLastLocation(this) { lat, lng, city, state ->
            if (!isDestroyed && !isFinishing && lat != null && lng != null) {
                userRepository.updateUserLocation(lat, lng, city, state)
            }
        }
    }

    private fun updateBottomNavThemeColors() {
        try {
            val typedValue = android.util.TypedValue()
            theme.resolveAttribute(R.attr.accentColor, typedValue, true)
            val accentColor = typedValue.data

            theme.resolveAttribute(R.attr.textSecondaryColor, typedValue, true)
            val inactiveColor = typedValue.data

            val states = arrayOf(
                intArrayOf(android.R.attr.state_checked),
                intArrayOf(-android.R.attr.state_checked),
            )
            val colors = intArrayOf(
                accentColor,
                inactiveColor,
            )
            val colorStateList = android.content.res.ColorStateList(states, colors)

            binding.bottomNavigation.itemIconTintList = colorStateList
            binding.bottomNavigation.itemTextColor = colorStateList
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private fun observeNotifications() {
        unreadChatListener?.remove()
        unreadChatListener = com.example.unilink.repository.ChatRepository().observeTotalUnreadChatCount { unreadChatCount ->
            if (isDestroyed || isFinishing || !::binding.isInitialized) return@observeTotalUnreadChatCount
            val chatBadge = binding.bottomNavigation.getOrCreateBadge(R.id.nav_messages)
            if (unreadChatCount > 0) {
                chatBadge.isVisible = true
                chatBadge.number = unreadChatCount
            } else {
                chatBadge.isVisible = false
                binding.bottomNavigation.removeBadge(R.id.nav_messages)
            }
        }
    }

    private fun setupNavigation(savedInstanceState: Bundle?) {
        val validTabs = setOf(R.id.nav_home, R.id.nav_search, R.id.nav_projects, R.id.nav_messages)
        val restoredId = savedInstanceState?.getInt("main_tab", R.id.nav_home)?.takeIf { it in validTabs } ?: R.id.nav_home
        activeFragment = supportFragmentManager.findFragmentById(R.id.fragmentContainer)
        binding.bottomNavigation.selectedItemId = restoredId
        binding.bottomNavigation.setOnItemSelectedListener { item ->
            if (item.itemId == R.id.nav_profile) {
                com.example.unilink.utils.HapticUtils.playSelection(binding.bottomNavigation)
                startActivity(Intent(this, ProfileActivity::class.java))
                false
            } else if (item.itemId in validTabs) {
                switchTab(item.itemId)
            } else false
        }
        switchTab(restoredId)
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (binding.bottomNavigation.selectedItemId != R.id.nav_home) openMainTab(R.id.nav_home)
                else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    isEnabled = true
                }
            }
        })
    }

    fun openMainTab(id: Int) {
        if (id in setOf(R.id.nav_home, R.id.nav_search, R.id.nav_projects, R.id.nav_messages)) {
            if (binding.bottomNavigation.selectedItemId == id) switchTab(id)
            else binding.bottomNavigation.selectedItemId = id
        }
    }

    private fun switchTab(id: Int): Boolean {
        if (supportFragmentManager.isStateSaved) return false
        val tag = id.toString()
        val fragment = supportFragmentManager.findFragmentById(R.id.fragmentContainer)
        if (fragment?.tag != tag) {
            com.example.unilink.utils.HapticUtils.playSelection(binding.bottomNavigation)
            supportFragmentManager.beginTransaction()
                .setCustomAnimations(R.anim.fade_in_subtle, R.anim.fade_out_subtle)
                .replace(R.id.fragmentContainer, createFragment(id), tag)
                .commitNow()
        }
        activeFragment = supportFragmentManager.findFragmentById(R.id.fragmentContainer)
        binding.fabCreate.visibility = if (id == R.id.nav_home || id == R.id.nav_projects) android.view.View.VISIBLE else android.view.View.GONE
        binding.fabCreate.contentDescription = if (id == R.id.nav_projects) "Create team" else "Create post"
        return true
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (::binding.isInitialized) outState.putInt("main_tab", binding.bottomNavigation.selectedItemId)
        super.onSaveInstanceState(outState)
    }

    private fun createFragment(id: Int): Fragment {
        return when (id) {
            R.id.nav_home -> HomeFragment()
            R.id.nav_search -> SearchFragment()
            R.id.nav_projects -> ProjectsFragment()
            R.id.nav_messages -> MessagesFragment()
            else -> throw IllegalStateException("Invalid nav id")
        }
    }

    private fun setupClickListeners() {
        binding.fabCreate.setOnClickListener {
            if (binding.bottomNavigation.selectedItemId == R.id.nav_projects) {
                startActivity(Intent(this, CreateTeamActivity::class.java))
            } else {
                startActivity(Intent(this, CreatePostActivity::class.java))
            }
        }
        binding.fabUniAI.setOnClickListener { showAiAssistant() }
    }

    private fun updateOnlineStatus(online: Boolean) {
        val uid = auth.currentUser?.uid ?: return
        userRepository.setUserOnline(uid, online)
    }

    fun showAiAssistant(initialPrompt: String = "") {
        if (isFinishing || isDestroyed || aiDialog?.isShowing == true) return
        val dialog = BottomSheetDialog(this)
        aiDialog = dialog
        dialog.setOnDismissListener { aiDialog = null }
        val aiBinding = com.example.unilink.databinding.BottomSheetUniAiBinding.inflate(layoutInflater)
        dialog.setContentView(aiBinding.root)

        val adapter = com.example.unilink.adapters.AiChatAdapter()
        aiBinding.rvAiChat.layoutManager = androidx.recyclerview.widget.LinearLayoutManager(this)
        aiBinding.rvAiChat.adapter = adapter

        var processing = false
        val processInput: (String) -> Unit = { prompt ->
            if (prompt.isNotBlank() && !processing && dialog.isShowing) {
                adapter.addMessage(com.example.unilink.adapters.AiMessage(text = prompt, isUser = true))
                aiBinding.etAiInput.setText("")

                val agentResult = com.example.unilink.utils.NewtonAiAgent.parseAndExecuteCommand(this, prompt)
                when (agentResult) {
                    is com.example.unilink.utils.AgentExecutionResult.ExecutedAction -> {
                        adapter.addMessage(com.example.unilink.adapters.AiMessage(text = agentResult.message, isUser = false))
                        aiBinding.rvAiChat.smoothScrollToPosition(adapter.itemCount - 1)
                        com.example.unilink.utils.HapticUtils.playSelection(aiBinding.root)
                        dialog.dismiss()
                        if (!isFinishing && !isDestroyed) startActivity(agentResult.intent)
                    }
                    is com.example.unilink.utils.AgentExecutionResult.HandledByAi -> {
                        processing = true
                        aiBinding.btnAiSend.isEnabled = false
                        lifecycleScope.launch {
                            try {
                            val zeroGResp = com.example.unilink.zerog.ZeroGAiService.run0GInference(this@MainActivity, prompt)
                            if (!dialog.isShowing) return@launch
                            
                            // The current service generates local placeholder proof identifiers.
                            // Never present those identifiers as verified chain evidence.
                            val formatted0GResponse = zeroGResp.resultText + "\n\nVerification status: not independently verified."
                            adapter.addMessage(com.example.unilink.adapters.AiMessage(text = formatted0GResponse, isUser = false))
                            aiBinding.rvAiChat.smoothScrollToPosition(adapter.itemCount - 1)
                            aiBinding.tvZeroGCredits.text = "${String.format(java.util.Locale.US, "%.3f", zeroGResp.remainingCredits)} iAI Credits"
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                if (dialog.isShowing) {
                                    adapter.addMessage(com.example.unilink.adapters.AiMessage(text = "NewtonAI could not complete the request. Please try again.", isUser = false))
                                    aiBinding.rvAiChat.smoothScrollToPosition(adapter.itemCount - 1)
                                }
                            } finally {
                                processing = false
                                if (dialog.isShowing) aiBinding.btnAiSend.isEnabled = true
                            }
                        }
                    }
                }
            }
        }

        adapter.addMessage(com.example.unilink.adapters.AiMessage(text = "Welcome to NewtonAI. Ask a question or use a campus shortcut.", isUser = false))
        aiBinding.btnAiSend.setOnClickListener {
                val text = aiBinding.etAiInput.text.toString().trim()
                processInput(text)
            }

            // Bind Quick Action Chips
            aiBinding.chipStartStream.setOnClickListener { processInput("start a live stream") }
            aiBinding.chipPostBarter.setOnClickListener { processInput("post a barter item") }
            aiBinding.chipFindTeam.setOnClickListener { processInput("find a team") }
            aiBinding.chipPostDoubt.setOnClickListener { processInput("ask a doubt") }
            aiBinding.chipFocusRoom.setOnClickListener { processInput("open focus room") }
            aiBinding.chipNearbyRadar.setOnClickListener { processInput("scan nearby radar") }
            aiBinding.chipLeaderboard.setOnClickListener { processInput("check leaderboard") }
            aiBinding.chipVaultNotes.setOnClickListener { processInput("open notes vault") }
            aiBinding.chipRandomMatch.setOnClickListener { processInput("start random match") }
        dialog.show()
        if (initialPrompt.isNotBlank()) {
            aiBinding.etAiInput.setText(initialPrompt)
            aiBinding.etAiInput.setSelection(aiBinding.etAiInput.text.length)
        }
    }

    fun showAiAssistantWithPrompt(initialPrompt: String) {
        showAiAssistant(initialPrompt)
    }

    private fun checkForAppUpdates() {
        val prefs = getSharedPreferences("unilink_update_prefs", MODE_PRIVATE)

        val db = com.google.firebase.firestore.FirebaseFirestore.getInstance()
        db.collection("app_config").document("update_info")
            .get()
            .addOnSuccessListener { snapshot ->
                if (isFinishing || isDestroyed || snapshot == null || !snapshot.exists()) return@addOnSuccessListener

                val latestVersionCode = (snapshot.getLong("minVersionCode") ?: 1L).toInt()
                val updateTitle = snapshot.getString("updateTitle") ?: "New Version Available 🚀"
                val updateMessage = snapshot.getString("updateMessage") ?: "A new version of UniLink is available with important fixes and features. Tap below to download from Google Drive!"
                val updateUrl = snapshot.getString("updateUrl")
                val isForceUpdate = snapshot.getBoolean("isForceUpdate") ?: false

                val currentVersionCode = com.example.unilink.BuildConfig.VERSION_CODE
                val lastDismissedVersion = prefs.getInt("last_dismissed_version_code", 0)

                if (latestVersionCode > currentVersionCode && (isForceUpdate || latestVersionCode > lastDismissedVersion) && !updateUrl.isNullOrEmpty() && android.net.Uri.parse(updateUrl).scheme == "https") {
                    showUpdateDialog(latestVersionCode, updateTitle, updateMessage, updateUrl, isForceUpdate)
                }
            }
    }

    private fun showUpdateDialog(versionCode: Int, title: String, message: String, url: String, isForce: Boolean) {
        if (isFinishing || isDestroyed) return

        val builder = androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setCancelable(!isForce)
            .setPositiveButton("Download Update 🚀") { _, _ ->
                try {
                    val intent = Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))
                    startActivity(intent)
                } catch (_: Exception) {
                    android.widget.Toast.makeText(this, "Opening browser for update...", android.widget.Toast.LENGTH_SHORT).show()
                }
            }

        if (!isForce) {
            builder.setNegativeButton("Later") { _, _ ->
                getSharedPreferences("unilink_update_prefs", MODE_PRIVATE).edit()
                    .putInt("last_dismissed_version_code", versionCode).apply()
            }
        }

        builder.show()
    }

    override fun onStart() {
        super.onStart()
        if (::binding.isInitialized && auth.currentUser != null) observeNotifications()
    }

    override fun onStop() {
        unreadChatListener?.remove()
        unreadChatListener = null
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        if (!::binding.isInitialized) return
        updateBottomNavThemeColors()
        fetchAndSaveUserLocation()
        if (ThemeUtils.checkAndRecreateIfThemeChanged(this, appliedThemeName)) {
            appliedThemeName = ThemeUtils.getSelectedTheme(this)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        unreadChatListener?.remove()
        aiDialog?.dismiss()
    }
}
