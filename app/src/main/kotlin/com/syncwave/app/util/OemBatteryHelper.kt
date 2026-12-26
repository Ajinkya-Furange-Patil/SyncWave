package com.syncwave.app.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.annotation.Keep

/**
 * OEM Battery Optimization Helper
 * 
 * Detects aggressive battery killers and provides deep-link guidance
 * to whitelist SyncWave for background operation.
 * 
 * Target OEMs:
 * - Xiaomi/MIUI/HyperOS
 * - Realme/ColorOS
 * - Vivo/FunTouch/OriginOS
 * - Oppo/ColorOS
 * - Samsung/OneUI
 * - Huawei/EMUI/HarmonyOS
 * - OnePlus/OxygenOS
 * 
 * References:
 * - https://dontkillmyapp.com/
 * - TRD-BG-04: REQUEST_IGNORE_BATTERY_OPTIMIZATIONS onboarding
 */
@Keep
object OemBatteryHelper {

    enum class OemType {
        XIAOMI,
        REALME,
        OPPO,
        VIVO,
        SAMSUNG,
        HUAWEI,
        ONEPLUS,
        GOOGLE,
        AOSP,
        UNKNOWN
    }

    data class BatteryOptimizationStatus(
        val oemType: OemType,
        val isAggressiveKiller: Boolean,
        val isIgnoringBatteryOptimizations: Boolean,
        val requiresManualSetup: Boolean,
        val userFriendlyName: String,
        val shortGuide: String,
        val detailedSteps: List<String>
    )

    /**
     * Detect OEM type from device manufacturer and model
     */
    fun detectOemType(): OemType {
        val manufacturer = Build.MANUFACTURER.lowercase()
        val brand = Build.BRAND.lowercase()

        return when {
            manufacturer.contains("xiaomi") || brand.contains("xiaomi") ||
                brand.contains("redmi") || brand.contains("poco") -> OemType.XIAOMI

            manufacturer.contains("realme") || brand.contains("realme") -> OemType.REALME

            manufacturer.contains("oppo") || brand.contains("oppo") -> OemType.OPPO

            manufacturer.contains("vivo") || brand.contains("vivo") ||
                brand.contains("iqoo") -> OemType.VIVO

            manufacturer.contains("samsung") || brand.contains("samsung") -> OemType.SAMSUNG

            manufacturer.contains("huawei") || brand.contains("huawei") ||
                brand.contains("honor") -> OemType.HUAWEI

            manufacturer.contains("oneplus") || brand.contains("oneplus") -> OemType.ONEPLUS

            manufacturer.contains("google") -> OemType.GOOGLE

            else -> OemType.UNKNOWN
        }
    }

    /**
     * Check if current device is an aggressive battery killer
     */
    fun isAggressiveBatteryKiller(oemType: OemType = detectOemType()): Boolean {
        return when (oemType) {
            OemType.XIAOMI, OemType.REALME, OemType.OPPO,
            OemType.VIVO, OemType.HUAWEI -> true
            OemType.ONEPLUS, OemType.SAMSUNG -> Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
            else -> false
        }
    }

    /**
     * Check if app is currently ignoring battery optimizations
     */
    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            pm.isIgnoringBatteryOptimizations(context.packageName)
        } else {
            true // No battery optimizations on older Android
        }
    }

    /**
     * Get comprehensive battery optimization status for current device
     */
    fun getBatteryOptimizationStatus(context: Context): BatteryOptimizationStatus {
        val oemType = detectOemType()
        val isAggressive = isAggressiveBatteryKiller(oemType)
        val isIgnoring = isIgnoringBatteryOptimizations(context)
        val requiresManual = isAggressive && !isIgnoring

        val (friendlyName, shortGuide, detailedSteps) = getOemGuidance(oemType)

        return BatteryOptimizationStatus(
            oemType = oemType,
            isAggressiveKiller = isAggressive,
            isIgnoringBatteryOptimizations = isIgnoring,
            requiresManualSetup = requiresManual,
            userFriendlyName = friendlyName,
            shortGuide = shortGuide,
            detailedSteps = detailedSteps
        )
    }

    /**
     * Checks whether the blocking pre-flight battery modal needs to interrupt Live Capture setup.
     * Once the user enables battery exemption OR confirms they turned on Autostart/Unrestricted
     * in OEM settings, we avoid nagging them repeatedly on every launch/share.
     */
    fun isSetupAcknowledged(context: Context): Boolean {
        return context.getSharedPreferences(com.syncwave.app.util.Constants.PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(com.syncwave.app.util.Constants.PREF_OEM_BATTERY_ACKNOWLEDGED, false)
    }

    fun markSetupAcknowledged(context: Context, acknowledged: Boolean = true) {
        context.getSharedPreferences(com.syncwave.app.util.Constants.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(com.syncwave.app.util.Constants.PREF_OEM_BATTERY_ACKNOWLEDGED, acknowledged)
            .apply()
    }

    fun isPreflightPromptNeeded(context: Context): Boolean {
        val status = getBatteryOptimizationStatus(context)
        if (status.isIgnoringBatteryOptimizations) return false
        return status.requiresManualSetup && !isSetupAcknowledged(context)
    }

    /**
     * Request to ignore battery optimizations (shows system dialog)
     */
    fun requestIgnoreBatteryOptimizations(context: Context): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:${context.packageName}")
                }
                context.startActivity(intent)
                true
            } else {
                false
            }
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Open app-specific battery settings (best-effort deep link)
     */
    fun openAppBatterySettings(context: Context): Boolean {
        val oemType = detectOemType()

        val intents = when (oemType) {
            OemType.XIAOMI -> listOf(
                // MIUI/HyperOS autostart settings
                Intent().setClassName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartManagementActivity"
                ),
                // Battery saver
                Intent().setClassName(
                    "com.miui.powerkeeper",
                    "com.miui.powerkeeper.ui.HiddenAppsConfigActivity"
                ),
                // Fallback to general app info
                createAppInfoIntent(context)
            )

            OemType.SAMSUNG -> listOf(
                // Samsung battery optimization
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:${context.packageName}")
                },
                createAppInfoIntent(context)
            )

            OemType.HUAWEI -> listOf(
                // Huawei protected apps
                Intent().setClassName(
                    "com.huawei.systemmanager",
                    "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"
                ),
                createAppInfoIntent(context)
            )

            OemType.OPPO, OemType.REALME -> listOf(
                // ColorOS autostart
                Intent().setClassName(
                    "com.coloros.safecenter",
                    "com.coloros.safecenter.permission.startup.StartupAppListActivity"
                ),
                createAppInfoIntent(context)
            )

            OemType.VIVO -> listOf(
                // Vivo autostart
                Intent().setClassName(
                    "com.vivo.permissionmanager",
                    "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"
                ),
                createAppInfoIntent(context)
            )

            OemType.ONEPLUS -> listOf(
                // OnePlus battery optimization
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.parse("package:${context.packageName}")
                },
                createAppInfoIntent(context)
            )

            else -> listOf(createAppInfoIntent(context))
        }

        // Try standard Android "Ignore Battery Optimizations" prompt first if not yet exempted,
        // otherwise open OEM Autostart / Battery Saver details directly.
        if (!isIgnoringBatteryOptimizations(context) && requestIgnoreBatteryOptimizations(context)) {
            markSetupAcknowledged(context, true)
            return true
        }

        // Try each OEM intent in order until one works
        for (intent in intents) {
            try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                markSetupAcknowledged(context, true)
                return true
            } catch (e: Exception) {
                // Try next intent
                continue
            }
        }

        return false
    }

    private fun createAppInfoIntent(context: Context): Intent {
        return Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
    }

    /**
     * Get OEM-specific guidance text
     */
    private fun getOemGuidance(oemType: OemType): Triple<String, String, List<String>> {
        return when (oemType) {
            OemType.XIAOMI -> Triple(
                "Xiaomi/MIUI/HyperOS",
                "Enable Autostart and disable Battery Saver for SyncWave",
                listOf(
                    "Open Security app",
                    "Tap 'Manage apps' or 'App battery saver'",
                    "Find SyncWave in the list",
                    "Enable 'Autostart'",
                    "Set battery usage to 'No restrictions'",
                    "Disable 'Battery saver' for SyncWave"
                )
            )

            OemType.REALME, OemType.OPPO -> Triple(
                "Realme/Oppo ColorOS",
                "Enable Autostart for SyncWave",
                listOf(
                    "Open Settings → App Management",
                    "Tap 'Startup Manager' or 'Auto-launch'",
                    "Find SyncWave and enable it",
                    "Go back to App Management",
                    "Tap SyncWave → Battery",
                    "Set to 'No restrictions'"
                )
            )

            OemType.VIVO -> Triple(
                "Vivo/iQOO",
                "Allow SyncWave to run in background",
                listOf(
                    "Open Settings → Battery",
                    "Tap 'Background power consumption'",
                    "Find SyncWave",
                    "Enable 'Allow background activity'",
                    "Go to Settings → Apps",
                    "Find SyncWave → Permissions",
                    "Enable 'Autostart'"
                )
            )

            OemType.SAMSUNG -> Triple(
                "Samsung OneUI",
                "Disable battery optimization for SyncWave",
                listOf(
                    "Open Settings → Apps",
                    "Tap SyncWave",
                    "Tap 'Battery'",
                    "Set to 'Unrestricted'",
                    "Go back to SyncWave settings",
                    "Tap 'Mobile data'",
                    "Enable 'Allow background data usage'"
                )
            )

            OemType.HUAWEI -> Triple(
                "Huawei/Honor",
                "Add SyncWave to protected apps",
                listOf(
                    "Open Settings → Battery",
                    "Tap 'App launch' or 'Close apps after screen lock'",
                    "Find SyncWave",
                    "Set to 'Manual management'",
                    "Enable all three options (Auto-launch, Secondary launch, Run in background)",
                    "Go to Settings → Apps",
                    "Find SyncWave → Battery",
                    "Set to 'No restrictions'"
                )
            )

            OemType.ONEPLUS -> Triple(
                "OnePlus",
                "Disable battery optimization for SyncWave",
                listOf(
                    "Open Settings → Apps",
                    "Tap SyncWave",
                    "Tap 'Battery'",
                    "Set 'Battery optimization' to 'Don't optimize'",
                    "Enable 'Allow background activity'"
                )
            )

            OemType.GOOGLE -> Triple(
                "Google Pixel",
                "Battery optimization disabled automatically",
                listOf(
                    "Settings → Apps → SyncWave → Battery",
                    "Verify 'Unrestricted' is selected",
                    "No additional steps needed"
                )
            )

            else -> Triple(
                "Standard Android",
                "Disable battery optimization for SyncWave",
                listOf(
                    "Open Settings → Apps",
                    "Find SyncWave",
                    "Tap 'Battery' or 'Battery usage'",
                    "Set to 'Unrestricted' or 'No restrictions'",
                    "If prompted, allow SyncWave to ignore battery optimizations"
                )
            )
        }
    }

    /**
     * Get user-facing warning message for pre-flight check
     */
    fun getPreflightWarningMessage(context: Context): String? {
        val status = getBatteryOptimizationStatus(context)

        return if (status.requiresManualSetup) {
            """
            ⚠️ ${status.userFriendlyName} Detected
            
            ${status.shortGuide}
            
            Without these settings, SyncWave may stop working when your screen turns off or after a few minutes.
            
            Tap 'Open Settings' to allow unrestricted background play.
            """.trimIndent()
        } else {
            null
        }
    }

    /**
     * Get short, actionable warning for in-app banner
     */
    fun getShortWarning(context: Context): String? {
        val status = getBatteryOptimizationStatus(context)

        return if (status.requiresManualSetup) {
            "${status.userFriendlyName}: Enable Autostart for uninterrupted sync"
        } else {
            null
        }
    }
}
