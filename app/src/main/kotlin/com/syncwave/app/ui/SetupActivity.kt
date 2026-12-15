package com.syncwave.app.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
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
            android.widget.Toast.makeText(
                this,
                "Audio output switches automatically between Speaker and Headset",
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
        binding.cardSetupHistory.setOnClickListener {
            startActivity(Intent(this, MainShellActivity::class.java).putExtra("tab", "HOME"))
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
