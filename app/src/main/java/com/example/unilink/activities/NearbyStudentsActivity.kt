package com.example.unilink.activities

import android.Manifest
import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.GridLayoutManager
import com.example.unilink.adapters.StudentGridAdapter
import com.example.unilink.databinding.ActivityNearbyStudentsBinding
import com.example.unilink.models.User
import com.example.unilink.repository.UserRepository
import com.example.unilink.utils.HapticUtils
import com.example.unilink.utils.LocationHelper
import com.example.unilink.utils.ThemeUtils

class NearbyStudentsActivity : AppCompatActivity() {

    private lateinit var binding: ActivityNearbyStudentsBinding
    private val userRepository = UserRepository()
    private lateinit var adapter: StudentGridAdapter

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
        binding.toolbar.title = "Campus directory"
        binding.toolbar.setNavigationOnClickListener { finish() }

        setupRecyclerView()
        performGlobalSearch()

        binding.cardRadar.setOnClickListener {
            HapticUtils.playSelection(it)
            performGlobalSearch()
        }

        binding.btnGlobalSearch.setOnClickListener {
            HapticUtils.playSelection(it)
            performGlobalSearch()
        }
    }

    private fun setupRecyclerView() {
        adapter = StudentGridAdapter { user ->
            val intent = Intent(this, ProfileActivity::class.java).apply {
                putExtra("userId", user.uid)
            }
            startActivity(intent)
        }
        binding.rvNearby.apply {
            layoutManager = GridLayoutManager(this@NearbyStudentsActivity, 2)
            adapter = this@NearbyStudentsActivity.adapter
            setHasFixedSize(true)
            setItemViewCacheSize(25)
        }
    }

    private fun performGlobalSearch() {
        binding.viewRadarScan.visibility = View.GONE
        binding.tvStatus.text = "Loading campus directory…"
        binding.tvSubStatus.text = "No device location needed"
        userRepository.getAllUsers { users ->
            if (isFinishing || isDestroyed) return@getAllUsers
            val me = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
            val students = users.filter { it.uid.isNotBlank() && it.uid != me }
            binding.tvStatus.text = "Campus directory"
            binding.tvSubStatus.text = "Tap to refresh"
            binding.llEmptyState.visibility = if (students.isEmpty()) View.VISIBLE else View.GONE
            binding.tvEmpty.text = "No student profiles available. Try refreshing."
            binding.btnGlobalSearch.text = "Refresh"
            adapter.submitList(students)
        }
    }
}
