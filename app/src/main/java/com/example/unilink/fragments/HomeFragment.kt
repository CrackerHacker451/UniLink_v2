package com.example.unilink.fragments

import android.animation.LayoutTransition
import android.animation.ValueAnimator
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.AlphaAnimation
import android.view.animation.Animation
import android.view.animation.AnimationUtils
import android.view.animation.TranslateAnimation
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.ViewCompat
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.DefaultItemAnimator
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.unilink.R
import com.example.unilink.activities.*
import com.example.unilink.adapters.*
import com.example.unilink.databinding.FragmentHomeBinding
import com.example.unilink.models.*
import com.example.unilink.repository.*
import com.example.unilink.utils.HapticUtils
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration

class HomeFragment : Fragment() {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    private val liveFeedRepository = LiveFeedRepository()
    private val userRepository = UserRepository()
    private val doubtRepository = DoubtRepository()
    private val duelRepository = DuelRepository()
    private val chatRepository = ChatRepository()
    private val notificationRepository = NotificationRepository()

    private var coinListener: ListenerRegistration? = null
    private var coinAuthListener: FirebaseAuth.AuthStateListener? = null
    private var walletUid: String? = null
    private var walletBalance: Long? = null
    private var walletBalanceIsCached = false
    private var walletUnavailable = false
    private var walletDialog: android.app.Dialog? = null
    private var renderWallet: (() -> Unit)? = null
    private var feedListener: ListenerRegistration? = null
    private var highlightsDialog: android.app.Dialog? = null
    private var renderHighlights: (() -> Unit)? = null
    private var latestFeed: List<Post>? = null
    private var feedLoadFailed = false
    private val postBatchSize = 24
    private var visiblePostLimit = postBatchSize
    private var mayHaveOlderPosts = false
    private var expandingFeed = false
    private var storiesListener: ListenerRegistration? = null
    private var doubtsListener: ListenerRegistration? = null
    private var duelsListener: ListenerRegistration? = null
    private var notificationListener: ListenerRegistration? = null

    private lateinit var postAdapter: PostAdapter
    private lateinit var homeDoubtAdapter: DoubtAdapter
    private lateinit var storyAdapter: StoryAdapter

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        setupUI()

        ViewCompat.setOnApplyWindowInsetsListener(binding.swipeRefreshHome) { _, insets ->
            binding.swipeRefreshHome.updatePadding(top = insets.getInsets(WindowInsetsCompat.Type.systemBars()).top)
            insets
        }

        setupAdapters()
        setupClickListeners()
        fetchFeed()
        setupRefreshLayout()
        observeNotifications()
    }

    private fun setupAdapters() {
        postAdapter = PostAdapter()
        binding.rvActivityFeed.apply {
            layoutManager = LinearLayoutManager(context)
            adapter = postAdapter
            setHasFixedSize(true)
            setItemViewCacheSize(8)
            overScrollMode = View.OVER_SCROLL_NEVER
            addOnScrollListener(object : androidx.recyclerview.widget.RecyclerView.OnScrollListener() {
                override fun onScrolled(list: androidx.recyclerview.widget.RecyclerView, dx: Int, dy: Int) {
                    if (dy <= 0) return
                    val last = (list.layoutManager as? LinearLayoutManager)
                        ?.findLastVisibleItemPosition() ?: return
                    if (last >= 0 && last >= postAdapter.itemCount - 4) showOlderPosts()
                }
            })
            itemAnimator = androidx.recyclerview.widget.DefaultItemAnimator().apply {
                supportsChangeAnimations = false
            }
        }
    }

    private fun setupRefreshLayout() {
        binding.swipeRefreshHome.apply {
            setOnRefreshListener {
                expandingFeed = false
                fetchFeed()
                postDelayed({
                    _binding?.swipeRefreshHome?.isRefreshing = false
                }, 10000)
            }
            setColorSchemeResources(R.color.cyan_brand, R.color.purple_brand)
        }
    }

    private fun observeNotifications() {
        notificationListener?.remove()
        notificationListener = notificationRepository.observeNotifications { notifications ->
            val unreadCount = notifications.count { !it.isRead }
            _binding?.tvNotificationCount?.apply {
                isVisible = unreadCount > 0
                text = if (unreadCount > 9) "9+" else unreadCount.toString()
            }
        }
    }

    private fun setupUI() {
        val auth = FirebaseAuth.getInstance()
        coinAuthListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            if (_binding == null) return@AuthStateListener
            val uid = firebaseAuth.currentUser?.uid
            if (uid == walletUid && coinListener != null) return@AuthStateListener
            coinListener?.remove()
            coinListener = null
            if (uid != walletUid) walletDialog?.dismiss()
            walletUid = uid
            walletBalance = null
            walletBalanceIsCached = false
            walletUnavailable = uid == null
            updateWalletUi()
            if (uid != null) {
                coinListener = FirebaseFirestore.getInstance().collection("users").document(uid)
                    .addSnapshotListener(com.google.firebase.firestore.MetadataChanges.INCLUDE) { snapshot, error ->
                        if (_binding == null || walletUid != uid || FirebaseAuth.getInstance().currentUser?.uid != uid) {
                            return@addSnapshotListener
                        }
                        if (error != null) {
                            walletUnavailable = true
                            updateWalletUi()
                            return@addSnapshotListener
                        }
                        if (snapshot == null || snapshot.metadata.hasPendingWrites()) return@addSnapshotListener
                        val cached = snapshot.metadata.isFromCache
                        if (cached && (!snapshot.exists() || walletBalance != null)) return@addSnapshotListener
                        val coins = if (snapshot.exists()) {
                            (snapshot.get("uniCoins") as? Number)?.toLong()
                                ?: if (!snapshot.contains("uniCoins")) 0L else null
                        } else null
                        walletBalance = coins
                        walletBalanceIsCached = cached
                        walletUnavailable = coins == null
                        if (!cached && coins != null) recordConfirmedWalletBalance(uid, coins)
                        updateWalletUi()
                    }
            }
        }.also { auth.addAuthStateListener(it) }
    }

    private fun formatWalletBalance(value: Long): String =
        java.text.NumberFormat.getIntegerInstance().format(value)

    private fun updateWalletUi() {
        val binding = _binding ?: return
        val label = walletBalance?.let(::formatWalletBalance)
        binding.tvHeaderUniCoins.text = label ?: "—"
        binding.cardHeaderStats.contentDescription = if (label == null) {
            "Open UniCoins Wallet"
        } else {
            "Open UniCoins Wallet. Balance: $label"
        }
        renderWallet?.invoke()
    }

    private fun walletPrefs(): android.content.SharedPreferences? =
        context?.getSharedPreferences("observed_unicoin_wallet", android.content.Context.MODE_PRIVATE)

    private fun readWalletHistory(uid: String): org.json.JSONArray = runCatching {
        org.json.JSONArray(walletPrefs()?.getString("history_$uid", "[]") ?: "[]")
    }.getOrElse { org.json.JSONArray() }

    private fun recordConfirmedWalletBalance(uid: String, balance: Long) {
        val prefs = walletPrefs() ?: return
        val key = "balance_$uid"
        val previous = if (prefs.contains(key)) prefs.getLong(key, balance) else null
        if (previous == balance) return
        val editor = prefs.edit().putLong(key, balance)
        if (previous != null) {
            val previousHistory = readWalletHistory(uid)
            val history = org.json.JSONArray().put(org.json.JSONObject()
                .put("difference", balance - previous)
                .put("balance", balance)
                .put("observedAt", System.currentTimeMillis()))
            for (i in 0 until minOf(previousHistory.length(), 49)) {
                previousHistory.optJSONObject(i)?.let { history.put(it) }
            }
            editor.putString("history_$uid", history.toString())
        }
        editor.apply()
    }

    private fun showUniCoinsWallet() {
        val ctx = context ?: return
        if (walletDialog?.isShowing == true) return
        val dialog = android.app.Dialog(ctx)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        val padding = (20 * resources.displayMetrics.density).toInt()
        val root = android.widget.LinearLayout(ctx).apply {
            orientation = android.widget.LinearLayout.VERTICAL
        }
        val toolbar = com.google.android.material.appbar.MaterialToolbar(ctx).apply {
            title = "UniCoins Wallet"
            setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
            setNavigationContentDescription("Back")
            setNavigationOnClickListener { dialog.dismiss() }
        }
        root.addView(toolbar, android.widget.LinearLayout.LayoutParams(match, wrap))
        val scroll = android.widget.ScrollView(ctx)
        val content = android.widget.LinearLayout(ctx).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding(padding, padding, padding, padding)
        }
        scroll.addView(content)
        root.addView(scroll, android.widget.LinearLayout.LayoutParams(match, 0, 1f))

        fun label(value: String, size: Float, heading: Boolean = false): TextView = TextView(ctx).apply {
            text = value
            textSize = size
            setPadding(0, padding / 3, 0, padding / 3)
            if (heading) setTypeface(typeface, android.graphics.Typeface.BOLD)
        }

        content.addView(label("Current balance", 15f, true))
        val balance = label("—", 32f, true)
        balance.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        content.addView(balance)
        val state = label("", 13f)
        content.addView(state)
        content.addView(com.google.android.material.button.MaterialButton(ctx).apply {
            text = "Campus Streak Rewards"
            setOnClickListener {
                dialog.dismiss()
                showStreakModal()
            }
        })
        content.addView(label("Balance history", 20f, true))
        content.addView(label(
            "Changes confirmed by Firebase while using this device. Changes between visits may appear as one entry.",
            13f
        ))
        val entries = android.widget.LinearLayout(ctx).apply {
            orientation = android.widget.LinearLayout.VERTICAL
        }
        content.addView(entries)
        renderWallet = {
            val amount = walletBalance
            balance.text = amount?.let { "${formatWalletBalance(it)} UniCoins" } ?: "—"
            state.text = when {
                walletUnavailable && amount != null -> "Showing the last available balance."
                walletUnavailable -> "Balance unavailable."
                walletBalanceIsCached -> "Saved balance. Waiting for sync."
                amount == null -> "Loading balance…"
                else -> ""
            }
            state.isVisible = state.text.isNotEmpty()
            entries.removeAllViews()
            val history = walletUid?.let(::readWalletHistory) ?: org.json.JSONArray()
            if (history.length() == 0) entries.addView(label("No balance changes recorded yet.", 14f))
            val dateFormat = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
            for (i in 0 until history.length()) {
                val entry = history.optJSONObject(i) ?: continue
                val difference = entry.optLong("difference")
                val signed = (if (difference > 0) "+" else "") + formatWalletBalance(difference)
                val remaining = formatWalletBalance(entry.optLong("balance"))
                val date = dateFormat.format(java.util.Date(entry.optLong("observedAt")))
                entries.addView(label("$signed UniCoins · Balance $remaining\nObserved $date", 14f))
            }
        }
        dialog.setOnDismissListener {
            renderWallet = null
            walletDialog = null
        }
        walletDialog = dialog
        renderWallet?.invoke()
        dialog.setContentView(root)
        dialog.show()
        dialog.window?.setLayout(match, match)
    }

    private fun setupClickListeners() {
        binding.btnCampusClubs.setOnClickListener { navigateTo(ClubsActivity::class.java, it) }

        binding.btnSparklesHighlights.contentDescription = "Campus Life Highlights"
        binding.btnSparklesHighlights.setOnClickListener {
            HapticUtils.playSelection(it)
            showCampusHighlights()
        }

        binding.btnLeaderboardHeader.setOnClickListener {
            HapticUtils.playSelection(it)
            navigateTo(LeaderboardActivity::class.java, it)
        }

        binding.cardHeaderStats.isFocusable = true
        binding.cardHeaderStats.setOnClickListener {
            HapticUtils.playSelection(it)
            showUniCoinsWallet()
        }

        binding.btnEyeComfort.setOnClickListener {
            HapticUtils.playSelection(it)
            Toast.makeText(context, "🔆 Eye Comfort Warm Tint Toggled!", Toast.LENGTH_SHORT).show()
        }

        binding.btnNotifications.setOnClickListener {
            navigateTo(NotificationsActivity::class.java, it)
        }

        binding.btnMenuDrawer.setOnClickListener {
            HapticUtils.playSelection(it)
            showCampusDashboardSheet()
        }
    }

    private fun showWhatsappPopupMenu(view: View) {
        val ctx = context ?: return
        val popup = androidx.appcompat.widget.PopupMenu(ctx, view)
        popup.menu.add(0, 1, 0, "👥 New Hackathon Squad / Group")
        popup.menu.add(0, 2, 1, "⚡ SpeedLink 1080p Match")
        popup.menu.add(0, 3, 2, "📡 Campus Radar")
        popup.menu.add(0, 4, 3, "🎪 Campus Arena & Live Stage")
        popup.menu.add(0, 5, 4, "🌐 World ID Human Verification")
        popup.menu.add(0, 6, 5, "🪙 Daily Rewards & Pro Pass")
        popup.menu.add(0, 7, 6, "🤖 UniAI Study Copilot")
        popup.menu.add(0, 8, 7, "⚙️ Settings")

        popup.setOnMenuItemClickListener { item ->
            HapticUtils.playSelection(view)
            when (item.itemId) {
                1 -> startActivity(Intent(ctx, CreateTeamActivity::class.java))
                2 -> startActivity(Intent(ctx, RandomMatchActivity::class.java))
                3 -> startActivity(Intent(ctx, NearbyStudentsActivity::class.java))
                4 -> startActivity(Intent(ctx, com.example.unilink.activities.CampusArenaActivity::class.java))
                5 -> startActivity(Intent(ctx, ProfileActivity::class.java))
                6 -> showStreakModal()
                7 -> (activity as? MainActivity)?.showAiAssistant()
                8 -> startActivity(Intent(ctx, SettingsActivity::class.java))
            }
            true
        }
        popup.show()
    }

    private fun showCampusHighlights() {
        val ctx = context ?: return
        if (highlightsDialog?.isShowing == true) return
        val dialog = android.app.Dialog(ctx)
        dialog.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)

        val root = android.widget.LinearLayout(ctx).apply {
            orientation = android.widget.LinearLayout.VERTICAL
        }
        val toolbar = com.google.android.material.appbar.MaterialToolbar(ctx).apply {
            title = "Campus Life Highlights"
            setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material)
            setNavigationContentDescription("Back")
            setNavigationOnClickListener { dialog.dismiss() }
        }
        val state = TextView(ctx).apply {
            val pad = (16 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad)
        }
        val adapter = PostAdapter()
        val list = androidx.recyclerview.widget.RecyclerView(ctx).apply {
            layoutManager = LinearLayoutManager(ctx)
            this.adapter = adapter
        }
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        val wrap = ViewGroup.LayoutParams.WRAP_CONTENT
        root.addView(toolbar, android.widget.LinearLayout.LayoutParams(match, wrap))
        root.addView(state, android.widget.LinearLayout.LayoutParams(match, wrap))
        root.addView(list, android.widget.LinearLayout.LayoutParams(match, 0, 1f))

        renderHighlights = {
            val posts = latestFeed
            val highlights = posts.orEmpty().take(12)
            adapter.submitList(highlights)
            state.isVisible = highlights.isEmpty()
            state.text = when {
                feedLoadFailed -> "Could not load highlights. Refresh Home and try again."
                posts == null -> "Loading campus highlights…"
                else -> "No campus highlights yet."
            }
        }
        dialog.setContentView(root)
        dialog.setOnDismissListener {
            list.adapter = null
            renderHighlights = null
            highlightsDialog = null
        }
        highlightsDialog = dialog
        renderHighlights?.invoke()
        dialog.show()
        dialog.window?.setLayout(match, match)
    }

    private fun showCampusDashboardSheet() {
        val ctx = context ?: return
        val dialogView = layoutInflater.inflate(R.layout.dialog_campus_dashboard, null)
        val dialog = com.google.android.material.bottomsheet.BottomSheetDialog(ctx)
        dialog.setContentView(dialogView)

        dialogView.findViewById<View>(R.id.btnCloseDashboard)?.setOnClickListener { dialog.dismiss() }

        dialogView.findViewById<View>(R.id.cardDashSpeedLink)?.setOnClickListener {
            HapticUtils.playSelection(it)
            dialog.dismiss()
            startActivity(Intent(ctx, RandomMatchActivity::class.java))
        }

        dialogView.findViewById<View>(R.id.cardDashDareDrop)?.setOnClickListener {
            HapticUtils.playSelection(it)
            dialog.dismiss()
            startActivity(Intent(ctx, com.example.unilink.activities.DareDropActivity::class.java))
        }

        dialogView.findViewById<View>(R.id.cardDashRadar)?.setOnClickListener {
            HapticUtils.playSelection(it)
            dialog.dismiss()
            startActivity(Intent(ctx, NearbyStudentsActivity::class.java))
        }

        dialogView.findViewById<View>(R.id.cardDashArena)?.setOnClickListener {
            HapticUtils.playSelection(it)
            dialog.dismiss()
            startActivity(Intent(ctx, com.example.unilink.activities.CampusArenaActivity::class.java))
        }

        dialogView.findViewById<View>(R.id.cardDashBroadcast)?.setOnClickListener {
            HapticUtils.playSelection(it)
            dialog.dismiss()
            startActivity(Intent(ctx, LiveStreamActivity::class.java))
        }

        dialogView.findViewById<View>(R.id.cardDashBarter)?.setOnClickListener {
            HapticUtils.playSelection(it)
            dialog.dismiss()
            startActivity(Intent(ctx, BarterBlockActivity::class.java))
        }

        dialogView.findViewById<View>(R.id.cardDashDoubts)?.setOnClickListener {
            HapticUtils.playSelection(it)
            dialog.dismiss()
            startActivity(Intent(ctx, DoubtBoardActivity::class.java))
        }

        dialogView.findViewById<View>(R.id.cardDashFocus)?.setOnClickListener {
            HapticUtils.playSelection(it)
            dialog.dismiss()
            startActivity(Intent(ctx, FocusRoomActivity::class.java))
        }

        dialogView.findViewById<View>(R.id.cardDashVault)?.setOnClickListener {
            HapticUtils.playSelection(it)
            dialog.dismiss()
            startActivity(Intent(ctx, VaultActivity::class.java))
        }

        dialog.show()
    }

    private fun showComposeBottomSheet(content: @androidx.compose.runtime.Composable (com.google.android.material.bottomsheet.BottomSheetDialog) -> Unit) {
        val ctx = context ?: return
        val dialog = com.google.android.material.bottomsheet.BottomSheetDialog(ctx)
        val composeView = ComposeView(ctx).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent {
                content(dialog)
            }
        }
        dialog.setContentView(composeView)

        dialog.findViewById<View>(com.google.android.material.R.id.container)?.let { container ->
            container.setViewTreeLifecycleOwner(viewLifecycleOwner)
            container.setViewTreeViewModelStoreOwner(this)
            container.setViewTreeSavedStateRegistryOwner(this)
        }

        dialog.show()
    }

    private fun showDay7ProofOfHumanGate(onVerified: () -> Unit) {
        val act = activity ?: return
        showComposeBottomSheet { dialog ->
            val viewModel = com.example.unilink.worldid.NewtonsLobbyTrustViewModel(act.application)
            viewModel.resetState()
            com.example.unilink.worldid.NewtonsLobbyTrustSheet(
                projectId = "day7_streak_${System.currentTimeMillis()}",
                projectTitle = "Day 7 Streak Gate (+150 UniCoins)",
                tier = com.example.unilink.worldid.CredentialTier.PROOF_OF_HUMAN,
                viewModel = viewModel,
                onVerifiedSuccess = {
                    dialog.dismiss()
                    onVerified()
                },
                onClose = { dialog.dismiss() }
            )
        }
    }

    private fun showStreakModal() {
        val ctx = context ?: return
        val dialogView = layoutInflater.inflate(R.layout.dialog_streak_rewards, null)
        val dialog = AlertDialog.Builder(ctx).setView(dialogView).create()

        val btnClose = dialogView.findViewById<TextView>(R.id.btnCloseStreak)
        val btnClaim = dialogView.findViewById<com.google.android.material.button.MaterialButton>(R.id.btnClaimStreakBonus)

        btnClose?.setOnClickListener { dialog.dismiss() }

        btnClaim?.setOnClickListener { v ->
            HapticUtils.playSuccess(v)
            showDay7ProofOfHumanGate {
                userRepository.addUniCoins(150) { success ->
                    if (success) {
                        Toast.makeText(ctx, "🔥 Day 7 Streak Claimed! Human Verified! +150 UniCoins Added! 🌐", Toast.LENGTH_LONG).show()
                        dialog.dismiss()
                    }
                }
            }
        }

        dialog.show()
    }

    private fun showProPassDialog() {
        val ctx = context ?: return
        val dialog = AlertDialog.Builder(ctx).create()
        val dialogBinding = com.example.unilink.databinding.DialogPremiumPurchaseBinding.inflate(layoutInflater)
        dialog.setView(dialogBinding.root)

        dialogBinding.btnNextStep.setOnClickListener {
            dialogBinding.llPaymentStep.visibility = View.GONE
            dialogBinding.llVerificationStep.visibility = View.VISIBLE
        }

        dialogBinding.btnBackToPay.setOnClickListener {
            dialogBinding.llVerificationStep.visibility = View.GONE
            dialogBinding.llPaymentStep.visibility = View.VISIBLE
        }

        dialogBinding.btnSubmitVerification.setOnClickListener { v ->
            HapticUtils.playSuccess(v)
            userRepository.redeemPremiumCode("UNILINKPRO") { success, msg ->
                if (success) {
                    Toast.makeText(ctx, "👑 Pro Pass Verified & Activated! +500 UniCoins Added!", Toast.LENGTH_LONG).show()
                    dialog.dismiss()
                } else {
                    Toast.makeText(ctx, msg ?: "Verification failed", Toast.LENGTH_SHORT).show()
                }
            }
        }

        dialogBinding.btnApplyPromo.setOnClickListener { v ->
            HapticUtils.playSuccess(v)
            val code = dialogBinding.etPromoCode.text.toString().trim().ifEmpty { "UNILINKPRO" }
            userRepository.redeemPremiumCode(code) { success, msg ->
                Toast.makeText(ctx, msg ?: if (success) "Pro Pass Unlocked! ✨" else "Invalid Code", Toast.LENGTH_SHORT).show()
                if (success) dialog.dismiss()
            }
        }

        dialogBinding.btnHaveCode.setOnClickListener {
            dialogBinding.llPromoArea.visibility = View.VISIBLE
        }

        dialog.show()
    }

    private fun navigateTo(clazz: Class<*>, view: View? = null) {
        view?.let { HapticUtils.playSelection(it) }
        startActivity(Intent(context, clazz))
    }

    private fun showOlderPosts() {
        if (!mayHaveOlderPosts || expandingFeed || _binding == null) return
        expandingFeed = true
        fetchFeed(visiblePostLimit + postBatchSize)
    }

    private fun fetchFeed(limit: Int = visiblePostLimit) {
        val extending = limit > visiblePostLimit
        feedListener?.remove()
        feedListener = liveFeedRepository.observeHomePage(limit, onError = {
            expandingFeed = false
            feedLoadFailed = true
            renderHighlights?.invoke()
            _binding?.let { binding ->
                binding.swipeRefreshHome.isRefreshing = false
                binding.tvFeedState.text = if (extending) "Could not load older posts. Tap to retry."
                    else "Could not refresh campus feed. Pull down to retry."
                binding.tvFeedState.isVisible = true
                binding.tvFeedState.setOnClickListener(if (extending) View.OnClickListener { showOlderPosts() } else null)
            }
        }) { posts, mayHaveOlder, fromCache ->
            val binding = _binding ?: return@observeHomePage
            // A sparse cache must not hide already displayed posts or end pagination.
            if (fromCache && posts.size < latestFeed.orEmpty().size) return@observeHomePage
            if (!fromCache) {
                visiblePostLimit = limit
                mayHaveOlderPosts = mayHaveOlder
                expandingFeed = false
                binding.swipeRefreshHome.isRefreshing = false
            }
            latestFeed = posts
            feedLoadFailed = false
            renderHighlights?.invoke()
            val canLookFurther = posts.isEmpty() && mayHaveOlderPosts
            binding.tvFeedState.text = when {
                expandingFeed -> "Loading older posts…"
                canLookFurther -> "No posts in this batch. Tap to check older posts."
                posts.isEmpty() && fromCache -> "Loading campus posts…"
                else -> "No campus posts yet. Be the first to share an update."
            }
            binding.tvFeedState.isVisible = posts.isEmpty()
            binding.tvFeedState.setOnClickListener(if (canLookFurther) View.OnClickListener { showOlderPosts() } else null)
            binding.rvActivityFeed.visibility = View.VISIBLE
            postAdapter.submitList(posts)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        coinAuthListener?.let { FirebaseAuth.getInstance().removeAuthStateListener(it) }
        coinAuthListener = null
        coinListener?.remove()
        coinListener = null
        walletDialog?.dismiss()
        walletUid = null
        walletBalance = null
        feedListener?.remove()
        notificationListener?.remove()
        highlightsDialog?.dismiss()
        latestFeed = null
        feedLoadFailed = false
        visiblePostLimit = postBatchSize
        mayHaveOlderPosts = false
        expandingFeed = false
        _binding = null
    }
}
