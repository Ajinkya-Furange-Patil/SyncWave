package com.syncwave.app

import android.content.Intent
import android.os.Looper
import android.widget.TextView
import com.syncwave.app.ui.MainShellActivity
import java.io.File
import org.junit.Assert.assertEquals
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
    fun `BuildConfig version and Profile UI reflect v4_2_0 build 23`() {
        assertEquals(23, BuildConfig.VERSION_CODE)
        assertEquals("4.2.0", BuildConfig.VERSION_NAME)

        val ctx = RuntimeEnvironment.getApplication()
        val controller = Robolectric.buildActivity(
            MainShellActivity::class.java,
            Intent(ctx, MainShellActivity::class.java).putExtra("tab", "PROFILE")
        ).setup()
        val activity = controller.get()
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        val verText = activity.findViewById<TextView>(R.id.tvProfileFooterVersion).text.toString()
        assertEquals("SyncWave v4.2.0", verText)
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
        assertTrue(fdroidYml.contains("CurrentVersion: '4.2.0'"))
        assertTrue(fdroidYml.contains("CurrentVersionCode: 23"))
        assertTrue(fdroidYml.contains("third_party/opus"))

        val changelog23 = File(root, "fastlane/metadata/android/en-US/changelogs/23.txt").readText()
        assertTrue(changelog23.isNotBlank())
        assertTrue(changelog23.length <= 500)

        assertTrue(File(root, "docs/TROUBLESHOOTING.md").isFile)
        assertTrue(File(root, "docs/RELEASE_NOTES_v4.2.0.md").isFile)
        assertTrue(File(root, ".github/ISSUE_TEMPLATE/feature_request.md").isFile)
        assertTrue(File(root, ".github/ISSUE_TEMPLATE/config.yml").isFile)
    }
}
