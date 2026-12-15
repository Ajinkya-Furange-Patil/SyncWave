package com.syncwave.app

import android.os.Build
import android.view.View
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.syncwave.app.ui.HomeFragment
import com.syncwave.app.ui.MainShellActivity
import com.syncwave.app.ui.ProfileFragment
import com.syncwave.app.ui.StudioFragment
import com.syncwave.app.ui.TeamFragment
import com.syncwave.app.ui.widget.AnimatedCoralWaveView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(org.robolectric.RobolectricTestRunner::class)
@Config(sdk = [Build.VERSION_CODES.TIRAMISU])
class MainShellNavigationTest {

    @Test
    fun `BottomNavigationView switches across all four tabs without recursion`() {
        val controller = Robolectric.buildActivity(MainShellActivity::class.java).setup()
        val activity = controller.get()
        val nav = activity.findViewById<BottomNavigationView>(R.id.bottomNav)

        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is HomeFragment)

        // Simulate tapping each menu item directly (regression test for StackOverflowError)
        nav.findViewById<View>(R.id.nav_team).performClick()
        assertEquals(R.id.nav_team, nav.selectedItemId)
        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is TeamFragment)

        nav.findViewById<View>(R.id.nav_studio).performClick()
        assertEquals(R.id.nav_studio, nav.selectedItemId)
        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is StudioFragment)

        nav.findViewById<View>(R.id.nav_profile).performClick()
        assertEquals(R.id.nav_profile, nav.selectedItemId)
        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is ProfileFragment)

        nav.findViewById<View>(R.id.nav_home).performClick()
        assertEquals(R.id.nav_home, nav.selectedItemId)
        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is HomeFragment)

        // Programmatic switchTab must also sync nav selection without recursion
        activity.switchTab(R.id.nav_team)
        assertEquals(R.id.nav_team, nav.selectedItemId)
        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragmentContainer) is TeamFragment)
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
