package com.taigashinohara.mochimori

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The savings ledger's honesty rules (v0.4.7, DESIGN §24.1): the
 * estimate counts only stretches confirmed at both ends, caps each
 * stretch, never back-fills, and prices a stretch at the input that
 * was in force during it.
 */
class SavingsMathTest {

    private val input = SavingsMath.Input(
        brightnessDelta = 123, // 200 -> 77
        timeoutDeltaSec = 105, // 120s -> 15s
        screenLevel = 77,
    )
    private val t0 = 1_700_000_000_000L
    private val fifteenMin = 15L * 60 * 1000

    // ---------- rateW ----------

    @Test
    fun rateW_zeroInputIsZero() {
        assertEquals(0.0, SavingsMath.rateW(SavingsMath.Input(0, 0, 77)), 1e-9)
    }

    @Test
    fun rateW_brightnessTerm() {
        // 123/255 of the 1 W full-screen power, halved by the
        // screen-on ratio.
        val expected = 123.0 / 255.0 * SavingsMath.SCREEN_FULL_POWER_W * SavingsMath.SCREEN_ON_RATIO
        assertEquals(expected, SavingsMath.rateW(SavingsMath.Input(123, 0, 77)), 1e-9)
    }

    @Test
    fun rateW_timeoutTerm() {
        // 6 auto-offs per hour, each 105 s earlier, burning at the
        // saver level's screen power.
        val expected = SavingsMath.AUTO_OFFS_PER_HOUR * 105 *
            (77.0 / 255.0 * SavingsMath.SCREEN_FULL_POWER_W) / 3600.0
        assertEquals(expected, SavingsMath.rateW(SavingsMath.Input(0, 105, 77)), 1e-9)
    }

    @Test
    fun rateW_clampsOutOfRangeInputs() {
        val wild = SavingsMath.rateW(SavingsMath.Input(999, -5, 999))
        val clamped = SavingsMath.rateW(SavingsMath.Input(255, 0, 255))
        assertEquals(clamped, wild, 1e-9)
    }

    // ---------- accrue ----------

    @Test
    fun accrue_firstTickOnlyOpensTheBooks() {
        val next = SavingsMath.accrue(SavingsMath.State(), t0, input)
        assertEquals(0.0, next.totalWh, 1e-9)
        assertEquals(t0, next.trackingSinceMs)
        assertEquals(t0, next.lastTickMs)
        assertEquals(input, next.lastInput)
    }

    @Test
    fun accrue_confirmedStretchAccruesAtPreviousInput() {
        val opened = SavingsMath.accrue(SavingsMath.State(), t0, input)
        val next = SavingsMath.accrue(opened, t0 + fifteenMin, input)
        val expected = SavingsMath.rateW(input) * 0.25
        assertEquals(expected, next.totalWh, 1e-9)
    }

    @Test
    fun accrue_sessionStartCountsNothingUntilConfirmed() {
        val opened = SavingsMath.accrue(SavingsMath.State(), t0, null)
        val started = SavingsMath.accrue(opened, t0 + fifteenMin, input)
        assertEquals(0.0, started.totalWh, 1e-9)
        val confirmed = SavingsMath.accrue(started, t0 + 2 * fifteenMin, input)
        assertEquals(SavingsMath.rateW(input) * 0.25, confirmed.totalWh, 1e-9)
    }

    @Test
    fun accrue_sessionEndLeavesFinalStretchUncounted() {
        val opened = SavingsMath.accrue(SavingsMath.State(), t0, input)
        val ended = SavingsMath.accrue(opened, t0 + fifteenMin, null)
        assertEquals(0.0, ended.totalWh, 1e-9)
        assertNull(ended.lastInput)
    }

    @Test
    fun accrue_gapOverCapCountsNothing() {
        val opened = SavingsMath.accrue(SavingsMath.State(), t0, input)
        val late = SavingsMath.accrue(opened, t0 + SavingsMath.MAX_ACCRUAL_GAP_MS + 1, input)
        assertEquals(0.0, late.totalWh, 1e-9)
        // The books stay open: the following confirmed stretch counts.
        val after = SavingsMath.accrue(late, t0 + SavingsMath.MAX_ACCRUAL_GAP_MS + 1 + fifteenMin, input)
        assertEquals(SavingsMath.rateW(input) * 0.25, after.totalWh, 1e-9)
    }

    @Test
    fun accrue_gapExactlyAtCapCounts() {
        val opened = SavingsMath.accrue(SavingsMath.State(), t0, input)
        val next = SavingsMath.accrue(opened, t0 + SavingsMath.MAX_ACCRUAL_GAP_MS, input)
        assertEquals(SavingsMath.rateW(input) * 0.5, next.totalWh, 1e-9)
    }

    @Test
    fun accrue_backwardsClockCountsNothing() {
        val opened = SavingsMath.accrue(SavingsMath.State(), t0, input)
        val next = SavingsMath.accrue(opened, t0 - 60_000L, input)
        assertEquals(0.0, next.totalWh, 1e-9)
    }

    @Test
    fun accrue_changedInputPricesStretchAtOldInput() {
        val stronger = SavingsMath.Input(200, 105, 77)
        val opened = SavingsMath.accrue(SavingsMath.State(), t0, input)
        val changed = SavingsMath.accrue(opened, t0 + fifteenMin, stronger)
        assertEquals(SavingsMath.rateW(input) * 0.25, changed.totalWh, 1e-9)
        val next = SavingsMath.accrue(changed, t0 + 2 * fifteenMin, stronger)
        assertEquals(
            SavingsMath.rateW(input) * 0.25 + SavingsMath.rateW(stronger) * 0.25,
            next.totalWh, 1e-9,
        )
    }

    @Test
    fun accrue_zeroDeltaSessionStaysZero() {
        val zero = SavingsMath.Input(0, 0, 120)
        var state = SavingsMath.accrue(SavingsMath.State(), t0, zero)
        repeat(8) { i ->
            state = SavingsMath.accrue(state, t0 + (i + 1) * fifteenMin, zero)
        }
        assertEquals(0.0, state.totalWh, 1e-9)
    }

    // ---------- Levels & badges ----------

    @Test
    fun levelFor_boundaries() {
        assertEquals(1, SavingsMath.levelFor(0.0).level)
        assertEquals(1, SavingsMath.levelFor(4.99).level)
        assertEquals(2, SavingsMath.levelFor(5.0).level)
        assertEquals(5, SavingsMath.levelFor(60.0).level)
        assertEquals(9, SavingsMath.levelFor(599.9).level)
        assertEquals(10, SavingsMath.levelFor(600.0).level)
        assertEquals(10, SavingsMath.levelFor(10_000.0).level)
    }

    @Test
    fun nextLevel_nullAtTop() {
        assertEquals(2, SavingsMath.nextLevel(0.0)?.level)
        assertNull(SavingsMath.nextLevel(600.0))
        assertNull(SavingsMath.remainingToNextWh(600.0))
        assertEquals(1.0, SavingsMath.progressInLevel(600.0), 1e-9)
    }

    @Test
    fun progressAndRemaining_midLevel() {
        // Lv3 spans 15..30 Wh; 22.5 Wh is exactly halfway.
        assertEquals(0.5, SavingsMath.progressInLevel(22.5), 1e-9)
        assertEquals(7.5, SavingsMath.remainingToNextWh(22.5)!!, 1e-9)
        assertEquals(0.0, SavingsMath.progressInLevel(15.0), 1e-9)
    }

    @Test
    fun badges_earnedAtThreshold() {
        val lv2 = SavingsMath.LEVELS.first { it.level == 2 }
        assertFalse(SavingsMath.isEarned(lv2, 4.99))
        assertTrue(SavingsMath.isEarned(lv2, 5.0))
        val lv1 = SavingsMath.LEVELS.first { it.level == 1 }
        assertTrue(SavingsMath.isEarned(lv1, 0.0))
    }

    // ---------- Money & formatting ----------

    @Test
    fun yenFor_roundsDown() {
        assertEquals(0, SavingsMath.yenFor(0.0))
        assertEquals(0, SavingsMath.yenFor(10.0)) // 0.31 yen
        assertEquals(3, SavingsMath.yenFor(100.0)) // 3.1 yen
        assertEquals(31, SavingsMath.yenFor(1000.0))
        assertEquals(18, SavingsMath.yenFor(600.0)) // 18.6 yen, never rounded up
    }

    @Test
    fun formatWh_truncatesAndSwitchesScale() {
        assertEquals("0.0Wh", SavingsMath.formatWh(0.0))
        assertEquals("2.3Wh", SavingsMath.formatWh(2.39))
        assertEquals("9.9Wh", SavingsMath.formatWh(9.99))
        assertEquals("10Wh", SavingsMath.formatWh(10.9))
        assertEquals("600Wh", SavingsMath.formatWh(600.4))
    }

    @Test
    fun formatYen_underOneYenIsHonest() {
        assertEquals("1円未満", SavingsMath.formatYen(10.0))
        assertEquals("約3円", SavingsMath.formatYen(100.0))
    }

    @Test
    fun formatPlainSpan_truncatesToDaysOrHours() {
        // 1 Wh per typical day. Never rounds the estimate up.
        assertEquals("約5日", SavingsMath.formatPlainSpan(5.0))
        assertEquals("約5日", SavingsMath.formatPlainSpan(5.9))
        assertEquals("約1日", SavingsMath.formatPlainSpan(1.0))
        assertEquals("約12時間", SavingsMath.formatPlainSpan(0.5))
        assertEquals("約1時間", SavingsMath.formatPlainSpan(1.0 / 24.0))
        assertEquals("約1時間未満", SavingsMath.formatPlainSpan(0.04))
        assertEquals("約1時間未満", SavingsMath.formatPlainSpan(0.0))
    }

    @Test
    fun formatMonthlyYen_needsADayAndDoesNotRoundUp() {
        val day = 86_400_000L
        val since = 1_000L
        assertEquals(null, SavingsMath.formatMonthlyYen(100.0, 0L, day))
        assertEquals(null, SavingsMath.formatMonthlyYen(100.0, since, since + day - 1))
        // 10 Wh in 3 days costs 0.31 yen, equivalent to 3.10 yen over 30 days.
        assertEquals(
            "1か月あたり 約3円",
            SavingsMath.formatMonthlyYen(10.0, since, since + 3 * day),
        )
        // 100 Wh is 3 yen. Over exactly 30 days that is 3 yen a month.
        assertEquals(
            "1か月あたり 約3円",
            SavingsMath.formatMonthlyYen(100.0, since, since + 30 * day),
        )
        // Over 10 days the same 3 yen is 9 yen a month, truncated.
        assertEquals(
            "1か月あたり 約9円",
            SavingsMath.formatMonthlyYen(100.0, since, since + 10 * day),
        )
        assertEquals(
            "1か月あたりは 1円未満",
            SavingsMath.formatMonthlyYen(10.0, since, since + 30 * day),
        )
    }
}
