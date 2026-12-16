package com.syncwave.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.syncwave.app.R
import com.syncwave.app.databinding.ActivitySplashBinding
import com.syncwave.app.util.Constants
import com.syncwave.app.util.PermissionHelper

class SplashActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySplashBinding
    private var askedOnce = false
    private var launchedTourThisSession = false

    private val tourLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        showWelcomeOrMain()
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        askedOnce = true
        evaluatePermissions()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        binding = ActivitySplashBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.btnGrantPermissions.setOnClickListener {
            val missing = PermissionHelper.getMissingPermissions(this)
            if (missing.isEmpty()) {
                proceedNext()
            } else if (askedOnce && missing.none { shouldShowRequestPermissionRationale(it) }) {
                startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", packageName, null)
                    }
                )
            } else {
                permissionLauncher.launch(missing)
            }
        }

        binding.btnOnboardNext.setOnClickListener {
            val code = binding.etOnboardTeamId.text.toString().trim()
            markOnboarded()
            if (Constants.TEAM_CODE_REGEX.matches(code)) {
                startActivity(Intent(this, MemberJoinActivity::class.java).putExtra("team_code", code))
            } else {
                startActivity(Intent(this, MainShellActivity::class.java))
            }
            finish()
        }

        binding.tvSkipOnboarding.setOnClickListener {
            markOnboarded()
            startActivity(Intent(this, MainShellActivity::class.java))
            finish()
        }

        Handler(Looper.getMainLooper()).postDelayed({ evaluatePermissions() }, 700L)
    }

    override fun onResume() {
        super.onResume()
        if (askedOnce) {
            evaluatePermissions()
        }
    }

    private fun evaluatePermissions() {
        val missing = PermissionHelper.getMissingPermissions(this)
        if (missing.isEmpty()) {
            proceedNext()
            return
        }
        binding.tvPermissionRationale.visibility = View.VISIBLE
        binding.btnGrantPermissions.visibility = View.VISIBLE
        val permanentlyDenied = askedOnce && missing.none { shouldShowRequestPermissionRationale(it) }
        binding.btnGrantPermissions.setText(
            if (permanentlyDenied) R.string.open_app_settings else R.string.grant_permissions
        )
    }

    private fun proceedNext() {
        val prefs = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE)
        if (!prefs.getBoolean(Constants.PREF_TOUR_COMPLETED, false) && !launchedTourThisSession) {
            launchedTourThisSession = true
            tourLauncher.launch(
                Intent(this, AppTourActivity::class.java)
                    .putExtra(AppTourActivity.EXTRA_FROM_ONBOARDING, true)
            )
            return
        }
        showWelcomeOrMain()
    }

    private fun showWelcomeOrMain() {
        val prefs = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE)
        if (!prefs.getBoolean(Constants.PREF_ONBOARDED, false)) {
            binding.onboardingOverlay.visibility = View.VISIBLE
        } else {
            startActivity(Intent(this, MainShellActivity::class.java))
            finish()
        }
    }

    private fun markOnboarded() {
        getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE)
            .edit()
            .putBoolean(Constants.PREF_ONBOARDED, true)
            .apply()
    }
}
