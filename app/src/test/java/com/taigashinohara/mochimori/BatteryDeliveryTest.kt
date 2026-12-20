package com.taigashinohara.mochimori

import android.app.AlarmManager
import android.content.Intent
import android.os.BatteryManager
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BatteryDeliveryTest {
    private val app get() = RuntimeEnvironment.getApplication() as MochiApp

    @Test fun overlappingActivityLifecyclesDoNotDropOrDuplicateBatteryUpdates() {
        val received = mutableListOf<Int>()
        val first: (BatterySnapshot) -> Boolean = { error("paused listener") }
        val second: (BatterySnapshot) -> Boolean = { received.add(it.levelPercent) }
        app.observeWidgets(true)
        app.resumeBatteryUpdates(first)
        app.resumeBatteryUpdates(second)
        app.pauseBatteryUpdates(first)
        app.observeWidgets(false)
        shadowOf(Looper.getMainLooper()).idle()
        received.clear()
        sendLevel(29)
        app.pauseBatteryUpdates(second)
        sendLevel(30)
        assertEquals(listOf(29), received)
    }

    private fun sendLevel(percent: Int) {
        app.sendBroadcast(Intent(Intent.ACTION_BATTERY_CHANGED)
            .putExtra(BatteryManager.EXTRA_LEVEL, percent)
            .putExtra(BatteryManager.EXTRA_SCALE, 100))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun bootAndUpgradeReplaceTheSameQuarterHourlyAlarm() {
        val receiver = BatteryCheckReceiver()
        val alarms = shadowOf(app.getSystemService(AlarmManager::class.java)!!)
        for (action in listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED)) {
            receiver.onReceive(app, Intent(action))
            val scheduled = alarms.scheduledAlarms.single()
            assertEquals(15 * 60 * 1000L, scheduled.interval)
            assertEquals(AlarmManager.ELAPSED_REALTIME_WAKEUP, scheduled.type)
        }
    }
}
