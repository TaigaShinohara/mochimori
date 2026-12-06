package com.taigashinohara.mochimori

import android.content.Intent
import android.os.BatteryManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Audit test gap T-3: BatterySnapshot.read's broadcast
 * interpretation (level/scale conversion, the temperature extra's
 * presence flag, charging states) had no direct tests.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BatterySnapshotTest {
    private val context = RuntimeEnvironment.getApplication()

    private fun broadcast(block: Intent.() -> Unit) =
        Intent(Intent.ACTION_BATTERY_CHANGED).apply(block)

    @Test fun read_interpretsLevelTemperatureAndCharging() {
        val snap = BatterySnapshot.read(
            context,
            broadcast {
                putExtra(BatteryManager.EXTRA_LEVEL, 45)
                putExtra(BatteryManager.EXTRA_SCALE, 100)
                putExtra(BatteryManager.EXTRA_TEMPERATURE, 385)
                putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_CHARGING)
                putExtra(BatteryManager.EXTRA_VOLTAGE, 4020)
                putExtra(BatteryManager.EXTRA_HEALTH, BatteryManager.BATTERY_HEALTH_GOOD)
            },
        )
        assertEquals(45, snap.levelPercent)
        assertTrue(snap.levelKnown)
        assertTrue(snap.tempKnown)
        assertEquals(38.5f, snap.tempC, 0.001f)
        assertTrue(snap.charging)
        assertEquals(4020, snap.voltageMv)
        assertEquals(BatteryManager.BATTERY_HEALTH_GOOD, snap.health)
    }

    @Test fun read_convertsLevelByScale() {
        val snap = BatterySnapshot.read(
            context,
            broadcast {
                putExtra(BatteryManager.EXTRA_LEVEL, 1)
                putExtra(BatteryManager.EXTRA_SCALE, 3)
            },
        )
        assertTrue(snap.levelKnown)
        assertEquals(33, snap.levelPercent)
    }

    @Test fun read_missingExtrasStayUnknownNotGuessed() {
        val snap = BatterySnapshot.read(context, broadcast { })
        assertFalse(snap.levelKnown)
        assertEquals(0, snap.levelPercent)
        assertFalse(snap.tempKnown)
        assertFalse(snap.charging)
        assertEquals(-1, snap.health)
        assertEquals(-1, snap.voltageMv)
    }

    @Test fun read_fullCountsAsCharging_dischargingDoesNot() {
        val full = BatterySnapshot.read(
            context,
            broadcast {
                putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_FULL)
            },
        )
        assertTrue(full.charging)
        val discharging = BatterySnapshot.read(
            context,
            broadcast {
                putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_DISCHARGING)
            },
        )
        assertFalse(discharging.charging)
    }

    @Test fun displayState_ignoresChargeCounterAndRemainingTime() {
        // Audit L-3: those two fields move constantly while
        // charging and must not count as a display change.
        val base = BatterySnapshot(
            levelPercent = 50, levelKnown = true, tempC = 30f, tempKnown = true,
            charging = true, brightness = 100, canWriteSettings = true,
            chargeCounterMicroAh = 1_000L, chargeTimeRemainingMs = 60_000L,
        )
        val moved = base.copy(chargeCounterMicroAh = 2_000L, chargeTimeRemainingMs = 30_000L)
        assertTrue(base.hasSameDisplayStateAs(moved))
        assertFalse(base.hasSameDisplayStateAs(base.copy(levelPercent = 49)))
        assertFalse(base.hasSameDisplayStateAs(base.copy(tempC = 31f)))
        assertFalse(base.hasSameDisplayStateAs(base.copy(charging = false)))
        assertFalse(base.hasSameDisplayStateAs(base.copy(brightness = 101)))
    }
}
