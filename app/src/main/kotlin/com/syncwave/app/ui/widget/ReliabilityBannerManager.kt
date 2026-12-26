package com.syncwave.app.ui.widget

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import com.syncwave.app.databinding.BannerCaptureBlockedBinding
import com.syncwave.app.databinding.BannerOemBatteryWarningBinding
import com.syncwave.app.util.OemBatteryHelper

/**
 * Reliability Banner Manager (Phase 9)
 * 
 * Manages UI banners for:
 * - OEM battery killer warnings
 * - Blocked capture detection
 * - Connection reliability hints
 * 
 * Features:
 * - Auto-dismissible banners
 * - User preference persistence
 * - Deep-link to OEM settings
 */
class ReliabilityBannerManager(
    private val context: Context,
    private val parentView: ViewGroup
) {
    
    companion object {
        private const val PREFS_NAME = "reliability_banners"
        private const val PREF_OEM_WARNING_DISMISSED = "oem_warning_dismissed"
        private const val PREF_CAPTURE_BLOCKED_DISMISSED = "capture_blocked_dismissed"
    }

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private var oemBannerView: View? = null
    private var captureBlockedView: View? = null

    /**
     * Show OEM battery optimization warning if needed
     */
    fun showOemBatteryWarningIfNeeded(): Boolean {
        // Check if user already dismissed
        if (prefs.getBoolean(PREF_OEM_WARNING_DISMISSED, false) || OemBatteryHelper.isSetupAcknowledged(context)) {
            return false
        }

        val status = OemBatteryHelper.getBatteryOptimizationStatus(context)
        if (!status.requiresManualSetup) {
            return false
        }

        if (oemBannerView?.parent === parentView) {
            syncParentVisibility()
            return true
        }

        // Remove existing banner if any
        oemBannerView?.let { parentView.removeView(it) }

        // Inflate new banner
        val binding = BannerOemBatteryWarningBinding.inflate(
            LayoutInflater.from(context),
            parentView,
            false
        )

        binding.tvOemWarningMessage.text = OemBatteryHelper.getShortWarning(context)
            ?: "Enable Autostart to keep SyncWave running in background"

        binding.btnFixOemSettings.setOnClickListener {
            OemBatteryHelper.markSetupAcknowledged(context, true)
            val opened = OemBatteryHelper.openAppBatterySettings(context)
            if (!opened) {
                val requested = OemBatteryHelper.requestIgnoreBatteryOptimizations(context)
                if (!requested) {
                    Toast.makeText(
                        context,
                        "Please check your device's battery settings manually",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            hideOemBatteryWarning(permanent = true)
        }

        binding.btnDismissOemWarning.setOnClickListener {
            hideOemBatteryWarning(permanent = true)
        }

        binding.cardOemWarning.visibility = View.VISIBLE
        parentView.addView(binding.root, 0) // Add at top
        oemBannerView = binding.root
        syncParentVisibility()

        return true
    }

    /**
     * Hide OEM battery warning
     */
    fun hideOemBatteryWarning(permanent: Boolean = false) {
        oemBannerView?.let {
            parentView.removeView(it)
            oemBannerView = null
        }
        syncParentVisibility()

        if (permanent) {
            prefs.edit()
                .putBoolean(PREF_OEM_WARNING_DISMISSED, true)
                .apply()
        }
    }

    /**
     * Show capture blocked banner
     */
    fun showCaptureBlockedBanner(): Boolean {
        // Check if user already dismissed
        if (prefs.getBoolean(PREF_CAPTURE_BLOCKED_DISMISSED, false)) {
            return false
        }

        if (captureBlockedView?.parent === parentView) {
            syncParentVisibility()
            return true
        }

        // Remove existing banner if any
        captureBlockedView?.let { parentView.removeView(it) }

        // Inflate new banner
        val binding = BannerCaptureBlockedBinding.inflate(
            LayoutInflater.from(context),
            parentView,
            false
        )

        binding.btnDismissCaptureBlocked.setOnClickListener {
            hideCaptureBlockedBanner(permanent = true)
        }

        binding.cardCaptureBlocked.visibility = View.VISIBLE
        
        // Insert after OEM banner if present, otherwise at top
        val insertIndex = if (oemBannerView != null) 1 else 0
        parentView.addView(binding.root, insertIndex)
        captureBlockedView = binding.root
        syncParentVisibility()

        return true
    }

    /**
     * Hide capture blocked banner
     */
    fun hideCaptureBlockedBanner(permanent: Boolean = false) {
        captureBlockedView?.let {
            parentView.removeView(it)
            captureBlockedView = null
        }
        syncParentVisibility()

        if (permanent) {
            prefs.edit()
                .putBoolean(PREF_CAPTURE_BLOCKED_DISMISSED, true)
                .apply()
        }
    }

    /**
     * Reset all banner dismissals (for testing or settings reset)
     */
    fun resetAllDismissals() {
        prefs.edit()
            .remove(PREF_OEM_WARNING_DISMISSED)
            .remove(PREF_CAPTURE_BLOCKED_DISMISSED)
            .apply()
    }

    /**
     * Check if OEM warning was previously shown and dismissed
     */
    fun wasOemWarningDismissed(): Boolean {
        return prefs.getBoolean(PREF_OEM_WARNING_DISMISSED, false)
    }

    /**
     * Clean up resources
     */
    fun cleanup() {
        oemBannerView?.let { parentView.removeView(it) }
        captureBlockedView?.let { parentView.removeView(it) }
        oemBannerView = null
        captureBlockedView = null
        syncParentVisibility()
    }

    private fun syncParentVisibility() {
        parentView.visibility = if (parentView.childCount > 0) View.VISIBLE else View.GONE
    }
}
