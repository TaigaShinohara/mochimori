package com.taigashinohara.mochimori

import android.app.NotificationManager
import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Notification landing (transition review M-1/L-4, test gap T-4):
 * every alert's tap intent must carry the widget tap's flags
 * (NEW_TASK | CLEAR_TOP, so a running instance is reused, never
 * stacked) and the landing extra that names its screen — level
 * alerts open ステータス, charge and heat land on home.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NotifierLandingTest {

    /** Post one alert and return the intent its tap would fire. */
    private fun postedIntent(post: () -> Boolean): Intent {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        assertTrue("the alert must post", post())
        val nm = app.getSystemService(NotificationManager::class.java)
        val all = shadowOf(nm).allNotifications
        assertEquals("exactly one notification", 1, all.size)
        val pi = all[0].notification.contentIntent
        assertNotNull("the notification must carry a tap intent", pi)
        return shadowOf(pi!!).savedIntent
    }

    private fun assertLanding(intent: Intent, screen: Int) {
        assertEquals(
            MainActivity::class.java.name, intent.component?.className,
        )
        assertTrue(
            "CLEAR_TOP must be set (M-1)",
            intent.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP != 0,
        )
        assertTrue(
            "NEW_TASK must be set (M-1)",
            intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0,
        )
        assertEquals(
            "landing extra",
            screen, intent.getIntExtra(MainActivity.EXTRA_LANDING, -1),
        )
    }

    @Test
    fun levelAlert_landsOnStatus() {
        val app = RuntimeEnvironment.getApplication()
        assertLanding(postedIntent { Notifier.notifyLevel(app, 20, 18) }, 3)
    }

    @Test
    fun charge80_landsHome() {
        val app = RuntimeEnvironment.getApplication()
        assertLanding(postedIntent { Notifier.notifyCharge80(app, 80) }, 0)
    }

    @Test
    fun heat_landsHome() {
        val app = RuntimeEnvironment.getApplication()
        assertLanding(postedIntent { Notifier.notifyHeat(app, 41.5f) }, 0)
    }
}
