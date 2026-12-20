package com.taigashinohara.mochimori

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * Audit test gap T-5: the widget's state wording had no tests —
 * including the charging + heat priority that audit L-4 found
 * diverging from the home screen.
 *
 * Since v0.4.10 the widget shows no state words at all (owner's
 * decision, NOISE_REVIEW_v0.4.8 §5 item 1): the face and the level
 * percent carry the state, and the state survives only in the
 * content description via [WidgetUpdater.spokenStatusText]. These
 * tests pin that spoken text — the L-4 priority (heat is named
 * beside the title, never instead of it) still applies there.
 */
class WidgetUpdaterTest {
    @Test fun resizingReservesSpaceForLargeType() {
        assertEquals(false, WidgetUpdater.fitsTimestamp(110, 110, 1f))
        assertEquals(true, WidgetUpdater.fitsTimestamp(110, 150, 1f))
        assertEquals(false, WidgetUpdater.fitsTimestamp(110, 210, 2f))
        assertEquals(false, WidgetUpdater.fitsTimestamp(210, 150, 1.5f))
        assertEquals(true, WidgetUpdater.fitsTimestamp(210, 210, 2f))
    }


    @Test fun batteryEventsOnlyInvalidateVisibleWidgetChanges() {
        val base = BatterySnapshot(
            levelPercent = 30, levelKnown = true, tempC = 35f, tempKnown = true,
            charging = false, brightness = 100, canWriteSettings = false,
        )
        val initial = WidgetBatteryState(base)
        assertEquals(initial, WidgetBatteryState(base.copy(tempC = 35.1f, voltageMv = 3900, chargeCounterMicroAh = 10)))
        assertNotEquals(initial, WidgetBatteryState(base.copy(levelPercent = 29)))
        assertNotEquals(initial, WidgetBatteryState(base.copy(levelKnown = false)))
        assertNotEquals(initial, WidgetBatteryState(base.copy(charging = true)))
        assertNotEquals(initial, WidgetBatteryState(base.copy(tempC = BatteryJudge.HOT_TEMP_C)))
    }

    private fun judge(
        level: Int,
        tempC: Float = 30f,
        charging: Boolean = false,
        profileStatus: ProfileManager.Status = ProfileManager.Status.INACTIVE,
    ) = BatteryJudge.judge(
        BatteryJudge.Input(
            levelPercent = level,
            tempC = tempC,
            brightness = 100,
            autoSavingEnabled = true,
            charging = charging,
            profileStatus = profileStatus,
        ),
    )

    @Test fun chargingAndHot_spokenNamesHeatBesideCharging_likeHome() {
        // Home's main label is 充電中 here; the heat is auxiliary.
        // The spoken status must not contradict it with 発熱 alone
        // (L-4) — it names the heat beside the title.
        val result = judge(level = 50, tempC = 42f, charging = true)
        assertEquals(BatteryJudge.State.CHARGING, result.state)
        assertEquals("発熱・充電中", WidgetUpdater.spokenStatusText(result, isHot = true))
    }

    @Test fun hotVerdict_spokenIsTheTitleWithoutDuplication() {
        // When heat IS the verdict, the title already says 発熱 —
        // the spoken text must not repeat it as 「発熱・発熱」.
        val result = judge(level = 80, tempC = 42f)
        assertEquals(BatteryJudge.FixKind.HEAT, result.fixKind)
        assertEquals("発熱", WidgetUpdater.spokenStatusText(result, isHot = true))
    }

    @Test fun notHot_spokenFollowsTheJudgeTitle() {
        val result = judge(level = 80)
        assertEquals("見守り中", WidgetUpdater.spokenStatusText(result, isHot = false))
    }

    @Test fun emergency_spokenFollowsTheJudgeTitle() {
        // The old visible label shortened this to 「低残量」; the
        // spoken text uses the judge's title as-is.
        val result = judge(level = 10)
        assertEquals(BatteryJudge.State.EMERGENCY, result.state)
        assertEquals(result.title, WidgetUpdater.spokenStatusText(result, isHot = false))
    }

    @Test fun profileActive_spokenFollowsTheJudgeTitle() {
        val result = judge(level = 20, profileStatus = ProfileManager.Status.ACTIVE)
        assertEquals(result.title, WidgetUpdater.spokenStatusText(result, isHot = false))
    }

    @Test fun restorePending_spokenFollowsTheJudgeTitle() {
        val result = judge(level = 50, profileStatus = ProfileManager.Status.RESTORE_PENDING)
        assertEquals("復元待ち", WidgetUpdater.spokenStatusText(result, isHot = false))
    }
}
