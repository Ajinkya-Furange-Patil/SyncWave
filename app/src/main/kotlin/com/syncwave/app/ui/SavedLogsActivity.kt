package com.syncwave.app.ui

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import com.syncwave.app.R
import com.syncwave.app.SyncWaveApplication
import com.syncwave.app.data.SessionWithTracks
import com.syncwave.app.databinding.ActivitySavedLogsBinding
import com.syncwave.app.ui.widget.SessionHistoryAdapter
import com.syncwave.app.ui.widget.WaveyDialogs
import java.util.concurrent.Executors

/**
 * Dedicated paginated Saved Logs & History page (10 entries per page) launched when logs exceed 10
 * or directly from Home "History Page" / Setup "History". Tapping any saved room opens that exact
 * Room inside MainShellActivity's Room tab.
 */
class SavedLogsActivity : AppCompatActivity() {

    companion object {
        const val PAGE_SIZE = 10
        const val EXTRA_OPEN_TEAM_ID = "open_team_id"
        const val EXTRA_OPEN_ROLE = "open_role"
        const val EXTRA_DELETED_ACTIVE = "deleted_active"
    }

    private lateinit var binding: ActivitySavedLogsBinding
    private val dbExecutor = Executors.newSingleThreadExecutor()
    private lateinit var adapter: SessionHistoryAdapter
    private var allRows: List<SessionWithTracks> = emptyList()
    private var currentPage = 0
    private var deletedActiveRoom = false

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivitySavedLogsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val app = application as SyncWaveApplication
        adapter = SessionHistoryAdapter(
            onSessionClicked = { row ->
                val result = Intent()
                    .putExtra(EXTRA_OPEN_TEAM_ID, row.teamId)
                    .putExtra(EXTRA_OPEN_ROLE, row.role)
                    .putExtra(EXTRA_DELETED_ACTIVE, deletedActiveRoom)
                if (callingActivity != null) {
                    setResult(RESULT_OK, result)
                } else {
                    startActivity(
                        Intent(this, MainShellActivity::class.java)
                            .putExtra(EXTRA_OPEN_TEAM_ID, row.teamId)
                            .putExtra(EXTRA_OPEN_ROLE, row.role)
                    )
                }
                finish()
            },
            onDeleteClicked = { row ->
                val activeCode = app.meshManager.currentTeamCode
                val isActiveRow = (row.sessionId > 0L && row.sessionId == app.meshManager.currentSessionId) ||
                    (row.teamId.isNotBlank() && row.teamId == activeCode)
                if (isActiveRow) deletedActiveRoom = true
                dbExecutor.execute {
                    app.sessionDao.deleteSession(row.sessionId)
                    loadRows()
                }
            }
        )

        binding.rvSavedLogsFull.layoutManager = LinearLayoutManager(this)
        binding.rvSavedLogsFull.adapter = adapter

        binding.btnLogsBack.setOnClickListener {
            if (deletedActiveRoom && callingActivity != null) {
                setResult(RESULT_CANCELED, Intent().putExtra(EXTRA_DELETED_ACTIVE, true))
            }
            finish()
        }

        binding.btnLogsClearAll.setOnClickListener {
            WaveyDialogs.showAction(
                context = this,
                title = "Clear History",
                message = "Delete all saved session and track logs from this device?",
                positiveLabel = "Clear",
                negativeLabel = "Cancel"
            ) {
                deletedActiveRoom = app.meshManager.currentTeamCode.isNotBlank()
                dbExecutor.execute {
                    app.sessionDao.clearAllHistory()
                    loadRows()
                }
            }
        }

        binding.btnLogsPrev.setOnClickListener {
            if (currentPage > 0) {
                currentPage--
                renderPage()
            }
        }
        binding.btnLogsNext.setOnClickListener {
            val totalPages = ((allRows.size + PAGE_SIZE - 1) / PAGE_SIZE).coerceAtLeast(1)
            if (currentPage < totalPages - 1) {
                currentPage++
                renderPage()
            }
        }

        loadRows()
    }

    private fun loadRows() {
        val app = application as SyncWaveApplication
        dbExecutor.execute {
            val rows = app.sessionDao.getAllSessionsNewestFirst()
            runOnUiThread {
                allRows = rows
                renderPage()
            }
        }
    }

    private fun renderPage() {
        val app = application as SyncWaveApplication
        val totalPages = ((allRows.size + PAGE_SIZE - 1) / PAGE_SIZE).coerceAtLeast(1)
        currentPage = currentPage.coerceIn(0, totalPages - 1)

        val start = currentPage * PAGE_SIZE
        val end = minOf(start + PAGE_SIZE, allRows.size)
        val slice = if (start < end) allRows.subList(start, end) else emptyList()

        adapter.submitList(slice, app.meshManager.currentTeamCode)
        binding.tvLogsEmpty.visibility = if (allRows.isEmpty()) View.VISIBLE else View.GONE

        if (allRows.size > PAGE_SIZE) {
            binding.llLogsPagination.visibility = View.VISIBLE
            binding.tvLogsPageStatus.text = getString(R.string.history_page_fmt, currentPage + 1, totalPages)
            binding.btnLogsPrev.isEnabled = currentPage > 0
            binding.btnLogsNext.isEnabled = currentPage < totalPages - 1
        } else {
            binding.llLogsPagination.visibility = View.GONE
        }
    }

    override fun onDestroy() {
        dbExecutor.shutdownNow()
        super.onDestroy()
    }
}
