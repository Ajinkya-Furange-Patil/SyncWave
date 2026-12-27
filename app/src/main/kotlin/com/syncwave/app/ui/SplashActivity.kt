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
import com.syncwave.app.mesh.RoomQrCodec
import com.syncwave.app.util.Constants
import com.syncwave.app.util.PermissionHelper
import com.syncwave.app.util.ReferralManager

class SplashActivity : AppCompatActivity() {

    private lateinit var binding: ActivitySplashBinding
    private val mainHandler = Handler(Looper.getMainLooper())
    private var askedOnce = false
    private var launchedTourThisSession = false
    private var waitingForSettingsReturn = false
    private var navigatingAway = false
    private var pendingInviteLink: RoomQrCodec.InviteJoinLink? = null

    private val initialEvalRunnable = Runnable { evaluatePermissions() }

    private val tourLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        navigatingAway = false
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
        captureDeepLink(intent)

        binding.btnGrantPermissions.setOnClickListener {
            mainHandler.removeCallbacks(initialEvalRunnable)
            val missing = PermissionHelper.getMissingPermissions(this)
            if (missing.isEmpty()) {
                proceedNext()
            } else if (askedOnce && missing.none { shouldShowRequestPermissionRationale(it) }) {
                waitingForSettingsReturn = true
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
            val invite = pendingInviteLink
            if (Constants.TEAM_CODE_REGEX.matches(code)) {
                launchMemberJoinFromInviteOrCode(
                    code = code,
                    hostIp = if (invite?.roomCode == code) invite.hostIp else "",
                    viaInvite = invite != null
                )
            } else {
                startActivity(Intent(this, MainShellActivity::class.java))
            }
            finish()
        }

        binding.tvSkipOnboarding.setOnClickListener {
            markOnboarded()
            val invite = pendingInviteLink
            if (invite != null) {
                launchMemberJoinFromInviteOrCode(invite.roomCode, invite.hostIp, viaInvite = true)
            } else {
                startActivity(Intent(this, MainShellActivity::class.java))
            }
            finish()
        }

        mainHandler.postDelayed(initialEvalRunnable, 550L)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureDeepLink(intent)
    }

    private fun captureDeepLink(launchIntent: Intent?) {
        val parsed = RoomQrCodec.parseJoinDeepLink(launchIntent?.data) ?: return
        pendingInviteLink = parsed
        ReferralManager.savePendingIncomingReferral(
            context = this,
            referrerId = parsed.referrerId,
            referrerName = parsed.referrerName,
            token = parsed.referralToken,
            roomCode = parsed.roomCode
        )
    }

    private fun launchMemberJoinFromInviteOrCode(code: String, hostIp: String, viaInvite: Boolean) {
        startActivity(
            Intent(this, MemberJoinActivity::class.java)
                .putExtra("team_code", code)
                .putExtra(MemberJoinActivity.EXTRA_DIRECT_HOST_IP, hostIp)
                .putExtra(MemberJoinActivity.EXTRA_VIA_INVITE, viaInvite)
                .putExtra(MemberJoinActivity.EXTRA_AUTO_CONNECT, hostIp.isNotBlank())
        )
    }

    override fun onResume() {
        super.onResume()
        if (waitingForSettingsReturn && !navigatingAway) {
            waitingForSettingsReturn = false
            evaluatePermissions()
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(initialEvalRunnable)
        super.onDestroy()
    }

    private fun evaluatePermissions() {
        if (navigatingAway || isFinishing || isDestroyed) return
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
        if (navigatingAway || isFinishing || isDestroyed) return
        val prefs = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE)
        if (!prefs.getBoolean(Constants.PREF_TOUR_COMPLETED, false) && !launchedTourThisSession) {
            launchedTourThisSession = true
            navigatingAway = true
            tourLauncher.launch(
                Intent(this, AppTourActivity::class.java)
                    .putExtra(AppTourActivity.EXTRA_FROM_ONBOARDING, true)
            )
            return
        }
        showWelcomeOrMain()
    }

    private fun showWelcomeOrMain() {
        if (navigatingAway || isFinishing || isDestroyed) return
        val prefs = getSharedPreferences(Constants.PREFS_NAME, MODE_PRIVATE)
        val invite = pendingInviteLink
        if (!prefs.getBoolean(Constants.PREF_ONBOARDED, false)) {
            if (invite != null) {
                binding.etOnboardTeamId.setText(invite.roomCode)
            }
            binding.onboardingOverlay.visibility = View.VISIBLE
        } else {
            navigatingAway = true
            if (invite != null) {
                launchMemberJoinFromInviteOrCode(invite.roomCode, invite.hostIp, viaInvite = true)
            } else {
                startActivity(Intent(this, MainShellActivity::class.java))
            }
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
