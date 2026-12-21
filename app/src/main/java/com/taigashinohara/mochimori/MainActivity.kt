package com.taigashinohara.mochimori

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Uri
import android.net.wifi.SupplicantState
import android.net.wifi.WifiManager
import android.nfc.NfcAdapter
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.text.Layout
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.children
import androidx.core.view.doOnLayout
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.navigation.NavigationBarView
import kotlin.math.roundToLong

/**
 * M3 shell (v0.3.0): Top App Bar + content + Navigation Bar, all colours
 * resolved from theme roles — no colour literals in screen code.
 * State colours use the fixed custom roles (see ART_DIRECTION.md):
 *   cool/ charging -> colorMochiStateCool family
 *   not saving     -> colorMochiWarning family (custom warning role)
 *   emergency      -> colorError family
 *   structure      -> surface roles (uncoloured since v0.3.21)
 * All judgement and behaviour is unchanged from v0.2.0.
 * v0.3.1: design-consistency pass only (spacing rhythm tokens, type-token
 * compliance, onboarding heading hierarchy, state-colour discipline) — see
 * docs/DESIGN_REVIEW_v0.3.0.md.
 * v0.3.3: information-minimisation fixes (audit docs/INFO_MIN_REVIEW_v0.3.2.md,
 * M-1/M-2 + R-1..R-10 all applied): HEAT explanation moved to onSurface for
 * contrast, details toggle renamed to "数値を見る", the rough estimate moved
 * into the folded details, "やることなし" and other duplicated lines removed,
 * insights sample card retired, good section folded, rules notes deferred.
 * v0.3.4: home + face redesign from the user's real-device screenshot: the
 * face is wide (1.7:1) and large, the bolt means charging only, the home
 * cluster is distributed over the full viewport height with weighted
 * spacers (no more dead lower half), the reason line uses onSurface at
 * BodyLarge so it stays readable on the dark theme, and the "数値を見る"
 * toggle guarantees a 48dp touch target.
 * v0.3.5: face polish from the user's screenshot of the hot face (flame
 * band, neutral cavity, quieter glass band, stronger aura — all inside
 * BatteryFaceView) plus motion-synced haptic feedback at the user's
 * request: the "haptics" rule switch (default ON) feeds
 * BatteryFaceView.hapticsEnabled, and the manifest gains VIBRATE (a normal
 * permission, no dialog) for it.
 * v0.3.6: the face is upright again at the user's direct instruction,
 * with a liquid interior and tilt-sloshing (accelerometer, no permission
 * needed — all inside BatteryFaceView). The home face slot is taller
 * (236dp -> 320dp) to give the upright body hero size.
 * v0.3.7: design-consistency pass only (see docs/DESIGN_REVIEW_v0.3.6.md):
 * the onboarding cluster gets the same full-height distribution as home
 * (fillViewport + weighted spacers) instead of huddling at the top, and
 * the face slot height becomes the FACE_H token. No behaviour changes.
 * v0.3.8: Simple Glass adopted for the whole app at the user's decision
 * (audit docs/GLASS_REVIEW_v0.3.7.md): the root gets the shared
 * gradient-and-light foundation (AppBackgroundDrawable), cards become
 * reading-glass / role-tint glass with a specular edge (GlassDrawable,
 * radius moves to the Large token 20dp), the toolbar and navigation bar
 * become glass bands, and off-scale spacing leftovers (3/6/10dp) are
 * folded into the 4/8/12 scale. State colours and their roles are
 * unchanged — glass is texture only. A meaningful-design pass followed
 * (docs/DESIGN_REVIEW_v0.3.7.md): the onboarding dots now carry the
 * current position in the tertiary role colour as well as shape.
 * v0.3.10: the UI art is unified as Simple Glass at the user's decision
 * (audit docs/GLASS_REVIEW_v0.3.9.md) — the face becomes a glass vessel
 * (inside BatteryFaceView), the dark reading glass gains the skill's
 * paper veil, the light band's bottom edge thickens to 94%, text-button
 * labels move to the secondary role, and the filled buttons' horizontal
 * padding joins the spacing scale (28dp -> 24dp). All three text fixes
 * are contrast-gate driven; no behaviour changes.
 * v0.3.11: home layout plan A, chosen by the user from generated
 * mock-ups: a thin decorative-glass plate now sits behind the face so
 * face + plate read as one cluster, the cluster rides a little higher
 * (spacer weights 3:4 instead of 1:1), the state label and reason pull
 * in tighter under the face, and the "数値を見る" toggle becomes a
 * small glass pill chip (GlassDrawable.chip; same fold behaviour, same
 * secondary label — worst-case contrast ≈5.8:1 light / ≈5.2:1 dark).
 * The face itself, the judgement and every other screen are unchanged.
 * v0.3.13: the numbers fold gains the remaining-time estimate and the
 * battery-health lines (DESIGN §10), at the user's request. The drain
 * pace is measured from a persistent (time, level, charging) history
 * the periodic checker records (BatteryHistory / BatteryPace); until
 * the history supports a number the line says 計測中. Charging shows
 * the platform's computeChargeTimeRemaining() only when it returns a
 * value. Health shows only what the device reports — health state,
 * cycle count (API 34+, when filled), an estimated full-charge
 * capacity labelled 推定 — and never a degradation percentage (the
 * design capacity is not readable). The old level × 18h estimate is
 * retired: BatteryJudge no longer carries it.
 * v0.3.14: the insights tab is retired at the user's decision (they
 * chose "remove the tab, two tabs only" from presented options): the
 * Navigation Bar is now home / rules, and the insights screen — its
 * cards, its fix actions, its icon — is deleted. Nothing moves to
 * home: the face + reason + fix button there already carry "the
 * current problem and how to fix it". The history the remaining-time
 * estimate depends on (BatteryHistory / BatteryPace) is untouched,
 * as are the periodic check and the widget. Screen indices shift:
 * rules is now screen 1.
 * v0.3.15: a saving checklist joins the home screen, at the user's
 * request ("節電できてるかどうかはチェックリストで見れるように").
 * A reading-glass card under the numbers fold lists five measured
 * items — brightness, screen-off timeout, temperature, power saver,
 * this app's auto-saving — each judged by SavingChecklist against the
 * same thresholds the face uses, with a one-line "Nつ中Mつ できてる"
 * summary at its head. Values that cannot be read stay 「確認中」.
 * Tapping an item goes somewhere useful: display settings for
 * brightness / timeout, the battery-saver settings for the power
 * saver, the rules screen for auto-saving, the permission flow when
 * the auto-saving row is waiting on it, and a short cooling-how-to
 * dialog for temperature (no settings screen exists for heat).
 * v0.3.16: the checklist grows, at the user's request ("もっと節電
 * するためのチェックを増やそう。可能な限り節電したい"), and its head
 * becomes a donut chart with a big percent (DonutChartView) over the
 * same honest counting (UNKNOWN and advice rows stay out of the
 * denominator). New scored rows, each read with NO new permission:
 * Wi-Fi (radio state + supplicant state, which survives WifiInfo's
 * location redaction — ConnectivityManager is not used because its
 * reads require ACCESS_NETWORK_STATE), mobile data (Settings.Global,
 * row omitted when unreadable), location, NFC (row omitted without
 * hardware), dark theme (OLED premise named in the item), haptic
 * feedback. Bluetooth is advice-only: connected-or-not cannot be
 * read without BLUETOOTH_CONNECT, so an ON row informs and never
 * scores. Master auto-sync was NOT adopted: its getter is enforced
 * behind READ_SYNC_SETTINGS in the system server.
 * v0.3.17: the checklist splits into two tiers at the user's
 * request ("通常の節電と、限界までやる節電でチェックリストを分けて").
 * The normal card keeps the seven no-trade-off rows; the rows that
 * cost everyday convenience (mobile data, location, NFC, Bluetooth,
 * haptics, and the new data saver row) move to a second card,
 * 「限界まで節電」, which exists on the home screen ONLY while the
 * limit mode is ON — the toggle lives on the rules screen and at
 * the foot of the normal card, both writing the same "limit_mode"
 * preference. On the limit tier Bluetooth is judged outright (ON
 * is NG and scores): the tier's premise is sacrificing convenience,
 * so the advice-only treatment is retired with the split. The data
 * saver row reads ConnectivityManager.getRestrictBackgroundStatus()
 * — the one ConnectivityManager read that carries no permission
 * annotation in the platform — guarded so a failed read omits the
 * row. Each card keeps its own donut and percent.
 * v0.3.18: information reorganisation of the home and rules
 * screens, at the user's word ("どこに何があるか分かりづらい。整理
 * しよう"); the audit is docs/INFO_REORG_REVIEW_v0.3.17.md. No
 * function, judgement or item is removed — elements move and gain
 * group headings only. Home is now strictly "look and fix" in
 * importance order: face → state label and reason → the state's
 * fix → the checklist cards → the numbers fold LAST (it sat above
 * the checklist until now, breaking the look → fix flow, F-1).
 * Inside the fold, two headed groups separate "what is ahead and
 * the battery's health" from "the raw measured values" (F-2), so
 * the checklist (verdicts) and the numbers (detail values) no
 * longer blur into each other (F-4). The limit-mode switch lives
 * on the rules screen ONLY: home's card foot carries a guide row
 * naming where the switch lives, tapping through to rules (F-3).
 * Rules gains group headings — the stages keep their title and
 * their master switch joins them, then 通知 / 触覚 / チェック
 * リスト / 許可 — and a permission group showing the
 * WRITE_SETTINGS state with the existing request flow as its
 * entrance (F-5, F-6).
 * v0.3.19: the home screen fits without scrolling, at the user's
 * instruction ("ホーム画面はスクロール無しでコンテンツが見れる
 * ようにしたい"). The checklist compacted to fit: 36dp dense rows
 * (type sizes unchanged), a 52dp donut with a size-proportional
 * stroke, 8dp card padding; the guide row lives only in OFF mode,
 * where the limit card's absence is what it explains.
 * v0.3.20: the checklist shows only its head by default — donut,
 * percent, title and summary — and each card's rows open and close
 * independently under their own head tap, at the user's
 * instruction ("節電チェックはパーセンテージの部分だけ見せ、詳細な
 * チェックリスト部分はタッチした時に展開するようにしよう"). The
 * v0.3.19 rows-area swap in limit mode is replaced by this
 * per-card accordion. The fit mechanism is ALSO replaced: v0.3.19
 * measured the laid-out children's heights after layout and gave
 * the face the remainder (installHomeFit), but on the user's real
 * device the last row was still cut and the chip pushed off
 * screen — an EXACTLY-sized LinearLayout measures its later
 * children with AT_MOST specs bounded by the space the earlier
 * children (the face first, at its 320dp starting height) leave
 * behind, so the "fixed" sum reported what had already fit, not
 * what the content needed, and the face stayed at its maximum.
 * The face slot is now a plain layout WEIGHT: LinearLayout itself
 * hands it exactly the height the fixed content leaves, so the
 * default state (both cards closed, fold closed) fits by
 * construction at any viewport and font scale, with no
 * measurement to go wrong. The cards, the chip and the open fold
 * live in a lower area under the face: wrap-height while nothing
 * is expanded; in an expanded state (either card's rows open, or
 * the numbers fold open) the face is fixed at FACE_H_MIN and the
 * lower area takes the rest by weight, scrolling internally only
 * when the expanded content needs more room than is left — the
 * v0.3.19 fold exception, generalised. BatteryFaceView's geometry
 * still scales to the slot (its body rect is the shared
 * BatteryFaceView.bodyRectDp, which the glass plate mirrors from
 * the same function). The rules screen keeps its scroll, as does
 * onboarding.
 * v0.3.21: M3 standardisation pass, at the user's instruction
 * ("Material Design スキルで全体を見直して。Androidデフォルトであり
 * そうな画面レイアウトに。ノイズと無駄な装飾を消して"); the audit
 * is docs/M3_REVIEW_v0.3.20.md. The Simple Glass art direction
 * (v0.3.8–v0.3.20) is retired: the gradient-and-light foundation
 * (AppBackgroundDrawable) and every glass surface (GlassDrawable)
 * are deleted, the ground is the flat surface role, cards are
 * standard filled cards (surfaceContainer, Medium 12dp corners),
 * the toolbar and navigation bar use their component defaults,
 * and the decorative plate behind the face is gone. Headings lose
 * their tertiary tint (onSurface; colour is for state and actions
 * only), the numbers toggle is a standard Text Button instead of
 * the glass chip, the checklist's glyph marks and "⌄" chevron
 * become Material vector icons, checklist rows return to the 48dp
 * touch target (the accordion's internal scroll absorbs the
 * height, so the no-scroll default state is unaffected), and the
 * rules stages become rows in one card with state-colour dots.
 * The face keeps its liquid, flames, crystals, bolt and tilt —
 * only its decorative layer (aura, sparkles, embers, gloss, rim,
 * shading) is removed, inside BatteryFaceView. Dynamic Color stays
 * OFF (the v0.3.9 real-device decision): a deliberate, documented
 * departure from the M3 default. No function, judgement, item or
 * permission changes.
 * v0.3.23: design plan E ("ミニマル白"), chosen by the user from a
 * second board of generated mock-ups, with the face specified by
 * the user directly ("バッテリーをキャラにするのはいい。ただし顔
 * は目を点にし、目と口だけのシンプルな顔がいい"). The M3 base of
 * v0.3.21 stays; what changes is the art direction on top of it.
 * The battery is now a character with the simplest face — two dot
 * eyes and a mouth, drawn inside BatteryFaceView; the flames and
 * crystals that carried the state around the body are retired,
 * and the state rides on the liquid's colour and motion plus the
 * mouth's shape (smile / small open mouth / flat line). The home
 * screen follows plan E's order — big face, then the remaining
 * level as a quiet standing line, then the state and reason — on
 * a plain white ground (the light surface token is now #FFFFFF),
 * with the checklist cards quieted to the M3 outlined variant
 * (surface fill, 1dp outlineVariant hairline, whitespace doing
 * the grouping). Rules and tips keep their content, order and
 * wording and take the same quiet card and white ground, so all
 * three tabs share one tone; the dark theme keeps the identical
 * structure and hierarchy on its near-black ground. The widget's
 * still face is the same simple face. No function, judgement,
 * item or permission changes — appearance and layout only.
 * v0.3.22: two additions at the user's request. (1) Level alerts:
 * the rules 通知 group gains a threshold picker — preset Filter
 * Chips (50/40/30/20/10%) plus user-added values from a slider
 * dialog, shown as removable Input Chips — and the periodic
 * checker notifies once per chosen threshold while discharging
 * (LevelAlerts owns the fire-once / re-arm state machine; the
 * ~15-min check cadence means a notification can lag the crossing,
 * and the setting says so). The 80% and heat notifications are
 * unchanged, and all alerts share the one channel. (2) A third
 * tab, コツ: a reading-only tips screen about charging — phone-to-
 * phone power sharing (USB-C cable and wireless reverse charging,
 * model-dependent), faster charging, and gentler charging — built
 * from the same standard card/row parts as the rules stages. No
 * new permission; the home no-scroll default state is untouched.
 * v0.3.24: whole-app noise removal at the user's instruction
 * ("アプリ全体のノイズを消して"); the audit is
 * docs/NOISE_REVIEW_v0.3.23.md. Display-level cuts only — no
 * function, judgement, item or permission changes. The remaining
 * level now has exactly one home on the home screen (the standing
 * line under the face): it left the numbers fold and the charging
 * / emergency reason lines, the charging-full advice line that
 * restated the reason is gone, the onboarding app-name headline
 * (duplicated by the toolbar title) is gone, the tips intro line
 * (a restatement of its title and headings) is gone, the level
 * notification's body is sent only when it differs from the
 * title, and the remaining-time lines drop their doubled
 * （目安） — the 約 already carries it.
 * v0.4.7: two additions at the user's request (DESIGN §24).
 * (1) The savings game: the numbers fold gains a 「節電の貯金
 * （推定）」 group — the cumulative ESTIMATED savings and its yen
 * equivalent (unit price named), the level with a progress bar
 * and the distance to the next, the counting start date, and a
 * badge shelf dialog. The estimate's model and its
 * two-confirmation accrual live in SavingsMath / SavingsTracker;
 * nothing here measures, or claims to measure, real savings.
 * (2) The tips tab becomes a feed: one card per tip, the group
 * as a tag, an icon per card on its group's coloured disc. The
 * v0.3.22 texts are carried verbatim; only the presentation
 * moved. The home default state and the tab name are unchanged.
 * v0.4.8: the screen structure changes at the user's instruction
 * (DESIGN §25). The rules TAB is retired: the Navigation Bar is
 * home / tips only, and the rules screen's content — every group,
 * switch and flow, unchanged — becomes a pushed 設定 screen
 * opened from the toolbar's gear action on home. The savings
 * level moves OUT of the numbers fold to a compact strip at the
 * top of home (level + progress + distance to the next level);
 * tapping it opens a pushed ステータス screen carrying the whole
 * savings picture — total, yen, level detail, counting start and
 * the badge shelf inline (the badge dialog is retired with the
 * fold group, so the badges have exactly one home). Pushed
 * screens hide the Navigation Bar and carry a toolbar back arrow
 * home. Screen indices: 0 home, 1 settings, 2 tips, 3 status.
 * v0.4.9: noise-removal audit round 2 at the user's instruction
 * (「見守り中の表示は不要。それ以外も色々整備して」); the audit is
 * docs/NOISE_REVIEW_v0.4.8.md (88 items inventoried, noise 4.5% ->
 * 0%). Display-level cuts only — no function, judgement, item or
 * permission changes: home's standing state title line is removed
 * in every state (the face, the percent line and the checklist
 * already carry the state; the reason line and the fix action —
 * the parts that change what the user does next — stay), the
 * status heading drops its repeated （推定） (the total line keeps
 * it, next to the number), badge rows show the name only (the
 * medal disc carries the level number), and the numbers fold
 * loses the 「いまの数値」 heading over its one self-describing
 * line. BatteryJudge.title is unchanged: it remains the widget
 * label's and the spoken status's source.
 * v0.4.11: the transition review's full fix list (audit
 * docs/TRANSITION_REVIEW_2026-12-06.md, DESIGN §28). The device
 * back button now returns from the pushed screens to home and
 * steps back through onboarding (H-1/L-2); notification taps land
 * like widget taps — CLEAR_TOP, one instance, and a landing extra
 * (level alerts open ステータス) (M-1/L-4); the current screen,
 * the fold/accordion states, per-screen scroll and the pending
 * permission flow survive recreation (M-2/L-1/L-3); screen
 * switches carry one quiet M3 transition, suppressed when the OS
 * asks for reduced motion (M-3); the face's entrance plays once
 * per activity instead of on every rebuild (M-4); guides into
 * 設定 land on the switch they name (M-5); and external-settings
 * launches are guarded against double taps (L-5).
 */
class MainActivity : AppCompatActivity() {

    private lateinit var content: FrameLayout
    private val workshop by lazy { Workshop(resources) }
    private lateinit var bottomNav: NavigationBarView
    private lateinit var toolbar: MaterialToolbar
    private lateinit var keepsake: android.widget.ImageView
    private val prefs by lazy { UserRules.read(this) }
    private val alertState by lazy { getSharedPreferences("rules", MODE_PRIVATE) }

    private var snap: BatterySnapshot? = null
    private var currentScreen = 0
    private var detailsOpen = false
    /** Checklist rows expansion (v0.3.20): each card opens and
     *  closes independently under its own head tap. Both start
     *  closed; the states live only in this activity instance, so
     *  a fresh launch returns to the closed default. */
    private var normalChecklistOpen = false
    private var limitChecklistOpen = false
    private var onboardingPage = 0
    /** Set by the onboarding 「許可する」 path: the WRITE_SETTINGS grant
     *  screen opens only after the notification-permission step has
     *  resolved (audit H-2) — launching it immediately would cover the
     *  permission dialog before the user can answer it. */
    private var pendingWriteSettingsRequest = false
    /** Onboarding 「許可する」 launched the system write-settings
     *  screen. The result dialog waits until we have actually
     *  paused (left for that screen) and resumed, so the
     *  notification-permission dialog's own resume does not
     *  count as coming back. */
    private var awaitingWriteSettingsResult = false
    private var sawPauseSinceWriteLaunch = false
    /** Per-screen scroll positions (transition review L-1): kept
     *  per screen index, so leaving a screen and coming back
     *  restores the place — until v0.4.10 only a rebuild of the
     *  SAME screen kept its scroll. Saved across recreation (M-2). */
    private val scrollByScreen = mutableMapOf<Int, Int>()
    /** The screen shown before the current one (-1 = none yet):
     *  gives the transition animation its direction (M-3) and
     *  suppresses it on the very first show and on rebuilds. */
    private var lastShownScreen = -1
    /** The face's entrance (M-4) plays once per activity instance;
     *  home rebuilds hand the new face this flag so the entrance
     *  crossfade does not replay on every return home. */
    private var faceEntrancePlayed = false
    /** Which app dialog is open, for recreation restore (L-3):
     *  one of the DIALOG_* names, or null. Set when a dialog is
     *  shown, cleared when it is dismissed. */
    private var openDialog: String? = null
    /** The checklist item whose guide sheet is open (L-3). */
    private var guideDialogItem: SavingChecklist.Item? = null
    /** True only in the first onResume after a recreation that had
     *  a dialog open: the dialog is re-shown once, then this clears. */
    private var dialogRestorePending = false
    /** The custom level dialog's slider value (L-3): lives here,
     *  not in the dialog's own view, so recreation keeps it. */
    private var customLevelSliderValue = 25
    /** External-settings launch guard (L-5): the uptime of the
     *  last launch; a second launch inside the guard window is
     *  dropped. Starts one window in the past so the first launch
     *  always passes. */
    private var lastExternalLaunchMs = -EXTERNAL_LAUNCH_GUARD_MS
    private var syncingNav = false
    private val batteryListener = ::onBatterySnapshot

    /** Returns true when the profile check already refreshed the widget. */
    private fun onBatterySnapshot(latest: BatterySnapshot): Boolean {
        if (!prefs.getBoolean("onboarding_done", false)) return false
        val previous = snap
        if (previous != null && latest.hasSameDisplayStateAs(previous)) {
            // Preserve detail-only changes without rebuilding the home screen.
            snap = latest
            return false
        }
        val check = previous == null || WidgetBatteryState(previous) != WidgetBatteryState(latest)
        if (check) BatteryCheckReceiver.check(this, latest)
        if (currentScreen == 0) showScreen(0)
        else snap = latest
        return check
    }

    // M3 text appearances (type scale comes from the theme, not per-screen sizes)
    private val taHeadline = com.google.android.material.R.style.TextAppearance_Material3_HeadlineMedium
    private val taHeadlineLarge = com.google.android.material.R.style.TextAppearance_Material3_HeadlineLarge
    private val taTitleLarge = com.google.android.material.R.style.TextAppearance_Material3_TitleLarge
    private val taTitleMedium = com.google.android.material.R.style.TextAppearance_Material3_TitleMedium
    private val taTitleSmall = com.google.android.material.R.style.TextAppearance_Material3_TitleSmall
    private val taBodyLarge = com.google.android.material.R.style.TextAppearance_Material3_BodyLarge
    private val taBodyMedium = com.google.android.material.R.style.TextAppearance_Material3_BodyMedium
    private val taBodySmall = com.google.android.material.R.style.TextAppearance_Material3_BodySmall
    private val taLabelLarge = com.google.android.material.R.style.TextAppearance_Material3_LabelLarge

    // Spacing rhythm tokens (v0.3.1 design pass): one page margin, one card
    // gap, one card padding, one primary-action gap for every screen, so all
    // screens breathe at the same rhythm. See docs/DESIGN_REVIEW_v0.3.0.md.
    companion object {
        /** Landing extra for intents that open the app (transition
         *  review M-1/L-4): the screen index to show. Notification
         *  and widget intents carry it (or omit it = home), so every
         *  entrance lands the same way. */
        const val EXTRA_LANDING = "mochimori.landing"

        const val NOTIFICATION_PERMISSION_REQUEST = 42

        // Saved-state keys (transition review M-2): what recreation
        // must hand back — the current screen, the fold/accordion
        // states, per-screen scroll, the onboarding page, the
        // pending permission flow, the face's entrance and any open
        // dialog (L-3).
        const val KEY_SCREEN = "state.screen"
        const val KEY_DETAILS_OPEN = "state.detailsOpen"
        const val KEY_NORMAL_OPEN = "state.normalChecklistOpen"
        const val KEY_LIMIT_OPEN = "state.limitChecklistOpen"
        const val KEY_ONBOARDING_PAGE = "state.onboardingPage"
        const val KEY_PENDING_WRITE = "state.pendingWriteSettingsRequest"
        const val KEY_AWAITING_WRITE = "state.awaitingWriteSettingsResult"
        const val KEY_FACE_ENTERED = "state.faceEntrancePlayed"
        const val KEY_DIALOG = "state.openDialog"
        const val KEY_GUIDE_ITEM = "state.guideDialogItem"
        const val KEY_SLIDER = "state.customLevelSliderValue"
        const val KEY_SCROLL_PREFIX = "state.scroll."

        // Open-dialog names for KEY_DIALOG (L-3).
        const val DIALOG_GUIDE = "guide"
        const val DIALOG_COOLING = "cooling"
        const val DIALOG_CUSTOM_LEVEL = "customLevel"
        const val DIALOG_WRITE_PREVIEW = "writePreview"
        const val DIALOG_WRITE_RESULT = "writeResult"

        // Double-tap guard for external settings launches (L-5).
        const val EXTERNAL_LAUNCH_GUARD_MS = 800L
        const val PAGE_PAD_H = 20
        const val CARD_GAP = 12
        const val CARD_PAD_H = 16
        const val CARD_PAD_V = 12
        const val ACTION_GAP = 24

        // Home face slot height (v0.3.7: tokenised at 320; v0.3.19:
        // variable; v0.3.20: weight-driven). In the default state
        // the slot is a layout weight and takes exactly the height
        // the fixed content leaves — no token bounds that size.
        // FACE_H_MAX is the drawing's design size (the v0.3.6
        // value): BatteryFaceView.bodyRectDp caps the body there
        // and centres it in a taller slot. FACE_H_MIN is the fixed slot height of
        // an expanded state (a checklist open, or the numbers fold
        // open), where the lower area needs the room instead. The
        // face's internal geometry — body proportions, the cap
        // headroom, the bottom zone — lives in
        // BatteryFaceView.bodyRectDp and scales with the slot it
        // is given.
        const val FACE_H_MAX = 320
        const val FACE_H_MIN = 136

        // Checklist rows (v0.3.19: 36dp dense rows so two always-open
        // cards could fit; v0.3.21: back to the M3 standard 48dp
        // touch target — since v0.3.20 the rows live behind the
        // accordion head and the expanded state scrolls internally,
        // so row height no longer decides whether the default state
        // fits). The card head's donut is 52dp; checklist cards use
        // the shared CARD_PAD_V like every other card.
        const val CHECK_ROW_H = 48
        const val CHECK_DONUT = 52

        // Level-alert presets (v0.3.22): the values offered as
        // Filter Chips on the settings screen. Any other value the
        // user adds stands beside them as an Input Chip; the
        // stored selection does not distinguish the two.
        val LEVEL_ALERT_PRESETS = listOf(50, 40, 30, 20, 10)

        private val BADGE_COLOR_ATTRS = listOf(
            com.google.android.material.R.attr.colorPrimary to com.google.android.material.R.attr.colorOnPrimary,
            R.attr.colorMochiStateCool to R.attr.colorOnMochiStateCool,
            com.google.android.material.R.attr.colorSecondary to com.google.android.material.R.attr.colorOnSecondary,
            com.google.android.material.R.attr.colorTertiary to com.google.android.material.R.attr.colorOnTertiary,
            R.attr.colorMochiWarning to R.attr.colorOnMochiWarning,
            com.google.android.material.R.attr.colorError to com.google.android.material.R.attr.colorOnError,
        )
    }

    private val themeColorCache = HashMap<Int, Int>(16)
    private val monthDayFormat by lazy { java.text.SimpleDateFormat("M月d日", java.util.Locale.JAPAN) }
    private var skipInitialResumeRebuild = false

    private fun themeColor(attr: Int): Int =
        themeColorCache.getOrPut(attr) { MaterialColors.getColor(this, attr, Color.BLACK) }
    private val colorOnSurface get() = themeColor(com.google.android.material.R.attr.colorOnSurface)
    private val colorOnSurfaceVariant get() = themeColor(com.google.android.material.R.attr.colorOnSurfaceVariant)
    private val colorPrimary get() = themeColor(com.google.android.material.R.attr.colorPrimary)
    private val colorSecondary get() = themeColor(com.google.android.material.R.attr.colorSecondary)
    private val colorCool get() = themeColor(R.attr.colorMochiStateCool)
    private val colorWarning get() = themeColor(R.attr.colorMochiWarning)
    private val colorError get() = themeColor(com.google.android.material.R.attr.colorError)
    private val colorOnError get() = themeColor(com.google.android.material.R.attr.colorOnError)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Edge-to-edge (M3): content draws behind the system bars; the
        // toolbar takes the status-bar inset, the Navigation Bar handles
        // the navigation-bar inset itself.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = !night
            isAppearanceLightNavigationBars = !night
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = workshop.tabletop()
        }
        toolbar = MaterialToolbar(this).apply {
            title = "もち守り"
            setTitleTextAppearance(context, R.style.WorkshopTitle)
            setTitleTextColor(colorOnSurface)
            setBackgroundColor(themeColor(com.google.android.material.R.attr.colorSurface))
            elevation = dp(3).toFloat()
        }
        keepsake = android.widget.ImageView(this).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            visibility = View.GONE
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
        }
        toolbar.addView(keepsake, androidx.appcompat.widget.Toolbar.LayoutParams(
            dp(56), dp(54), Gravity.END or Gravity.CENTER_VERTICAL,
        ).apply { marginEnd = dp(12) })
        toolbar.inflateMenu(R.menu.toolbar)
        toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == R.id.action_settings) {
                showScreen(1)
                true
            } else {
                false
            }
        }
        toolbar.setNavigationOnClickListener { showScreen(0) }
        root.addView(toolbar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        ViewCompat.setOnApplyWindowInsetsListener(toolbar) { v, insets ->
            val top = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            v.setPadding(v.paddingLeft, top, v.paddingRight, v.paddingBottom)
            insets
        }

        content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        bottomNav = com.google.android.material.bottomnavigation.BottomNavigationView(this).apply {
            inflateMenu(R.menu.bottom_nav)
            itemIconTintList = null
            itemIconSize = dp(44)
            itemTextColor = ColorStateList.valueOf(colorOnSurface)
            background = workshop.shelf()
            elevation = dp(8).toFloat()
            labelVisibilityMode = NavigationBarView.LABEL_VISIBILITY_LABELED
            setOnItemSelectedListener { item ->
                if (syncingNav) return@setOnItemSelectedListener true
                showScreen(
                    when (item.itemId) {
                        R.id.nav_tips -> 2
                        else -> 0
                    },
                )
                true
            }
        }
        root.addView(bottomNav, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setContentView(root)

        Notifier.ensureChannel(this)
        BatteryCheckReceiver.schedule(this)

        registerBackHandler()
        // Recreation (rotation, dark-mode switch, process death)
        // hands the previous instance's place back (transition
        // review M-2): the restored state wins over the launch
        // intent, which may be the stale notification intent that
        // first opened the app.
        if (savedInstanceState != null) restoreState(savedInstanceState)
        if (!prefs.getBoolean("onboarding_done", false)) {
            bottomNav.visibility = View.GONE
            showOnboarding(onboardingPage)
        } else {
            if (savedInstanceState == null) {
                val landing = intent?.getIntExtra(EXTRA_LANDING, -1) ?: -1
                if (landing in 0..3) currentScreen = landing
            }
            showScreen(currentScreen)
            skipInitialResumeRebuild = true
        }
    }

    /**
     * A new intent for the running instance (transition review
     * M-1): with launchMode singleTop + CLEAR_TOP, notification
     * and widget taps reuse this instance instead of stacking a
     * second one, and the landing extra decides the screen —
     * level alerts open ステータス (L-4), everything else home.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (!prefs.getBoolean("onboarding_done", false)) return
        val landing = intent.getIntExtra(EXTRA_LANDING, 0)
        showScreen(if (landing in 0..3) landing else 0)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // The outgoing screen's scroll joins the per-screen record
        // before the system tears the views down (L-1).
        (content.getChildAt(0) as? ScrollView)?.let {
            scrollByScreen[currentScreen] = it.scrollY
        }
        outState.putInt(KEY_SCREEN, currentScreen)
        outState.putBoolean(KEY_DETAILS_OPEN, detailsOpen)
        outState.putBoolean(KEY_NORMAL_OPEN, normalChecklistOpen)
        outState.putBoolean(KEY_LIMIT_OPEN, limitChecklistOpen)
        outState.putInt(KEY_ONBOARDING_PAGE, onboardingPage)
        outState.putBoolean(KEY_PENDING_WRITE, pendingWriteSettingsRequest)
        outState.putBoolean(KEY_AWAITING_WRITE, awaitingWriteSettingsResult)
        outState.putBoolean(KEY_FACE_ENTERED, faceEntrancePlayed)
        outState.putString(KEY_DIALOG, openDialog)
        outState.putInt(KEY_GUIDE_ITEM, guideDialogItem?.ordinal ?: -1)
        outState.putInt(KEY_SLIDER, customLevelSliderValue)
        for (screen in 0..3) {
            outState.putInt(KEY_SCROLL_PREFIX + screen, scrollByScreen[screen] ?: 0)
        }
    }

    /** The restore half of onSaveInstanceState (M-2). */
    private fun restoreState(state: Bundle) {
        currentScreen = state.getInt(KEY_SCREEN, 0)
        detailsOpen = state.getBoolean(KEY_DETAILS_OPEN, false)
        normalChecklistOpen = state.getBoolean(KEY_NORMAL_OPEN, false)
        limitChecklistOpen = state.getBoolean(KEY_LIMIT_OPEN, false)
        onboardingPage = state.getInt(KEY_ONBOARDING_PAGE, 0)
        pendingWriteSettingsRequest = state.getBoolean(KEY_PENDING_WRITE, false)
        awaitingWriteSettingsResult = state.getBoolean(KEY_AWAITING_WRITE, false)
        // Restored while we were away on the system screen (or
        // killed there): the next resume is the return.
        if (awaitingWriteSettingsResult) sawPauseSinceWriteLaunch = true
        faceEntrancePlayed = state.getBoolean(KEY_FACE_ENTERED, false)
        customLevelSliderValue = state.getInt(KEY_SLIDER, 25)
        openDialog = state.getString(KEY_DIALOG)
        val itemOrdinal = state.getInt(KEY_GUIDE_ITEM, -1)
        guideDialogItem = SavingChecklist.Item.values().getOrNull(itemOrdinal)
        dialogRestorePending = openDialog != null
        for (screen in 0..3) {
            val y = state.getInt(KEY_SCROLL_PREFIX + screen, 0)
            if (y > 0) scrollByScreen[screen] = y
        }
    }

    /**
     * The device back button (transition review H-1): the pushed
     * screens return home, onboarding steps back a page (L-2), and
     * on the tab screens the press falls through to the system
     * (finish), as before. Until v0.4.10 there was no handler at
     * all, so back on 設定／ステータス closed the app.
     */
    private fun registerBackHandler() {
        val callback = object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    !prefs.getBoolean("onboarding_done", false) && onboardingPage > 0 ->
                        showOnboarding(onboardingPage - 1)
                    currentScreen == 1 || currentScreen == 3 -> showScreen(0)
                    else -> {
                        // Nothing in-app to go back to: hand the
                        // press to the system's default (finish).
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                        isEnabled = true
                    }
                }
            }
        }
        onBackPressedDispatcher.addCallback(this, callback)
    }

    /** Re-show the dialog that was open across a recreation (L-3),
     *  once, from onResume — after the screen under it is rebuilt. */
    private fun reshowRestoredDialog() {
        when (openDialog) {
            DIALOG_COOLING -> showCoolingDialog()
            DIALOG_CUSTOM_LEVEL -> showCustomLevelDialog { value ->
                // The original dialog's callback updated the chips
                // in place; after a recreation the screen is rebuilt
                // anyway, so storing the value and rebuilding the
                // settings screen reaches the same end state.
                setLevelAlertValue(value, true)
                showScreen(1)
            }
            DIALOG_WRITE_PREVIEW -> showWriteSettingsPreview()
            DIALOG_WRITE_RESULT -> showWriteSettingsResult()
            DIALOG_GUIDE -> guideDialogItem?.let { item ->
                val s = snap
                if (s != null) {
                    val input = readChecklistInput(s)
                    val entry = (
                        SavingChecklist.evaluateNormal(input) +
                            SavingChecklist.evaluateLimit(input)
                        ).firstOrNull { it.item == item }
                    if (entry != null) showChecklistGuide(entry)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (prefs.getBoolean("onboarding_done", false)) {
            val statusBefore = ProfileManager.status(this)
            val latest = BatterySnapshot.read(this)
            BatteryCheckReceiver.check(this, latest)
            val skipRebuild = skipInitialResumeRebuild &&
                snap != null &&
                latest.hasSameDisplayStateAs(snap!!) &&
                ProfileManager.status(this) == statusBefore
            skipInitialResumeRebuild = false
            if (skipRebuild) {
                snap = latest
            } else {
                showScreen(currentScreen)
            }
        } else {
            skipInitialResumeRebuild = false
        }
        if (dialogRestorePending) {
            dialogRestorePending = false
            reshowRestoredDialog()
        }
        if (awaitingWriteSettingsResult && sawPauseSinceWriteLaunch) {
            awaitingWriteSettingsResult = false
            sawPauseSinceWriteLaunch = false
            // A restored result dialog is already on screen.
            if (openDialog != DIALOG_WRITE_RESULT) showWriteSettingsResult()
        }
        (application as MochiApp).resumeBatteryUpdates(batteryListener)
    }

    override fun onPause() {
        (application as MochiApp).pauseBatteryUpdates(batteryListener)
        if (awaitingWriteSettingsResult) sawPauseSinceWriteLaunch = true
        super.onPause()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun refresh() {
        snap = BatterySnapshot.read(this)
        // App opens are also sampling moments for the remaining-time
        // history (v0.3.13); BatteryHistory itself drops records that
        // add no information, so frequent refreshes stay cheap.
        snap?.let { BatteryHistory.record(this, it) }
    }

    private fun judge(s: BatterySnapshot, brightnessAuto: Boolean?): BatteryJudge.Result =
        BatteryJudge.judge(
            BatteryJudge.Input(
                levelPercent = s.levelPercent,
                tempC = if (s.tempKnown) s.tempC else 0f,
                brightness = s.brightness,
                autoSavingEnabled = prefs.getBoolean("auto_saving", true),
                saverThresholdPercent = ProfileManager.THRESHOLD_PERCENT,
                charging = s.charging,
                profileStatus = ProfileManager.status(this),
                canWriteSettings = s.canWriteSettings,
                levelKnown = s.levelKnown,
                brightnessAuto = brightnessAuto == true,
            ),
        )

    // Keep the scenery edge to edge, but bound the line length on wide displays.
    private val pageInset: Int get() {
        val width = resources.configuration.screenWidthDp
        return dp(if (width < 360) 12 else maxOf(PAGE_PAD_H, (width - 560) / 2))
    }

    private val stackLabels: Boolean get() = resources.configuration.run {
        fontScale >= 1.4f || screenWidthDp < 360
    }

    private fun leadingLabelParams() = if (stackLabels) {
        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    } else LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

    private fun setContent(view: View) {
        content.removeAllViews()
        content.addView(view)
    }

    /**
     * Show one screen. [landingTag], when given, names a view on
     * the new screen to bring into view (transition review M-5:
     * guides into 設定 land on the switch they name, not at the
     * top of the screen).
     *
     * Scroll: the outgoing screen's position joins the per-screen
     * record (L-1), and the incoming screen returns to its own
     * recorded position — a same-screen rebuild lands where it
     * was, as before, and focus / accessibility focus are carried
     * over on that path only.
     */
    private fun showScreen(index: Int, landingTag: String? = null) {
        val outgoing = content.getChildAt(0) as? ScrollView
        if (outgoing != null) scrollByScreen[currentScreen] = outgoing.scrollY
        val sameScreen = index == currentScreen
        val previousScroll = outgoing.takeIf { sameScreen }
        val scrollY = previousScroll?.scrollY ?: 0
        val focusTag = previousScroll?.findFocus()?.tag
        val accessibilityTag = if (getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true) {
            previousScroll?.accessibilityFocusTag()
        } else null
        val previousScreen = lastShownScreen
        currentScreen = index
        toolbar.background = if (index == 0) workshop.sky() else workshop.horizon()
        val decorate = index != 0 && resources.configuration.fontScale <= 1.4f &&
            resources.configuration.screenWidthDp >= 320
        keepsake.visibility = if (decorate) View.VISIBLE else View.GONE
        if (decorate) keepsake.setImageResource(when (index) {
            1 -> R.drawable.cottage
            3 -> R.drawable.dio_penguin
            else -> R.drawable.bulb
        })
        // Chrome per screen kind (v0.4.8): the two TAB screens
        // (0 home / 2 tips) keep the Navigation Bar and the plain
        // app title; the two PUSHED screens (1 設定 / 3 ステータス)
        // hide the bar, take their own title and carry the back
        // arrow home. The gear action is home's doorway into 設定,
        // so it exists on home only.
        val pushed = index == 1 || index == 3
        bottomNav.visibility = if (pushed) View.GONE else View.VISIBLE
        toolbar.title = when (index) {
            1 -> "設定"
            3 -> "ステータス"
            else -> "もち守り"
        }
        toolbar.navigationIcon = if (pushed) {
            ContextCompat.getDrawable(this, R.drawable.ic_arrow_back)
        } else {
            null
        }
        toolbar.navigationContentDescription = if (pushed) "戻る" else null
        toolbar.menu.findItem(R.id.action_settings)?.isVisible = index == 0
        if (!pushed) {
            // Keep the Navigation Bar selection in sync without re-entering the listener.
            val targetId = if (index == 2) R.id.nav_tips else R.id.nav_home
            if (bottomNav.selectedItemId != targetId) {
                syncingNav = true
                bottomNav.selectedItemId = targetId
                syncingNav = false
            }
        }
        val screen = when (index) {
            1 -> buildSettings()
            2 -> buildTips()
            3 -> buildStatus()
            else -> buildHome()
        }
        setContent(screen)
        if (screen is ScrollView) {
            // A landing request outranks the recorded scroll.
            val targetScroll = when {
                landingTag != null -> null
                sameScreen -> scrollY
                else -> scrollByScreen[index] ?: 0
            }
            screen.doOnLayout {
                if (previousScroll != null && focusTag != null) {
                    screen.findViewWithTag<View>(focusTag)?.requestFocus()
                }
                if (targetScroll != null && targetScroll > 0) {
                    screen.scrollTo(0, targetScroll)
                }
                if (previousScroll != null && accessibilityTag != null) {
                    screen.findViewWithTag<View>(accessibilityTag)
                        ?.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
                }
                if (landingTag != null) bringTagIntoView(screen, landingTag)
            }
        }
        animateScreenTransition(screen, previousScreen, index)
        lastShownScreen = index
    }

    /** Scroll the settings screen so [tag]'s view is visible (M-5). */
    private fun bringTagIntoView(root: View, tag: String) {
        val target = root.findViewWithTag<View>(tag) ?: return
        target.requestRectangleOnScreen(
            android.graphics.Rect(0, 0, target.width, target.height), false,
        )
    }

    /**
     * The one screen-transition motion (transition review M-3):
     * a 200ms fade, with a slight 16dp slide whose direction says
     * push (in from the right) or return (in from the left); tab
     * switches fade in place. Until v0.4.10 every switch was an
     * instant cut. When the OS asks for reduced motion — the same
     * ANIMATOR_DURATION_SCALE read the face uses — the switch
     * stays instant. The first show and same-screen rebuilds do
     * not animate.
     */
    private fun animateScreenTransition(view: View, from: Int, to: Int) {
        if (from < 0 || from == to || motionReduced()) return
        val pushedFrom = from == 1 || from == 3
        val pushedTo = to == 1 || to == 3
        view.alpha = 0f
        view.translationX = when {
            pushedTo && !pushedFrom -> dp(16).toFloat()
            pushedFrom && !pushedTo -> -dp(16).toFloat()
            else -> 0f
        }
        view.animate().alpha(1f).translationX(0f)
            .setDuration(200L)
            .setInterpolator(android.view.animation.DecelerateInterpolator())
            .start()
    }

    /** True when the user asked the OS to reduce motion — the
     *  same ANIMATOR_DURATION_SCALE read the face makes. */
    private fun motionReduced(): Boolean = try {
        Settings.Global.getFloat(
            contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f,
        ) == 0f
    } catch (e: Exception) {
        false
    }

    /**
     * Double-tap guard for launches into the system's settings
     * (transition review L-5): the first launch claims the window,
     * a repeat inside it is dropped. The in-app destinations are
     * idempotent rebuilds and need no guard; only the external
     * startActivity calls share this gate.
     */
    private fun claimExternalLaunch(): Boolean {
        val now = SystemClock.uptimeMillis()
        if (now - lastExternalLaunchMs < EXTERNAL_LAUNCH_GUARD_MS) return false
        lastExternalLaunchMs = now
        return true
    }

    private fun View.accessibilityFocusTag(): Any? {
        tag?.let { if (createAccessibilityNodeInfo().isAccessibilityFocused) return it }
        return (this as? ViewGroup)?.children?.firstNotNullOfOrNull { it.accessibilityFocusTag() }
    }

    private fun workshopDialog() = MaterialAlertDialogBuilder(this)
        .setBackground(ContextCompat.getDrawable(this, R.drawable.widget_background))
        .setIcon(R.drawable.bulb)

    // ---------- Shared M3 components ----------
    private fun label(
        text: String,
        appearance: Int,
        colorAttr: Int? = null,
        literalColor: Int? = null,
        center: Boolean = true,
    ): TextView = TextView(this).apply {
        this.text = text
        setTextAppearance(appearance)
        when {
            literalColor != null -> setTextColor(literalColor)
            colorAttr != null -> setTextColor(themeColor(colorAttr))
        }
        gravity = if (center) Gravity.CENTER else Gravity.START
        setPadding(0, dp(4), 0, dp(4)) // spacing scale (4/8/12/16/24/32) — was off-scale 3dp
    }

    /** M3 Filled Button with explicit role colours (state actions). */
    private fun filledButton(text: String, bgAttr: Int, fgAttr: Int, action: () -> Unit): MaterialButton {
        val b = MaterialButton(this).apply {
            this.text = text
            isAllCaps = false
            backgroundTintList = ColorStateList.valueOf(themeColor(bgAttr))
            setTextColor(themeColor(fgAttr))
            setPadding(dp(24), dp(10), dp(24), dp(10)) // spacing scale + M3 default (was off-scale 28dp)
            setOnClickListener { action() }
        }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(ACTION_GAP)
        b.layoutParams = lp
        return b
    }

    /** M3 Filled Button in the theme's primary role (structural actions). */
    private fun primaryButton(text: String, action: () -> Unit): MaterialButton {
        val b = MaterialButton(this).apply {
            this.text = text
            backgroundTintList = null
            setBackgroundResource(R.drawable.teal_button)
            setTextColor(android.graphics.Color.WHITE)
            minimumWidth = dp(228)
            minimumHeight = dp(54)
            isAllCaps = false
            setPadding(dp(24), dp(10), dp(24), dp(10)) // spacing scale + M3 default (was off-scale 28dp)
            setOnClickListener { action() }
        }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(ACTION_GAP)
        b.layoutParams = lp
        return b
    }

    /**
     * M3 Text Button — the component's own text-button style, with
     * no hand-set tint or label colour (v0.3.21 standardisation:
     * until v0.3.20 this factory forced a transparent tint and a
     * secondary label, a workaround for text sitting on the glass
     * foundation's light; on the flat surface ground the theme
     * default — primary label on a transparent container — is the
     * standard and passes contrast in both schemes). The 48dp
     * minimum height keeps the M3 touch target.
     */
    private fun textButton(text: String, action: () -> Unit): MaterialButton {
        val b = MaterialButton(
            android.view.ContextThemeWrapper(
                this,
                com.google.android.material.R.style.ThemeOverlay_Material3_Button_TextButton,
            ),
            null,
            com.google.android.material.R.attr.materialButtonStyle,
        ).apply {
            this.text = text
            isAllCaps = false
            minimumHeight = dp(48) // M3 minimum touch target
            setOnClickListener { action() }
        }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.topMargin = dp(8)
        b.layoutParams = lp
        return b
    }

    /**
     * Small group heading inside the home numbers fold (v0.3.18,
     * audit F-2): TitleSmall, centred like everything else in the
     * home column. The fold's lines stay BodySmall; the heading is
     * what tells the reader which of the fold's two kinds of
     * information a line belongs to. Its colour is onSurface since
     * v0.3.21 (headings carried the tertiary tint until the M3
     * standardisation; colour is now reserved for state and
     * actions).
     */
    private fun foldHeading(text: String): TextView {
        val tv = label(text, taTitleSmall, literalColor = colorOnSurface)
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        lp.topMargin = dp(12)
        tv.layoutParams = lp
        return tv
    }

    /**
     * Card used only where a contained group is meaningful. Since
     * v0.3.23 (design plan E, minimal white) the card is the quiet
     * M3 outlined variant: the fill is the surface itself — the
     * same white as the ground in the light theme, the same
     * near-black in the dark — and the group is held together by a
     * 1dp outlineVariant hairline and the padding inside, not by a
     * tonal fill. The Medium shape token (12dp) and no elevation
     * are unchanged. (v0.3.21–v0.3.22 used the filled variant with
     * the surfaceContainer role; until v0.3.20 this factory dressed
     * the card in Simple Glass.)
     */
    private fun card(): MaterialCardView = MaterialCardView(this).apply {
        setCardBackgroundColor(
            ColorStateList.valueOf(
                themeColor(com.google.android.material.R.attr.colorSurface),
            ),
        )
        strokeColor = themeColor(com.google.android.material.R.attr.colorOutlineVariant)
        strokeWidth = dp(1)
        radius = dp(20).toFloat()
        cardElevation = dp(3).toFloat()
        useCompatPadding = false
    }

    private fun cardColumn(card: MaterialCardView, padH: Int = CARD_PAD_H, padV: Int = CARD_PAD_V): LinearLayout {
        val inner = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(padH), dp(padV), dp(padH), dp(padV))
        }
        inner.setBackgroundResource(R.drawable.widget_background)
        card.addView(inner, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return inner
    }

    private fun panel(parent: LinearLayout): LinearLayout {
        val plate = card()
        withTopMargin(plate, CARD_GAP)
        parent.addView(plate)
        return cardColumn(plate)
    }

    private fun withTopMargin(view: View, marginDp: Int, matchWidth: Boolean = true) {
        val lp = LinearLayout.LayoutParams(
            if (matchWidth) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        lp.topMargin = dp(marginDp)
        view.layoutParams = lp
    }

    // ---------- Onboarding (R6; M3 button hierarchy) ----------
    private fun showOnboarding(page: Int) {
        onboardingPage = page
        // Onboarding predates the tab chrome: no gear, no back
        // arrow, the plain app title (the bottom bar is hidden by
        // the caller / finish path).
        toolbar.menu.findItem(R.id.action_settings)?.isVisible = false
        toolbar.navigationIcon = null
        toolbar.title = "もち守り"
        keepsake.visibility = View.GONE
        toolbar.background = workshop.sky()
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(pageInset, dp(24), pageInset, dp(24))
        }
        // Same full-height distribution as home (v0.3.7 design pass): a
        // single short cluster should spread over the viewport between
        // weighted spacers, not huddle at the top with a dead lower half.
        // When the content outgrows the viewport the spacers collapse and
        // it scrolls — the same behaviour as the home column.
        col.addView(View(this), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val battery = BatterySnapshot.read(this)
        val model = BatteryFaceView(this).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            levelPercent = battery.levelPercent
            unknownState = !battery.levelKnown
            charging = battery.charging
            entranceAlreadyPlayed = true
        }
        col.addView(model, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(180)))
        col.background = workshop.tabletop(model)
        val note = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = ContextCompat.getDrawable(context, R.drawable.widget_background)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        col.addView(note, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(10) })
        when (page) {
            0 -> {
                // v0.3.24 (noise audit): no app-name headline here —
                // the toolbar title directly above already says
                // もち守り on this very screen.
                // The promise is the one message of this page, so it
                // takes the Headline role. Section names stay Title,
                // and the sentences under them stay Body — and they
                // wrap on their own (no hard line breaks, which
                // orphaned a single character at large font scale).
                note.addView(onboardingText("何もしなくても、電池が持つ。", taHeadline))
                note.addView(onboardingText("自動でできること", taTitleMedium))
                note.addView(onboardingText("残量が減ったら、明るさと消灯時間を自動で下げます", taBodyLarge))
                note.addView(onboardingText("充電80%と発熱は、通知で知らせます", taBodyLarge))
                col.addView(progressDots(0))
                col.addView(primaryButton("次へ") { showOnboarding(1) })
            }
            1 -> {
                note.addView(onboardingText("できることと、できないこと", taTitleLarge))
                note.addView(onboardingText("1タップでできること", taTitleMedium))
                note.addView(onboardingText(
                    "省電力モードは、ボタンを押すとスマホの設定画面が開きます",
                    taBodyLarge,
                ))
                note.addView(onboardingText("できないこと", taTitleMedium))
                note.addView(onboardingText("他のアプリを止めることはできません", taBodyLarge))
                note.addView(onboardingText("Wi-Fiを勝手に切ることもできません", taBodyLarge))
                col.addView(progressDots(1))
                col.addView(primaryButton("次へ") { showOnboarding(2) })
            }
            else -> {
                note.addView(onboardingText("許可のお願い", taTitleLarge))
                note.addView(onboardingText(
                    "明るさと消灯時間を自動で下げるには、設定の許可が要ります。",
                    taBodyLarge,
                ))
                note.addView(onboardingText(
                    "許可しなくても、見るだけなら使えます。",
                    taBodySmall,
                    colorOnSurfaceVariant,
                ))
                col.addView(progressDots(2))
                col.addView(primaryButton("許可する") {
                    // The system screen is a step away from this
                    // app. Say what will open, and how to come
                    // back, before leaving. 「あとで」 stays on
                    // this page and skips the permission.
                    showWriteSettingsPreview()
                })
                col.addView(textButton("あとで") { finishOnboarding() })
            }
        }
        col.addView(View(this), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContent(
            ScrollView(this).apply {
                isFillViewport = true
                addView(col, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            },
        )
    }

    /**
     * Progress as a figure, not words: 3 dots, current page filled
     * (R-10). The current position is carried by shape AND colour
     * (the primary role since v0.3.21; it was the tertiary role
     * until the M3 standardisation took colour off structure);
     * the spoken step count stays in the contentDescription.
     */
    private fun progressDots(page: Int): TextView {
        val text = (0..2).joinToString(" ") { if (it == page) "●" else "○" }
        val span = android.text.SpannableString(text)
        val start = page * 2 // each dot + one separating space
        span.setSpan(
            android.text.style.ForegroundColorSpan(colorPrimary),
            start, start + 1,
            android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
        return label("", taBodySmall, literalColor = colorOnSurfaceVariant).apply {
            this.text = span
            contentDescription = "ステップ ${page + 1} / 3"
        }
    }

    private fun finishOnboarding(askNotifications: Boolean = true) {
        prefs.edit().putBoolean("onboarding_done", true).apply()
        BatteryCheckReceiver.check(this)
        val dialogLaunched = askNotifications && requestNotificationPermission()
        bottomNav.visibility = View.VISIBLE
        // Auto-saving starts ON, so the ~15-min interval note is due now (R-8).
        if (prefs.getBoolean("auto_saving", true)) showIntervalNoteOnce()
        showScreen(0)
        // 「許可する」 path (audit H-2): when no permission dialog was
        // launched (already granted, or pre-Android 13), the
        // write-settings screen can open right away; otherwise it
        // follows from onRequestPermissionsResult so the two system
        // surfaces never cover each other.
        if (pendingWriteSettingsRequest && !dialogLaunched) {
            pendingWriteSettingsRequest = false
            requestWriteSettings(trackReturn = true)
        }
    }

    // TextView supports Layout's balanced strategy from API 23. Lint only
    // recognizes the equivalent LineBreaker alias introduced in API 29.
    @android.annotation.SuppressLint("WrongConstant")
    private fun TextView.balanceLines() {
        breakStrategy = Layout.BREAK_STRATEGY_BALANCED
    }

    /**
     * Onboarding copy: full width of the padded column so the
     * sentence wraps with the font scale, instead of a fixed
     * newline that leaves a one-character line.
     */
    private fun onboardingText(text: String, appearance: Int, color: Int = colorOnSurface): TextView {
        val tv = label(text, appearance, literalColor = color)
        if (appearance == taTitleMedium) {
            tv.setTextColor(colorPrimary)
            tv.setTypeface(tv.typeface, Typeface.BOLD)
        }
        // Balance the lines so a large headline does not leave
        // one or two characters alone on the last line.
        tv.balanceLines()
        tv.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        return tv
    }

    /**
     * Shown in the app, before Android's 「システム設定の変更」
     * screen. Two plain sentences: which screen opens, which
     * switch to turn on, and that the back button returns here.
     * 「やめる」 stays on the permission page.
     */
    private fun showWriteSettingsPreview() {
        openDialog = DIALOG_WRITE_PREVIEW
        workshopDialog()
            .setTitle("設定画面が開きます")
            .setMessage(
                "「システム設定の変更」が開きます。\n" +
                    "「もち守り」のスイッチをオンにして、戻るボタンでこのアプリに戻ってきてください。",
            )
            .setPositiveButton("設定を開く") { _, _ ->
                openDialog = null
                // Audit H-2: ask for notifications first; the
                // write-settings screen follows once that step
                // resolves, so the two system surfaces never cover
                // each other.
                pendingWriteSettingsRequest = true
                finishOnboarding(askNotifications = true)
            }
            .setNegativeButton("やめる") { _, _ ->
                openDialog = null
            }
            .setOnDismissListener {
                if (openDialog == DIALOG_WRITE_PREVIEW) openDialog = null
            }
            .show()
    }

    /** After the user comes back from the system screen. */
    private fun showWriteSettingsResult() {
        val granted = Settings.System.canWrite(this)
        openDialog = DIALOG_WRITE_RESULT
        val title: String
        val message: String
        if (granted) {
            title = "許可できました"
            message = "残量が減ると、明るさと消灯時間を自動で下げます。"
        } else {
            title = "まだオンになっていません"
            message = "見るだけなら、このままで使えます。\n設定から、もう一度たのめます。"
        }
        workshopDialog()
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("わかった", null)
            .setOnDismissListener {
                if (openDialog == DIALOG_WRITE_RESULT) openDialog = null
            }
            .show()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == NOTIFICATION_PERMISSION_REQUEST && pendingWriteSettingsRequest) {
            pendingWriteSettingsRequest = false
            requestWriteSettings(trackReturn = true)
        }
    }

    /**
     * The ~15-minute check interval is no longer a permanent line on the
     * settings screen (audit R-8): it is told once, at the moment it becomes
     * relevant — when auto-saving is (first) ON — and never repeated.
     */
    private fun showIntervalNoteOnce() {
        if (!prefs.getBoolean("note_interval_shown", false)) {
            prefs.edit().putBoolean("note_interval_shown", true).apply()
            Toast.makeText(this, "バックグラウンドの確認は約15分間隔です。端末の状態で遅れることがあります", Toast.LENGTH_LONG).show()
        }
    }

    /** Returns true when a system permission dialog was launched. */
    private fun requestNotificationPermission(): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                NOTIFICATION_PERMISSION_REQUEST,
            )
            return true
        }
        return false
    }

    private fun requestWriteSettings(trackReturn: Boolean = false) {
        if (!claimExternalLaunch()) return
        if (trackReturn) {
            awaitingWriteSettingsResult = true
            sawPauseSinceWriteLaunch = false
        }
        val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName"))
        startActivity(intent)
    }

    private fun openNotificationSettings() {
        if (!claimExternalLaunch()) return
        val manager = getSystemService(android.app.NotificationManager::class.java)
        val channelDisabled = manager?.areNotificationsEnabled() == true &&
            manager.getNotificationChannel(Notifier.CHANNEL_ID)?.importance ==
            android.app.NotificationManager.IMPORTANCE_NONE
        val target = if (channelDisabled) {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_CHANNEL_ID, Notifier.CHANNEL_ID)
        } else {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        }
        startActivity(target.putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
    }

    // ---------- Home (R3, R7, R8, R10) ----------
    private fun buildHome(): View {
        refresh()
        val s = snap!!
        // Read checklist inputs once and share brightnessAuto with BatteryJudge
        // to avoid a redundant Settings.System Binder IPC.
        val checklistInput = readChecklistInput(s)
        val result = judge(s, checklistInput.brightnessAuto)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(pageInset, dp(10), pageInset, dp(10))
        }
        val limitMode = prefs.getBoolean("limit_mode", false)
        val expanded = detailsOpen || normalChecklistOpen || (limitMode && limitChecklistOpen)
        val urgent = result.state == BatteryJudge.State.EMERGENCY
        val normalEntries = SavingChecklist.evaluateNormal(checklistInput)
        val faceHeatScene = HeatScene.of(
            normalEntries,
            charging = result.state == BatteryJudge.State.CHARGING,
        )
        val face = BatteryFaceView(this).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            saving = result.saving
            charging = result.state == BatteryJudge.State.CHARGING
            unknownState = result.state == BatteryJudge.State.UNKNOWN
            levelPercent = if (s.levelKnown) s.levelPercent else 0
            // Motion-synced haptics (v0.3.5): on unless the user turned the
            // rule switch off. The face only exists on this screen, so the
            // pulses live and die with the home tab.
            hapticsEnabled = prefs.getBoolean("haptics", true)
            // Burning → cooling expression (v0.3.27): flames, the
            // liquid's heat colour, the mouth and the cooling
            // objects all follow the checklist scene.
            heatScene = faceHeatScene
            // Entrance (transition review M-4): a rebuilt face
            // inherits whether the entrance already played in this
            // activity, so returning home does not replay it.
            entranceAlreadyPlayed = faceEntrancePlayed
        }
        faceEntrancePlayed = true
        // The level strip (v0.4.8): the savings level's standing
        // home is now the TOP of this screen — one compact tappable
        // band (level + name, a slim progress bar, the distance to
        // the next level) that opens the ステータス screen, where
        // the whole savings picture and the badge shelf live. It
        // costs one fixed band of height; the face slot below is
        // weight-driven in the default state, so the no-scroll fit
        // holds by the same construction as before. The numbers
        // fold no longer carries any of this (see buildStatus).
        if (!urgent) col.background = workshop.tabletop(face)
        col.addView(levelStrip())
        val faceParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(when {
                expanded -> FACE_H_MIN
                urgent || s.isHot -> 88
                stackLabels -> 104
                else -> FACE_H_MIN
            }), if (expanded || urgent) 0f else 1f,
        )
        if (!urgent) col.addView(face, faceParams)

        val percentLabel = label(
            if (s.levelKnown) "残量 ${s.levelPercent}%" else "残量を確認中",
            taHeadlineLarge, literalColor = colorOnSurfaceVariant,
        )
        percentLabel.setTypeface(percentLabel.typeface, Typeface.BOLD)
        percentLabel.setTextColor(colorOnSurface)
        percentLabel.textSize = if (stackLabels) 30f else 38f
        percentLabel.contentDescription = if (s.levelKnown) {
            "残量 ${s.levelPercent}パーセント、${result.title}"
        } else "残量を確認中"
        percentLabel.tag = "home:percent"
        col.addView(percentLabel)
        // v0.4.9 (noise audit round 2, docs/NOISE_REVIEW_v0.4.8.md
        // W2): the standing state TITLE line is gone — in every
        // state it restated what the face (liquid colour, mouth,
        // flames, bolt), the percent line and the checklist already
        // carry, and the user named its quietest form directly
        // (「見守り中の表示は不要」). What remains is exactly the
        // part that changes what the user does next: the reason
        // line below (when the state carries one) and the state's
        // fix action. BatteryJudge.title itself is unchanged — it
        // is still the widget label's and the spoken status's
        // source (DESIGN §9).
        if (result.reason.isNotEmpty()) {
            val reason = if (result.state == BatteryJudge.State.UNKNOWN) {
                "水位は電池の残量を表します"
            } else result.reason
            col.addView(label(reason, taBodyLarge, literalColor = colorOnSurface))
        }
        if (s.isHot && result.fixKind != BatteryJudge.FixKind.HEAT) {
            col.addView(label("電池が熱い（${"%.1f".format(s.tempC)}℃）", taBodyLarge, literalColor = colorOnSurface))
        }

        // Action area: exactly what the state needs, nothing more.
        when (result.fixKind) {
            BatteryJudge.FixKind.EMERGENCY_SAVER -> {
                col.addView(
                    filledButton(
                        "省電力設定を開く",
                        com.google.android.material.R.attr.colorError,
                        com.google.android.material.R.attr.colorOnError,
                    ) { openBatterySaverSettings() }.apply { tag = "home:saver-settings" },
                )
            }
            BatteryJudge.FixKind.BRIGHTNESS -> {
                col.addView(filledButton("1タップで直す", R.attr.colorMochiWarning, R.attr.colorOnMochiWarning) { fixBrightness() })
            }
            BatteryJudge.FixKind.HEAT -> {
                // The app cannot fix heat; say so, and how to cool it (R5).
                // Body text uses onSurface, not the warning colour: warning
                // #E65100 on the light surface is only ~3.6:1, below the 4.5:1
                // body-text guide (audit M-1). Warning stays on headings/bars.
                col.addView(label("アプリでは直せません。ケースを外し、涼しい場所で休ませると冷めます", taBodyMedium, literalColor = colorOnSurface))
            }
            BatteryJudge.FixKind.AUTO_OFF -> {
                col.addView(
                    filledButton("自動節電をONにする", R.attr.colorMochiWarning, R.attr.colorOnMochiWarning) {
                        prefs.edit().putBoolean("auto_saving", true).apply()
                        Toast.makeText(this, "自動節電をONにしました", Toast.LENGTH_SHORT).show()
                        BatteryCheckReceiver.check(this)
                        showScreen(0)
                    },
                )
            }
            BatteryJudge.FixKind.NEED_PERMISSION -> {
                col.addView(filledButton("許可して節電する", R.attr.colorMochiWarning, R.attr.colorOnMochiWarning) { requestWriteSettings() })
            }
            BatteryJudge.FixKind.APPLY_NOW -> {
                col.addView(
                    filledButton("今すぐ節電する", R.attr.colorMochiWarning, R.attr.colorOnMochiWarning) {
                        val applied = ProfileManager.apply(this)
                        Toast.makeText(
                            this,
                            if (applied) "自動節電の設定を確認しました" else "画面設定を適用できませんでした",
                            Toast.LENGTH_SHORT,
                        ).show()
                        WidgetUpdater.updateAll(this)
                        showScreen(0)
                    },
                )
            }
            BatteryJudge.FixKind.RESTORE -> col.addView(restoreAction())
            else -> Unit
        }
        if (urgent) col.addView(face, faceParams)
        if (result.fixKind != BatteryJudge.FixKind.RESTORE &&
            ProfileManager.status(this) == ProfileManager.Status.RESTORE_PENDING
        ) col.addView(restoreAction())

        val lowerCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        // v0.3.20: each card is an accordion — the head (donut +
        // percent + title + summary) is all the default state
        // shows, and the rows live under the head's own tap, each
        // card opening and closing independently. This replaces
        // v0.3.19's limit-mode rows-area swap, which existed only
        // to fit two always-open lists; with the rows folded away
        // by default there is room for the face at its full size
        // again, and no card has to yield its rows to the other.
        // The guide row also lives only in OFF mode: while the
        // limit card is on screen, a row naming where its switch
        // lives would repeat what the screen already shows
        // (minimal-information rule: don't say the same thing
        // twice).
        // checklistInput / normalEntries were assembled above,
        // before the face (v0.3.27) — the cards reuse them as-is.
        val checklist = checklistCard(
            normalEntries,
            title = "節電チェック",
            limitStyle = false,
            footer = if (limitMode) null else limitGuideRow(),
            expanded = normalChecklistOpen,
            onHeadTap = {
                normalChecklistOpen = !normalChecklistOpen
                showScreen(0)
            },
        )
        withTopMargin(checklist, CARD_GAP)
        lowerCol.addView(checklist)
        if (limitMode) {
            val limitCard = checklistCard(
                SavingChecklist.evaluateLimit(checklistInput),
                title = "限界まで節電",
                limitStyle = true,
                footer = null,
                expanded = limitChecklistOpen,
                onHeadTap = {
                    limitChecklistOpen = !limitChecklistOpen
                    showScreen(0)
                },
            )
            withTopMargin(limitCard, CARD_GAP)
            lowerCol.addView(limitCard)
        }

        // Numbers are folded away by default, and the fold comes
        // LAST on the home screen (v0.3.18, audit F-1); the toggle
        // names what is inside (audit M-2). Since v0.3.13 the fold
        // also carries the remaining-time
        // estimate and the battery-health lines (DESIGN §10). Everything
        // here is measured or labelled 目安/推定; anything the device does
        // not report is omitted, never padded out.
        //
        // Remaining time: discharging is estimated from the recorded
        // history's drain pace (BatteryPace) — until the history can
        // support a number it honestly says 計測中. This replaces the
        // old level × 18h rule of thumb (audit R-7's line), which was a
        // guess. Charging uses the platform's own
        // computeChargeTimeRemaining() when it returns a value, and
        // shows nothing when it does not.
        lowerCol.addView(primaryButton(if (detailsOpen) "数値を閉じる" else "数値を見る") {
            detailsOpen = !detailsOpen
            showScreen(0)
            if (detailsOpen) (content.getChildAt(0) as? ScrollView)?.let { scroll ->
                scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
            }
        }.apply { tag = "home:details" })
        if (detailsOpen) {
            // Load history once only when the fold is actually open.
            val history = BatteryHistory.load(this)
            val remainingText: String? = when {
                result.state == BatteryJudge.State.UNKNOWN -> null
                s.charging -> if (s.chargeTimeRemainingMs > 0) {
                    "満充電まで${BatteryPace.formatDuration((s.chargeTimeRemainingMs / 60000.0).roundToLong())}"
                } else {
                    null
                }
                else -> {
                    val minutes = BatteryPace.estimateMinutesToEmpty(history)
                    if (minutes != null) {
                        "あと${BatteryPace.formatDuration(minutes)}で0%"
                    } else {
                        "0%までの時間は計測中"
                    }
                }
            }
            val numbersText = listOfNotNull(
                "温度 ${if (s.tempKnown) "${"%.1f".format(s.tempC)}℃" else "確認中"}",
                "明るさ ${if (s.brightness >= 0) "${s.brightness}/255" else "確認中"}",
                if (s.voltageMv > 0) "電圧 ${"%.2f".format(s.voltageMv / 1000f)}V" else null,
            ).joinToString(" ・ ")
            val healthLines = listOfNotNull(
                BatteryHealth.healthLabel(s.health)?.let { "電池の健康 $it" },
                if (s.cycleCount >= 0) "サイクル数 約${s.cycleCount}回" else null,
                BatteryHealth.estimatedFullCapacityMah(s.chargeCounterMicroAh, s.levelPercent)
                    ?.let { "満充電容量 約${"%,d".format(it)}mAh（推定）" },
            )
            val usageText = BatteryPace.drainedPercentInWindow(
                history, System.currentTimeMillis(),
            )?.let { "直近24時間で ${it}% 使用（実測）" }
            val timeAndHealth = listOfNotNull(remainingText, usageText).plus(healthLines)
            if (timeAndHealth.isNotEmpty()) {
                lowerCol.addView(foldHeading("残り時間と健康状態"))
                timeAndHealth.forEach { line ->
                    lowerCol.addView(label(line, taBodySmall, literalColor = colorOnSurfaceVariant))
                }
            }
            // Per-app usage (v0.4.6, audit M-2's deferred half —
            // the user chose to add it, DESIGN §23.5): what the
            // platform reports per app is foreground TIME, never
            // battery drain, so the heading and the rows say
            // exactly that and nothing stronger. Without the
            // usage-access grant the group shows only the honest
            // doorway — one explanatory line and the button into
            // the system settings — never rows dressed up as data.
            // A granted-but-empty read (no records in the window,
            // or access revoked since) says so in one line.
            lowerCol.addView(foldHeading("よく使ったアプリ（直近24時間の使用時間）"))
            if (AppUsageReader.hasAccess(this)) {
                val topApps = AppUsage.topUsed(
                    AppUsageReader.read(this, System.currentTimeMillis()),
                    exclude = setOf(packageName),
                )
                if (topApps.isEmpty()) {
                    lowerCol.addView(label(
                        "この24時間の使用記録はありません",
                        taBodySmall, literalColor = colorOnSurfaceVariant,
                    ))
                } else {
                    topApps.forEach { entry ->
                        lowerCol.addView(label(
                            "${AppUsageReader.appLabel(this, entry.packageName)}　${AppUsage.formatForeground(entry.foregroundMs)}",
                            taBodySmall, literalColor = colorOnSurfaceVariant,
                        ))
                    }
                }
            } else {
                lowerCol.addView(label(
                    "アプリごとの使用時間は、端末の「使用状況へのアクセス」を許可すると見られます",
                    taBodySmall, literalColor = colorOnSurfaceVariant,
                ))
                lowerCol.addView(textButton("使用状況へのアクセスを設定") {
                    openUsageAccessSettings()
                }.apply { tag = "home:usageAccess" })
            }
            // v0.4.9 (noise audit round 2, W8): no heading over
            // this line — it was the only one-line group, and the
            // line names its own values with units （温度 ○℃ ・
            // 明るさ ○/255 ・ 電圧 ○V), so the heading carried
            // nothing the line does not.
            lowerCol.addView(label(numbersText, taBodySmall, literalColor = colorOnSurfaceVariant))
        }
        col.addView(lowerCol, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return ScrollView(this).apply {
            isFillViewport = true
            addView(col)
        }
    }

    /**
     * The level strip at the top of home (v0.4.8, user instruction:
     * 「節電レベルはホームの上部に表示。タッチしたらステータス画面
     * に遷移」): one compact band — 「Lv○ ○○」 on the left, the
     * distance to the next level on the right, a slim progress bar
     * under both — with the standard selectable ripple. Tapping it
     * opens the status screen (showScreen(3)). It shows the LEVEL
     * only: the totals and the money live on the status screen, so
     * nothing about the savings is stated twice (the v0.3.24 noise
     * audit's line, applied to the new structure).
     */
    private fun levelStrip(): View {
        val savings = SavingsTracker.state(this)
        val level = SavingsMath.levelFor(savings.totalWh)
        val remaining = SavingsMath.remainingToNextWh(savings.totalWh)
        val band = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.widget_background)
            setPadding(dp(16), dp(6), dp(16), dp(10))
            elevation = dp(3).toFloat()
            minimumHeight = dp(48)
            val tv = TypedValue()
            if (theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) {
                foreground = androidx.appcompat.content.res.AppCompatResources.getDrawable(context, tv.resourceId)
            }
            isClickable = true
            isFocusable = true
            tag = "home:level"
            val plainLeft = remaining?.let { "あと${SavingsMath.formatPlainSpan(it)}" }
            contentDescription =
                "節電レベル ${level.level}、${level.name}。" +
                    (if (remaining != null && plainLeft != null) {
                        "次のレベルまで $plainLeft。電気の量だと約${SavingsMath.formatWh(remaining)}。"
                    } else {
                        "いちばん上のレベルです。"
                    }) +
                    "タップでステータスを開く"
            setOnClickListener { showScreen(3) }
        }
        val head = LinearLayout(this).apply {
            orientation = if (stackLabels) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
        head.addView(
            label("Lv${level.level} ${level.name}", taTitleMedium, literalColor = colorOnSurface, center = false),
            leadingLabelParams(),
        )
        head.addView(
            label(
                if (remaining != null) "次まで${SavingsMath.formatPlainSpan(remaining)}" else "いちばん上",
                taBodySmall, literalColor = colorOnSurfaceVariant, center = false,
            ),
        )
        band.addView(head)
        val bar = com.google.android.material.progressindicator
            .LinearProgressIndicator(this).apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                progress = (SavingsMath.progressInLevel(savings.totalWh) * 100).toInt()
                trackCornerRadius = dp(4)
            }
        val barLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        barLp.topMargin = dp(4)
        band.addView(bar, barLp)
        return band
    }

    // ---------- Status (v0.4.8) ----------

    /**
     * The status screen (v0.4.8): the savings game's one home,
     * reached by tapping home's level strip. Everything the
     * v0.4.7 numbers-fold group and badge dialog showed, in one
     * scrolling column: the estimated total (推定 on its face, as
     * always — SavingsMath's model is an estimate, never a
     * measurement), the yen equivalent with its unit price, the
     * level with its progress bar and the distance to the next,
     * the counting start date, and the badge shelf inline —
     * every level's badge, earned ones with their day, unearned
     * ones with the distance left. The toolbar carries the back
     * arrow home (see showScreen); nothing here operates the
     * device.
     */
    private fun buildStatus(): View {
        val savings = SavingsTracker.state(this)
        val level = SavingsMath.levelFor(savings.totalWh)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pageInset, dp(16), pageInset, dp(16))
        }
        // Lead with yen (and a month, once counting has run long
        // enough to say one honestly). Watt-hours and the yen-per-kWh
        // price stay on the smaller detail line under that.
        val summary = panel(col)
        summary.addView(sectionTitle("節電の貯金"))
        val total = label(
            "電気代の目安　${SavingsMath.formatYen(savings.totalWh)}",
            taBodyLarge, literalColor = colorOnSurface, center = false,
        )
        total.setTypeface(total.typeface, Typeface.BOLD)
        val totalLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        totalLp.topMargin = dp(4)
        total.layoutParams = totalLp
        summary.addView(total)
        val monthly = SavingsMath.formatMonthlyYen(
            savings.totalWh, savings.trackingSinceMs, System.currentTimeMillis(),
        )
        if (monthly != null) {
            summary.addView(label(monthly, taBodyLarge, literalColor = colorOnSurface, center = false))
        }
        summary.addView(label(
            "推定節電量 約${SavingsMath.formatWh(savings.totalWh)}　" +
                "1kWhあたり${SavingsMath.YEN_PER_KWH}円で計算",
            taBodySmall, literalColor = colorOnSurfaceVariant, center = false,
        ))
        val levelLabel = label(
            "Lv${level.level} ${level.name}", taTitleMedium,
            literalColor = colorOnSurface, center = false,
        )
        val levelLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        levelLp.topMargin = dp(ACTION_GAP)
        levelLabel.layoutParams = levelLp
        summary.addView(levelLabel)
        val bar = com.google.android.material.progressindicator
            .LinearProgressIndicator(this).apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                progress = (SavingsMath.progressInLevel(savings.totalWh) * 100).toInt()
                trackCornerRadius = dp(4)
            }
        val barLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        barLp.topMargin = dp(8)
        summary.addView(bar, barLp)
        val remaining = SavingsMath.remainingToNextWh(savings.totalWh)
        summary.addView(label(
            if (remaining != null) {
                "次のレベルまで あと${SavingsMath.formatPlainSpan(remaining)}"
            } else {
                "いちばん上のレベルです"
            },
            taBodyLarge, literalColor = colorOnSurface, center = false,
        ))
        if (remaining != null) {
            summary.addView(label(
                "電気の量だと 約${SavingsMath.formatWh(remaining)}",
                taBodySmall, literalColor = colorOnSurfaceVariant, center = false,
            ))
        }
        if (savings.trackingSinceMs > 0L) {
            summary.addView(label(
                "${monthDayText(savings.trackingSinceMs)}から計測",
                taBodySmall, literalColor = colorOnSurfaceVariant, center = false,
            ))
        }
        col.addView(groupHeading("バッジ"))
        val badges = panel(col)
        val dates = SavingsTracker.badgeDates(this)
        SavingsMath.LEVELS.forEach { def ->
            badges.addView(
                badgeRow(
                    def,
                    earned = SavingsMath.isEarned(def, savings.totalWh),
                    earnedDateMs = dates[def.level],
                    totalWh = savings.totalWh,
                ),
            )
        }
        return ScrollView(this).apply { addView(col) }
    }

    /** 「M月d日」 for the ledger's dates (counting start, badge days). */
    private fun monthDayText(ms: Long): String = monthDayFormat.format(java.util.Date(ms))

    /**
     * One row of the status screen's badge shelf (v0.4.7 as a
     * dialog, inline on the status screen since v0.4.8): earned
     * badges wear their medal colour and the day they were
     * reached, unearned ones sit in the surface-variant tone with
     * the distance left to go.
     */
    private fun badgeRow(
        def: SavingsMath.LevelDef,
        earned: Boolean,
        earnedDateMs: Long?,
        totalWh: Double,
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
        }
        val (fill, ink) = BADGE_COLOR_ATTRS[(def.level - 1) % BADGE_COLOR_ATTRS.size]
        val medal = TextView(this).apply {
            text = "${def.level}"
            gravity = Gravity.CENTER
            setTextAppearance(taTitleMedium)
            setTypeface(typeface, Typeface.BOLD)
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                if (earned) setStroke(dp(2), themeColor(com.google.android.material.R.attr.colorOutlineVariant))
                setColor(
                    if (earned) {
                        themeColor(fill)
                    } else {
                        themeColor(com.google.android.material.R.attr.colorSurfaceVariant)
                    },
                )
            }
            setTextColor(
                if (earned) themeColor(ink) else colorOnSurfaceVariant,
            )
        }
        val medalSize = dp(if (resources.configuration.fontScale >= 1.4f) 60 else 44)
        row.addView(medal, LinearLayout.LayoutParams(medalSize, medalSize))
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, 0, 0)
        }
        texts.addView(
            label(
                // v0.4.9 (noise audit round 2, I20): the name only —
                // the medal disc beside it already carries the level
                // number as a figure. The spoken description below
                // still names the level in full.
                def.name, taTitleSmall,
                literalColor = if (earned) colorOnSurface else colorOnSurfaceVariant,
                center = false,
            ).apply { setPadding(0, 0, 0, 0) },
        )
        val leftWh = (def.thresholdWh - totalWh).coerceAtLeast(0.0)
        val plainLeft = "あと${SavingsMath.formatPlainSpan(leftWh)}で獲得"
        val sub = when {
            earned && earnedDateMs != null -> "${monthDayText(earnedDateMs)}に獲得"
            earned -> "獲得済み"
            else -> plainLeft
        }
        texts.addView(
            label(sub, taBodySmall, literalColor = colorOnSurfaceVariant, center = false)
                .apply { setPadding(0, dp(2), 0, 0) },
        )
        row.addView(
            texts,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        row.contentDescription =
            "レベル${def.level}、${def.name}、" +
                if (earned) {
                    "獲得済み"
                } else {
                    "$plainLeft。電気の量だと約${SavingsMath.formatWh(leftWh)}"
                }
        return row
    }

    private fun restoreAction(): View = textButton("元の画面設定を復元") {
        if (Settings.System.canWrite(this)) {
            ProfileManager.restore(this)
            WidgetUpdater.updateAll(this)
            showScreen(currentScreen)
        } else requestWriteSettings()
    }.apply { tag = "profile:restore" }

    /** Into the system's 「使用状況へのアクセス」 screen, where the
     *  user grants (or revokes) PACKAGE_USAGE_STATS for this app
     *  (v0.4.6). There is no runtime dialog for this access; the
     *  settings screen IS the consent flow. Falls back to the
     *  general settings on builds that lack the dedicated screen. */
    private fun openUsageAccessSettings() {
        if (!claimExternalLaunch()) return
        try {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun openBatterySaverSettings() {
        if (!claimExternalLaunch()) return
        try {
            startActivity(Intent("android.settings.BATTERY_SAVER_SETTINGS"))
        } catch (e: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
            } catch (e2: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }
    }

    private fun fixBrightness() {
        val settings = ProfileManager.SystemSettings(this)
        if (!settings.canWrite()) {
            requestWriteSettings()
            return
        }
        val key = Settings.System.SCREEN_BRIGHTNESS
        val modeKey = Settings.System.SCREEN_BRIGHTNESS_MODE
        val brightness = settings.read(key)
        val mode = settings.read(modeKey)
        val manual = Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        val successful = when {
            brightness == null || mode == null -> false
            brightness <= ProfileManager.SAVER_BRIGHTNESS -> true
            !settings.write(modeKey, manual) -> false
            settings.write(key, ProfileManager.SAVER_BRIGHTNESS) -> true
            else -> {
                settings.write(modeKey, mode)
                false
            }
        }
        settingResult(successful, "明るさを確認しました")
    }

    private fun fixScreenTimeout() {
        val settings = ProfileManager.SystemSettings(this)
        if (!settings.canWrite()) {
            requestWriteSettings()
            return
        }
        val key = Settings.System.SCREEN_OFF_TIMEOUT
        val current = settings.read(key)
        val target = SavingChecklist.TIMEOUT_OK_MS
        val successful = current != null && (current <= target || settings.write(key, target))
        settingResult(successful, "消灯までの時間を確認しました")
    }

    private fun settingResult(successful: Boolean, confirmation: String) {
        Toast.makeText(
            this, if (successful) confirmation else "画面設定を変更できませんでした", Toast.LENGTH_SHORT,
        ).show()
        WidgetUpdater.updateAll(this)
        showScreen(currentScreen)
    }

    // ---------- Saving checklist (v0.3.15, expanded v0.3.16) ----------

    /** The checklist reads live in [ChecklistReader] (v0.3.27),
     *  shared with the widget; this stays as the home screen's
     *  one-line entry point. */
    private fun readChecklistInput(s: BatterySnapshot): SavingChecklist.Input =
        ChecklistReader.read(this, s, prefs.getBoolean("auto_saving", true))
    /**
     * A checklist card (one per tier since v0.3.17): a head with the
     * donut chart and its big percent beside the title and the
     * one-line summary, then one tappable row per item. The surface
     * is the shared card() — a filled card in v0.3.21–v0.3.22, the
     * quiet outlined variant since v0.3.23.
     * The percent is SavingChecklist.percent for THIS
     * card's list only: judged items only, UNKNOWN rows out of the
     * denominator, and a dash in the middle when nothing could be
     * judged at all. The limit card is told apart from the normal
     * one inside the existing roles only: its donut arc and title
     * take the warning role (the tier is the "push harder" one);
     * the surface, marks and row language are unchanged. [footer],
     * when given, is appended under the rows (the normal card
     * carries the guide row to the settings screen there — the
     * limit-mode switch itself moved to settings alone in v0.3.18).
     * v0.3.19 compacted the card (CHECK_* density tokens: 52dp
     * donut, 8dp card padding, padding-free head texts). v0.3.20
     * makes EVERY card an accordion (the user's instruction: show
     * only the percent part, expand the detailed list on tap):
     * the head is always built and is itself the open/close
     * switch — a chevron that rotates 180° while open, a ripple
     * over the whole head, and a spoken description carrying the
     * verdict, the state and the action — and the rows are built
     * only while [expanded]. The two cards open and close
     * independently; the v0.3.19 limit-mode swap is gone.
     * v0.3.21: the chevron is the standard expand_more vector icon
     * (it was a "⌄" text glyph), and the card padding is the
     * shared CARD_PAD_V again.
     */
    private fun checklistCard(
        entries: List<SavingChecklist.Entry>,
        title: String,
        limitStyle: Boolean,
        footer: View?,
        expanded: Boolean,
        onHeadTap: () -> Unit,
    ): MaterialCardView {
        val c = card()
        val box = cardColumn(c)
        val percent = SavingChecklist.percent(entries)
        val summary = SavingChecklist.summary(entries)

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val donutSize = dp(if (resources.configuration.fontScale >= 1.4f) 88 else CHECK_DONUT)
        // No description of its own since v0.3.20: the head is the
        // card's toggle and carries the full spoken text (verdict,
        // state, action), so the donut does not repeat it.
        val donutWrap = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(donutSize, donutSize)
        }
        donutWrap.addView(
            DonutChartView(this).apply {
                this.percent = percent
                progressColor = if (limitStyle) colorWarning else colorCool
                trackColor = themeColor(com.google.android.material.R.attr.colorSurfaceVariant)
            },
            FrameLayout.LayoutParams(donutSize, donutSize),
        )
        donutWrap.addView(
            TextView(this).apply {
                text = percent?.let { "$it%" } ?: "―"
                // TitleMedium (bold) since v0.3.19: the donut is 52dp
                // now, and TitleLarge's "100%" would graze the ring.
                setTextAppearance(taTitleMedium)
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(colorOnSurface)
                gravity = Gravity.CENTER
            },
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )
        donutWrap.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        top.addView(donutWrap)
        val headTexts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), 0, 0, 0)
        }
        // The head texts carry no vertical padding of their own
        // (v0.3.19 density): the card's padding and the donut set the
        // head's rhythm, so the two lines sit at their type-scale
        // heights (24 + 22) under the 52dp donut.
        val titleLabel = label(
            title, taTitleMedium,
            literalColor = if (limitStyle) colorWarning else colorOnSurface,
            center = false,
        )
        titleLabel.setPadding(0, 0, 0, 0)
        headTexts.addView(titleLabel)
        val summaryLabel = label(
            summary, taBodyMedium,
            literalColor = colorOnSurfaceVariant, center = false,
        )
        summaryLabel.balanceLines()
        summaryLabel.setPadding(0, dp(2), 0, 0)
        headTexts.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        if (!stackLabels) headTexts.addView(summaryLabel)
        top.addView(
            headTexts,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        // The head is the card's open/close switch (v0.3.20, every
        // card): the chevron rotates 180° while the rows are open,
        // the whole head takes the selectable ripple, and its spoken
        // description says the verdict, whether the rows are open,
        // and what a tap does; the accessibility state description
        // carries the open/closed state where the platform supports
        // it. Since v0.3.21 the chevron is the standard expand_more
        // vector icon (it was a "⌄" text glyph, whose shape depended
        // on the font).
        val chevron = android.widget.ImageView(this).apply {
            setImageResource(R.drawable.ic_expand_more)
            imageTintList = ColorStateList.valueOf(colorOnSurfaceVariant)
            rotation = if (expanded) 180f else 0f
        }
        top.addView(
            chevron,
            LinearLayout.LayoutParams(dp(24), dp(24)),
        )
        // The summary stays inside the same accessible toggle, with the full
        // card width available when the title and chart need a row of their own.
        val head = if (stackLabels) LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(top, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            summaryLabel.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            addView(summaryLabel)
        } else top
        val tv = TypedValue()
        if (theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) {
            head.setBackgroundResource(tv.resourceId)
        }
        head.isClickable = true
        head.isFocusable = true
        head.tag = "home:checklist:$limitStyle"
        head.contentDescription =
            (if (percent != null) "$title、${percent}パーセント、$summary" else "$title、$summary") +
                "。項目は" + (if (expanded) "開いています" else "閉じています") +
                "。タップで" + (if (expanded) "閉じる" else "開く")
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            head.stateDescription = if (expanded) "展開中" else "折りたたみ中"
        }
        head.setOnClickListener { onHeadTap() }
        box.addView(head)
        if (expanded) {
            entries.forEach { box.addView(checklistRow(it)) }
        }
        if (footer != null) box.addView(footer)
        return c
    }

    /**
     * Guide row at the foot of the normal checklist card (v0.3.18,
     * audit F-3): until v0.3.17 this foot carried a second
     * 「限界まで節電」 switch, duplicating the settings screen's —
     * one setting in two places, and a "decide" control on the
     * "look and fix" screen. The switch now lives on the settings
     * screen only (the rules screen until v0.4.7, 設定 since
     * v0.4.8). In its place the card's foot carries a quiet guide
     * line that names where the switch lives and taps through to it:
     * the reach is the same 1 tap the switch itself had, and the
     * mode's state is still visible right here — the limit card
     * below exists exactly while the mode is ON.
     */
    private fun limitGuideRow(): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(CHECK_ROW_H)
            setPadding(dp(4), dp(4), dp(4), 0)
            val tv = TypedValue()
            if (theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) {
                setBackgroundResource(tv.resourceId)
            }
            isClickable = true
            isFocusable = true
            contentDescription = "限界まで節電は、設定でオンにできます"
            // Landing (transition review M-5): the settings screen
            // opens with this row's own switch in view, not at the
            // top of the screen — the switch sits in the back half,
            // past the stages, notifications and haptics.
            setOnClickListener { showScreen(1, landingTag = "limit_mode") }
        }
        val tv = label(
            "限界まで節電は、設定でオンにできます", taBodyMedium,
            literalColor = colorSecondary, center = false,
        )
        row.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(label("›", taTitleMedium, literalColor = colorOnSurfaceVariant, center = false))
        return row
    }

    /**
     * One checklist row: status mark + item name + measured value on
     * a single line, with the theme's selectable ripple. The row was
     * a 36dp dense row in v0.3.19–v0.3.20 (CHECK_ROW_H), a fit
     * compromise from when both cards stood open at once — the
     * arithmetic is in files/DESIGN.md §14. Since v0.3.21 the row is
     * the standard 48dp again: the v0.3.20 accordion means rows only
     * exist inside the internally-scrolling expanded state, so row
     * height no longer trades against the default state's fit. The
     * type sizes are unchanged (name BodyLarge, value BodyMedium).
     * The value stays onSurfaceVariant in every state — body text
     * never takes the warning colour (audit M-1); the mark carries
     * the status, by shape as well as colour.
     */
    private fun checklistRow(entry: SavingChecklist.Entry): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(CHECK_ROW_H)
            setPadding(dp(4), dp(2), dp(4), dp(2))
        }
        row.addView(checkMark(entry.status))
        val name = label(entry.name, taBodyLarge, literalColor = colorOnSurface, center = false)
        val value = label(entry.valueText, taBodyMedium, literalColor = colorOnSurfaceVariant, center = false)
        name.setPadding(dp(12), 0, dp(8), 0)
        val remaining = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        if (stackLabels) {
            row.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(name)
                value.setPadding(dp(12), 0, 0, dp(4))
                addView(value)
            }, remaining)
        } else {
            row.addView(name, remaining)
            row.addView(value)
        }
        val note = entry.note
        val root: View = if (note == null) {
            row
        } else {
            // Rows with a note carry a second, quieter line under
            // the value line, indented to the item name. (The old
            // Bluetooth advice row used this until v0.3.17 moved
            // Bluetooth to the judged limit tier; the mechanism
            // stays for any future noted row.)
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(row)
                addView(
                    label(note, taBodySmall, literalColor = colorOnSurfaceVariant, center = false).apply {
                        setPadding(dp(44), 0, dp(4), dp(8))
                    },
                )
            }
        }
        return root.apply {
            val tv = TypedValue()
            if (theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)) {
                setBackgroundResource(tv.resourceId)
            }
            isClickable = true
            isFocusable = true
            tag = entry.item
            contentDescription =
                listOfNotNull(entry.name, entry.valueText, entry.note).joinToString(" ")
            setOnClickListener { onChecklistTap(entry) }
        }
    }

    /**
     * Status mark: a standard Material filled icon, distinguished by
     * shape AND colour (check_circle in the cool role, error in the
     * warning role, help and info in the quiet onSurfaceVariant) so
     * the meaning never rides on colour alone. Until v0.3.20 these
     * were text glyphs (✓ ！ ？ i) on hand-drawn container-coloured
     * circles; the v0.3.21 standardisation uses the stock icons, whose
     * shapes do not depend on the font. The verdict also lives in
     * words in the row's contentDescription.
     */
    private fun checkMark(status: SavingChecklist.Status): View {
        val (icon, tint) = when (status) {
            SavingChecklist.Status.OK -> R.drawable.ic_check_circle to colorCool
            SavingChecklist.Status.NG -> R.drawable.ic_error to colorWarning
            SavingChecklist.Status.UNKNOWN -> R.drawable.ic_help to colorOnSurfaceVariant
            SavingChecklist.Status.INFO -> R.drawable.ic_info to colorOnSurfaceVariant
        }
        return android.widget.ImageView(this).apply {
            setImageResource(icon)
            imageTintList = ColorStateList.valueOf(tint)
            layoutParams = LinearLayout.LayoutParams(dp(24), dp(24))
        }
    }

    /**
     * Where a row tap goes: EVERY row first opens the explanation
     * sheet (showChecklistGuide) — the user asked 「いきなり設定画面
     * に飛ぶのではなく」. v0.3.25 showed the sheet only for rows
     * that were NOT saving, but the user's rows were mostly already
     * saving, so their taps still jumped straight to settings and
     * they reported 「説明が出ない」; since v0.3.26 the sheet opens
     * for all statuses, and ChecklistSheet.plan decides how it
     * behaves: what change saves battery, what it costs, and, for
     * settings items, the taps to make on the screen that opens.
     * Only the sheet's primary button proceeds to the destination
     * below (or applies the in-app fix, for an NG row the app can
     * write itself).
     */
    private fun onChecklistTap(entry: SavingChecklist.Entry) {
        showChecklistGuide(entry)
    }

    /**
     * The explanation sheet (v0.3.25, all statuses since v0.3.26).
     * One quiet dialog in the app's existing
     * MaterialAlertDialogBuilder style and the 案E minimal-white
     * manner: the item name as title, then — for OK and UNKNOWN
     * rows — one line about the current state, then up to three
     * short sections — 「節電になること」 (ChecklistGuide.what),
     * 「かわりに、できなくなること」 (tradeoff) and, for settings
     * items only, 「設定画面での手順」 (the numbered steps). The
     * primary button does what ChecklistSheet.plan says: apply the
     * in-app fix (NG in-app rows only), open the destination the
     * tap has always led to, or — for INFO items (temperature),
     * which carry no destination — simply close. 「やめる」 closes
     * and changes nothing. The sheet exists only at the moment of
     * tapping — the rows themselves gain no permanent text (the
     * v0.3.24 noise audit's line).
     */
    private fun showChecklistGuide(entry: SavingChecklist.Entry) {
        val guide = ChecklistGuide.forItem(entry.item)
        val plan = ChecklistSheet.plan(entry.status, guide)
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(4), dp(24), 0)
        }
        val statusLine = plan.statusLine
        if (statusLine != null) {
            body.addView(
                label(statusLine, taBodyMedium, literalColor = colorOnSurface, center = false)
                    .apply { setPadding(0, dp(8), 0, dp(4)) },
            )
        }
        body.addView(guideSection("節電になること", guide.what))
        body.addView(guideSection("かわりに、できなくなること", guide.tradeoff))
        if (guide.steps.isNotEmpty()) {
            val stepsText = guide.steps
                .mapIndexed { i, step -> "${i + 1}. $step" }
                .joinToString("\n")
            body.addView(guideSection("設定画面での手順", stepsText))
        }
        val builder = workshopDialog()
            .setTitle(entry.name)
            .setView(body)
        when (plan.primaryAction) {
            ChecklistSheet.PrimaryAction.CLOSE_ONLY ->
                builder.setPositiveButton(plan.actionLabel, null)
            ChecklistSheet.PrimaryAction.APPLY_FIX -> {
                builder.setNegativeButton("やめる", null)
                builder.setPositiveButton(plan.actionLabel) { _, _ ->
                    applyChecklistFix(entry.item)
                }
            }
            ChecklistSheet.PrimaryAction.OPEN_DESTINATION -> {
                builder.setNegativeButton("やめる", null)
                builder.setPositiveButton(plan.actionLabel) { _, _ ->
                    openChecklistDestination(entry)
                }
            }
        }
        // Recreation restore (transition review L-3): the open
        // dialog is named in the saved state and re-shown after a
        // recreation; acting or dismissing clears the record, so a
        // dialog the user already closed never comes back.
        openDialog = DIALOG_GUIDE
        guideDialogItem = entry.item
        builder.setOnDismissListener {
            if (openDialog == DIALOG_GUIDE) {
                openDialog = null
                guideDialogItem = null
            }
        }
        builder.show()
    }

    /** One headed section of the guide sheet: a small quiet title
     *  over its body text, in the same type scale as the rest of
     *  the app (no new sizes, no decoration). */
    private fun guideSection(heading: String, text: String): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, dp(4))
        }
        col.addView(label(heading, taTitleSmall, literalColor = colorOnSurface, center = false))
        col.addView(label(text, taBodyMedium, literalColor = colorOnSurfaceVariant, center = false))
        return col
    }

    /** The in-app fixes behind the sheet's 「この内容で直す」:
     *  exactly the two values the app can write itself. */
    private fun applyChecklistFix(item: SavingChecklist.Item) {
        when (item) {
            SavingChecklist.Item.BRIGHTNESS -> fixBrightness()
            SavingChecklist.Item.SCREEN_TIMEOUT -> fixScreenTimeout()
            else -> Unit
        }
    }

    /**
     * The destinations a row tap has always led to: the settings
     * screen that owns the value, this app's own 設定 screen for
     * the auto-saving toggle, the permission flow when the
     * auto-saving row is waiting on it, and a how-to dialog for
     * temperature — heat has no settings screen of its own, so
     * the honest destination is an explanation (the same cooling
     * advice the home HEAT line gives, spelled out). The v0.3.16
     * rows each open the settings screen that owns their switch
     * (Wi-Fi, data usage, location,
     * NFC, Bluetooth, sound for haptics, display for the dark
     * theme). Since v0.3.26 every row reaches this only through
     * its explanation sheet's primary button.
     */
    private fun openChecklistDestination(entry: SavingChecklist.Entry) {
        when (entry.item) {
            SavingChecklist.Item.BRIGHTNESS, SavingChecklist.Item.SCREEN_TIMEOUT,
            SavingChecklist.Item.DARK_THEME ->
                openDisplaySettings()
            SavingChecklist.Item.TEMPERATURE -> showCoolingDialog()
            SavingChecklist.Item.POWER_SAVER -> openBatterySaverSettings()
            SavingChecklist.Item.AUTO_SAVING ->
                if (entry.status == SavingChecklist.Status.UNKNOWN) {
                    // The row's UNKNOWN exists only for the missing
                    // WRITE_SETTINGS permission (see SavingChecklist).
                    requestWriteSettings()
                } else {
                    // Landing (M-5): on the auto-saving switch.
                    showScreen(1, landingTag = "auto_saving")
                }
            // v0.3.16 rows: each goes to the settings screen that
            // owns the switch, with the wireless/sound screens as
            // fallbacks where a direct screen may not exist.
            SavingChecklist.Item.WIFI ->
                openSettingsAction(Settings.ACTION_WIFI_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS)
            SavingChecklist.Item.MOBILE_DATA ->
                openDataUsageSettings()
            SavingChecklist.Item.LOCATION ->
                openSettingsAction(Settings.ACTION_LOCATION_SOURCE_SETTINGS, null)
            SavingChecklist.Item.NFC ->
                openSettingsAction(Settings.ACTION_NFC_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS)
            SavingChecklist.Item.BLUETOOTH ->
                openSettingsAction(Settings.ACTION_BLUETOOTH_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS)
            SavingChecklist.Item.HAPTIC_FEEDBACK ->
                openSettingsAction(Settings.ACTION_SOUND_SETTINGS, null)
            // v0.3.17: the data saver's switch lives on the data
            // usage screen (the same destination as mobile data).
            SavingChecklist.Item.DATA_SAVER ->
                openDataUsageSettings()
        }
    }

    private fun openDisplaySettings() {
        if (!claimExternalLaunch()) return
        try {
            startActivity(Intent(Settings.ACTION_DISPLAY_SETTINGS))
        } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun openDataUsageSettings() {
        if (Build.VERSION.SDK_INT >= 28) {
            openSettingsAction(Settings.ACTION_DATA_USAGE_SETTINGS, Settings.ACTION_WIRELESS_SETTINGS)
        } else {
            openSettingsAction(Settings.ACTION_WIRELESS_SETTINGS, null)
        }
    }

    /**
     * Open a specific settings screen, falling back to a broader
     * screen and finally to the settings top when a device does not
     * implement the direct one.
     */
    private fun openSettingsAction(action: String, fallback: String?) {
        if (!claimExternalLaunch()) return
        try {
            startActivity(Intent(action))
        } catch (e: Exception) {
            try {
                if (fallback != null) startActivity(Intent(fallback))
                else throw e
            } catch (e2: Exception) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
        }
    }

    private fun showCoolingDialog() {
        openDialog = DIALOG_COOLING
        workshopDialog()
            .setTitle("電池を冷ますには")
            .setMessage(
                "・重いアプリ（ゲーム・動画）を閉じる\n" +
                    "・充電しながらの使用を控える\n" +
                    "・ケースを外して、涼しい場所で休ませる",
            )
            .setPositiveButton("わかった", null)
            .setOnDismissListener {
                if (openDialog == DIALOG_COOLING) openDialog = null
            }
            .show()
    }

    // ---------- Settings (the rules screen until v0.4.7) ----------
    /**
     * The settings screen (v0.4.8): the former rules TAB's content
     * — the stages card and its master switch, the notification
     * group with the level alerts, haptics, the limit-mode switch
     * and the permission group — carried over whole: no group,
     * switch, key or flow changed, only the screen's place and
     * name moved (tab → pushed screen opened from home's toolbar
     * gear). The toolbar carries the back arrow home (see
     * showScreen).
     */
    private fun buildSettings(): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pageInset, dp(16), pageInset, dp(16))
        }
        col.addView(sectionTitle("残量に応じた節電"))
        // The "~15 min" note is no longer a permanent line here (audit R-8):
        // it is told once when auto-saving is turned ON (see switchRow).
        // The three stages are ONE contained group (v0.3.21): a single
        // standard card holding three rows — a state-colour dot, the
        // stage title and its one-line detail — divided by hairlines.
        // Until v0.3.20 each stage was its own card filled with its
        // state container colour (the M3 anti-pattern of colouring
        // whole surfaces by severity, and three saturated blocks of
        // purple/orange/pink stacked on one screen); the state colour
        // now lives in the dot alone, and all text is onSurface /
        // onSurfaceVariant. See docs/M3_REVIEW_v0.3.20.md F-6.
        val stages = listOf(
            StageUi("通常 31%〜", "自動節電で変えた画面設定を元に戻す", colorPrimary),
            StageUi("節電 30%以下", "許可時は明るさ約30%・消灯15秒が上限", colorWarning),
            StageUi("緊急 15%以下", "ホームに省電力設定を開くボタンを表示", colorError),
        )
        val stagesCard = card()
        val stagesBox = cardColumn(stagesCard)
        stages.forEachIndexed { i, st ->
            if (i > 0) {
                stagesBox.addView(
                    View(this).apply {
                        setBackgroundColor(
                            themeColor(com.google.android.material.R.attr.colorOutlineVariant),
                        )
                    },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)),
                )
            }
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(12), 0, dp(12))
            }
            row.addView(
                View(this).apply {
                    background = android.graphics.drawable.GradientDrawable().apply {
                        shape = android.graphics.drawable.GradientDrawable.OVAL
                        setColor(st.dotColor)
                    }
                },
                LinearLayout.LayoutParams(dp(12), dp(12)),
            )
            val texts = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(16), 0, 0, 0)
            }
            texts.addView(label(st.title, taTitleMedium, literalColor = colorOnSurface, center = false))
            texts.addView(label(st.detail, taBodySmall, literalColor = colorOnSurfaceVariant, center = false))
            row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            stagesBox.addView(row)
        }
        withTopMargin(stagesCard, CARD_GAP)
        col.addView(stagesCard)
        // The auto-saving switch sits with its stage cards (v0.3.18,
        // audit F-5): it is the stages' master switch, not a peer of
        // the notification switches further down.
        stagesBox.addView(switchRow("自動節電", "auto_saving", true))
        // The fixed "30%（固定）" row was removed (audit R-2): the stage card
        // "節電 30%以下" already says it. The trailing "設定はこの4つだけ"
        // note was removed with it (audit R-3).
        // Group: notifications (grouped with headings in v0.3.18,
        // audit F-5 — until now the five switches stood in one
        // undifferentiated column).
        col.addView(groupHeading("通知"))
        val notifications = panel(col)
        val notificationsEnabled = Notifier.canPost(this)
        if (!notificationsEnabled) {
            notifications.addView(label("端末の通知がオフです", taBodyMedium, literalColor = colorOnSurface, center = false))
            notifications.addView(textButton("端末の通知設定を開く") { openNotificationSettings() })
        }
        notifications.addView(switchRow("80%充電の通知", "notify_80", true, notificationsEnabled))
        notifications.addView(switchRow("発熱の通知", "notify_heat", true, notificationsEnabled))
        // Level alerts (v0.3.22, user request: notify at a remaining
        // level of the user's choosing). The selection itself is the
        // setting — no master switch; nothing selected, no alerts.
        // Firing and re-arming are LevelAlerts' job, driven by the
        // periodic checker (BatteryCheckReceiver).
        notifications.addView(levelAlertSection(notificationsEnabled))
        // Group: haptics. Haptic feedback for the home face's motion
        // (v0.3.5, user request; default ON). Same switch part and
        // persistence as the others.
        col.addView(groupHeading("触覚"))
        val touch = panel(col)
        touch.addView(switchRow("触覚フィードバック", "haptics", true))
        // Group: checklist. Limit mode (v0.3.17, default OFF): while
        // ON, home gains the second checklist card 「限界まで節電」.
        // Since v0.3.18 this switch lives ONLY here (audit F-3):
        // the foot of home's checklist card carries a guide row
        // pointing here instead of a second switch. Nothing else on
        // this screen depends on the key, so no re-render is needed
        // here. The one-line note under the switch says what the
        // mode does where it happens (home) — without it, the
        // switch's effect is invisible from this screen.
        col.addView(groupHeading("チェックリスト"))
        val limits = panel(col)
        limits.addView(switchRow("限界まで節電", "limit_mode", false))
        limits.addView(
            label(
                "ONにすると、ホームに「限界まで節電」チェックリストが出ます",
                taBodySmall, literalColor = colorOnSurfaceVariant, center = false,
            ),
        )
        // Group: permission (v0.3.18, audit F-6). The WRITE_SETTINGS
        // permission gates auto-saving, so its state and entrance
        // belong on this "decide" screen too — until now they lived
        // only in onboarding and on home's NEED_PERMISSION button.
        col.addView(groupHeading("許可"))
        val permissions = panel(col)
        permissions.addView(permissionRow())
        if (ProfileManager.status(this) == ProfileManager.Status.RESTORE_PENDING) {
            permissions.addView(label("元の画面設定への復元が必要です", taBodyMedium, center = false))
            permissions.addView(restoreAction())
        }
        return ScrollView(this).apply { addView(col) }
    }

    /**
     * Group heading on the settings screen (v0.3.18, audit F-5):
     * TitleMedium in onSurface (the tertiary tint it carried until
     * v0.3.20 was retired by the M3 standardisation — headings are
     * structure, and structure is not coloured), with one
     * ACTION_GAP of air above it, so the switch column reads as
     * named groups instead of one undifferentiated list.
     */
    private fun sectionTitle(text: String): TextView =
        label(text, taTitleLarge, literalColor = colorOnSurface, center = false).apply {
            ViewCompat.setAccessibilityHeading(this, true)
        }

    private fun groupHeading(text: String): View {
        val tv = label(text, taTitleMedium, literalColor = colorOnSurface, center = false).apply {
            setTypeface(typeface, Typeface.BOLD)
            ViewCompat.setAccessibilityHeading(this, true)
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.section_stud, 0, 0, 0)
            compoundDrawablePadding = dp(8)
        }
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        lp.topMargin = dp(ACTION_GAP)
        tv.layoutParams = lp
        return tv
    }

    /**
     * The WRITE_SETTINGS permission's state and entrance, in the
     * settings screen's 許可 group (v0.3.18, audit F-6): a switch-row
     * shape — name on the left, state on the right. Granted shows
     * a quiet state word; not granted shows the text-button part
     * wired to the same request flow onboarding and home use.
     * This is a second entrance to an existing flow, not a new
     * capability: the permission itself, and what it unlocks, are
     * unchanged.
     */
    private fun permissionRow(): View {
        val row = LinearLayout(this).apply {
            orientation = if (stackLabels) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, dp(12)) // same rhythm as switchRow
        }
        val tv = label("設定の変更", taBodyLarge, literalColor = colorOnSurface, center = false)
        row.addView(tv, leadingLabelParams())
        if (Settings.System.canWrite(this)) {
            row.addView(
                label("許可済み", taBodyMedium, literalColor = colorOnSurfaceVariant, center = false),
            )
        } else {
            val b = textButton("許可する") { requestWriteSettings() }
            b.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            row.addView(b)
        }
        return row
    }

    private data class StageUi(
        val title: String,
        val detail: String,
        val dotColor: Int,
    )

    private fun switchRow(text: String, key: String, default: Boolean, enabled: Boolean = true): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(12), 0, dp(12)) // spacing scale — was off-scale 10dp
        }
        val tv = label(text, taBodyLarge, literalColor = colorOnSurface, center = false)
        row.addView(tv, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        tv.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        val sw = MaterialSwitch(this).apply {
            contentDescription = text // label for screen readers (R9)
            tag = key
            isEnabled = enabled
            isChecked = enabled && prefs.getBoolean(key, default)
            setOnCheckedChangeListener { _, v ->
                prefs.edit().putBoolean(key, v).apply()
                if (key == "auto_saving") {
                    if (v) showIntervalNoteOnce()
                    BatteryCheckReceiver.check(this@MainActivity)
                    showScreen(1)
                }
            }
        }
        row.addView(sw)
        if (enabled) {
            tv.setOnClickListener { sw.performClick() }
            tv.isFocusable = false
        }
        return row
    }

    // ---------- Level alerts (v0.3.22) ----------

    /** The user's chosen level-alert thresholds, as stored by the checker. */
    private fun levelAlertValues(): Set<Int> =
        prefs.getStringSet(BatteryCheckReceiver.PREF_LEVEL_ALERT_VALUES, emptySet())
            .orEmpty().mapNotNull { it.toIntOrNull() }.toSet()

    private fun setLevelAlertValue(value: Int, selected: Boolean) {
        val next = levelAlertValues().toMutableSet()
        if (selected) next.add(value) else next.remove(value)
        val edit = prefs.edit().putStringSet(
            BatteryCheckReceiver.PREF_LEVEL_ALERT_VALUES, next.map { it.toString() }.toSet(),
        )
        if (!selected) {
            val fired = alertState.getStringSet(BatteryCheckReceiver.PREF_LEVEL_ALERT_FIRED, emptySet()).orEmpty()
            alertState.edit().putStringSet(BatteryCheckReceiver.PREF_LEVEL_ALERT_FIRED, fired - value.toString()).apply()
        }
        edit.apply()
    }

    private fun levelAlertSection(enabled: Boolean): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(12), 0, 0)
        }
        col.addView(label("残量の通知", taBodyLarge, literalColor = colorOnSurface, center = false))
        val selected = levelAlertValues()
        val group = ChipGroup(this)
        val presets = LEVEL_ALERT_PRESETS.associateWith { value ->
            Chip(this).apply {
                text = "$value%"
                isEnabled = enabled
                isCheckable = true
                isChecked = enabled && value in selected
                setOnCheckedChangeListener { _, checked -> setLevelAlertValue(value, checked) }
                group.addView(this)
            }
        }
        fun addCustomChip(value: Int, index: Int = group.childCount) {
            val chip = Chip(this).apply {
                text = "$value%"
                isEnabled = enabled
                isCloseIconVisible = true
                contentDescription = "残量 $value% の通知"
                setOnCloseIconClickListener {
                    setLevelAlertValue(value, false)
                    group.removeView(this)
                }
            }
            group.addView(chip, index)
        }
        selected.filter { it !in presets }.sortedDescending().forEach { addCustomChip(it) }
        group.addView(
            Chip(this).apply {
                text = "＋ 自分で決める"
                isEnabled = enabled
                setOnClickListener {
                    showCustomLevelDialog { value ->
                        val preset = presets[value]
                        if (preset != null) preset.isChecked = true
                        else if (value !in levelAlertValues()) {
                            setLevelAlertValue(value, true)
                            addCustomChip(value, group.childCount - 1)
                        }
                    }
                }
            },
        )
        val groupLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        groupLp.topMargin = dp(8)
        col.addView(group, groupLp)
        val note = label(
            // DESIGN §16.1's canonical wording (audit L-1): the note
            // must name the ~15-minute check interval it warns about.
            "チェックは約15分ごとのため、通知は残量に届いてから少し遅れることがあります",
            taBodySmall, literalColor = colorOnSurfaceVariant, center = false,
        )
        val noteLp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        noteLp.topMargin = dp(8)
        col.addView(note, noteLp)
        return col
    }

    /**
     * Add-a-value dialog for the level alerts (v0.3.22): an M3
     * Slider (5–95%, in 5% steps) with the value it points at.
     * Picking a preset value here simply selects that preset —
     * the stored set does not care how a value arrived.
     */
    private fun showCustomLevelDialog(onAdd: (Int) -> Unit) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(8), dp(24), 0)
        }
        val valueLabel = label(getString(R.string.battery_percent, customLevelSliderValue), taTitleLarge, literalColor = colorOnSurface)
        container.addView(valueLabel)
        val slider = com.google.android.material.slider.Slider(this).apply {
            valueFrom = 5f
            valueTo = 95f
            stepSize = 5f
            // The value lives in an activity field (transition
            // review L-3), not only in this dialog's view, so a
            // recreation mid-adjustment keeps the chosen value.
            value = customLevelSliderValue.toFloat()
            addOnChangeListener { _, v, _ ->
                customLevelSliderValue = v.toInt()
                valueLabel.text = getString(R.string.battery_percent, v.toInt())
            }
        }
        container.addView(slider)
        openDialog = DIALOG_CUSTOM_LEVEL
        workshopDialog()
            .setTitle("通知する残量")
            .setView(container)
            .setPositiveButton("追加") { _, _ ->
                onAdd(customLevelSliderValue)
            }
            .setNegativeButton("やめる", null)
            .setOnDismissListener {
                if (openDialog == DIALOG_CUSTOM_LEVEL) openDialog = null
            }
            .show()
    }

    // ---------- Tips (v0.3.22; feed form since v0.4.7) ----------

    /**
     * One tip in the feed: its group rides on the card as a tag
     * (the v0.3.22 group headings became per-card tags in the
     * v0.4.7 feed), and each card carries its own icon on a
     * group-coloured disc — the variation that makes the feed fun
     * to scroll, kept inside the theme's container roles and the
     * app's one solid state colour.
     */
    private data class TipUi(
        val title: String,
        val body: String,
        val group: String,
        val iconRes: Int,
        val discAttr: Int,
        val onDiscAttr: Int,
    )

    /**
     * The tips screen (third tab, コツ; v0.3.22, user request;
     * feed form since v0.4.7, user request: 「museのフィードみたい
     * に、スクロールしながらたのしく見れるように」): one card per
     * tip, flowing down one scrolling column. Nothing here
     * operates the device: no settings links, no switches. The
     * phone-to-phone procedures are spelled out in the body text
     * itself.
     *
     * Content discipline: only well-established facts, phrased at
     * the strength the platform documentation supports. Anything
     * model-dependent (wireless reverse charging above all) says
     * so in its own text instead of promising it works everywhere.
     * Keep each tip understandable when scrolled into view on its own.
     */
    private fun buildTips(): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pageInset, dp(16), pageInset, dp(16))
        }
        col.addView(sectionTitle("充電のコツ"))
        // v0.3.24 (noise audit): no intro line — it only restated
        // the title and the group headings below it.
        val primaryPair =
            com.google.android.material.R.attr.colorPrimaryContainer to
                com.google.android.material.R.attr.colorOnPrimaryContainer
        val tertiaryPair =
            com.google.android.material.R.attr.colorTertiaryContainer to
                com.google.android.material.R.attr.colorOnTertiaryContainer
        val coolPair = R.attr.colorMochiStateCool to R.attr.colorOnMochiStateCool
        val tips = listOf(
            TipUi(
                "スマホ同士をUSB-Cでつなぐ",
                "対応機種では、給電側のUSB設定で「接続先のデバイスを充電」をオンにします。" +
                    "項目がなければ説明書を確認し、電池アイコンで充電の向きを確かめてください。",
                "コンセントがないとき", R.drawable.ic_tip_cable, primaryPair.first, primaryPair.second,
            ),
            TipUi(
                "背面に置いてワイヤレス給電",
                "対応機種ではイヤホンや他のスマホに給電できます。" +
                    "Pixelでは設定の「バッテリー」で「バッテリーシェア」をオンにします。" +
                    "充電はゆっくりで、位置がずれると止まります。",
                "コンセントがないとき", R.drawable.ic_tip_wireless, primaryPair.first, primaryPair.second,
            ),
            TipUi(
                "車やパソコンのUSBを使う",
                "車のUSB端子や、ノートパソコン・タブレットのUSB-Cからも充電できます。" +
                    "コンセントより時間がかかることがあります。",
                "コンセントがないとき", R.drawable.ic_tip_car, primaryPair.first, primaryPair.second,
            ),
            TipUi(
                "通信を止めて消費を減らす",
                "連絡を受ける必要がないときは機内モードに。" +
                    "スマホを使わないなら、電源を切って充電する方法もあります。",
                "速く充電する", R.drawable.ic_tip_flight, tertiaryPair.first, tertiaryPair.second,
            ),
            TipUi(
                "急速充電に対応した組み合わせを選ぶ",
                "充電器とケーブルの両方が対応しているか確認します。" +
                    "安全のため、規格に合う製品を使ってください。",
                "速く充電する", R.drawable.ic_tip_bolt, tertiaryPair.first, tertiaryPair.second,
            ),
            TipUi(
                "普段は20〜80%を目安に",
                "満充電や空に近い状態が長く続くと、電池は劣化しやすくなります。" +
                    "機種によっては充電の上限を80%に止める設定もあります。",
                "電池を長持ちさせる", R.drawable.ic_tip_battery, coolPair.first, coolPair.second,
            ),
            TipUi(
                "熱くなったらひと休み",
                "充電しながらのゲームや動画など重い操作は、発熱と劣化のもとです。" +
                    "急速充電やワイヤレス充電も熱を持ちやすいので、急がない時は通常のケーブル充電が穏やかです。" +
                    "熱いと感じたら、ケースを外して休ませてください。",
                "電池を長持ちさせる", R.drawable.ic_tip_thermo, coolPair.first, coolPair.second,
            ),
            TipUi(
                "夜間は最適化充電を使う",
                "満充電のまま長時間つないでおくのも電池には負担です。" +
                    "対応機種ではアラームに合わせて満充電の時刻を調整できます。Pixelでは「アダプティブ充電」を確認してください。",
                "電池を長持ちさせる", R.drawable.ic_tip_moon, coolPair.first, coolPair.second,
            ),
        )
        tips.forEach { tip ->
            val c = tipCard(tip)
            withTopMargin(c, CARD_GAP)
            col.addView(c)
        }
        return ScrollView(this).apply { addView(col) }
    }

    /**
     * One feed card (v0.4.7): the shared quiet outlined card, a
     * head row — the tip's icon on its group's coloured disc, the
     * group tag over the title — and the body under it. The disc
     * is the rules stage dot's bigger sibling: colour lives in the
     * figure, text stays onSurface.
     */
    private fun tipCard(tip: TipUi): MaterialCardView {
        val c = card()
        val box = cardColumn(c)
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val disc = FrameLayout(this).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                shape = android.graphics.drawable.GradientDrawable.OVAL
                setColor(themeColor(tip.discAttr))
                setStroke(dp(1), themeColor(com.google.android.material.R.attr.colorOutlineVariant))
            }
        }
        val icon = android.widget.ImageView(this).apply {
            setImageResource(tip.iconRes)
            imageTintList = ColorStateList.valueOf(themeColor(tip.onDiscAttr))
            contentDescription = null
        }
        disc.addView(
            icon,
            FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER),
        )
        head.addView(disc, LinearLayout.LayoutParams(dp(40), dp(40)))
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        val tag = label(tip.group, taBodySmall, literalColor = colorPrimary, center = false)
        tag.setPadding(0, 0, 0, 0)
        texts.addView(tag)
        val title = label(tip.title, taTitleMedium, literalColor = colorOnSurface, center = false)
        title.setPadding(0, dp(4), 0, 0)
        ViewCompat.setAccessibilityHeading(title, true)
        texts.addView(title)
        head.addView(
            texts,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        box.addView(head)
        val body = label(tip.body, taBodyMedium, literalColor = colorOnSurface, center = false)
        body.setPadding(0, dp(8), 0, 0)
        box.addView(body)
        return c
    }
}
