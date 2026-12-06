package com.taigashinohara.mochimori

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

/** Real notifications for the 80%-charge and heat events (R2),
 *  and the user's own level alerts (v0.3.22). All share the one
 *  channel: they are the same kind of quiet heads-up. */
object Notifier {
    const val CHANNEL_ID = "mochimori_alerts"
    private const val ID_CHARGE_80 = 1001
    private const val ID_HEAT = 1002

    // Level alerts get one notification id per threshold (1101..
    // 1199), so several thresholds crossed between two checks each
    // keep their own notification instead of overwriting one.
    private const val ID_LEVEL_BASE = 1100

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL_ID, "電池の気づき", NotificationManager.IMPORTANCE_DEFAULT),
                )
            }
        }
    }

    fun canPost(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return manager.areNotificationsEnabled() &&
            manager.getNotificationChannel(CHANNEL_ID)?.importance != NotificationManager.IMPORTANCE_NONE
    }

    private fun post(
        context: Context, id: Int, title: String, text: String, icon: Int,
        landing: Int = 0,
    ): Boolean {
        if (!canPost(context)) return false
        ensureChannel(context)
        // Landing (transition review M-1/L-4): the same flags the
        // widget's tap intent carries — NEW_TASK | CLEAR_TOP — so a
        // notification tap reuses the running instance (launchMode
        // singleTop hands it onNewIntent) instead of stacking a
        // second MainActivity over the screen the user was on.
        // The landing extra names the screen: level alerts open
        // ステータス, where the level and badges live; the charge
        // and heat alerts land on home, whose face and reason line
        // carry their state.
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_LANDING, landing)
        }
        val open = PendingIntent.getActivity(
            context, id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(icon)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return try {
            manager.notify(id, n)
            canPost(context)
        } catch (_: SecurityException) {
            false
        }
    }

    fun notifyCharge80(context: Context, levelPercent: Int): Boolean =
        post(
            context, ID_CHARGE_80,
            "充電 $levelPercent% になりました",
            "ここで抜くと電池が長持ちします",
            android.R.drawable.ic_lock_idle_charging,
        )

    /**
     * A user-chosen level threshold was reached while discharging
     * (v0.3.22). Same quiet tone as the other alerts: state the
     * fact, then the current level — but only when the current
     * level actually differs from the threshold (v0.3.24 noise
     * audit: with the same number, the body would just restate
     * the title).
     */
    fun notifyLevel(context: Context, thresholdPercent: Int, levelPercent: Int): Boolean =
        post(
            context, ID_LEVEL_BASE + thresholdPercent,
            "残量が ${thresholdPercent}% 以下になりました",
            if (levelPercent != thresholdPercent) "いまの残量は ${levelPercent}% です" else "",
            android.R.drawable.ic_lock_idle_low_battery,
            // A level alert is about the savings level: its tap
            // lands on the status screen (L-4), not home.
            landing = 3,
        )

    fun notifyHeat(context: Context, tempC: Float): Boolean =
        post(
            context, ID_HEAT,
            "電池が熱くなっています",
            "現在 ${String.format("%.1f", tempC)}℃。冷ましてから使うと長持ちします",
            android.R.drawable.ic_dialog_alert,
        )
}
