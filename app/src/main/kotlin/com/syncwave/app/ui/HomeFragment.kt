package com.syncwave.app.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import com.syncwave.app.R
import com.syncwave.app.data.SessionWithTracks
import com.syncwave.app.databinding.FragmentHomeBinding
import com.syncwave.app.ui.widget.ProfileAvatarHelper
import com.syncwave.app.ui.widget.ReliabilityBannerManager
import com.syncwave.app.ui.widget.SessionHistoryAdapter
import com.syncwave.app.ui.widget.WaveyDialogs
import com.syncwave.app.util.Constants
import com.syncwave.app.util.PermissionHelper
import com.syncwave.app.util.RadioCheckHelper
import java.util.concurrent.Executors

class HomeFragment : Fragment(), RefreshableTab {

    companion object {
        const val HOME_PAGE_SIZE = 10
    }

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!
    private val dbExecutor = Executors.newSingleThreadExecutor()
    private lateinit var historyAdapter: SessionHistoryAdapter
    private var bannerManager: ReliabilityBannerManager? = null
    private var allHistoryRows: List<SessionWithTracks> = emptyList()
    private var currentHistoryPage = 0

    private val savedLogsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val shell = activity as? MainShellActivity ?: return@registerForActivityResult
        val data = result.data
        if (data?.getBooleanExtra(SavedLogsActivity.EXTRA_DELETED_ACTIVE, false) == true) {
            shell.endActiveSessionKeepingTab()
        }
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            val teamId = data.getStringExtra(SavedLogsActivity.EXTRA_OPEN_TEAM_ID).orEmpty()
            val role = data.getStringExtra(SavedLogsActivity.EXTRA_OPEN_ROLE) ?: "HOST"
            if (teamId.isNotBlank()) {
                shell.openSavedRoom(teamId, role)
                return@registerForActivityResult
            }
        }
        refreshUi()
    }

    private val setupLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val shell = activity as? MainShellActivity ?: return@registerForActivityResult
        val data = result.data
        if (data?.getBooleanExtra(SavedLogsActivity.EXTRA_DELETED_ACTIVE, false) == true) {
            shell.endActiveSessionKeepingTab()
        }
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            val teamId = data.getStringExtra(SavedLogsActivity.EXTRA_OPEN_TEAM_ID).orEmpty()
            val role = data.getStringExtra(SavedLogsActivity.EXTRA_OPEN_ROLE) ?: "HOST"
            if (teamId.isNotBlank()) {
                shell.openSavedRoom(teamId, role)
                return@registerForActivityResult
            }
        }
        refreshUi()
    }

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

        historyAdapter = SessionHistoryAdapter(
            onSessionClicked = { row ->
                shell.openSavedRoom(row.teamId, row.role)
            },
            onDeleteClicked = { row ->
                val isActiveRow = (row.sessionId > 0L && row.sessionId == shell.app.meshManager.currentSessionId) ||
                    (row.teamId.isNotBlank() && row.teamId == shell.app.meshManager.currentTeamCode)
                if (isActiveRow) {
                    shell.endActiveSessionKeepingTab()
                }
                allHistoryRows = allHistoryRows.filterNot { it.sessionId == row.sessionId }
                renderHistoryPage()
                dbExecutor.execute {
                    shell.app.sessionDao.deleteSession(row.sessionId)
                    shell.runOnUiThread {
                        if (_binding != null) refreshUi()
                    }
                }
            }
        )
        binding.rvSessionHistory.apply {
            layoutManager = LinearLayoutManager(requireContext())
            isNestedScrollingEnabled = false
            setHasFixedSize(false)
            itemAnimator = null
            adapter = historyAdapter
        }
        bannerManager = ReliabilityBannerManager(requireContext(), binding.bannerContainerHome)

        binding.btnBellSetup.setOnClickListener {
            setupLauncher.launch(Intent(requireContext(), SetupActivity::class.java))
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
            openSavedLogsPage()
        }
        binding.tvOpenFullHistory.setOnClickListener { openSavedLogsPage() }

        binding.btnHistoryPrev.setOnClickListener {
            if (currentHistoryPage > 0) {
                currentHistoryPage--
                renderHistoryPage()
                binding.homeScroll.smoothScrollTo(0, binding.llHistoryHeader.top)
            }
        }
        binding.btnHistoryNext.setOnClickListener {
            val totalPages = ((allHistoryRows.size + HOME_PAGE_SIZE - 1) / HOME_PAGE_SIZE).coerceAtLeast(1)
            if (currentHistoryPage < totalPages - 1) {
                currentHistoryPage++
                renderHistoryPage()
                binding.homeScroll.smoothScrollTo(0, binding.llHistoryHeader.top)
            }
        }

        binding.tvClearHistory.setOnClickListener {
            WaveyDialogs.showAction(
                context = requireContext(),
                title = "Clear History",
                message = "Delete all saved rooms and end any active room on this device?",
                positiveLabel = "Clear",
                negativeLabel = "Cancel"
            ) {
                allHistoryRows = emptyList()
                currentHistoryPage = 0
                renderHistoryPage()
                shell.clearAllSavedRooms {
                    if (_binding != null) {
                        refreshUi()
                    }
                }
            }
        }

        refreshUi()
    }

    private fun openSavedLogsPage() {
        savedLogsLauncher.launch(Intent(requireContext(), SavedLogsActivity::class.java))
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

        // Real network & permission readiness (zero hardcoded 100%)
        val permsOk = PermissionHelper.hasAllMandatoryPermissions(ctx)
        val radios = RadioCheckHelper.checkRadios(ctx)
        var pct = 0
        if (permsOk) pct += 34
        if (radios.isLocalMeshReady) pct += 33
        if (radios.hasLocalNetwork) pct += 33

        val peers = if (shell.latestPeers.isNotEmpty()) shell.latestPeers else shell.app.meshManager.getRoomRosterOrPeers()
        val teamCode = shell.app.meshManager.currentTeamCode
        val peerCount = peers.size
        b.pbReadiness.progress = pct
        b.tvReadinessLabel.text = when {
            teamCode.isNotBlank() && peerCount > 0 ->
                "Room $teamCode • ${peerCount + 1} phones connected"
            teamCode.isNotBlank() ->
                "Room $teamCode open • Ready for friends"
            !radios.isLocalMeshReady ->
                "$pct% Ready • Enable Wi-Fi or Hotspot to start a room"
            !permsOk ->
                "$pct% Ready • Tap bell or allow missing permissions"
            !radios.hasLocalNetwork ->
                "$pct% Ready • Connect Wi-Fi or turn on Hotspot"
            else ->
                "Ready to connect phones nearby (Wi-Fi / Hotspot)"
        }

        bannerManager?.showOemBatteryWarningIfNeeded()
        b.bannerContainerHome.visibility =
            if (b.bannerContainerHome.childCount > 0) View.VISIBLE else View.GONE

        loadHistory()
    }

    private fun loadHistory() {
        val shell = activity as? MainShellActivity ?: return
        if (dbExecutor.isShutdown) return
        dbExecutor.execute {
            val rows = shell.app.sessionDao.getAllSessionsNewestFirst()
            shell.runOnUiThread {
                if (_binding == null) return@runOnUiThread
                allHistoryRows = rows
                renderHistoryPage()
            }
        }
    }

    private fun renderHistoryPage() {
        val b = _binding ?: return
        val shell = activity as? MainShellActivity ?: return
        val activeCode = shell.app.meshManager.currentTeamCode

        val total = allHistoryRows.size
        val totalPages = ((total + HOME_PAGE_SIZE - 1) / HOME_PAGE_SIZE).coerceAtLeast(1)
        currentHistoryPage = currentHistoryPage.coerceIn(0, totalPages - 1)

        val start = currentHistoryPage * HOME_PAGE_SIZE
        val end = minOf(start + HOME_PAGE_SIZE, total)
        val visibleSlice = if (start < end) allHistoryRows.subList(start, end) else emptyList()

        historyAdapter.submitList(visibleSlice, activeCode)
        b.rvSessionHistory.post { _binding?.rvSessionHistory?.requestLayout() }

        b.tvHistorySectionTitle.text = if (total > 0) {
            "${getString(R.string.saved_logs)} ($total)"
        } else {
            getString(R.string.saved_logs)
        }
        b.tvEmptyHistory.visibility = if (total == 0) View.VISIBLE else View.GONE
        b.tvOpenFullHistory.visibility = if (total > 0) View.VISIBLE else View.GONE
        b.tvClearHistory.visibility = if (total > 0) View.VISIBLE else View.GONE

        if (total > HOME_PAGE_SIZE) {
            b.llHistoryPagination.visibility = View.VISIBLE
            b.tvHistoryPageStatus.text = getString(R.string.history_page_fmt, currentHistoryPage + 1, totalPages)
            b.btnHistoryPrev.isEnabled = currentHistoryPage > 0
            b.btnHistoryNext.isEnabled = currentHistoryPage < totalPages - 1
        } else {
            b.llHistoryPagination.visibility = View.GONE
        }
    }

    override fun onDestroyView() {
        bannerManager?.cleanup()
        bannerManager = null
        _binding = null
        super.onDestroyView()
    }

    override fun onDestroy() {
        dbExecutor.shutdownNow()
        super.onDestroy()
    }
}
