package com.syncwave.app.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.syncwave.app.R
import com.syncwave.app.databinding.ActivitySetupBinding

class SetupActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySetupBinding
    private var selectedRoleHost = true

    private val savedLogsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        val deletedActive = data?.getBooleanExtra(SavedLogsActivity.EXTRA_DELETED_ACTIVE, false) == true
        val openTeam = data?.getStringExtra(SavedLogsActivity.EXTRA_OPEN_TEAM_ID).orEmpty()
        val openRole = data?.getStringExtra(SavedLogsActivity.EXTRA_OPEN_ROLE) ?: "HOST"
        if (result.resultCode == Activity.RESULT_OK && openTeam.isNotBlank()) {
            if (callingActivity != null) {
                setResult(Activity.RESULT_OK, data)
            } else {
                startActivity(
                    Intent(this, MainShellActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        .putExtra(SavedLogsActivity.EXTRA_OPEN_TEAM_ID, openTeam)
                        .putExtra(SavedLogsActivity.EXTRA_OPEN_ROLE, openRole)
                        .putExtra(SavedLogsActivity.EXTRA_DELETED_ACTIVE, deletedActive)
                )
            }
            finish()
        } else if (deletedActive) {
            setResult(Activity.RESULT_CANCELED, Intent().putExtra(SavedLogsActivity.EXTRA_DELETED_ACTIVE, true))
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivitySetupBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.cardSetupHost.setOnClickListener {
            selectedRoleHost = true
            binding.cardSetupHost.strokeWidth = 4
            binding.cardSetupJoin.strokeWidth = 1
        }
        binding.cardSetupJoin.setOnClickListener {
            selectedRoleHost = false
            binding.cardSetupJoin.strokeWidth = 4
            binding.cardSetupHost.strokeWidth = 1
        }
        binding.cardSetupLiveApp.setOnClickListener {
            startActivity(Intent(this, MainShellActivity::class.java).putExtra("action", "LIVE_HOST"))
            finish()
        }
        binding.cardSetupLocalTrack.setOnClickListener {
            startActivity(Intent(this, MainShellActivity::class.java).putExtra("action", "PICK_TRACK"))
            finish()
        }
        binding.cardSetupOutput.setOnClickListener {
            com.syncwave.app.ui.widget.WaveyDialogs.showAction(
                context = this,
                title = getString(R.string.speaker_headset),
                message = "SyncWave detects Speaker, Wired, Bluetooth & Earbuds automatically and supports Silent Disco Privacy & Auto-Calibration.",
                positiveLabel = getString(R.string.acoustic_calibrate_btn),
                negativeLabel = getString(R.string.ok_label)
            ) {
                startActivity(Intent(this, MainShellActivity::class.java).putExtra("action", "CALIBRATE"))
                finish()
            }
        }
        binding.cardSetupHistory.setOnClickListener {
            savedLogsLauncher.launch(Intent(this, SavedLogsActivity::class.java))
        }
        binding.btnStartSyncing.setOnClickListener {
            if (selectedRoleHost) {
                startActivity(Intent(this, MainShellActivity::class.java).putExtra("action", "HOST_ROOM"))
            } else {
                startActivity(Intent(this, MemberJoinActivity::class.java))
            }
            finish()
        }
    }
}
