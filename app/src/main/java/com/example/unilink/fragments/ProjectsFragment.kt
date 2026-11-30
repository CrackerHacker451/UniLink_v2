package com.example.unilink.fragments

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.example.unilink.activities.HackathonsHubActivity
import com.example.unilink.activities.TeamSquadsHubActivity
import com.example.unilink.databinding.FragmentProjectsBinding

class ProjectsFragment : Fragment() {

    private var _binding: FragmentProjectsBinding? = null
    private val binding get() = _binding!!

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentProjectsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val topInset = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.systemBars()).top
            val params = binding.tvProjectsTitle.layoutParams as? ViewGroup.MarginLayoutParams
            if (params != null) {
                params.topMargin = topInset + (12 * resources.displayMetrics.density).toInt()
                binding.tvProjectsTitle.layoutParams = params
            }
            insets
        }

        binding.btnLaunchTeam.setOnClickListener {
            startActivity(Intent(context, com.example.unilink.activities.CreateTeamActivity::class.java))
        }
        binding.btnMyTeams.setOnClickListener {
            startActivity(Intent(context, TeamSquadsHubActivity::class.java))
        }
        binding.btnHackathons.setOnClickListener {
            val intent = Intent(context, HackathonsHubActivity::class.java)
            startActivity(intent)
        }

        binding.btnTeamFormation.setOnClickListener {
            val intent = Intent(context, TeamSquadsHubActivity::class.java)
            startActivity(intent)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
