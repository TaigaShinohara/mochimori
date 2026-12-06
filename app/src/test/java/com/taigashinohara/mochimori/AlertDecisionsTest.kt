package com.taigashinohara.mochimori

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Audit test gap T-1: the periodic checker's notification decisions
 * (80% session flag, heat throttle, level-alert hand-off) were
 * locked inside BatteryCheckReceiver's private updateAlerts with
 * no tests. They now live in the pure AlertDecisions.
 */
class AlertDecisionsTest {

    private fun input(
        level: Int = 50,
        charging: Boolean = false,
        tempC: Float = 30f,
        tempKnown: Boolean = true,
        notify80: Boolean = true,
        notifyHeat: Boolean = true,
        thresholds: Set<Int> = emptySet(),
        now: Long = 10_000_000L,
        state: AlertDecisions.State = AlertDecisions.State(false, emptySet(), 0L),
    ) = AlertDecisions.Input(
        levelPercent = level,
        charging = charging,
        tempC = tempC,
        tempKnown = tempKnown,
        notify80Enabled = notify80,
        notifyHeatEnabled = notifyHeat,
        levelThresholds = thresholds,
        nowMs = now,
        state = state,
    )

    // ---- 80% notification: once per charging session ----

    @Test fun eighty_firesOncePerChargingSession() {
        val first = AlertDecisions.plan(input(level = 82, charging = true))
        assertTrue(first.notify80)
        assertFalse(first.clear80Session)
        // Once the flag is set, later checks in the same session stay silent.
        val again = AlertDecisions.plan(
            input(
                level = 90, charging = true,
                state = AlertDecisions.State(true, emptySet(), 0L),
            ),
        )
        assertFalse(again.notify80)
        assertFalse(again.clear80Session)
    }

    @Test fun eighty_flagClearsOnUnplug() {
        val plan = AlertDecisions.plan(
            input(
                level = 82, charging = false,
                state = AlertDecisions.State(true, emptySet(), 0L),
            ),
        )
        assertFalse(plan.notify80)
        assertTrue(plan.clear80Session)
    }

    @Test fun eighty_flagClearsBelow75WhileCharging() {
        val plan = AlertDecisions.plan(
            input(
                level = 74, charging = true,
                state = AlertDecisions.State(true, emptySet(), 0L),
            ),
        )
        assertTrue(plan.clear80Session)
    }

    @Test fun eighty_flagHeldBetween75And79WhileCharging() {
        val plan = AlertDecisions.plan(
            input(
                level = 77, charging = true,
                state = AlertDecisions.State(true, emptySet(), 0L),
            ),
        )
        assertFalse(plan.notify80)
        assertFalse(plan.clear80Session)
    }

    @Test fun eighty_respectsTheUsersSwitch() {
        val plan = AlertDecisions.plan(
            input(level = 85, charging = true, notify80 = false),
        )
        assertFalse(plan.notify80)
    }

    @Test fun eighty_notDueBelow80() {
        val plan = AlertDecisions.plan(input(level = 79, charging = true))
        assertFalse(plan.notify80)
    }

    // ---- Heat notification: at most once per hour ----

    @Test fun heat_firesWhenHotAndNeverNotified() {
        val plan = AlertDecisions.plan(input(tempC = 41f))
        assertTrue(plan.notifyHeat)
    }

    @Test fun heat_throttledWithinTheHour() {
        val plan = AlertDecisions.plan(
            input(
                tempC = 41f, now = 10_000_000L,
                state = AlertDecisions.State(false, emptySet(), 10_000_000L - 30 * 60 * 1000L),
            ),
        )
        assertFalse(plan.notifyHeat)
    }

    @Test fun heat_firesAgainAfterTheHour() {
        val plan = AlertDecisions.plan(
            input(
                tempC = 41f, now = 10_000_000L,
                state = AlertDecisions.State(false, emptySet(), 10_000_000L - 61 * 60 * 1000L),
            ),
        )
        assertTrue(plan.notifyHeat)
    }

    @Test fun heat_clockBackwardsDoesNotWedgeTheThrottle() {
        val plan = AlertDecisions.plan(
            input(
                tempC = 41f, now = 5_000L,
                state = AlertDecisions.State(false, emptySet(), 10_000_000L),
            ),
        )
        assertTrue(plan.notifyHeat)
    }

    @Test fun heat_needsKnownTemperatureAndTheSwitch() {
        assertFalse(AlertDecisions.plan(input(tempC = 41f, tempKnown = false)).notifyHeat)
        assertFalse(AlertDecisions.plan(input(tempC = 41f, notifyHeat = false)).notifyHeat)
        assertFalse(AlertDecisions.plan(input(tempC = 39.9f)).notifyHeat)
    }

    // ---- Level alerts: handed to the LevelAlerts state machine ----

    @Test fun level_decisionIsLevelAlertsWithThePersistedFiredSet() {
        val plan = AlertDecisions.plan(
            input(
                level = 28, charging = false, thresholds = setOf(30, 20),
                state = AlertDecisions.State(false, setOf(20), 0L),
            ),
        )
        assertEquals(listOf(30), plan.level.toNotify)
        // 20 was fired before, but the level (28) is back above it,
        // so it re-arms and leaves the fired set (LevelAlerts rules).
        assertEquals(setOf(30), plan.level.firedAfter)
    }
}
