package com.syncwave.app.ui

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.syncwave.app.R
import com.syncwave.app.SyncWaveApplication
import com.syncwave.app.databinding.ActivityMemberJoinBinding
import com.syncwave.app.mesh.SyncWaveMeshManager
import com.syncwave.app.model.PeerDevice
import com.syncwave.app.model.TrackMetadata
import com.syncwave.app.ui.widget.WaveyDialogs
import com.syncwave.app.util.Constants
import com.syncwave.app.util.RadioCheckHelper
import java.io.File

class MemberJoinActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMemberJoinBinding
    private lateinit var app: SyncWaveApplication

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityMemberJoinBinding.inflate(layoutInflater)
        setContentView(binding.root)

        app = application as SyncWaveApplication

        intent.getStringExtra("team_code")?.let { prefill ->
            binding.etTeamCode.setText(prefill)
        }

        binding.btnConnectMesh.isEnabled = Constants.TEAM_CODE_REGEX.matches(binding.etTeamCode.text.toString())
        binding.etTeamCode.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                binding.btnConnectMesh.isEnabled = Constants.TEAM_CODE_REGEX.matches(s?.toString().orEmpty())
            }
        })

        binding.btnConnectMesh.setOnClickListener {
            val code = binding.etTeamCode.text.toString().trim()
            if (!Constants.TEAM_CODE_REGEX.matches(code)) return@setOnClickListener
            if (!ensureRadiosReady()) return@setOnClickListener

            binding.pbConnecting.visibility = View.VISIBLE
            binding.tvJoinStatus.text = getString(R.string.searching_team_fmt, code)
            binding.btnConnectMesh.isEnabled = false

            app.meshManager.listener = object : SyncWaveMeshManager.MeshEventListener {
                override fun onPeersUpdated(peers: List<PeerDevice>) {
                    if (peers.isNotEmpty()) {
                        startActivity(Intent(this@MemberJoinActivity, MainShellActivity::class.java).putExtra("tab", "STUDIO"))
                        finish()
                    }
                }

                override fun onDiscoveryTimedOut() {
                    binding.pbConnecting.visibility = View.GONE
                    binding.tvJoinStatus.setText(R.string.team_not_found_retry)
                    binding.btnConnectMesh.isEnabled = true
                }

                override fun onError(message: String) {
                    binding.pbConnecting.visibility = View.GONE
                    binding.tvJoinStatus.text = message
                    binding.btnConnectMesh.isEnabled = true
                }

                override fun onActiveDjUpdated(djId: String, streamId: Int) = Unit
                override fun onDjApprovalPrompt(request: com.syncwave.app.mesh.PendingDjRequest) = Unit
                override fun onDjDecisionReceived(approved: Boolean, reason: String) = Unit
                override fun onTrackMetadataReceived(meta: TrackMetadata) = Unit
                override fun onTrackReadyForPlayback(meta: TrackMetadata, localFile: File) = Unit
                override fun onPlaybackCommandReceived(command: String, targetTimeAnchorMs: Long, positionMs: Long) = Unit
                override fun onStreamStarted(streamId: Int, djId: String, jitterMs: Int, sourceApp: String) = Unit
                override fun onStreamSilence(sourceApp: String) = Unit
                override fun onSessionEnded(reason: String) = Unit
            }

            app.meshManager.startJoining(code)
        }
    }

    private fun ensureRadiosReady(): Boolean {
        val status = RadioCheckHelper.checkRadios(this)
        if (!status.wifiEnabled) {
            WaveyDialogs.showAction(
                context = this,
                title = "Enable Wi-Fi",
                message = "Wi-Fi must be enabled for offline Wi-Fi Direct sync.",
                positiveLabel = "Open Wi-Fi",
                negativeLabel = "Cancel"
            ) {
                runCatching { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }
            }
            return false
        }
        if (!status.locationReady) {
            WaveyDialogs.showAction(
                context = this,
                title = "Enable Location",
                message = "Android requires Location enabled for Wi-Fi Direct peer discovery on this OS version.",
                positiveLabel = "Settings",
                negativeLabel = "Cancel"
            ) {
                runCatching { startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
            }
            return false
        }
        return true
    }
}
