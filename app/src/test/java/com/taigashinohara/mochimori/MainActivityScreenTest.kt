package com.taigashinohara.mochimori

import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import androidx.core.view.children
import android.widget.Button
import android.widget.ImageButton
import android.widget.ScrollView
import android.widget.TextView
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.slider.Slider
import java.io.File
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/**
 * Pre-delivery UI verification on the JVM (docs/UI_VERIFICATION.md).
 *
 * The build VM has no emulator/KVM, so screens are verified here instead:
 * Robolectric launches the real activity with the real layout pass, the
 * structural assertions catch the blank-screen failure shape (a content
 * area — above all the weight-driven face slot — measuring 0 high), and
 * Roborazzi goldens catch visual regressions.
 *
 * Determinism: the Robolectric sandbox clock is fixed and the test JVM
 * timezone is pinned to Asia/Tokyo (see app/build.gradle.kts). The face's
 * liquid wave runs on an infinite animator; after the fixed settle
 * advance its phase is scheduler-pinned, and the small remaining shimmer
 * is absorbed by the compare threshold (a blank screen is a ~100% diff,
 * far above it).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h915dp")
class MainActivityScreenTest {

    // NOTE: RoborazziRule は使わない。1.40 のルール方式は CaptureType
    // (LastImage/AllImage/Gif) の引数として Espresso の ViewInteraction を
    // 包んだ CaptureRoot の事前登録が必須で、素の Robolectric + 実 Activity
    // では成立しない(実測: "captureRoot is required for LastImage /
    // AllImage and Gif" で全件失敗)。代わりに core の
    // captureRoboImage(view, file, options) を直接使い、ゴールデンの
    // 置き場所と名前を明示する。record/verify の切替は system property
    // (roborazzi.test.record / verify) で、build.gradle.kts が
    // ROBORAZZI_RECORD 環境変数から設定する。
    private fun capture(view: View, name: String) {
        val file = File("src/test/snapshots/images/MainActivityScreenTest_$name.png")
        view.captureRoboImage(
            file,
            RoborazziOptions(
                compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.02f),
            ),
        )
    }

    /** Dialogs live in their own window, which a single-view capture misses. */
    @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
    private fun captureScreen(name: String) {
        val file = File("src/test/snapshots/images/MainActivityScreenTest_$name.png")
        captureScreenRoboImage(
            file,
            RoborazziOptions(
                compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0.02f),
            ),
        )
    }

    private fun seedPrefs(onboardingDone: Boolean) {
        RuntimeEnvironment.getApplication()
            .getSharedPreferences("rules", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("onboarding_done", onboardingDone)
            .apply()
    }

    private fun launch(onboardingDone: Boolean): MainActivity {
        seedPrefs(onboardingDone)
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        settle(activity.window.decorView)
        return activity
    }

    /** Run posted layout/animation work so the capture is a settled frame. */
    private fun settle(root: View) {
        Robolectric.getForegroundThreadScheduler().advanceBy(3, TimeUnit.SECONDS)
        shadowOf(Looper.getMainLooper()).idle()
        fun pin(v: View) {
            v.alpha = 1f
            // The screen-transition animation (v0.4.11, M-3) also
            // slides the incoming screen; pin the offsets too so a
            // capture is the settled frame, not a mid-transition one.
            v.translationX = 0f
            v.translationY = 0f
            if (v is ViewGroup) for (i in 0 until v.childCount) pin(v.getChildAt(i))
        }
        pin(root)
    }

    private fun launchController(onboardingDone: Boolean): ActivityController<MainActivity> {
        seedPrefs(onboardingDone)
        val controller = Robolectric.buildActivity(MainActivity::class.java)
        controller.setup()
        settle(controller.get().window.decorView)
        return controller
    }

    /** The device back button, through the real dispatcher (H-1). */
    private fun pressBack(activity: MainActivity) {
        activity.onBackPressedDispatcher.onBackPressed()
        settle(activity.window.decorView)
    }

    /** The toolbar's back arrow itself, not a substitute route (T-1). */
    private fun clickBackArrow(activity: MainActivity) {
        val bar = toolbar(activity)
        val navButton = allViews(bar).filterIsInstance<ImageButton>().firstOrNull()
        assertTrue("toolbar back arrow not found", navButton != null)
        navButton!!.performClick()
        settle(activity.window.decorView)
    }

    private fun contentScroll(activity: MainActivity): ScrollView =
        allViews(activity.window.decorView).filterIsInstance<ScrollView>().first()

    /**
     * The currently shown app dialog. The app's dialogs are
     * Material (AppCompat) dialogs, which ShadowAlertDialog does
     * not track; ShadowDialog sees the underlying android.app.Dialog
     * (AppCompatDialog) instead.
     */
    private fun latestDialog(): android.app.Dialog? = ShadowDialog.getLatestDialog()

    private fun latestDialogDecor(): View {
        val dialog = latestDialog()
        assertTrue("a dialog must be showing", dialog != null && dialog!!.isShowing)
        return dialog!!.window!!.decorView
    }

    /** Click a dialog's action button: the labelled button that
     *  is not the cancel button 「やめる」 (the dialog decor also
     *  holds an unlabelled button, which is not it). */
    private fun clickDialogAction(decor: View) {
        val buttons = allViews(decor).filterIsInstance<Button>()
            .filter { it.text.isNotBlank() }
        val action = buttons.firstOrNull { it.text.toString() != "やめる" } ?: buttons.firstOrNull()
        assertTrue("dialog action button not found (buttons: ${buttons.map { it.text }})", action != null)
        action!!.performClick()
        // AlertDialog delivers the click through a Handler. Idle so
        // the listener has run before the test reads the result.
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun allViews(root: View, out: MutableList<View> = mutableListOf()): List<View> {
        out.add(root)
        if (root is ViewGroup) for (i in 0 until root.childCount) allViews(root.getChildAt(i), out)
        return out
    }

    private fun texts(root: View): List<String> =
        allViews(root).filterIsInstance<TextView>().mapNotNull { it.text?.toString() }

    /** The blank-screen guard: something must actually be laid out. */
    private fun assertNonBlank(activity: MainActivity, vararg expected: String) {
        val root = activity.window.decorView
        assertTrue("decor view has no height", root.height > 0)
        val content = allViews(root).filterIsInstance<android.widget.FrameLayout>()
            .firstOrNull { it.childCount > 0 }
        assertTrue("no populated content frame", content != null)
        assertTrue("content measured 0 high (blank screen shape)", content!!.height > 0)
        val found = texts(root)
        assertTrue("no text rendered at all", found.isNotEmpty())
        for (e in expected) {
            assertTrue("missing text '$e' (found: $found)", found.any { it.contains(e) })
        }
    }

    private fun clickButton(activity: MainActivity, text: String) {
        val root = activity.window.decorView
        val btn = allViews(root).filterIsInstance<Button>().firstOrNull { it.text.toString() == text }
        assertTrue("button '$text' not found", btn != null)
        btn!!.performClick()
        settle(root)
    }

    private fun selectTab(activity: MainActivity, itemId: Int) {
        val root = activity.window.decorView
        val nav = allViews(root).filterIsInstance<BottomNavigationView>().firstOrNull()
        assertTrue("bottom navigation not found", nav != null)
        nav!!.selectedItemId = itemId
        settle(root)
    }

    private fun bottomNav(activity: MainActivity): BottomNavigationView =
        allViews(activity.window.decorView)
            .filterIsInstance<BottomNavigationView>().first()

    private fun toolbar(activity: MainActivity) =
        allViews(activity.window.decorView)
            .filterIsInstance<com.google.android.material.appbar.MaterialToolbar>().first()

    /** Open 設定 through the toolbar gear, as a user would (v0.4.8). */
    private fun openSettings(activity: MainActivity) {
        val bar = toolbar(activity)
        assertTrue(
            "gear action must be visible on home",
            bar.menu.findItem(R.id.action_settings).isVisible,
        )
        bar.menu.performIdentifierAction(R.id.action_settings, 0)
        settle(activity.window.decorView)
    }

    /** Open ステータス by tapping home's level strip (v0.4.8). */
    private fun openStatus(activity: MainActivity) {
        val root = activity.window.decorView
        val strip = allViews(root).firstOrNull { it.tag == "home:level" }
        assertTrue("level strip not found on home", strip != null)
        strip!!.performClick()
        settle(root)
    }

    @Test
    fun toolbarArtworkFollowsNavigationWithoutAddingFocusTargets() {
        val activity = launch(onboardingDone = true)
        val art = toolbar(activity).children.filterIsInstance<android.widget.ImageView>()
            .single { it !is ImageButton }
        assertEquals(View.GONE, art.visibility)
        openSettings(activity)
        assertEquals(View.VISIBLE, art.visibility)
        assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO, art.importantForAccessibility)
        assertFalse(art.isClickable)
        pressBack(activity)
        assertEquals(View.GONE, art.visibility)
        selectTab(activity, R.id.nav_tips)
        assertEquals(View.VISIBLE, art.visibility)
        selectTab(activity, R.id.nav_home)
        assertEquals(View.GONE, art.visibility)
    }

    @Test
    @Config(qualifiers = "w320dp-h568dp", fontScale = 2f)
    fun narrowLargeTextKeepsActionsAndChecklistNamesReadable() {
        val activity = launchWithBattery()
        val scroll = contentScroll(activity)
        val toggle = scroll.findViewWithTag<View>("home:checklist:false")
        assertTrue(toggle.contentDescription.contains("節電チェック"))
        toggle.performClick()
        settle(activity.window.decorView)
        val expanded = contentScroll(activity)
        val rows = allViews(expanded).filter { it.tag is SavingChecklist.Item }
        assertTrue(rows.isNotEmpty())
        for (row in rows) {
            assertTrue(row.isClickable)
            assertTrue(row.contentDescription.isNotEmpty())
            assertNoTruncation(row)
        }
        assertNoTruncation(expanded.findViewWithTag("home:level"))
        assertNoTruncation(expanded.findViewWithTag("home:details"))
        openSettings(activity)
        assertNoTruncation(contentScroll(activity))
    }

    private fun assertNoTruncation(root: View) {
        for (tv in allViews(root).filterIsInstance<TextView>()) {
            if (!tv.isShown || tv.text.isNullOrBlank()) continue
            val layout = requireNotNull(tv.layout)
            val message = "clipped: ${tv.text}"
            assertTrue(message, tv.width > 0 && tv.height > 0 && layout.lineCount > 0)
            val last = layout.lineCount - 1
            assertEquals(message, tv.text.length, layout.getLineEnd(last))
            assertEquals(message, 0, layout.getEllipsisCount(last))
            assertTrue(message, layout.height <= tv.height)
        }
    }

    @Test
    @Config(qualifiers = "w800dp-h1280dp", fontScale = 1.5f)
    fun tabletBoundsTextAndRetainsTheFullBackdrop() {
        val activity = launchWithBattery()
        for (id in listOf(R.id.nav_home, R.id.nav_tips)) {
            selectTab(activity, id)
            val scroll = contentScroll(activity)
            val column = scroll.getChildAt(0)
            assertEquals(scroll.width, column.width)
            assertTrue(column.width - column.paddingLeft - column.paddingRight <=
                561 * activity.resources.displayMetrics.density)
            assertNoTruncation(column)
        }
    }

    @Suppress("DEPRECATION")
    @Test
    @Config(qualifiers = "w360dp-h800dp")
    fun lowBatteryAndHeatKeepDetailsAboveNavigation() {
        for ((level, temp) in listOf(15 to 290, 55 to 420)) {
            RuntimeEnvironment.getApplication().sendStickyBroadcast(
                Intent(Intent.ACTION_BATTERY_CHANGED)
                    .putExtra(android.os.BatteryManager.EXTRA_LEVEL, level)
                    .putExtra(android.os.BatteryManager.EXTRA_SCALE, 100)
                    .putExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, temp)
                    .putExtra(android.os.BatteryManager.EXTRA_STATUS, android.os.BatteryManager.BATTERY_STATUS_DISCHARGING),
            )
            val controller = launchController(onboardingDone = true)
            val activity = controller.get()
            val details = contentScroll(activity).findViewWithTag<View>("home:details")
            val rect = android.graphics.Rect()
            assertTrue(details.getGlobalVisibleRect(rect))
            assertEquals("details at $level%", details.height, rect.height())
            controller.pause().stop().destroy()
        }
    }

    // ---------- Screenshot tests (Roborazzi goldens) ----------

    @Test
    fun onboardingEntry_rendersNonBlank() {
        val activity = launch(onboardingDone = false)
        assertNonBlank(activity, "何もしなくても、電池が持つ。", "自動でできること")
        assertOnboardingHierarchy(activity)
        val nav = allViews(activity.window.decorView)
            .filterIsInstance<BottomNavigationView>().firstOrNull()
        assertTrue("bottom nav must be hidden during onboarding", nav != null && nav.visibility == View.GONE)
        capture(activity.window.decorView, "onboardingEntry_rendersNonBlank")
    }

    @Test
    fun homeScreen_rendersNonBlank() {
        val activity = launch(onboardingDone = true)
        assertNonBlank(activity, "残量", "数値を見る")
        // The v0.3.19/20 failure shape was exactly this slot collapsing:
        // the weight-driven face view must come out with real size.
        val percent = allViews(activity.window.decorView).filterIsInstance<TextView>()
            .firstOrNull { it.tag == "home:percent" }
        assertTrue("percent line missing", percent != null)
        val percentText = percent!!.text.toString()
        assertTrue("dash is not a friendly fallback: $percentText", !percentText.contains("—") && !percentText.contains("ー"))
        if (!percentText.contains("%")) assertEquals("残量を確認中", percentText)
        assertTrue(
            "home should lead with days, not watt-hours",
            texts(activity.window.decorView).none { it.contains("Wh") || it.contains("kWh") },
        )
        assertTrue(
            "limit guide should say where the switch is, in plain words",
            texts(activity.window.decorView).any { it.contains("設定でオンにできます") },
        )
        assertTrue(
            "checklist counts must not mix two different totals",
            texts(activity.window.decorView).none { it.contains("つ中") && it.contains("確認中") },
        )
        val face = allViews(activity.window.decorView)
            .filterIsInstance<BatteryFaceView>().firstOrNull()
        assertTrue("face view missing on home", face != null)
        assertTrue("face view measured 0 high (blank face shape)", face!!.height > 0)
        assertTrue("face view measured 0 wide", face.width > 0)
        // v0.4.8: the level strip stands at the top of home.
        val strip = allViews(activity.window.decorView).firstOrNull { it.tag == "home:level" }
        assertTrue("level strip missing on home", strip != null)
        assertTrue("level strip measured 0 high", strip!!.height > 0)
        // v0.4.9 (noise audit round 2, W2): the standing state title
        // line （見守り中 etc.) is retired — home must not carry it.
        assertTrue(
            "state title line must not be on home",
            allViews(activity.window.decorView).none { it.tag == "home:status" },
        )
        capture(activity.window.decorView, "homeScreen_rendersNonBlank")
    }

    @Suppress("DEPRECATION")
    private fun launchWithBattery(): MainActivity {
        RuntimeEnvironment.getApplication().sendStickyBroadcast(
            Intent(Intent.ACTION_BATTERY_CHANGED)
                .putExtra(android.os.BatteryManager.EXTRA_LEVEL, 68)
                .putExtra(android.os.BatteryManager.EXTRA_SCALE, 100),
        )
        return launch(onboardingDone = true).also { assertNonBlank(it, "残量 68%") }
    }

    @Test
    fun daylightBattery() {
        capture(launchWithBattery().window.decorView, "daylightBattery")
    }

    @Test
    @Config(qualifiers = "w393dp-h915dp-night")
    fun nightWorkshop() {
        val activity = launchWithBattery()
        assertEquals(Configuration.UI_MODE_NIGHT_YES,
            activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK)
        capture(activity.window.decorView, "nightHome")
        openSettings(activity)
        capture(activity.window.decorView, "nightSettings")
        pressBack(activity)
        openStatus(activity)
        capture(activity.window.decorView, "nightStatus")
        pressBack(activity)
        selectTab(activity, R.id.nav_tips)
        capture(activity.window.decorView, "nightTips")
    }

    @Test
    fun settingsScreen_rendersNonBlank() {
        val activity = launch(onboardingDone = true)
        openSettings(activity)
        assertNonBlank(activity, "残量に応じた節電")
        capture(activity.window.decorView, "settingsScreen_rendersNonBlank")
    }

    @Test
    fun statusScreen_rendersNonBlank() {
        val activity = launch(onboardingDone = true)
        openStatus(activity)
        assertNonBlank(activity, "節電の貯金", "電気代の目安", "バッジ", "節電みならい")
        val shown = texts(activity.window.decorView)
        assertTrue(shown.none { it.contains("円/kWh") })
        val yen = allViews(activity.window.decorView).filterIsInstance<TextView>()
            .first { it.text.toString().contains("電気代の目安") }
        val detail = allViews(activity.window.decorView).filterIsInstance<TextView>()
            .first { it.text.toString().contains("1kWhあたり") }
        assertTrue("yen leads, the unit price is the detail under it", yen.top < detail.top)
        assertTrue(yen.textSize >= detail.textSize)
        capture(activity.window.decorView, "statusScreen_rendersNonBlank")
    }

    @Test
    fun tipsScreen_rendersNonBlank() {
        val activity = launch(onboardingDone = true)
        selectTab(activity, R.id.nav_tips)
        assertNonBlank(activity, "充電のコツ")
        val headings = allViews(activity.window.decorView).filterIsInstance<TextView>()
            .filter { androidx.core.view.ViewCompat.isAccessibilityHeading(it) }
            .map { it.text.toString() }
        assertEquals("page and eight tips", 9, headings.size)
        assertEquals("充電のコツ", headings.first())
        assertEquals("夜間は最適化充電を使う", headings.last())
        capture(activity.window.decorView, "tipsScreen_rendersNonBlank")
    }

    // ---------- Transition / logic smoke tests (Robolectric) ----------

    @Test
    fun tabSwitching_showsEachScreen() {
        val activity = launch(onboardingDone = true)
        assertNonBlank(activity, "残量")
        // v0.4.8: the Navigation Bar holds exactly two destinations.
        assertEquals("bottom nav must have 2 items", 2, bottomNav(activity).menu.size())
        selectTab(activity, R.id.nav_tips)
        assertNonBlank(activity, "充電のコツ")
        selectTab(activity, R.id.nav_home)
        assertNonBlank(activity, "残量", "数値を見る")
    }

    @Test
    fun pushedScreens_openAndReturnHome() {
        val activity = launch(onboardingDone = true)
        // 設定 opens from the toolbar gear; the bottom bar hides
        // while a pushed screen is up, and the toolbar offers the
        // way back (its navigation click is wired to home).
        openSettings(activity)
        assertNonBlank(activity, "残量に応じた節電", "自動節電")
        assertEquals(
            "bottom nav must hide on a pushed screen",
            View.GONE, bottomNav(activity).visibility,
        )
        assertEquals("設定", toolbar(activity).title?.toString())
        // Return through the back arrow itself (transition review
        // T-1: this used to be driven through the hidden bottom
        // nav's selection, which left the arrow's own listener —
        // and the device back button — unverified).
        clickBackArrow(activity)
        assertNonBlank(activity, "残量", "数値を見る")
        assertEquals(
            "bottom nav must return on home",
            View.VISIBLE, bottomNav(activity).visibility,
        )
        // ステータス opens from the level strip and shows the
        // savings picture and the badge shelf.
        openStatus(activity)
        assertNonBlank(activity, "節電の貯金", "バッジ")
        assertEquals("ステータス", toolbar(activity).title?.toString())
        assertEquals(
            "bottom nav must hide on the status screen",
            View.GONE, bottomNav(activity).visibility,
        )
        // And back out of it with the device back button (H-1).
        pressBack(activity)
        assertNonBlank(activity, "残量", "数値を見る")
    }

    // ---------- Transition review fixes (v0.4.11) ----------

    @Test
    fun deviceBack_returnsFromSettings() {
        val activity = launch(onboardingDone = true)
        openSettings(activity)
        pressBack(activity)
        assertNonBlank(activity, "残量", "数値を見る")
        assertEquals(
            "bottom nav must return after device back",
            View.VISIBLE, bottomNav(activity).visibility,
        )
    }

    @Test
    fun deviceBack_onHomeFinishes() {
        val activity = launch(onboardingDone = true)
        activity.onBackPressedDispatcher.onBackPressed()
        assertTrue("back on a tab screen keeps the system default (finish)", activity.isFinishing)
    }

    @Test
    fun onboardingBack_stepsBackPages() {
        val activity = launch(onboardingDone = false)
        clickButton(activity, "次へ")
        assertNonBlank(activity, "できることと、できないこと")
        pressBack(activity)
        assertNonBlank(activity, "何もしなくても、電池が持つ。")
        clickButton(activity, "次へ")
        clickButton(activity, "次へ")
        assertNonBlank(activity, "許可のお願い")
        pressBack(activity)
        assertNonBlank(activity, "できることと、できないこと")
    }

    @Test
    fun recreate_preservesPushedScreen() {
        val controller = launchController(onboardingDone = true)
        openSettings(controller.get())
        controller.recreate()
        val recreated = controller.get()
        settle(recreated.window.decorView)
        assertNonBlank(recreated, "残量に応じた節電")
        assertEquals("設定", toolbar(recreated).title?.toString())
        assertEquals(
            "bottom nav must stay hidden on the restored pushed screen",
            View.GONE, bottomNav(recreated).visibility,
        )
    }

    @Test
    fun recreate_preservesChecklistExpansion() {
        val controller = launchController(onboardingDone = true)
        val activity = controller.get()
        val head = allViews(activity.window.decorView)
            .firstOrNull { it.tag == "home:checklist:false" }
        assertTrue("checklist head not found", head != null)
        head!!.performClick()
        settle(activity.window.decorView)
        assertTrue(
            "rows must show once expanded",
            texts(activity.window.decorView).any { it.contains("明るさ") },
        )
        controller.recreate()
        val recreated = controller.get()
        settle(recreated.window.decorView)
        assertTrue(
            "checklist expansion must survive recreation (M-2)",
            texts(recreated.window.decorView).any { it.contains("明るさ") },
        )
    }

    @Test
    fun configurationChange_preservesScreen() {
        val controller = launchController(onboardingDone = true)
        openSettings(controller.get())
        val activity = controller.get()
        // A dark-mode flip: the DayNight theme recreates the
        // activity (no configChanges in the manifest), which is
        // exactly the M-2 loss path.
        val flipped = Configuration(activity.resources.configuration)
        flipped.uiMode = (flipped.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
            Configuration.UI_MODE_NIGHT_YES
        controller.configurationChange(flipped)
        controller.visible()
        val after = controller.get()
        settle(after.window.decorView)
        assertNonBlank(after, "残量に応じた節電")
        assertEquals("設定", toolbar(after).title?.toString())
    }

    @Test
    fun recreate_preservesPendingWriteSettingsFlow() {
        // M-2's concrete harm: recreation during the notification
        // permission dialog used to drop pendingWriteSettingsRequest,
        // silently breaking the H-2 serialised flow (「許可する」 →
        // permission → write-settings screen).
        shadowOf(RuntimeEnvironment.getApplication())
            .denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val controller = launchController(onboardingDone = false)
        var activity = controller.get()
        clickButton(activity, "次へ")
        clickButton(activity, "次へ")
        clickButton(activity, "許可する")
        clickDialogAction(latestDialogDecor())
        val requested = shadowOf(activity).lastRequestedPermission
        assertNotNull("notification permission must be requested before recreation", requested)
        // The permission step is a started activity. Clear it so the
        // write-settings screen, which follows the result, is what
        // remains in the queue.
        shadowOf(activity).clearNextStartedActivities()
        controller.recreate()
        activity = controller.get()
        settle(activity.window.decorView)
        shadowOf(activity).clearNextStartedActivities()
        activity.onRequestPermissionsResult(
            MainActivity.NOTIFICATION_PERMISSION_REQUEST,
            arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
            intArrayOf(PackageManager.PERMISSION_GRANTED),
        )
        val started = shadowOf(activity).nextStartedActivity
        assertNotNull("write-settings screen must follow the permission result", started)
        assertEquals(Settings.ACTION_MANAGE_WRITE_SETTINGS, started!!.action)
    }

    @Test
    fun landingIntent_opensStatusScreen() {
        seedPrefs(onboardingDone = true)
        val intent = Intent(RuntimeEnvironment.getApplication(), MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_LANDING, 3)
        val activity = Robolectric.buildActivity(MainActivity::class.java, intent).setup().get()
        settle(activity.window.decorView)
        assertNonBlank(activity, "節電の貯金", "バッジ")
        assertEquals("ステータス", toolbar(activity).title?.toString())
    }

    @Test
    fun newIntent_switchesToLandingScreen() {
        val controller = launchController(onboardingDone = true)
        val toSettings = Intent(RuntimeEnvironment.getApplication(), MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_LANDING, 1)
        controller.newIntent(toSettings)
        var activity = controller.get()
        settle(activity.window.decorView)
        assertNonBlank(activity, "残量に応じた節電")
        // A plain intent (the widget tap carries no extra) lands home.
        controller.newIntent(Intent(RuntimeEnvironment.getApplication(), MainActivity::class.java))
        activity = controller.get()
        settle(activity.window.decorView)
        assertNonBlank(activity, "残量", "数値を見る")
    }

    @Test
    fun scrollPosition_survivesScreenSwitch() {
        val activity = launch(onboardingDone = true)
        selectTab(activity, R.id.nav_tips)
        val scroll = contentScroll(activity)
        scroll.scrollTo(0, 400)
        settle(activity.window.decorView)
        assertEquals("tips must actually scroll for this test", 400, scroll.scrollY)
        selectTab(activity, R.id.nav_home)
        selectTab(activity, R.id.nav_tips)
        assertEquals(
            "tips scroll must be restored after a round trip (L-1)",
            400, contentScroll(activity).scrollY,
        )
    }

    @Test
    fun guideSheet_primaryLeadsToDestination() {
        val activity = launch(onboardingDone = true)
        val root = activity.window.decorView
        val head = allViews(root).firstOrNull { it.tag == "home:checklist:false" }
        assertTrue("checklist head not found", head != null)
        head!!.performClick()
        settle(root)
        val row = allViews(root).firstOrNull { it.tag == SavingChecklist.Item.AUTO_SAVING }
        assertTrue("auto-saving row not found", row != null)
        row!!.performClick()
        settle(root)
        clickDialogAction(latestDialogDecor())
        settle(root)
        // The destination depends on the row's judged status on
        // this device image: the permission flow (write-settings
        // intent) when the grant is missing, the settings screen
        // otherwise. Either is the sheet's documented destination;
        // what this pins is that the primary button LEAVES the
        // sheet towards it (T-7).
        val started = shadowOf(activity).nextStartedActivity
        val onSettings = texts(root).any { it.contains("残量に応じた節電") }
        assertTrue(
            "sheet primary must lead to its destination",
            started?.action == Settings.ACTION_MANAGE_WRITE_SETTINGS || onSettings,
        )
    }

    @Test
    fun customLevelDialog_survivesRecreateWithValue() {
        shadowOf(RuntimeEnvironment.getApplication())
            .grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val controller = launchController(onboardingDone = true)
        var activity = controller.get()
        openSettings(activity)
        val chip = allViews(activity.window.decorView)
            .firstOrNull { (it as? TextView)?.text?.toString() == "＋ 自分で決める" }
        assertTrue("custom level chip not found", chip != null)
        chip!!.performClick()
        settle(activity.window.decorView)
        val slider = allViews(latestDialogDecor()).filterIsInstance<Slider>().first()
        slider.value = 55f
        controller.recreate()
        activity = controller.get()
        settle(activity.window.decorView)
        // latestDialogDecor asserts a dialog is showing again; the
        // destroyed instance's dialog is dismissed by the recreate,
        // so a showing one can only be the re-shown dialog (L-3).
        val restored = allViews(latestDialogDecor()).filterIsInstance<Slider>().first()
        assertTrue(
            "slider value must survive recreation",
            kotlin.math.abs(restored.value - 55f) < 0.01f,
        )
    }

    @Test
    fun widgetTextFitsItsMinimumSize() {
        val context = RuntimeEnvironment.getApplication()
        val configuration = android.content.res.Configuration(context.resources.configuration)
        configuration.fontScale = 2f
        val largeTextContext = context.createConfigurationContext(configuration)
        val widget = android.view.LayoutInflater.from(largeTextContext).inflate(R.layout.widget_mochi, null)
        // Since v0.4.10 the widget has no state label: the only
        // texts are the percent and the updated line.
        val percent = widget.findViewById<TextView>(R.id.widget_percent).apply { text = "100%" }
        val updated = widget.findViewById<TextView>(R.id.widget_updated).apply {
            visibility = View.VISIBLE
            text = "12:34 更新"
        }
        val size = (110 * largeTextContext.resources.displayMetrics.density).toInt()
        val spec = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY)
        widget.measure(spec, spec)
        widget.layout(0, 0, size, size)
        for (value in listOf(percent, updated)) {
            assertTrue(value.width > 0 && value.height > 0)
            assertTrue("${value.text} ends at ${value.bottom}px in a ${size}px widget", value.bottom <= size)
            val layout = value.layout
            assertTrue(layout.lineCount > 0)
            assertTrue(layout.getLineEnd(layout.lineCount - 1) == value.text.length)
        }
    }

    @Test
    fun onboardingAllowPath_requestsNotificationPermission() {
        // Audit H-2 / test gap T-4: the primary 「許可する」 path must
        // ask for the notification permission too — it used to skip
        // the request entirely, so on Android 13+ no battery
        // notification ever arrived for users who pressed it.
        shadowOf(RuntimeEnvironment.getApplication())
            .denyPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val activity = launch(onboardingDone = false)
        clickButton(activity, "次へ")
        clickButton(activity, "次へ")
        assertNonBlank(activity, "許可のお願い")
        clickButton(activity, "許可する")
        assertTrue(
            "the system screen must not open before the explanation",
            shadowOf(activity).nextStartedActivity == null,
        )
        assertTrue(
            texts(latestDialogDecor()).any { it.contains("システム設定の変更") && it.contains("戻るボタン") },
        )
        clickDialogAction(latestDialogDecor())
        val requested = shadowOf(activity).lastRequestedPermission
        assertTrue("notification permission must be requested", requested != null)
        assertTrue(
            "POST_NOTIFICATIONS must be among the requested permissions",
            requested!!.requestedPermissions.contains(android.Manifest.permission.POST_NOTIFICATIONS),
        )
        val done = UserRules.read(RuntimeEnvironment.getApplication())
            .getBoolean("onboarding_done", false)
        assertEquals("onboarding_done must be persisted", true, done)
    }

    @Test
    fun onboardingFlow_pagesAdvanceAndFinish() {
        val activity = launch(onboardingDone = false)
        assertNonBlank(activity, "何もしなくても、電池が持つ。")
        clickButton(activity, "次へ")
        assertNonBlank(activity, "できることと、できないこと")
        clickButton(activity, "次へ")
        assertNonBlank(activity, "許可のお願い")
        clickButton(activity, "あとで")
        // Finishing onboarding lands on home and persists the flag.
        assertNonBlank(activity, "残量", "数値を見る")
        val done = UserRules.read(RuntimeEnvironment.getApplication())
            .getBoolean("onboarding_done", false)
        assertEquals("onboarding_done must be persisted", true, done)
        val nav = allViews(activity.window.decorView)
            .filterIsInstance<BottomNavigationView>().firstOrNull()
        assertTrue("bottom nav must return after onboarding", nav != null && nav.visibility == View.VISIBLE)
    }

    @Test
    fun onboardingScopePage_renders() {
        val activity = launch(onboardingDone = false)
        clickButton(activity, "次へ")
        assertNonBlank(activity, "できることと、できないこと", "スマホの設定画面が開きます")
        assertWrappedWithinScreen(activity)
        capture(activity.window.decorView, "onboardingScopePage")
    }

    @Test
    fun onboardingAllow_staysUntilTheExplanationIsAccepted() {
        val activity = launch(onboardingDone = false)
        clickButton(activity, "次へ")
        clickButton(activity, "次へ")
        clickButton(activity, "許可する")
        val decor = latestDialogDecor()
        assertTrue(texts(decor).any { it.contains("システム設定の変更") })
        assertTrue(texts(decor).any { it.contains("戻るボタン") })
        captureScreen("onboardingWritePreview")
        clickDialogButton(decor, "やめる")
        settle(activity.window.decorView)
        val still = latestDialog()
        assertTrue(still == null || !still.isShowing)
        assertNonBlank(activity, "許可のお願い", "あとで")
        val done = UserRules.read(RuntimeEnvironment.getApplication())
            .getBoolean("onboarding_done", false)
        assertEquals(false, done)
        assertTrue(shadowOf(activity).nextStartedActivity == null)
    }

    @Test
    fun onboardingAllow_reportsResultWhenComingBack() {
        shadowOf(RuntimeEnvironment.getApplication())
            .grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        setWriteSettingsAllowed(false)
        val controller = launchController(onboardingDone = false)
        var activity = controller.get()
        clickButton(activity, "次へ")
        clickButton(activity, "次へ")
        clickButton(activity, "許可する")
        clickDialogAction(latestDialogDecor())
        val started = shadowOf(activity).nextStartedActivity
        assertEquals(Settings.ACTION_MANAGE_WRITE_SETTINGS, started?.action)
        controller.pause()
        controller.resume()
        activity = controller.get()
        settle(activity.window.decorView)
        assertTrue(
            texts(latestDialogDecor()).any { it.contains("まだオンになっていません") },
        )
        captureScreen("writeSettingsResult_notYet")
    }

    @Test
    fun onboardingAllow_reportsSuccessWhenTheSwitchIsOn() {
        shadowOf(RuntimeEnvironment.getApplication())
            .grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        setWriteSettingsAllowed(true)
        val controller = launchController(onboardingDone = false)
        var activity = controller.get()
        clickButton(activity, "次へ")
        clickButton(activity, "次へ")
        clickButton(activity, "許可する")
        clickDialogAction(latestDialogDecor())
        controller.pause()
        controller.resume()
        activity = controller.get()
        settle(activity.window.decorView)
        assertTrue(texts(latestDialogDecor()).any { it.contains("許可できました") })
        assertTrue(texts(latestDialogDecor()).any { it.contains("明るさと消灯時間を自動で下げます") })
    }

    @Test
    @Config(sdk = [35], qualifiers = "w393dp-h915dp", fontScale = 1.3f)
    fun onboardingLargeFont_wrapsWithoutOrphans() {
        val activity = launch(onboardingDone = false)
        assertOnboardingHierarchy(activity)
        assertWrappedWithinScreen(activity)
        capture(activity.window.decorView, "onboardingLargeFont")
        clickButton(activity, "次へ")
        assertNonBlank(activity, "スマホの設定画面が開きます")
        assertWrappedWithinScreen(activity)
        capture(activity.window.decorView, "onboardingLargeFontScope")
        clickButton(activity, "次へ")
        assertWrappedWithinScreen(activity)
        assertNonBlank(activity, "許可のお願い", "あとで")
        clickButton(activity, "あとで")
        val root = activity.window.decorView
        for (tv in allViews(root).filterIsInstance<TextView>()) {
            val value = tv.text?.toString().orEmpty()
            if (value.isEmpty()) continue
            assertTrue("「$value」 draws past the screen at font scale 1.3", tv.right <= root.width + 1 && tv.left >= -1)
            val layout = tv.layout ?: continue
            assertEquals("clipped 「$value」", value.length, layout.getLineEnd(layout.lineCount - 1))
        }
    }

    @Test
    @Config(sdk = [35], qualifiers = "w393dp-h915dp-night")
    fun onboardingAndHome_darkModeStaysReadable() {
        val activity = launch(onboardingDone = false)
        val night = activity.resources.configuration.uiMode and
            android.content.res.Configuration.UI_MODE_NIGHT_MASK
        assertEquals(android.content.res.Configuration.UI_MODE_NIGHT_YES, night)
        val key = allViews(activity.window.decorView).filterIsInstance<TextView>()
            .first { it.text.toString() == "何もしなくても、電池が持つ。" }
        assertTrue(
            "dark mode text should stay light",
            android.graphics.Color.luminance(key.currentTextColor) > 0.5f,
        )
        assertWrappedWithinScreen(activity)
        capture(activity.window.decorView, "onboardingDark")
        clickButton(activity, "次へ")
        clickButton(activity, "次へ")
        assertNonBlank(activity, "許可のお願い", "あとで")
        clickButton(activity, "あとで")
        val percent = allViews(activity.window.decorView).filterIsInstance<TextView>()
            .first { it.tag == "home:percent" }
        assertTrue(
            "dark mode percent should stay light",
            android.graphics.Color.luminance(percent.currentTextColor) > 0.5f,
        )
        capture(activity.window.decorView, "homeDark")
    }

    private fun assertOnboardingHierarchy(activity: MainActivity) {
        val views = allViews(activity.window.decorView).filterIsInstance<TextView>()
        val key = views.first { it.text.toString() == "何もしなくても、電池が持つ。" }
        val sub = views.first { it.text.toString() == "自動でできること" }
        val body = views.first { it.text.toString().startsWith("残量が減ったら") }
        assertTrue("the promise must be larger than the section heading", key.textSize > sub.textSize)
        assertTrue("the promise must be larger than the body", key.textSize > body.textSize)
        assertTrue(
            "light mode text should stay dark",
            android.graphics.Color.luminance(key.currentTextColor) < 0.45f,
        )
    }

    /** No fixed line break, no one-character line, nothing drawn past the screen. */
    private fun assertWrappedWithinScreen(activity: MainActivity) {
        val root = activity.window.decorView
        for (tv in allViews(root).filterIsInstance<TextView>()) {
            val value = tv.text?.toString().orEmpty()
            if (value.isEmpty()) continue
            val desc = tv.contentDescription?.toString().orEmpty()
            if (desc.startsWith("ステップ")) continue
            assertFalse("hard line break in 「$value」", value.contains("\n"))
            assertTrue("「$value」 draws past the right edge", tv.right <= root.width + 1)
            assertTrue("「$value」 draws past the left edge", tv.left >= -1)
            val layout = tv.layout ?: continue
            assertEquals(
                "clipped 「$value」",
                value.length,
                layout.getLineEnd(layout.lineCount - 1),
            )
            if (layout.lineCount > 1) {
                for (i in 0 until layout.lineCount) {
                    val line = value.subSequence(layout.getLineStart(i), layout.getLineEnd(i)).toString().trim()
                    assertTrue("orphan line 「$line」 in 「$value」", line.length > 2)
                }
            }
        }
    }

    /** Settings.System.canWrite follows the WRITE_SETTINGS app-op. */
    private fun setWriteSettingsAllowed(allowed: Boolean) {
        val context = RuntimeEnvironment.getApplication()
        val appOps = context.getSystemService(AppOpsManager::class.java)
        val mode = if (allowed) AppOpsManager.MODE_ALLOWED else AppOpsManager.MODE_IGNORED
        val shadow = shadowOf(appOps)
        val uid = Process.myUid()
        // canWrite checks this op against the calling op package name.
        val packages = listOf(context.packageName, context.opPackageName).distinct()
        for (pkg in packages) {
            shadow.setMode(AppOpsManager.OPSTR_WRITE_SETTINGS, uid, pkg, mode)
        }
    }

    private fun clickDialogButton(decor: View, text: String) {
        val button = allViews(decor).filterIsInstance<Button>().firstOrNull { it.text.toString() == text }
        assertTrue("dialog button '$text' not found", button != null)
        button!!.performClick()
        shadowOf(Looper.getMainLooper()).idle()
    }
}
