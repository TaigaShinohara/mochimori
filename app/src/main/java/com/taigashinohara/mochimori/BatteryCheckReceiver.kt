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
                if (snapshot.levelKnown) updateAlerts(context, prefs, snapshot)
            }
            // Render after applying or restoring settings.
            WidgetUpdater.updateAll(context)
        }

        private fun updateAlerts(
            context: Context,
            prefs: SharedPreferences,
            snap: BatterySnapshot,
        ) {
            val delivery = context.getSharedPreferences("rules", Context.MODE_PRIVATE)
            // Keep one sample for the remaining-time estimate.
            BatteryHistory.record(context, snap)

            // 80%: once per charging session. The flag clears when unplugged or
            // when the level drops below 75%, so the next session notifies again.
            if (snap.charging && snap.levelPercent >= BatteryJudge.CHARGE_GOOD_PERCENT) {
                if (prefs.getBoolean("notify_80", true) &&
                    !delivery.getBoolean("notified_80_session", false) &&
                    Notifier.notifyCharge80(context, snap.levelPercent)
                ) {
                    delivery.edit().putBoolean("notified_80_session", true).apply()
                }
            } else if (!snap.charging || snap.levelPercent < 75) {
                if (delivery.getBoolean("notified_80_session", false)) {
                    delivery.edit().putBoolean("notified_80_session", false).apply()
                }
            }
            // A blocked notification remains due if the condition persists.
            val levelThresholds = prefs.getStringSet(PREF_LEVEL_ALERT_VALUES, emptySet())
                .orEmpty().mapNotNull { it.toIntOrNull() }.toSet()
            val firedBefore = delivery.getStringSet(PREF_LEVEL_ALERT_FIRED, emptySet())
                .orEmpty().mapNotNull { it.toIntOrNull() }.toSet()
            val decision = LevelAlerts.evaluate(
                levelThresholds, firedBefore, snap.levelPercent, snap.charging,
            )
            val notSent = decision.toNotify.filterNot { threshold ->
                Notifier.notifyLevel(context, threshold, snap.levelPercent)
            }.toSet()
            val fired = decision.firedAfter - notSent
            if (fired != firedBefore) {
                delivery.edit()
                    .putStringSet(PREF_LEVEL_ALERT_FIRED, fired.map { it.toString() }.toSet())
                    .apply()
            }
            // Heat: at most once per hour.
            if (snap.tempKnown && snap.tempC >= BatteryJudge.HOT_TEMP_C &&
                prefs.getBoolean("notify_heat", true)
            ) {
                val last = delivery.getLong("last_heat_notify_ms", 0L)
                val now = System.currentTimeMillis()
                if ((now < last || now - last >= 60 * 60 * 1000L) &&
                    Notifier.notifyHeat(context, snap.tempC)
                ) {
                    delivery.edit().putLong("last_heat_notify_ms", now).apply()
                }
            }
        }

        fun schedule(context: Context) {
            val am = context.getSystemService(AlarmManager::class.java) ?: return
            val intent = Intent(context, BatteryCheckReceiver::class.java).setAction(ACTION_CHECK)
            val flags = PendingIntent.FLAG_IMMUTABLE
            if (PendingIntent.getBroadcast(context, 0, intent, flags or PendingIntent.FLAG_NO_CREATE) != null) return
            val pi = PendingIntent.getBroadcast(context, 0, intent, flags)
            am.setInexactRepeating(
                AlarmManager.ELAPSED_REALTIME_WAKEUP,
                SystemClock.elapsedRealtime() + INTERVAL_MS,
                INTERVAL_MS,
                pi,
            )
        }
    }
}
