package com.taigashinohara.mochimori

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process

/**
 * Platform side of the per-app usage view (v0.4.6, DESIGN §23.5):
 * the PACKAGE_USAGE_STATS grant check and the UsageStatsManager
 * read. All judgement (ranking, floors, labels' wording) lives in
 * the pure [AppUsage]; this file only talks to the OS.
 *
 * The grant is a special access the user gives once on the
 * system's 「使用状況へのアクセス」 screen — there is no runtime
 * dialog. Until it is granted, [hasAccess] is false and the UI
 * shows only the honest doorway, never placeholder data.
 */
object AppUsageReader {

    /** True when 使用状況へのアクセス is currently granted to this app. */
    fun hasAccess(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
            ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName,
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName,
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    /**
     * Measured foreground time per package over the last
     * [windowMs] (default: the same 24 hours as the whole-device
     * usage line). INTERVAL_DAILY can split one package across
     * buckets inside the window, so totals are summed per package.
     * Empty when the system returns nothing — no records, access
     * revoked mid-read, or an OEM build that declines to answer;
     * the caller treats empty as 「記録なし」, not as zeroes.
     */
    fun read(
        context: Context,
        nowMs: Long,
        windowMs: Long = BatteryPace.USAGE_WINDOW_MS,
    ): List<AppUsage.Entry> {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return emptyList()
        val stats = try {
            usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, nowMs - windowMs, nowMs)
        } catch (e: Exception) {
            return emptyList()
        }
        if (stats.isNullOrEmpty()) return emptyList()
        val byPackage = HashMap<String, Long>()
        for (s in stats) {
            val fg = s.totalTimeInForeground
            if (fg > 0) {
                byPackage[s.packageName] = (byPackage[s.packageName] ?: 0L) + fg
            }
        }
        return byPackage.map { (pkg, ms) -> AppUsage.Entry(pkg, ms) }
    }

    /** The launcher label for a package; the package name itself
     *  when the app is gone or declines to say (never blank). */
    fun appLabel(context: Context, packageName: String): String =
        try {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
        } catch (e: Exception) {
            packageName
        }
}
