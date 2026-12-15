package com.syncwave.app.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.syncwave.app.R
import com.syncwave.app.databinding.FragmentHomeBinding
import com.syncwave.app.ui.widget.SessionHistoryAdapter
import com.syncwave.app.util.Constants
import java.util.concurrent.Executors

class HomeFragment : Fragment(), RefreshableTab {

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!
    private val dbExecutor = Executors.newSingleThreadExecutor()
    private lateinit var historyAdapter: SessionHistoryAdapter

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val shell = requireActivity() as MainShellActivity
        val prefs = shell.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
        val userName = prefs.getString(Constants.PREF_USER_NAME, getString(R.string.default_user_name))
            ?: getString(R.string.default_user_name)
        binding.tvHelloUser.text = getString(R.string.hello_user_fmt, userName)

        historyAdapter = SessionHistoryAdapter { row ->
            dbExecutor.execute {
                shell.app.sessionDao.deleteSession(row.sessionId)
                loadHistory()
            }
        }
        binding.rvSessionHistory.layoutManager = LinearLayoutManager(requireContext())
        binding.rvSessionHistory.adapter = historyAdapter

        binding.btnBellSetup.setOnClickListener {
            startActivity(Intent(requireContext(), SetupActivity::class.java))
        }
        binding.cardHostRoom.setOnClickListener { shell.startHostSession() }
        binding.cardJoinMesh.setOnClickListener {
            startActivity(Intent(requireContext(), MemberJoinActivity::class.java))
        }
        binding.cardPickTrack.setOnClickListener { shell.launchAudioPicker() }
        binding.cardShareLiveApps.setOnClickListener { shell.startLiveAnyAppHost() }
        binding.cardSavedLogs.setOnClickListener {
            binding.rvSessionHistory.requestFocus()
            binding.root.smoothScrollTo(0, binding.rvSessionHistory.top)
            if (historyAdapter.itemCount == 0) {
                android.widget.Toast.makeText(requireContext(), R.string.no_history, android.widget.Toast.LENGTH_SHORT).show()
            }
        }
        binding.tvClearHistory.setOnClickListener {
            AlertDialog.Builder(requireContext())
                .setTitle("Clear History")
                .setMessage("Delete all saved session and track logs?")
                .setPositiveButton("Clear") { _, _ ->
                    dbExecutor.execute {
                        shell.app.sessionDao.clearAllHistory()
                        loadHistory()
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        refreshUi()
    }

    override fun onResume() {
        super.onResume()
        loadHistory()
    }

    override fun refreshUi() {
        if (_binding == null) return
        loadHistory()
    }

    private fun loadHistory() {
        val shell = activity as? MainShellActivity ?: return
        dbExecutor.execute {
            val rows = shell.app.sessionDao.getAllSessionsNewestFirst()
            shell.runOnUiThread {
                if (_binding == null) return@runOnUiThread
                historyAdapter.submitList(rows)
                binding.tvEmptyHistory.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
            }
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
