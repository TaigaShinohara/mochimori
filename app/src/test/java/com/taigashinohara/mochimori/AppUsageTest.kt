package com.taigashinohara.mochimori

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppUsageTest {
    private val min = 60_000L

    private fun e(pkg: String, foregroundMin: Long) =
        AppUsage.Entry(pkg, foregroundMin * min)

    // ---- topUsed (v0.4.6, audit M-2's deferred half) ----

    @Test fun topUsed_sortsByForegroundDescending() {
        val top = AppUsage.topUsed(
            listOf(e("a.app", 10), e("b.app", 90), e("c.app", 30)),
        )
        assertEquals(listOf("b.app", "c.app", "a.app"), top.map { it.packageName })
    }

    @Test fun topUsed_tiesBreakByPackageNameForAStableOrder() {
        val top = AppUsage.topUsed(listOf(e("z.app", 60), e("a.app", 60)))
        assertEquals(listOf("a.app", "z.app"), top.map { it.packageName })
    }

    @Test fun topUsed_capsAtTheRowLimit() {
        val entries = (1..9).map { e("app$it.example", it * 10L) }
        val top = AppUsage.topUsed(entries)
        assertEquals(AppUsage.MAX_ROWS, top.size)
        assertEquals("app9.example", top.first().packageName)
    }

    @Test fun topUsed_respectsACustomLimit() {
        val top = AppUsage.topUsed(
            listOf(e("a.app", 50), e("b.app", 40), e("c.app", 30)), limit = 2,
        )
        assertEquals(listOf("a.app", "b.app"), top.map { it.packageName })
    }

    @Test fun topUsed_dropsStrayLaunchesUnderTheFloor() {
        val top = AppUsage.topUsed(
            listOf(
                AppUsage.Entry("tiny.app", AppUsage.MIN_FOREGROUND_MS - 1),
                e("real.app", 5),
            ),
        )
        assertEquals(listOf("real.app"), top.map { it.packageName })
    }

    @Test fun topUsed_keepsExactlyTheFloor() {
        val top = AppUsage.topUsed(
            listOf(AppUsage.Entry("edge.app", AppUsage.MIN_FOREGROUND_MS)),
        )
        assertEquals(listOf("edge.app"), top.map { it.packageName })
    }

    @Test fun topUsed_excludesGivenPackages() {
        val top = AppUsage.topUsed(
            listOf(e("self.app", 500), e("other.app", 20)),
            exclude = setOf("self.app"),
        )
        assertEquals(listOf("other.app"), top.map { it.packageName })
    }

    @Test fun topUsed_emptyAndAllFilteredReturnEmpty() {
        assertTrue(AppUsage.topUsed(emptyList()).isEmpty())
        assertTrue(
            AppUsage.topUsed(listOf(AppUsage.Entry("zero.app", 0))).isEmpty(),
        )
    }

    // ---- formatForeground ----

    @Test fun format_underAMinuteIsNotDressedUpAsZero() {
        assertEquals("1分未満", AppUsage.formatForeground(30_000L))
        assertEquals("1分未満", AppUsage.formatForeground(0L))
    }

    @Test fun format_minutesOnly() {
        assertEquals("約1分", AppUsage.formatForeground(60_000L))
        assertEquals("約45分", AppUsage.formatForeground(45 * min))
    }

    @Test fun format_hoursAndMinutes() {
        assertEquals("約2時間", AppUsage.formatForeground(120 * min))
        assertEquals("約2時間30分", AppUsage.formatForeground(150 * min))
    }

    @Test fun format_roundsToTheNearestMinute() {
        // 91 seconds rounds up to 約2分; 89 seconds stays 約1分.
        assertEquals("約2分", AppUsage.formatForeground(91_000L))
        assertEquals("約1分", AppUsage.formatForeground(89_000L))
    }
}
