package com.syncwave.app

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import android.widget.TextView
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.syncwave.app.ui.MainShellActivity
import com.syncwave.app.util.AppUpdateChecker
import com.syncwave.app.util.Constants
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows

@RunWith(org.robolectric.RobolectricTestRunner::class)
class Phase13ReleaseReadinessTest {

    private fun findRepoRoot(): File? {
        return generateSequence(File(".").canonicalFile) { it.parentFile }
            .firstOrNull { File(it, "LICENSE").isFile && File(it, "metadata/com.syncwave.app.yml").isFile }
    }

    @Test
    fun `BuildConfig version and Profile UI reflect v4_2_1 build 24`() {
        assertEquals(24, BuildConfig.VERSION_CODE)
        assertEquals("4.2.1", BuildConfig.VERSION_NAME)

        val ctx = RuntimeEnvironment.getApplication()
        val controller = Robolectric.buildActivity(
            MainShellActivity::class.java,
            Intent(ctx, MainShellActivity::class.java).putExtra("tab", "PROFILE")
        ).setup()
        val activity = controller.get()
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val verText = activity.findViewById<TextView>(R.id.tvProfileFooterVersion).text.toString()
        assertEquals("SyncWave v4.2.1", verText)
    }

    @Test
    fun `License, third-party attributions, F-Droid metadata, Fastlane changelog & launch docs are synchronized`() {
        val root = findRepoRoot() ?: return

        val license = File(root, "LICENSE").readText()
        assertTrue(license.contains("Apache License"))
        assertTrue(license.contains("Version 2.0"))

        val thirdParty = File(root, "THIRD_PARTY_LICENSES.md").readText()
        assertTrue(thirdParty.contains("libopus"))
        assertTrue(thirdParty.contains("BSD-3-Clause"))
        assertTrue(thirdParty.contains("Google Oboe"))
        assertTrue(thirdParty.contains("ZXing Core"))

        val fdroidYml = File(root, "metadata/com.syncwave.app.yml").readText()
        assertTrue(fdroidYml.contains("License: Apache-2.0"))
        assertTrue(fdroidYml.contains("CurrentVersion: '4.2.1'"))
        assertTrue(fdroidYml.contains("CurrentVersionCode: 24"))
        assertTrue(fdroidYml.contains("third_party/opus"))

        val changelog24 = File(root, "fastlane/metadata/android/en-US/changelogs/24.txt").readText()
        assertTrue(changelog24.isNotBlank())
        assertTrue(changelog24.length <= 500)

        assertTrue(File(root, "docs/TROUBLESHOOTING.md").isFile)
        assertTrue(File(root, "docs/RELEASE_NOTES_v4.2.0.md").isFile)
        assertTrue(File(root, "web/index.html").isFile)
        assertTrue(File(root, "web/app.js").isFile)
        assertTrue(File(root, "web/styles.css").isFile)
        assertTrue(File(root, ".github/ISSUE_TEMPLATE/feature_request.md").isFile)
        assertTrue(File(root, ".github/ISSUE_TEMPLATE/config.yml").isFile)
    }

    @Test
    fun `AppUpdateChecker compares SemVer cleanly, parses GitHub release JSON, and surfaces Profile badge when newer release cached`() {
        assertTrue(AppUpdateChecker.isNewerVersion("v4.3.0", "4.2.1"))
        assertFalse(AppUpdateChecker.isNewerVersion("v4.2.1", "4.2.1"))
        assertFalse(AppUpdateChecker.isNewerVersion("4.1.9", "4.2.1"))

        val sampleJson = """
            {
              "tag_name": "v9.9.9",
              "html_url": "https://github.com/Ajinkya-Furange-Patil/SyncWave/releases/tag/v9.9.9",
              "body": "Bug fixes and faster sync.",
              "assets": [
                {"name": "app-universal-release.apk", "browser_download_url": "https://example.com/universal.apk"},
                {"name": "app-arm64-v8a-release.apk", "browser_download_url": "https://example.com/arm64.apk"}
              ]
            }
        """.trimIndent()
        val parsed = AppUpdateChecker.parseGitHubReleaseJson(
            rawJson = sampleJson,
            currentVersion = "4.2.1",
            supportedAbis = arrayOf("arm64-v8a", "armeabi-v7a")
        )
        assertNotNull(parsed)
        assertEquals(AppUpdateChecker.Status.UPDATE_AVAILABLE, parsed!!.status)
        assertEquals("v9.9.9", parsed.latestVersion)
        assertEquals("https://example.com/arm64.apk", parsed.downloadUrl)

        val ctx = RuntimeEnvironment.getApplication()
        AppUpdateChecker.saveCachedResult(ctx, parsed)

        val controller = Robolectric.buildActivity(
            MainShellActivity::class.java,
            Intent(ctx, MainShellActivity::class.java).putExtra("tab", "PROFILE")
        ).setup()
        val activity = controller.get()
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val badge = activity.findViewById<View>(R.id.cardAppUpdateBadge)
        val sub = activity.findViewById<TextView>(R.id.tvAppUpdatesSub)
        val nav = activity.findViewById<BottomNavigationView>(R.id.bottomNav)
        assertEquals(View.VISIBLE, badge.visibility)
        assertTrue(sub.text.toString().contains("v9.9.9"))
        assertNotNull(nav.getBadge(R.id.nav_profile))

        ctx.getSharedPreferences(Constants.PREFS_NAME, Context.MODE_PRIVATE).edit().clear().commit()
    }
}
