package com.syncwave.app.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.syncwave.app.R
import com.syncwave.app.databinding.ActivitySetupBinding

class SetupActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySetupBinding
    private var selectedRoleHost = true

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
            startActivity(Intent(this, SavedLogsActivity::class.java))
            finish()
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
