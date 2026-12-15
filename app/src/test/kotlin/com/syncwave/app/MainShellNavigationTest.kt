package com.syncwave.app

import android.os.Looper
import android.view.View
import android.widget.TextView
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.syncwave.app.ui.HomeFragment
import com.syncwave.app.ui.MainShellActivity
import com.syncwave.app.ui.MemberJoinActivity
import com.syncwave.app.ui.ProfileFragment
import com.syncwave.app.ui.SetupActivity
import com.syncwave.app.ui.StudioFragment
import com.syncwave.app.ui.TeamFragment
import com.syncwave.app.ui.widget.AnimatedCoralWaveView
import com.syncwave.app.ui.widget.ProfileAvatarHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows

@RunWith(org.robolectric.RobolectricTestRunner::class)
class MainShellNavigationTest {

    @Test
    fun `BottomNavigationView switches tabs cleanly and shows zero fake idle state`() {
        val controller = Robolectric.buildActivity(MainShellActivity::class.java).setup()
        val activity = controller.get()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val nav = activity.findViewById<BottomNavigationView>(R.id.bottomNav)

        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is HomeFragment)

        // Dispatch via MenuBuilder BEFORE checked state changes (exact trigger of old StackOverflowError)
        nav.menu.performIdentifierAction(R.id.nav_team, 0)
        activity.supportFragmentManager.executePendingTransactions()
        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is TeamFragment)
        assertEquals(
            activity.getString(R.string.team_no_active_session),
            activity.findViewById<TextView>(R.id.tvTeamHeader).text.toString()
        )

        // Studio tab must show real empty/no-session text (never "1 Devices Synced • 3ms Delay" or "Aura_Beats.mp3")
        nav.selectedItemId = R.id.nav_studio
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(R.id.nav_studio, nav.selectedItemId)
        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is StudioFragment)
        assertEquals(
            activity.getString(R.string.studio_no_session),
            activity.findViewById<TextView>(R.id.tvStudioDelayBanner).text.toString()
        )
        assertEquals(
            activity.getString(R.string.studio_no_audio_title),
            activity.findViewById<TextView>(R.id.tvStudioTrackTitle).text.toString()
        )

        // Profile tab must NOT include "Anchor Host" or hardcoded "2ms"
        nav.selectedItemId = R.id.nav_profile
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(R.id.nav_profile, nav.selectedItemId)
        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is ProfileFragment)
        val profileName = activity.findViewById<TextView>(R.id.tvProfileNameRole).text.toString()
        assertFalse(profileName.contains("Anchor Host"))
        assertEquals("--", activity.findViewById<TextView>(R.id.tvStatSyncMs).text.toString())

        nav.selectedItemId = R.id.nav_home
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(R.id.nav_home, nav.selectedItemId)
        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is HomeFragment)

        // Programmatic switchTab must also sync nav selection without recursion
        activity.switchTab(R.id.nav_team)
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(R.id.nav_team, nav.selectedItemId)
        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is TeamFragment)
    }

    @Test
    fun `ProfileAvatarHelper persists selected Wavey preset`() {
        val ctx = RuntimeEnvironment.getApplication()
        assertEquals(6, ProfileAvatarHelper.presets.size)
        ProfileAvatarHelper.setSelectedAvatarId(ctx, ProfileAvatarHelper.AVATAR_LAVENDER)
        assertEquals(ProfileAvatarHelper.AVATAR_LAVENDER, ProfileAvatarHelper.getSelectedAvatarId(ctx))
    }

    @Test
    fun `Ending active session clears team code across all fragments`() {
        val controller = Robolectric.buildActivity(MainShellActivity::class.java).setup()
        val activity = controller.get()
        Shadows.shadowOf(Looper.getMainLooper()).idle()

        activity.endActiveSessionKeepingTab()
        assertEquals("", activity.app.meshManager.currentTeamCode)
        assertEquals(-1L, activity.app.meshManager.currentSessionId)
        assertFalse(activity.app.meshManager.isHost)
        assertFalse(activity.hasSelectedAudio)
    }

    @Test
    fun `SetupActivity and MemberJoinActivity inflate cleanly`() {
        Robolectric.buildActivity(SetupActivity::class.java).setup()
        Robolectric.buildActivity(MemberJoinActivity::class.java).setup()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `AnimatedCoralWaveView measures and lays out cleanly`() {
        val wave = AnimatedCoralWaveView(RuntimeEnvironment.getApplication())
        wave.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(420, View.MeasureSpec.EXACTLY)
        )
        wave.layout(0, 0, 1080, 420)
        assertEquals(1080, wave.measuredWidth)
        assertEquals(420, wave.measuredHeight)
    }
}
