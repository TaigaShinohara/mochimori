package com.taigashinohara.mochimori

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Audit test gap T-2: BatteryHistory.record's boundary rules —
 * the 5-minute same-value drop, and the 64-sample / 48-hour prune
 * interacting with record — had no tests (only BatteryPace's pure
 * estimate maths was covered).
 *
 * The history is seeded directly in its stored form with
 * timestamps relative to the real clock: Robolectric's shadow
 * clock does not drive System.currentTimeMillis() in this setup,
 * so record() always sees "now" and the seeds carry the past.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BatteryHistoryTest {
    private val context = RuntimeEnvironment.getApplication()
    private val min = 60_000L
    private val hour = 60 * min

    @Before fun setUp() {
        prefs().edit().clear().commit()
    }

    private fun prefs() =
        context.getSharedPreferences("battery_history", Context.MODE_PRIVATE)

    /** Seed stored samples: (ageMs before now, level, charging).
     *  Written in BatteryPace.encode's form under its real key. */
    private fun seed(vararg samples: Triple<Long, Int, Boolean>) {
        val now = System.currentTimeMillis()
        val text = samples.joinToString(",") { (ageMs, level, charging) ->
            "${now - ageMs}:$level:${if (charging) 1 else 0}"
        }
        prefs().edit().putString("samples_v1", text).commit()
    }

    private fun snap(level: Int, charging: Boolean) = BatterySnapshot(
        levelPercent = level,
        levelKnown = true,
        tempC = 30f,
        tempKnown = true,
        charging = charging,
        brightness = 100,
        canWriteSettings = true,
    )

    @Test fun record_dropsSameValueWithinFiveMinutes() {
        seed(Triple(3 * min, 90, false))
        BatteryHistory.record(context, snap(90, charging = false))
        assertEquals(1, BatteryHistory.load(context).size)
    }

    @Test fun record_keepsSameValueAfterFiveMinutes() {
        // The same value carries new information again once the gap
        // is wide enough — the pace window needs the span.
        seed(Triple(6 * min, 90, false))
        BatteryHistory.record(context, snap(90, charging = false))
        assertEquals(2, BatteryHistory.load(context).size)
    }

    @Test fun record_keepsChangedLevelImmediately() {
        seed(Triple(1 * min, 90, false))
        BatteryHistory.record(context, snap(89, charging = false))
        assertEquals(2, BatteryHistory.load(context).size)
    }

    @Test fun record_keepsChargingFlipImmediately() {
        seed(Triple(1 * min, 90, false))
        BatteryHistory.record(context, snap(90, charging = true))
        assertEquals(2, BatteryHistory.load(context).size)
    }

    @Test fun record_ignoresUnknownLevel() {
        BatteryHistory.record(
            context,
            BatterySnapshot(
                levelPercent = 0, levelKnown = false, tempC = 0f, tempKnown = false,
                charging = false, brightness = -1, canWriteSettings = false,
            ),
        )
        assertTrue(BatteryHistory.load(context).isEmpty())
    }

    @Test fun record_prunesSamplesOlderThan48Hours() {
        seed(Triple(49 * hour, 90, false))
        BatteryHistory.record(context, snap(80, charging = false))
        val loaded = BatteryHistory.load(context)
        assertEquals(1, loaded.size)
        assertEquals(80, loaded[0].levelPercent)
    }

    @Test fun record_capsAt64Samples() {
        // 64 stored samples, alternating levels, the newest a
        // minute old; one more record must keep the total at 64
        // and keep the new sample.
        val stored = (0 until 64).map { i ->
            Triple((64 - i) * min, if (i % 2 == 0) 90 else 89, false)
        }
        seed(*stored.toTypedArray())
        BatteryHistory.record(context, snap(50, charging = false))
        val loaded = BatteryHistory.load(context)
        assertEquals(64, loaded.size)
        assertEquals(50, loaded.last().levelPercent)
    }
}
