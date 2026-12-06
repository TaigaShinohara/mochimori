package com.taigashinohara.mochimori

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Audit test gap T-5: the widget's label choice
 * (WidgetUpdater.compactLabel) had no tests — including the
 * charging + heat priority that audit L-4 found diverging from
 * the home screen.
 */
class WidgetUpdaterTest {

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

    @Test fun chargingAndHot_labelIsCharging_likeHome() {
        // Home's main label is 充電中 here; the heat is an auxiliary
        // line. The widget must not contradict it with 発熱 (L-4).
        val result = judge(level = 50, tempC = 42f, charging = true)
        assertEquals(BatteryJudge.State.CHARGING, result.state)
        assertEquals("充電中", WidgetUpdater.compactLabel(result))
    }

    @Test fun hotWhileDischarging_labelIsHeat() {
        val result = judge(level = 80, tempC = 42f)
        assertEquals(BatteryJudge.FixKind.HEAT, result.fixKind)
        assertEquals("発熱", WidgetUpdater.compactLabel(result))
    }

    @Test fun emergency_labelIsLowLevel() {
        val result = judge(level = 10)
        assertEquals(BatteryJudge.State.EMERGENCY, result.state)
        assertEquals("低残量", WidgetUpdater.compactLabel(result))
    }

    @Test fun profileActive_labelIsSaving() {
        val result = judge(level = 20, profileStatus = ProfileManager.Status.ACTIVE)
        assertEquals("節電中", WidgetUpdater.compactLabel(result))
    }

    @Test fun plainSaving_labelFollowsTheJudgeTitle() {
        val result = judge(level = 80)
        assertEquals("見守り中", WidgetUpdater.compactLabel(result))
    }

    @Test fun restorePending_labelFollowsTheJudgeTitle() {
        val result = judge(level = 50, profileStatus = ProfileManager.Status.RESTORE_PENDING)
        assertEquals("復元待ち", WidgetUpdater.compactLabel(result))
    }
}
