package com.taigashinohara.mochimori

import kotlin.math.floor

/**
 * The savings ledger's pure maths (v0.4.7, user request: show the
 * total electricity saved so far, its money equivalent, and a
 * level / badge game on top). DESIGN §24 is the canonical record.
 *
 * HONESTY FIRST: a general app cannot measure how much electricity
 * its settings changes actually saved — the device reports drain,
 * never the counterfactual. What this file computes is therefore
 * an ESTIMATE from a documented model, and every surface that
 * shows it says 推定:
 *
 *  - The estimate counts only time during which the auto-saving
 *    profile the app itself applied (brightness lowered to
 *    [ProfileManager.SAVER_BRIGHTNESS], screen-off timeout cut to
 *    [ProfileManager.SAVER_TIMEOUT_MS]) was CONFIRMED still in
 *    force at two consecutive periodic checks. A stretch is added
 *    only when the next check finds the same session still active;
 *    the moment a check finds it gone, that final stretch is NOT
 *    counted. Estimates err on the low side by construction.
 *  - One accrual never covers more than [MAX_ACCRUAL_GAP_MS], so a
 *    long gap between checks (device asleep, alarm delayed) cannot
 *    mint savings nobody verified.
 *  - A session that changed nothing (the values already sat at
 *    saver levels — ProfileManager's ALREADY_SET) feeds an input
 *    of all-zero deltas and accrues exactly zero.
 *
 * The model's constants are modelling choices, not measurements;
 * each is named here and justified in DESIGN §24.1.
 */
object SavingsMath {

    /** Model value: a phone screen at full brightness draws about
     *  1 W. The screen's power is assumed linear in brightness. */
    const val SCREEN_FULL_POWER_W = 1.0

    /** Model value: the share of the applied time during which the
     *  screen is actually lit. The profile also runs while the
     *  screen is off (where brightness saves nothing), so the
     *  brightness term is halved rather than counted in full. */
    const val SCREEN_ON_RATIO = 0.5

    /** Model value: how often per hour the screen times out on its
     *  own. Each auto-off happens (origTimeout − saverTimeout)
     *  seconds earlier because of the shortened timeout. */
    const val AUTO_OFFS_PER_HOUR = 6.0

    /** The money conversion's unit price (yen per kWh) — a round
     *  household-tariff yardstick. The UI leads with yen and keeps
     *  this unit price on the detail line, so the basis stays
     *  visible without leading with the unit. */
    const val YEN_PER_KWH = 31

    /**
     * Plain-language yardstick for a remaining watt-hour amount
     * (DESIGN §24.2: a typical day of the auto-saving profile
     * accrues on the order of 1 Wh). Used only to say "about N
     * days" or "about N hours" to a non-technical reader. The Wh
     * figure itself stays available for the detail line. The
     * conversion truncates — an estimate does not round itself up.
     */
    const val TYPICAL_WH_PER_DAY = 1.0

    /** One check-to-check stretch longer than this is not counted:
     *  the periodic check runs about every 15 minutes, so 30
     *  minutes is two missed beats — beyond that, what happened in
     *  between is unknown and stays uncounted. */
    const val MAX_ACCRUAL_GAP_MS = 30L * 60 * 1000

    /**
     * What the live profile session is saving with, as deltas from
     * the user's own values. A delta of 0 means the app did not
     * change that setting (either it already sat at the saver
     * value, or the session does not own it).
     */
    data class Input(
        /** Original brightness minus the saver brightness (0..255). */
        val brightnessDelta: Int,
        /** Original screen-off timeout minus the saver timeout, in seconds (≥ 0). */
        val timeoutDeltaSec: Int,
        /** The brightness level the screen actually sits at while
         *  the profile is in force (0..255): the saver brightness
         *  when the app lowered it, otherwise the user's own level.
         *  Only used to price the timeout term — the seconds of
         *  light the shorter timeout removes burn at this level. */
        val screenLevel: Int,
    )

    /** The persisted ledger state. Times are wall-clock millis. */
    data class State(
        val totalWh: Double = 0.0,
        /** When counting started (the first tick ever); 0 = never. */
        val trackingSinceMs: Long = 0L,
        /** The previous tick's time; 0 = no tick yet. */
        val lastTickMs: Long = 0L,
        /** The input confirmed at [lastTickMs]; null while no
         *  saving session was in force at the last tick. A stretch
         *  accrues only when a tick finds a non-null previous input
         *  AND a non-null current one — the two-confirmation rule. */
        val lastInput: Input? = null,
    )

    /** Estimated saving rate, in watts, while [input] is in force. */
    fun rateW(input: Input): Double {
        val delta = input.brightnessDelta.coerceIn(0, 255)
        val timeoutSec = input.timeoutDeltaSec.coerceAtLeast(0)
        val level = input.screenLevel.coerceIn(0, 255)
        val brightnessW = delta / 255.0 * SCREEN_FULL_POWER_W * SCREEN_ON_RATIO
        val timeoutW = AUTO_OFFS_PER_HOUR * timeoutSec *
            (level / 255.0 * SCREEN_FULL_POWER_W) / 3600.0
        return brightnessW + timeoutW
    }

    /**
     * Advance the ledger to [nowMs] under the currently observed
     * [input] (null = no saving session in force right now).
     *
     * Rules (DESIGN §24.1):
     *  - The very first tick only opens the books: it stamps
     *    [State.trackingSinceMs] and counts nothing — past savings
     *    are unknowable and are never back-filled.
     *  - A stretch accrues only between two ticks that BOTH saw a
     *    session in force, priced at the PREVIOUS tick's input
     *    (the state that was actually in force during the stretch).
     *    A session that started, ended, or changed its deltas
     *    between ticks contributes nothing for the unconfirmed
     *    stretch; the new input takes effect from this tick on.
     *  - Gaps over [MAX_ACCRUAL_GAP_MS], and a clock that moved
     *    backwards, accrue nothing.
     */
    fun accrue(state: State, nowMs: Long, input: Input?): State {
        if (state.trackingSinceMs == 0L) {
            return State(
                totalWh = state.totalWh,
                trackingSinceMs = nowMs,
                lastTickMs = nowMs,
                lastInput = input,
            )
        }
        val previous = state.lastInput
        var total = state.totalWh
        if (previous != null && input != null) {
            val gapMs = nowMs - state.lastTickMs
            if (gapMs in 1..MAX_ACCRUAL_GAP_MS) {
                total += rateW(previous) * gapMs / 3_600_000.0
            }
        }
        return State(
            totalWh = total,
            trackingSinceMs = state.trackingSinceMs,
            lastTickMs = nowMs,
            lastInput = input,
        )
    }

    // ---------- Levels & badges ----------

    /** One level: its badge is earned by reaching [thresholdWh]. */
    data class LevelDef(val level: Int, val name: String, val thresholdWh: Double)

    /**
     * The ladder (DESIGN §24.2). A typical day of profile time
     * accrues on the order of 1 Wh, so the early levels land in
     * days and the top ones take seasons — a slow game on purpose,
     * paced by real use rather than by tapping.
     */
    val LEVELS: List<LevelDef> = listOf(
        LevelDef(1, "節電みならい", 0.0),
        LevelDef(2, "節電のたまご", 5.0),
        LevelDef(3, "明るさ番", 15.0),
        LevelDef(4, "消灯の番人", 30.0),
        LevelDef(5, "冷まし上手", 60.0),
        LevelDef(6, "電池の守り手", 100.0),
        LevelDef(7, "節電マスター", 160.0),
        LevelDef(8, "電池の賢者", 250.0),
        LevelDef(9, "節電レジェンド", 400.0),
        LevelDef(10, "もち守り", 600.0),
    )

    /** The highest level whose threshold [totalWh] has reached. */
    fun levelFor(totalWh: Double): LevelDef =
        LEVELS.last { totalWh >= it.thresholdWh }

    /** The next level up, or null at the top of the ladder. */
    fun nextLevel(totalWh: Double): LevelDef? {
        val current = levelFor(totalWh)
        return LEVELS.firstOrNull { it.level == current.level + 1 }
    }

    /** Progress through the current level, 0..1 (1 at the top). */
    fun progressInLevel(totalWh: Double): Double {
        val current = levelFor(totalWh)
        val next = nextLevel(totalWh) ?: return 1.0
        val span = next.thresholdWh - current.thresholdWh
        if (span <= 0.0) return 1.0
        return ((totalWh - current.thresholdWh) / span).coerceIn(0.0, 1.0)
    }

    /** Watt-hours still needed for the next level; null at the top. */
    fun remainingToNextWh(totalWh: Double): Double? =
        nextLevel(totalWh)?.let { (it.thresholdWh - totalWh).coerceAtLeast(0.0) }

    /** Whether [def]'s badge has been earned at [totalWh]. */
    fun isEarned(def: LevelDef, totalWh: Double): Boolean = totalWh >= def.thresholdWh

    // ---------- Money ----------

    /** Yen equivalent of [totalWh] at [YEN_PER_KWH], rounded DOWN:
     *  an estimate never rounds its own money up. */
    fun yenFor(totalWh: Double): Int =
        floor(totalWh * YEN_PER_KWH / 1000.0).toInt().coerceAtLeast(0)

    // ---------- Formatting ----------

    /**
     * 「2.3Wh」 under 10 Wh (one decimal, truncated — an estimate
     * does not round itself up), 「45Wh」 at and above (whole
     * numbers, also truncated).
     */
    fun formatWh(totalWh: Double): String {
        val wh = totalWh.coerceAtLeast(0.0)
        return if (wh < 10.0) {
            val tenths = floor(wh * 10).toInt()
            "${tenths / 10}.${tenths % 10}Wh"
        } else {
            "${floor(wh).toInt()}Wh"
        }
    }

    /** 「約3円」; under one yen it honestly reads 「1円未満」. */
    fun formatYen(totalWh: Double): String {
        val yen = yenFor(totalWh)
        return if (yen < 1) "1円未満" else "約${yen}円"
    }

    /**
     * A remaining Wh amount as days or hours, at
     * [TYPICAL_WH_PER_DAY]. 「約5日」 / 「約12時間」 / 「約1時間未満」.
     * Truncates. Callers add the lead word (「あと」「次まで」).
     */
    fun formatPlainSpan(remainingWh: Double): String {
        val minutes = floor(
            remainingWh.coerceAtLeast(0.0) / TYPICAL_WH_PER_DAY * 24.0 * 60.0,
        ).toLong()
        return when {
            minutes < 60L -> "約1時間未満"
            minutes < 24L * 60L -> "約${minutes / 60L}時間"
            else -> "約${minutes / (24L * 60L)}日"
        }
    }

    /**
     * Yen per 30 days, from the total so far and how long counting
     * has been running. Null when counting has not been going for
     * at least a day — a monthly figure from a few minutes would
     * be a guess. Under one yen it says so, and never rounds up.
     */
    fun formatMonthlyYen(totalWh: Double, trackedSinceMs: Long, nowMs: Long): String? {
        if (trackedSinceMs <= 0L || nowMs <= trackedSinceMs) return null
        val days = (nowMs - trackedSinceMs) / 86_400_000.0
        if (days < 1.0) return null
        val yen = yenFor(totalWh)
        if (yen < 1) return "1か月あたりは 1円未満"
        val perMonth = floor(yen * 30.0 / days).toInt()
        return if (perMonth < 1) "1か月あたりは 1円未満" else "1か月あたり 約${perMonth}円"
    }
}
