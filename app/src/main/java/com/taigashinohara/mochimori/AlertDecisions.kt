package com.taigashinohara.mochimori

/**
 * Pure decisions for the periodic checker's notifications
 * (extracted from BatteryCheckReceiver.updateAlerts in v0.4.5;
 * audit test gap T-1: the 80% session flag, the heat throttle and
 * the level-alert hand-off had no unit tests while they lived
 * inside a private receiver method).
 *
 * The receiver keeps the side effects (Notifier calls and
 * preference writes); everything decidable without Android is
 * decided here. Send-failure handling stays with the caller by
 * design: the plan says what SHOULD be sent, and the caller rolls
 * the persisted state back for whatever did not actually go out —
 * for level alerts that rollback is exactly what the already-pure
 * [LevelAlerts] decision supports (persist firedAfter minus the
 * thresholds whose send failed).
 */
internal object AlertDecisions {

    /** The persisted delivery state (the device-local "rules" store). */
    data class State(
        /** True once this charging session's 80% notice went out. */
        val notified80Session: Boolean,
        /** Level-alert thresholds that already fired this discharge. */
        val levelFired: Set<Int>,
        /** Epoch ms of the last heat notification; 0 when none. */
        val lastHeatNotifyMs: Long,
    )

    data class Input(
        val levelPercent: Int,
        val charging: Boolean,
        val tempC: Float,
        val tempKnown: Boolean,
        val notify80Enabled: Boolean,
        val notifyHeatEnabled: Boolean,
        val levelThresholds: Set<Int>,
        val nowMs: Long,
        val state: State,
    )

    data class Plan(
        /** Send the 80% notification now. The caller sets the
         *  session flag only when the send succeeds, so a blocked
         *  notification stays due while the condition persists. */
        val notify80: Boolean,
        /** Clear the 80% session flag regardless of sends: the
         *  charger was unplugged, or the level fell below
         *  [SESSION_RESET_PERCENT] — the next session notifies again. */
        val clear80Session: Boolean,
        /** The level-alert state machine's decision for this check. */
        val level: LevelAlerts.Decision,
        /** Send the heat notification now. The caller stores the
         *  timestamp only when the send succeeds. */
        val notifyHeat: Boolean,
    )

    /** Heat notifications are throttled to at most one per hour. */
    const val HEAT_INTERVAL_MS = 60L * 60 * 1000

    /** The 80% session flag clears once the level drops below this. */
    const val SESSION_RESET_PERCENT = 75

    fun plan(input: Input): Plan {
        val state = input.state
        val atEighty = input.charging &&
            input.levelPercent >= BatteryJudge.CHARGE_GOOD_PERCENT
        return Plan(
            notify80 = atEighty && input.notify80Enabled && !state.notified80Session,
            clear80Session = state.notified80Session &&
                (!input.charging || input.levelPercent < SESSION_RESET_PERCENT),
            level = LevelAlerts.evaluate(
                input.levelThresholds, state.levelFired,
                input.levelPercent, input.charging,
            ),
            notifyHeat = input.tempKnown &&
                input.tempC >= BatteryJudge.HOT_TEMP_C &&
                input.notifyHeatEnabled &&
                // A clock that moved backwards counts as "long ago":
                // the throttle must never wedge shut (the receiver's
                // original condition, kept verbatim).
                (input.nowMs < state.lastHeatNotifyMs ||
                    input.nowMs - state.lastHeatNotifyMs >= HEAT_INTERVAL_MS),
        )
    }
}
