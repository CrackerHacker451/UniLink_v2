package com.example.unilink.activities

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import com.example.unilink.databinding.ActivityHackathonsHubBinding
import com.example.unilink.utils.ThemeUtils

class HackathonsHubActivity : AppCompatActivity() {

    private lateinit var binding: ActivityHackathonsHubBinding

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

        binding.btnRsvpEthGlobal.setOnClickListener {
            val intent = Intent(this, CreateTeamActivity::class.java).apply {
                putExtra("hackathonName", "ETHGlobal Mumbai 2026")
            }
            Toast.makeText(this, "Joining ETHGlobal Mumbai Squad... 🚀", Toast.LENGTH_SHORT).show()
            startActivity(intent)
        }

        binding.btnRsvpUniai.setOnClickListener {
            val intent = Intent(this, CreateTeamActivity::class.java).apply {
                putExtra("hackathonName", "UniAI Smart Campus Hackathon")
            }
            Toast.makeText(this, "RSVP Registered for UniAI Smart Campus Hackathon! 🤖", Toast.LENGTH_SHORT).show()
            startActivity(intent)
        }

        binding.btnRsvpChainlink.setOnClickListener {
            val intent = Intent(this, CreateTeamActivity::class.java).apply {
                putExtra("hackathonName", "Chainlink CRE Hackathon")
            }
            Toast.makeText(this, "Joining Chainlink CRE Hackathon Squad... 🔗", Toast.LENGTH_SHORT).show()
            startActivity(intent)
        }

        // Trigger AI Hackathon Research Agent in background to sync database
        lifecycleScope.launch {
            try {
                com.example.unilink.agents.HackathonResearcherAgent.startResearchInBackground(this@HackathonsHubActivity)
            } catch (_: Exception) {}
        }

        binding.etSearchHackathons.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val q = s.toString().trim()
                if (q.isNotEmpty()) {
                    Toast.makeText(this@HackathonsHubActivity, "Searching hackathons for: '$q'...", Toast.LENGTH_SHORT).show()
                }
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }
}
