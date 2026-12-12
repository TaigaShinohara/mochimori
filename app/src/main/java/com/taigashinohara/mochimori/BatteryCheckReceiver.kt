package com.taigashinohara.mochimori

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.SystemClock

/** Restarts the inexact background schedule after boot or an app upgrade. */
class BatteryCheckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> schedule(context)
            ACTION_CHECK -> Unit
            else -> return
        }
        check(context)
    }

    companion object {
        const val PREF_LEVEL_ALERT_VALUES = "level_alert_values"
        const val PREF_LEVEL_ALERT_FIRED = "level_alert_fired"

        private const val ACTION_CHECK = "com.taigashinohara.mochimori.ACTION_PERIODIC_CHECK"
        private const val INTERVAL_MS = 15 * 60 * 1000L

        fun check(context: Context, snapshot: BatterySnapshot = BatterySnapshot.read(context)) {
            val prefs = UserRules.read(context)
            if (prefs.getBoolean("onboarding_done", false)) {
                ProfileManager.reconcile(context, snapshot)
                // Price the stretch since the last check for the
                // savings ledger (v0.4.7): after reconcile, so the
                // input is the session state just settled. The
                // ledger's own rules (two-confirmation, capped
                // gaps) live in SavingsMath.
                SavingsTracker.tick(context, snapshot)
                if (snapshot.levelKnown) updateAlerts(context, prefs, snapshot)
            }
            // Render after applying or restoring settings, reusing the snapshot already read.
            WidgetUpdater.updateAll(context, snapshot)
        }

        private fun updateAlerts(
            context: Context,
            prefs: SharedPreferences,
            snap: BatterySnapshot,
        ) {
            val delivery = context.getSharedPreferences("rules", Context.MODE_PRIVATE)
            // Keep one sample for the remaining-time estimate.
            BatteryHistory.record(context, snap)

            // Every send / no-send decision lives in the pure
            // AlertDecisions (v0.4.5, audit T-1); this method only
            // performs the sends and persists the outcomes —
            // including the rollbacks for sends that did not go out,
            // so a blocked notification stays due while its
            // condition persists.
            val state = AlertDecisions.State(
                notified80Session = delivery.getBoolean("notified_80_session", false),
                levelFired = delivery.getStringSet(PREF_LEVEL_ALERT_FIRED, emptySet())
                    .orEmpty().mapNotNull { it.toIntOrNull() }.toSet(),
                lastHeatNotifyMs = delivery.getLong("last_heat_notify_ms", 0L),
            )
            val now = System.currentTimeMillis()
            val plan = AlertDecisions.plan(
                AlertDecisions.Input(
                    levelPercent = snap.levelPercent,
                    charging = snap.charging,
                    tempC = snap.tempC,
                    tempKnown = snap.tempKnown,
                    notify80Enabled = prefs.getBoolean("notify_80", true),
                    notifyHeatEnabled = prefs.getBoolean("notify_heat", true),
                    levelThresholds = prefs.getStringSet(PREF_LEVEL_ALERT_VALUES, emptySet())
                        .orEmpty().mapNotNull { it.toIntOrNull() }.toSet(),
                    nowMs = now,
                    state = state,
                ),
            )
            var editor: SharedPreferences.Editor? = null
            fun edit(): SharedPreferences.Editor = editor ?: delivery.edit().also { editor = it }
            if (plan.clear80Session) {
                edit().putBoolean("notified_80_session", false)
            }
            if (plan.notify80 && Notifier.notifyCharge80(context, snap.levelPercent)) {
                edit().putBoolean("notified_80_session", true)
            }
            val notSent = plan.level.toNotify.filterNot { threshold ->
                Notifier.notifyLevel(context, threshold, snap.levelPercent)
            }.toSet()
            val fired = plan.level.firedAfter - notSent
            if (fired != state.levelFired) {
                edit().putStringSet(PREF_LEVEL_ALERT_FIRED, fired.map { it.toString() }.toSet())
            }
            if (plan.notifyHeat && Notifier.notifyHeat(context, snap.tempC)) {
                edit().putLong("last_heat_notify_ms", now)
            }
            editor?.apply()
        }

        fun schedule(context: Context) {
            val am = context.getSystemService(AlarmManager::class.java) ?: return
            val intent = Intent(context, BatteryCheckReceiver::class.java).setAction(ACTION_CHECK)
            val pi = PendingIntent.getBroadcast(
                context, 0, intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            // Always (re)register (audit L-5): the old existence
            // check trusted the PendingIntent alone, so an alarm
            // lost in an app update could never come back while its
            // intent survived. setInexactRepeating with an equal
            // PendingIntent replaces the existing alarm, and the
            // interval is inexact anyway, so resetting its phase
            // costs nothing.
            am.setInexactRepeating(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + INTERVAL_MS,
                INTERVAL_MS,
                pi,
            )
        }
    }
}
