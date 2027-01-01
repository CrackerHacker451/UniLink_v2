package com.example.unilink.activities

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.unilink.R
import com.example.unilink.adapters.LeaderboardAdapter
import com.example.unilink.databinding.ActivityLeaderboardBinding
import com.example.unilink.models.User
import com.example.unilink.repository.UserRepository
import com.example.unilink.utils.HapticUtils
import com.example.unilink.utils.ImageLoaderUtils
import com.example.unilink.utils.ThemeUtils
import com.google.firebase.auth.FirebaseAuth

class LeaderboardActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLeaderboardBinding
    private val userRepository = UserRepository()
    private val auth = FirebaseAuth.getInstance()

    private var currentFilter = "XP" // XP, Trust, Coins
    private var leaderboardUsers: List<User>? = null
    private var personalUser: User? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeUtils.applyTheme(this)
        super.onCreate(savedInstanceState)
        binding = ActivityLeaderboardBinding.inflate(layoutInflater)
        setContentView(binding.root)

        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }

        binding.rvLeaderboard.apply {
            layoutManager = LinearLayoutManager(this@LeaderboardActivity)
            setHasFixedSize(true)
            setItemViewCacheSize(8)
        }

        setupChipFilters()
        loadLeaderboard()
    }

    private fun setupChipFilters() {
        binding.chipGroupFilter.setOnCheckedStateChangeListener { _, checkedIds ->
            if (checkedIds.isNotEmpty()) {
                HapticUtils.playSelection(binding.chipGroupFilter)
            }
            currentFilter = when {
                binding.chipTrust.isChecked -> "Trust"
                binding.chipCoins.isChecked -> "Coins"
                else -> "XP"
            }
            renderLoadedUsers()
        }
    }

    private fun loadLeaderboard() {
        val currentUid = auth.currentUser?.uid.orEmpty()
        if (currentUid.isNotEmpty()) {
            userRepository.getCurrentUser { user ->
                if (isFinishing || isDestroyed) return@getCurrentUser
                personalUser = user
                renderLoadedUsers()
            }
        }
        userRepository.getAllUsers { users ->
            if (isFinishing || isDestroyed) return@getAllUsers
            leaderboardUsers = users
            renderLoadedUsers()
        }
    }

    private fun renderLoadedUsers() {
        val users = leaderboardUsers ?: (personalUser?.let { listOf(it) } ?: emptyList())
        val me = personalUser
        val all = if (me != null && users.none { it.uid == me.uid }) users + me else users
        renderLeaderboardUI(all, auth.currentUser?.uid.orEmpty())
    }

    private fun renderLeaderboardUI(users: List<User>, currentUid: String) {
        val sortedUsers = when (currentFilter) {
            "Trust" -> users.sortedByDescending { it.vouchCount }
            "Coins" -> users.sortedByDescending { it.uniCoins }
            else -> users.sortedByDescending { it.totalXp }
        }

        binding.tvEmptyLeaderboard.text = "No rankings available yet."
        binding.tvEmptyLeaderboard.visibility = if (sortedUsers.isEmpty()) View.VISIBLE else View.GONE

        if (sortedUsers.isNotEmpty()) {
            populatePersonalRankCard(sortedUsers)
        } else {
            binding.cardMyRank.visibility = View.GONE
        }

        // Populate Podium
        if (sortedUsers.size >= 3) {
            binding.podiumLayout.visibility = View.VISIBLE

            // Winner Rank 1
            val user1 = sortedUsers[0]
            binding.tvName1.text = user1.name.ifEmpty { "Winner" }
            binding.tvScore1.text = getFormattedScore(user1)
            ImageLoaderUtils.loadSmartImage(binding.ivRank1, user1.profileImageUrl, R.drawable.ic_profile_placeholder, isCircle = false, fallbackName = user1.name)
            binding.podiumRank1.setOnClickListener { openUserProfile(user1.uid) }

            // Rank 2
            val user2 = sortedUsers[1]
            binding.tvName2.text = user2.name.ifEmpty { "Rank 2" }
            binding.tvScore2.text = getFormattedScore(user2)
            ImageLoaderUtils.loadSmartImage(binding.ivRank2, user2.profileImageUrl, R.drawable.ic_profile_placeholder, isCircle = false, fallbackName = user2.name)
            binding.podiumRank2.setOnClickListener { openUserProfile(user2.uid) }

            // Rank 3
            val user3 = sortedUsers[2]
            binding.tvName3.text = user3.name.ifEmpty { "Rank 3" }
            binding.tvScore3.text = getFormattedScore(user3)
            ImageLoaderUtils.loadSmartImage(binding.ivRank3, user3.profileImageUrl, R.drawable.ic_profile_placeholder, isCircle = false, fallbackName = user3.name)
            binding.podiumRank3.setOnClickListener { openUserProfile(user3.uid) }

            // Remaining ranks (4+)
            binding.rvLeaderboard.adapter = LeaderboardAdapter(
                users = sortedUsers.drop(3),
                startRankOffset = 4,
                filterType = currentFilter,
                currentUserId = currentUid
            ) { user -> openUserProfile(user.uid) }
        } else {
            binding.podiumLayout.visibility = View.GONE
            binding.rvLeaderboard.adapter = LeaderboardAdapter(
                users = sortedUsers,
                startRankOffset = 1,
                filterType = currentFilter,
                currentUserId = currentUid
            ) { user -> openUserProfile(user.uid) }
        }
    }

    private fun getFormattedScore(user: User): String {
        return when (currentFilter) {
            "Trust" -> "⭐ ${user.vouchCount}"
            "Coins" -> "💰 ${user.uniCoins}"
            else -> "⚡ ${user.totalXp} XP"
        }
    }

    private fun populatePersonalRankCard(allSortedUsers: List<User>) {
        val currentUid = auth.currentUser?.uid ?: return
        val myRankIndex = allSortedUsers.indexOfFirst { it.uid == currentUid }

        if (myRankIndex != -1) {
            val myUser = allSortedUsers[myRankIndex]
            val myRankNumber = myRankIndex + 1

            binding.cardMyRank.visibility = View.VISIBLE
            binding.tvMyRankNumber.text = "#$myRankNumber"
            binding.tvMyName.text = "${myUser.name} (You)"
            binding.tvMyScore.text = getFormattedScore(myUser)
            ImageLoaderUtils.loadSmartImage(binding.ivMyAvatar, myUser.profileImageUrl, R.drawable.ic_profile_placeholder, isCircle = true, fallbackName = myUser.name)

            binding.tvMyRankSubtitle.text = when (myRankNumber) {
                1 -> "You lead this category"
                2, 3 -> "Top three in this category"
                else -> "Your campus ranking"
            }

            binding.cardMyRank.setOnClickListener {
                openUserProfile(currentUid)
            }
        } else {
            binding.cardMyRank.visibility = View.GONE
        }
    }

    private fun openUserProfile(uid: String) {
        val intent = Intent(this, ProfileActivity::class.java).apply {
            putExtra("userId", uid)
        }
        startActivity(intent)
    }
}
