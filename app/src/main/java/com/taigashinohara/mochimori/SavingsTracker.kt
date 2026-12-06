package com.taigashinohara.mochimori

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings

/**
 * Persistence and platform glue for the savings ledger (v0.4.7;
 * the maths and the honesty rules live in [SavingsMath],
 * DESIGN §24).
 *
 * The ledger lives in its own SharedPreferences file so it
 * survives reboots and process death, and it is excluded from
 * cloud backup / device transfer for the same reason as the rules
 * file: a fresh device must start its own books, not inherit
 * another device's savings (see res/xml/backup_rules.xml).
 *
 * [tick] is called from the periodic checker (about every 15
 * minutes, and again after boot via RECEIVE_BOOT_COMPLETED) right
 * after [ProfileManager.reconcile], so the input it prices is the
 * session state the reconcile just settled.
 */
object SavingsTracker {
    private const val PREFS_NAME = "savings_ledger"
    private const val KEY_TOTAL_WH = "total_wh"
    private const val KEY_TRACKING_SINCE = "tracking_since_ms"
    private const val KEY_LAST_TICK = "last_tick_ms"
    private const val KEY_LAST_BRIGHTNESS_DELTA = "last_brightness_delta"
    private const val KEY_LAST_TIMEOUT_DELTA_SEC = "last_timeout_delta_sec"
    private const val KEY_LAST_SCREEN_LEVEL = "last_screen_level"
    private const val KEY_BADGE_SINCE_PREFIX = "badge_since_"

    /** Advance the books once, under the session state in force now. */
    @Synchronized
    fun tick(context: Context, snap: BatterySnapshot) {
        val p = prefs(context)
        val next = SavingsMath.accrue(load(p), System.currentTimeMillis(), currentInput(context, snap))
        save(p, next)
        recordBadgeDates(p, next)
    }

    /** The current ledger state, for display. */
    fun state(context: Context): SavingsMath.State = load(prefs(context))

    /** When each level's badge was first reached (level → millis);
     *  levels without an entry were earned before their date could
     *  be recorded — the UI then just says 獲得済み. */
    fun badgeDates(context: Context): Map<Int, Long> {
        val p = prefs(context)
        return SavingsMath.LEVELS.mapNotNull { def ->
            val since = p.getLong(KEY_BADGE_SINCE_PREFIX + def.level, 0L)
            if (since > 0L) def.level to since else null
        }.toMap()
    }

    /**
     * The savings input of the session in force right now, or null
     * when the profile is not actively holding changed values at
     * their targets (ProfileManager.status is not ACTIVE). Deltas
     * come from the session's own journal — what the app itself
     * changed — never from comparing against the user's live
     * settings, so a value the user moved on their own is never
     * priced as this app's saving.
     */
    private fun currentInput(context: Context, snap: BatterySnapshot): SavingsMath.Input? {
        if (ProfileManager.status(context) != ProfileManager.Status.ACTIVE) return null
        val originals = ProfileManager.changedOriginals(context)
        if (originals.isEmpty()) return null
        val origBrightness = originals[Settings.System.SCREEN_BRIGHTNESS]
        val origTimeoutMs = originals[Settings.System.SCREEN_OFF_TIMEOUT]
        val brightnessDelta = origBrightness
            ?.let { (it - ProfileManager.SAVER_BRIGHTNESS).coerceAtLeast(0) } ?: 0
        val timeoutDeltaSec = origTimeoutMs
            ?.let { ((it - ProfileManager.SAVER_TIMEOUT_MS) / 1000).coerceAtLeast(0) } ?: 0
        // The level the screen sits at under the profile: the saver
        // brightness when the app lowered it; otherwise the user's
        // own current level (from the snapshot), falling back to
        // the saver level when even that is unreadable.
        val screenLevel = when {
            origBrightness != null -> ProfileManager.SAVER_BRIGHTNESS
            snap.brightness >= 0 -> snap.brightness
            else -> ProfileManager.SAVER_BRIGHTNESS
        }
        return SavingsMath.Input(brightnessDelta, timeoutDeltaSec, screenLevel)
    }

    private fun load(p: SharedPreferences): SavingsMath.State {
        val lastTick = p.getLong(KEY_LAST_TICK, 0L)
        val lastInput = if (lastTick > 0L && p.contains(KEY_LAST_BRIGHTNESS_DELTA)) {
            SavingsMath.Input(
                brightnessDelta = p.getInt(KEY_LAST_BRIGHTNESS_DELTA, 0),
                timeoutDeltaSec = p.getInt(KEY_LAST_TIMEOUT_DELTA_SEC, 0),
                screenLevel = p.getInt(KEY_LAST_SCREEN_LEVEL, ProfileManager.SAVER_BRIGHTNESS),
            )
        } else {
            null
        }
        return SavingsMath.State(
            // Stored as a string: SharedPreferences has no Double,
            // and a Float's precision would quietly rewrite the
            // total over years of small additions.
            totalWh = p.getString(KEY_TOTAL_WH, null)?.toDoubleOrNull() ?: 0.0,
            trackingSinceMs = p.getLong(KEY_TRACKING_SINCE, 0L),
            lastTickMs = lastTick,
            lastInput = lastInput,
        )
    }

    private fun save(p: SharedPreferences, state: SavingsMath.State) {
        val edit = p.edit()
            .putString(KEY_TOTAL_WH, state.totalWh.toString())
            .putLong(KEY_TRACKING_SINCE, state.trackingSinceMs)
            .putLong(KEY_LAST_TICK, state.lastTickMs)
        val input = state.lastInput
        if (input != null) {
            edit.putInt(KEY_LAST_BRIGHTNESS_DELTA, input.brightnessDelta)
                .putInt(KEY_LAST_TIMEOUT_DELTA_SEC, input.timeoutDeltaSec)
                .putInt(KEY_LAST_SCREEN_LEVEL, input.screenLevel)
        } else {
            edit.remove(KEY_LAST_BRIGHTNESS_DELTA)
                .remove(KEY_LAST_TIMEOUT_DELTA_SEC)
                .remove(KEY_LAST_SCREEN_LEVEL)
        }
        edit.apply()
    }

    /** Stamp the first-reached date of every level the total has
     *  reached and not yet stamped. Level 1 is the starting level,
     *  so its date is the day counting began. */
    private fun recordBadgeDates(p: SharedPreferences, state: SavingsMath.State) {
        val edit = p.edit()
        var changed = false
        for (def in SavingsMath.LEVELS) {
            val key = KEY_BADGE_SINCE_PREFIX + def.level
            if (SavingsMath.isEarned(def, state.totalWh) && !p.contains(key)) {
                val date = if (def.level == 1) state.trackingSinceMs else state.lastTickMs
                if (date > 0L) {
                    edit.putLong(key, date)
                    changed = true
                }
            }
        }
        if (changed) edit.apply()
    }

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
