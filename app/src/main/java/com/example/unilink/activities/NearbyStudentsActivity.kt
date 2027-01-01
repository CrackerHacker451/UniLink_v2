package com.example.unilink.activities

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.GridLayoutManager
import com.example.unilink.R
import com.example.unilink.adapters.StudentGridAdapter
import com.example.unilink.databinding.ActivityNearbyStudentsBinding
import com.example.unilink.models.User
import com.example.unilink.repository.UserRepository
import com.example.unilink.utils.HapticUtils
import com.example.unilink.utils.ImageLoaderUtils
import com.example.unilink.utils.ThemeUtils
import com.google.android.material.bottomsheet.BottomSheetDialog

class NearbyStudentsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityNearbyStudentsBinding
    private val userRepository = UserRepository()
    private lateinit var adapter: StudentGridAdapter
    private var allUsersList: List<User> = emptyList()
    private var selectedFilter: String = "All"

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeUtils.applyTheme(this)
        super.onCreate(savedInstanceState)
        binding = ActivityNearbyStudentsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.appBar.updatePadding(top = systemBars.top)
            binding.rvNearby.updatePadding(bottom = systemBars.bottom)
            insets
        }

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.setDisplayShowTitleEnabled(true)
        binding.toolbar.title = "Campus discovery"
        binding.toolbar.setNavigationOnClickListener { finish() }

        setupRecyclerView()
        performRadarSearch()

        binding.cardRadar.setOnClickListener {
            HapticUtils.playSelection(it)
            performRadarSearch()
        }

        binding.btnGlobalSearch.setOnClickListener {
            HapticUtils.playSelection(it)
            performRadarSearch()
        }
    }

    private fun setupRecyclerView() {
        adapter = StudentGridAdapter { user ->
            showTapToConnectSheet(user)
        }
        binding.rvNearby.apply {
            layoutManager = GridLayoutManager(this@NearbyStudentsActivity, 2)
            adapter = this@NearbyStudentsActivity.adapter
            setHasFixedSize(true)
            setItemViewCacheSize(25)
        }
    }

    private fun performRadarSearch() {
        binding.viewRadarScan.visibility = View.VISIBLE
        binding.tvStatus.text = "Loading student profiles…"
        binding.tvSubStatus.text = "Uses shared profiles only"

        val viewer = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid ?: return
        userRepository.getAllUsers { users ->
            if (isFinishing || isDestroyed ||
                com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid != viewer) return@getAllUsers
            allUsersList = users.filter { it.uid != viewer && !it.isIncognito && viewer !in it.blockedUsers }
                .map { it.copy(distanceKm = null) }
            applyFilter(selectedFilter)
        }
    }

    private fun applyFilter(filter: String) {
        selectedFilter = filter
        val filtered = when (filter) {
            "Coding" -> allUsersList.filter { u -> u.skills.any { s -> s.contains("code", true) || s.contains("dev", true) || s.contains("java", true) || s.contains("python", true) } }
            "UI/UX" -> allUsersList.filter { u -> u.skills.any { s -> s.contains("ui", true) || s.contains("ux", true) || s.contains("figma", true) || s.contains("design", true) } }
            "Hire Me" -> allUsersList.filter { u -> u.hireMe }
            else -> allUsersList
        }

        binding.tvStatus.text = "Campus (${filtered.size} builders)"
        binding.tvSubStatus.text = "Tap any builder to connect"
        binding.llEmptyState.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
        binding.tvEmpty.text = if (filtered.isEmpty()) "No students found for '$filter'. Try another filter!" else ""
        binding.btnGlobalSearch.text = "Refresh Radar"
        adapter.submitList(filtered)
    }

    private fun showTapToConnectSheet(user: User) {
        HapticUtils.playSelection(binding.root)
        val dialog = BottomSheetDialog(this)
        val sheetView = LayoutInflater.from(this).inflate(R.layout.dialog_tap_to_connect_sheet, null)
        dialog.setContentView(sheetView)

        val ivAvatar = sheetView.findViewById<ImageView>(R.id.ivAvatar)
        val tvName = sheetView.findViewById<TextView>(R.id.tvName)
        val tvHandle = sheetView.findViewById<TextView>(R.id.tvHandle)
        val tvCollege = sheetView.findViewById<TextView>(R.id.tvCollege)
        val tvBio = sheetView.findViewById<TextView>(R.id.tvBio)
        val tvHireBadge = sheetView.findViewById<TextView>(R.id.tvHireBadge)
        val btnMessage = sheetView.findViewById<Button>(R.id.btnMessage)
        val btnBarter = sheetView.findViewById<Button>(R.id.btnBarter)
        val btnDuel = sheetView.findViewById<Button>(R.id.btnDuel)
        val btnProfile = sheetView.findViewById<Button>(R.id.btnProfile)

        tvName.text = if (user.name.isNotEmpty()) user.name else "@${user.username}"
        tvHandle.text = if (user.username.isNotEmpty()) "@${user.username}" else user.email
        tvCollege.text = user.collegeName ?: "Campus Member"
        tvBio.text = if (user.bio.isNotEmpty()) user.bio else "Open to networking & skill duels."

        if (user.hireMe) {
            tvHireBadge.visibility = View.VISIBLE
            val rateText = if (user.hireRateCoins > 0) "💰 ${user.hireRateCoins} UniCoins/hr" else "Available for Hire"
            tvHireBadge.text = "💼 HIRE ME • $rateText"
        } else {
            tvHireBadge.visibility = View.GONE
        }

        ImageLoaderUtils.loadSmartImage(
            imageView = ivAvatar,
            url = user.profileImageUrl,
            placeholderRes = R.drawable.ic_profile_placeholder,
            isCircle = true,
            fallbackName = user.name
        )

        btnMessage.setOnClickListener {
            HapticUtils.playSelection(it)
            dialog.dismiss()
            val intent = Intent(this, ChatActivity::class.java).apply {
                putExtra("targetUserId", user.uid)
                putExtra("targetUserName", user.name)
            }
            startActivity(intent)
        }

        btnBarter.setOnClickListener {
            HapticUtils.playSelection(it)
            dialog.dismiss()
            val intent = Intent(this, BarterBlockActivity::class.java)
            startActivity(intent)
        }

        btnDuel.setOnClickListener {
            HapticUtils.playSelection(it)
            dialog.dismiss()
            val intent = Intent(this, DuelQuizActivity::class.java).apply {
                putExtra("opponentUid", user.uid)
                putExtra("opponentName", user.name)
            }
            startActivity(intent)
        }

        btnProfile.setOnClickListener {
            HapticUtils.playSelection(it)
            dialog.dismiss()
            val intent = Intent(this, ProfileActivity::class.java).apply {
                putExtra("userId", user.uid)
            }
            startActivity(intent)
        }

        dialog.show()
    }
}
