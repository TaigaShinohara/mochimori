package com.taigashinohara.mochimori

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration

/**
 * App entry point.
 *
 * v0.3.9: Material You Dynamic Colors are NO LONGER applied. The
 * v0.3.8 real-device screenshot showed why: the foundation resolved
 * its gradient stops and lights from theme roles, so the user's
 * wallpaper colours (pink / brown) flooded the whole background —
 * the navy art direction disappeared, the gradient turned muddy,
 * and the bright light behind the bottom navigation washed the
 * unselected tab labels out to near-invisibility. The art direction
 * is a fixed palette (deep navy + soft blue-white); the whole app
 * now uses it as designed, on every device. See
 * docs/GLASS_REVIEW_v0.3.8.md.
 */
class MochiApp : Application() {
    private var hasWidgets = false
    private var observing = false
    private var foreground: ((BatterySnapshot) -> Boolean)? = null
    private var lastBattery: WidgetBatteryState? = null
    private var nightMode = 0

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val snapshot = BatterySnapshot.read(context, intent)
            val state = WidgetBatteryState(snapshot)
            // A foreground check already publishes the reconciled widget. Never
            // send an earlier, pre-reconciliation render for the same broadcast.
            val published = foreground?.invoke(snapshot) == true
            if (hasWidgets && !published && state != lastBattery) {
                WidgetUpdater.updateAll(context, snapshot)
            }
            lastBattery = state
        }
    }

    override fun onCreate() {
        super.onCreate()
        nightMode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val provider = ComponentName(this, MochiWidgetProvider::class.java)
        observeWidgets(AppWidgetManager.getInstance(this)?.getAppWidgetIds(provider)?.isNotEmpty() == true)
    }

    fun observeWidgets(enabled: Boolean) {
        hasWidgets = enabled
        syncReceiver()
    }

    fun resumeBatteryUpdates(listener: (BatterySnapshot) -> Boolean) {
        foreground = listener
        syncReceiver()
    }

    fun pauseBatteryUpdates(listener: (BatterySnapshot) -> Boolean) {
        if (foreground === listener) foreground = null
        syncReceiver()
    }

    // A single system-only sticky broadcast, shared by the activity and widgets.
    private fun syncReceiver() {
        val enabled = hasWidgets || foreground != null
        if (enabled == observing) return
        observing = enabled
        if (enabled) {
            registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } else {
            unregisterReceiver(batteryReceiver)
            lastBattery = null
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val next = newConfig.uiMode and Configuration.UI_MODE_NIGHT_MASK
        if (hasWidgets && next != nightMode && android.os.Build.VERSION.SDK_INT < 31) WidgetUpdater.updateAll(this)
        nightMode = next
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            DioramaArt.clearCache()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        DioramaArt.clearCache()
    }
}

// Ignore voltage, charge counter and small temperature fluctuations.
internal data class WidgetBatteryState(
    val percent: Int?,
    val charging: Boolean,
    val hot: Boolean,
) {
    constructor(snapshot: BatterySnapshot) : this(
        snapshot.levelPercent.takeIf { snapshot.levelKnown }, snapshot.charging, snapshot.isHot,
    )
}
