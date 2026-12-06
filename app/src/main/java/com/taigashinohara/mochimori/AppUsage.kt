package com.taigashinohara.mochimori

/**
 * Pure aggregation for the per-app usage view (v0.4.6 — audit
 * M-2's deferred half, implemented by the user's decision,
 * DESIGN §23.5).
 *
 * What the platform honestly offers a general app is FOREGROUND
 * TIME per package (UsageStatsManager). Per-app battery drain
 * (mAh / percent) is not readable, and nothing here pretends
 * otherwise: the caller labels this view 「よく使ったアプリ
 * （直近24時間の使用時間）」 — used time, never battery share.
 * Reading the platform side lives in [AppUsageReader]; this file
 * is only the testable maths over plain entries.
 */
object AppUsage {

    /** One package's measured foreground time inside the window. */
    data class Entry(val packageName: String, val foregroundMs: Long)

    /** Rows shown at most — the fold stays a glance, not a report. */
    const val MAX_ROWS = 5

    /** Under a minute of foreground time is a stray launch, not use. */
    const val MIN_FOREGROUND_MS = 60_000L

    /**
     * The top [limit] packages by foreground time, longest first;
     * ties break by package name so the order never flickers
     * between rebuilds. Packages in [exclude] (the caller passes
     * this app itself) and anything under [minForegroundMs] are
     * dropped before ranking.
     */
    fun topUsed(
        entries: List<Entry>,
        limit: Int = MAX_ROWS,
        exclude: Set<String> = emptySet(),
        minForegroundMs: Long = MIN_FOREGROUND_MS,
    ): List<Entry> =
        entries
            .filter { it.foregroundMs >= minForegroundMs && it.packageName !in exclude }
            .sortedWith(
                compareByDescending<Entry> { it.foregroundMs }
                    .thenBy { it.packageName },
            )
            .take(limit)

    /**
     * 「約X時間Y分」 style for a foreground-time span. UsageStats
     * reports whole milliseconds, but minute granularity is what a
     * reader can act on, so the value is rounded to minutes and
     * carries the 約 marker like the other measured lines. A span
     * under a minute (kept only if a caller lowers the floor)
     * reads 「1分未満」 rather than a dressed-up 「約0分」.
     */
    fun formatForeground(foregroundMs: Long): String {
        if (foregroundMs < 60_000L) return "1分未満"
        val totalMinutes = (foregroundMs + 30_000L) / 60_000L
        val h = totalMinutes / 60
        val rest = totalMinutes % 60
        return when {
            h <= 0L -> "約${rest}分"
            rest == 0L -> "約${h}時間"
            else -> "約${h}時間${rest}分"
        }
    }
}
