package com.syncwave.app.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.syncwave.app.R
import com.syncwave.app.SyncWaveApplication
import com.syncwave.app.databinding.ActivityMemberJoinBinding
import com.syncwave.app.mesh.RoomQrCodec
import com.syncwave.app.mesh.SyncWaveMeshManager
import com.syncwave.app.model.PeerDevice
import com.syncwave.app.model.TrackMetadata
import com.syncwave.app.ui.widget.WaveyDialogs
import com.syncwave.app.util.Constants
import com.syncwave.app.util.RadioCheckHelper
import com.syncwave.app.util.ReferralManager
import java.io.File

class MemberJoinActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_DIRECT_HOST_IP = "direct_host_ip"
        const val EXTRA_VIA_INVITE = "via_invite"
        const val EXTRA_AUTO_CONNECT = "auto_connect"
    }

    private lateinit var binding: ActivityMemberJoinBinding
    private lateinit var app: SyncWaveApplication
    private var joinedSuccessfully = false
    private var directHostIp: String = ""

    private val qrScanLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val payload = res.data?.getStringExtra(QrScannerActivity.EXTRA_QR_PAYLOAD)
            val parsed = RoomQrCodec.parse(payload)
            if (payload != null && parsed != null) {
                binding.etTeamCode.setText(parsed.roomCode)
                connectWithPayload(qrPayload = payload, manualCode = parsed.roomCode)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivityMemberJoinBinding.inflate(layoutInflater)
        setContentView(binding.root)

        app = application as SyncWaveApplication

        val deepLink = RoomQrCodec.parseJoinDeepLink(intent.data)
        val prefillCode = deepLink?.roomCode ?: intent.getStringExtra("team_code").orEmpty()
        directHostIp = deepLink?.hostIp?.ifBlank { null }
            ?: intent.getStringExtra(EXTRA_DIRECT_HOST_IP).orEmpty()
        val viaInvite = deepLink != null || intent.getBooleanExtra(EXTRA_VIA_INVITE, false)
        if (deepLink != null) {
            ReferralManager.savePendingIncomingReferral(
                context = this,
                referrerId = deepLink.referrerId,
                referrerName = deepLink.referrerName,
                token = deepLink.referralToken,
                roomCode = deepLink.roomCode
            )
        } else if (viaInvite) {
            getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE)
                .edit()
                .putBoolean(Constants.PREF_JOINED_VIA_INVITE, true)
                .apply()
        }
        if (prefillCode.isNotBlank()) {
            binding.etTeamCode.setText(prefillCode)
        }

        val initialEnabled = Constants.TEAM_CODE_REGEX.matches(binding.etTeamCode.text.toString())
        binding.btnConnectMesh.isEnabled = initialEnabled
        binding.btnConnectMesh.alpha = if (initialEnabled) 1f else 0.58f
        binding.etTeamCode.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val enabled = Constants.TEAM_CODE_REGEX.matches(s?.toString().orEmpty())
                binding.btnConnectMesh.isEnabled = enabled
                binding.btnConnectMesh.alpha = if (enabled) 1f else 0.58f
            }
        })

        binding.btnScanRoomQr.setOnClickListener {
            qrScanLauncher.launch(Intent(this, QrScannerActivity::class.java))
        }

        binding.btnConnectMesh.setOnClickListener {
            val code = binding.etTeamCode.text.toString().trim()
            if (!Constants.TEAM_CODE_REGEX.matches(code)) return@setOnClickListener
            val syntheticQr = if (directHostIp.isNotBlank()) {
                RoomQrCodec.encode(code, listOf(directHostIp))
            } else null
            connectWithPayload(qrPayload = syntheticQr, manualCode = code)
        }

        binding.tvToggleRoomKey.setOnClickListener {
            val showing = binding.etRoomPasscode.visibility == View.VISIBLE
            binding.etRoomPasscode.visibility = if (showing) View.GONE else View.VISIBLE
            if (!showing) {
                binding.etRoomPasscode.requestFocus()
            } else {
                binding.etRoomPasscode.setText("")
            }
        }

        binding.tvJoinDiagnostics.setOnClickListener {
            WaveyDialogs.showDiagnostics(this, app.meshManager.getDiagnosticsReport())
        }

        val shouldAutoConnect = intent.getBooleanExtra(EXTRA_AUTO_CONNECT, false) &&
            Constants.TEAM_CODE_REGEX.matches(prefillCode) &&
            directHostIp.isNotBlank()
        if (shouldAutoConnect) {
            connectWithPayload(
                qrPayload = RoomQrCodec.encode(prefillCode, listOf(directHostIp)),
                manualCode = prefillCode
            )
        }
    }

    private fun connectWithPayload(qrPayload: String?, manualCode: String) {
        if (!ensureNetworkReady()) return

        binding.pbConnecting.visibility = View.VISIBLE
        binding.tvJoinStatus.text = getString(R.string.searching_team_fmt, manualCode)
        binding.btnConnectMesh.isEnabled = false
        binding.btnScanRoomQr.isEnabled = false

        app.meshManager.listener = object : SyncWaveMeshManager.MeshEventListener {
            override fun onPeersUpdated(peers: List<PeerDevice>) {
                if (peers.isNotEmpty() || app.meshManager.isRoomConnected) {
                    joinedSuccessfully = true
                    startActivity(
                        Intent(this@MemberJoinActivity, MainShellActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            .putExtra("tab", "TEAM")
                    )
                    finish()
                }
            }

            override fun onDiscoveryTimedOut() {
                binding.pbConnecting.visibility = View.GONE
                val band = RadioCheckHelper.getWifiBandInfo(this@MemberJoinActivity)
                binding.tvJoinStatus.setText(
                    if (band.is5GhzOrHigher) R.string.team_not_found_5ghz_fallback
                    else R.string.team_not_found_retry
                )
                binding.btnConnectMesh.isEnabled = true
                binding.btnScanRoomQr.isEnabled = true
            }

            override fun onError(message: String) {
                binding.pbConnecting.visibility = View.GONE
                binding.tvJoinStatus.text = message
                binding.btnConnectMesh.isEnabled = true
                binding.btnScanRoomQr.isEnabled = true
            }

            override fun onKeyRequiredForRoom(roomCode: String) {
                binding.pbConnecting.visibility = View.GONE
                binding.etRoomPasscode.visibility = View.VISIBLE
                binding.etRoomPasscode.requestFocus()
                binding.tvJoinStatus.setText(R.string.room_key_required_prompt)
                binding.btnConnectMesh.isEnabled = true
                binding.btnScanRoomQr.isEnabled = true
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

        val enteredPasscode = binding.etRoomPasscode.text?.toString().orEmpty().trim()
        if (qrPayload != null) {
            app.meshManager.startJoiningFromQr(qrPayload, passcode = enteredPasscode)
        } else {
            app.meshManager.startJoining(manualCode, passcode = enteredPasscode)
        }
    }

    private fun ensureNetworkReady(): Boolean {
        val status = RadioCheckHelper.checkRadios(this)
        if (!status.isLocalMeshReady) {
            WaveyDialogs.showAction(
                context = this,
                title = "Enable Wi-Fi",
                message = "Turn on Wi-Fi or connect to the Host's Hotspot to join a TaalMesh Room.",
                positiveLabel = "Open Wi-Fi",
                negativeLabel = "Cancel"
            ) {
                runCatching { startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }
            }
            return false
        }
        return true
    }

    override fun onDestroy() {
        if (!joinedSuccessfully && isFinishing) {
            app.meshManager.listener = null
            if (app.meshManager.currentTeamCode.isNotEmpty()) {
                app.meshManager.stopSession(broadcastEnd = false)
            }
        }
        super.onDestroy()
    }
}
