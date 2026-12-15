package com.syncwave.app

import android.os.Build
import android.os.Looper
import android.view.View
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.syncwave.app.ui.HomeFragment
import com.syncwave.app.ui.MainShellActivity
import com.syncwave.app.ui.MemberJoinActivity
import com.syncwave.app.ui.ProfileFragment
import com.syncwave.app.ui.SetupActivity
import com.syncwave.app.ui.StudioFragment
import com.syncwave.app.ui.TeamFragment
import com.syncwave.app.ui.widget.AnimatedCoralWaveView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(org.robolectric.RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.TIRAMISU])
class MainShellNavigationTest {

    @Test
    fun `BottomNavigationView switches across all four tabs without recursion`() {
        val controller = Robolectric.buildActivity(MainShellActivity::class.java).setup()
        val activity = controller.get()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val nav = activity.findViewById<BottomNavigationView>(R.id.bottomNav)

        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is HomeFragment)

        // Dispatch via real MenuBuilder path (matches user tapping each BottomNavigationView tab)
        nav.menu.performIdentifierAction(R.id.nav_team, 0)
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(R.id.nav_team, nav.selectedItemId)
        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is TeamFragment)

        nav.menu.performIdentifierAction(R.id.nav_studio, 0)
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(R.id.nav_studio, nav.selectedItemId)
        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is StudioFragment)

        nav.menu.performIdentifierAction(R.id.nav_profile, 0)
        activity.supportFragmentManager.executePendingTransactions()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertEquals(R.id.nav_profile, nav.selectedItemId)
        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is ProfileFragment)

        nav.menu.performIdentifierAction(R.id.nav_home, 0)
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
