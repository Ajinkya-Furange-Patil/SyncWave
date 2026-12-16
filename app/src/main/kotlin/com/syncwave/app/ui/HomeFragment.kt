package com.syncwave.app.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.syncwave.app.R
import com.syncwave.app.databinding.FragmentHomeBinding
import com.syncwave.app.ui.widget.ProfileAvatarHelper
import com.syncwave.app.ui.widget.SessionHistoryAdapter
import com.syncwave.app.ui.widget.WaveyDialogs
import com.syncwave.app.util.Constants
import com.syncwave.app.util.PermissionHelper
import com.syncwave.app.util.RadioCheckHelper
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

        historyAdapter = SessionHistoryAdapter { row ->
            val isActiveRow = (row.sessionId > 0L && row.sessionId == shell.app.meshManager.currentSessionId) ||
                (row.teamId.isNotBlank() && row.teamId == shell.app.meshManager.currentTeamCode)
            dbExecutor.execute {
                shell.app.sessionDao.deleteSession(row.sessionId)
                shell.runOnUiThread {
                    if (isActiveRow) {
                        shell.endActiveSessionKeepingTab()
                    }
                    refreshUi()
                }
            }
        }
        binding.rvSessionHistory.layoutManager = LinearLayoutManager(requireContext())
        binding.rvSessionHistory.adapter = historyAdapter

        binding.btnBellSetup.setOnClickListener {
            startActivity(Intent(requireContext(), SetupActivity::class.java))
        }
        binding.ivHomeAvatar.setOnClickListener {
            shell.switchTab(R.id.nav_profile)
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
                Toast.makeText(requireContext(), R.string.no_history, Toast.LENGTH_SHORT).show()
            }
        }
        binding.tvClearHistory.setOnClickListener {
            WaveyDialogs.showAction(
                context = requireContext(),
                title = "Clear History",
                message = "Delete all saved session and track logs from this device?",
                positiveLabel = "Clear",
                negativeLabel = "Cancel"
            ) {
                val hasActive = shell.app.meshManager.currentTeamCode.isNotBlank() || shell.hasSelectedAudio
                dbExecutor.execute {
                    shell.app.sessionDao.clearAllHistory()
                    shell.runOnUiThread {
                        if (hasActive) {
                            shell.endActiveSessionKeepingTab()
                        }
                        refreshUi()
                    }
                }
            }
        }

        refreshUi()
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
    }

    override fun refreshUi() {
        val b = _binding ?: return
        val shell = activity as? MainShellActivity ?: return
        val ctx = context ?: return

        val prefs = shell.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE)
        val userName = prefs.getString(Constants.PREF_USER_NAME, getString(R.string.default_user_name))
            ?: getString(R.string.default_user_name)
        b.tvHelloUser.text = getString(R.string.hello_user_fmt, userName)
        ProfileAvatarHelper.bindAvatar(ctx, b.ivHomeAvatar)

        // Real hardware & permission readiness (zero hardcoded 100%)
        val permsOk = PermissionHelper.hasAllMandatoryPermissions(ctx)
        val radios = RadioCheckHelper.checkRadios(ctx)
        var pct = 0
        if (permsOk) pct += 34
        if (radios.wifiEnabled) pct += 33
        if (radios.locationReady) pct += 33

        val teamCode = shell.app.meshManager.currentTeamCode
        val peerCount = shell.latestPeers.size
        b.pbReadiness.progress = pct
        b.tvReadinessLabel.text = when {
            teamCode.isNotBlank() && peerCount > 0 ->
                "Active: ROOM-$teamCode • $peerCount peer(s) synced"
            teamCode.isNotBlank() ->
                "ROOM-$teamCode open • Waiting for peers"
            !radios.wifiEnabled ->
                "$pct% Ready • Enable Wi-Fi to host or join"
            !permsOk ->
                "$pct% Ready • Grant missing permissions"
            !radios.locationReady ->
                "$pct% Ready • Enable Location for Wi-Fi P2P"
            else ->
                "100% Hardware Ready • Offline Mesh Idle"
        }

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
