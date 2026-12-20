package com.taigashinohara.mochimori

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import java.text.DateFormat
import java.util.Date

/**
 * Builds and pushes the home-screen widget's RemoteViews (v0.3.12).
 *
 * The judgement is [BatteryJudge] with exactly the inputs MainActivity
 * uses — the widget never re-implements the rules. The face is a still
 * Bitmap from [WidgetFaceRenderer]. Since v0.3.27 the still also
 * carries the checklist heat scene (HeatScene over the shared
 * ChecklistReader reads), judged the same way as the home screen.
 *
 * Since v0.4.10 the widget shows no state words at all: the face and
 * the level percent carry the state, matching the home screen, which
 * dropped its state title row in v0.4.9 (owner's decision, audit
 * NOISE_REVIEW_v0.4.8 §5 item 1). The state survives only in the
 * content description, so screen readers still hear it.
 *
 * Update timing (honest limits, also in DESIGN.md §9):
 *  - the system's widget schedule: every 30 min (updatePeriodMillis —
 *    1800000 is the platform minimum, it cannot be shorter),
 *  - whenever the app's own periodic battery check runs
 *    ([BatteryCheckReceiver], ~15 min), it calls [updateAll].
 * While the process is alive, MochiApp also listens for visible battery changes.
 */
object WidgetUpdater {

    private class PreparedUpdate(
        val faceBitmap: android.graphics.Bitmap,
        val nightBitmap: android.graphics.Bitmap?,
        val percentText: String,
        val contentDescription: String,
        val updatedText: String,
        val launchIntent: PendingIntent,
    )

    fun updateAll(context: Context, snapshot: BatterySnapshot? = null) {
        val mgr = AppWidgetManager.getInstance(context) ?: return
        val ids = mgr.getAppWidgetIds(ComponentName(context, MochiWidgetProvider::class.java))
        update(context, mgr, ids, snapshot)
    }

    fun update(context: Context, mgr: AppWidgetManager, ids: IntArray, snapshot: BatterySnapshot? = null) {
        if (ids.isEmpty()) return
        val prepared = prepare(context, snapshot ?: BatterySnapshot.read(context))
        for (id in ids) applyPrepared(context, mgr, id, prepared)
    }

    private fun prepare(context: Context, snap: BatterySnapshot): PreparedUpdate {
        val prefs = UserRules.read(context)
        val autoSaving = prefs.getBoolean("auto_saving", true)
        // The checklist reads come first: the judge's brightness
        // verdict needs the brightness mode from the same reads
        // (audit M-1), so both judgements below share one input.
        val checklistInput = ChecklistReader.read(
            context, snap,
            autoSavingEnabled = autoSaving,
        )
        val result = BatteryJudge.judge(
            BatteryJudge.Input(
                levelPercent = snap.levelPercent,
                tempC = if (snap.tempKnown) snap.tempC else 0f,
                brightness = snap.brightness,
                autoSavingEnabled = autoSaving,
                saverThresholdPercent = ProfileManager.THRESHOLD_PERCENT,
                charging = snap.charging,
                profileStatus = ProfileManager.status(context),
                canWriteSettings = snap.canWriteSettings,
                levelKnown = snap.levelKnown,
                brightnessAuto = checklistInput.brightnessAuto == true,
            ),
        )
        // Heat scene (v0.3.27): the still's burning → cooling
        // expression, judged from the same checklist reads as the
        // home screen (shared ChecklistReader + SavingChecklist,
        // limit items excluded) — the widget never judges
        // differently. The auto-saving flag is the same one this
        // updater already feeds the judge.
        val normalEntries = SavingChecklist.evaluateNormal(checklistInput)
        val scene = HeatScene.of(normalEntries, charging = snap.charging)
        val spokenStatus = spokenStatusText(result, snap.isHot)
        val updateTime = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())
        val levelText = if (snap.levelKnown) "残量 ${snap.levelPercent}%" else "残量を確認中"
        // Tap anywhere on the widget opens the app's home screen.
        val launch = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context, 0, launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return PreparedUpdate(
            faceBitmap = if (Build.VERSION.SDK_INT >= 31) {
                WidgetFaceRenderer.render(context, result.state, snap.levelPercent, scene, false)
            } else WidgetFaceRenderer.render(context, result.state, snap.levelPercent, scene),
            nightBitmap = if (Build.VERSION.SDK_INT >= 31) {
                WidgetFaceRenderer.render(context, result.state, snap.levelPercent, scene, true)
            } else null,
            percentText = if (snap.levelKnown) "${snap.levelPercent}%" else "--%",
            contentDescription = "$levelText、$spokenStatus、$updateTime 更新",
            updatedText = "$updateTime 更新",
            launchIntent = pi,
        )
    }

    // Preserve room for the face and percentage. The update time is always
    // part of the root description, including when the visual line is hidden.
    internal fun fitsTimestamp(widthDp: Int, heightDp: Int, fontScale: Float): Boolean =
        if (fontScale >= 1.4f) widthDp >= 144 && heightDp >= 180 else heightDp >= 150

    private fun applyPrepared(
        context: Context,
        mgr: AppWidgetManager,
        appWidgetId: Int,
        prepared: PreparedUpdate,
    ) {
        val views = RemoteViews(context.packageName, R.layout.widget_mochi)
        // Let the launcher choose the matching scene even after our process dies.
        if (Build.VERSION.SDK_INT >= 31 && prepared.nightBitmap != null) {
            views.setIcon(
                R.id.widget_face, "setImageIcon",
                Icon.createWithBitmap(prepared.faceBitmap), Icon.createWithBitmap(prepared.nightBitmap),
            )
        } else {
            views.setImageViewBitmap(R.id.widget_face, prepared.faceBitmap)
        }
        views.setTextViewText(R.id.widget_percent, prepared.percentText)
        views.setContentDescription(R.id.widget_root, prepared.contentDescription)
        views.setTextViewText(R.id.widget_updated, prepared.updatedText)
        val options = mgr.getAppWidgetOptions(appWidgetId)
        val showTime = fitsTimestamp(
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH),
            options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT),
            context.resources.configuration.fontScale,
        )
        views.setViewVisibility(R.id.widget_updated, if (showTime) View.VISIBLE else View.GONE)
        views.setOnClickPendingIntent(R.id.widget_root, prepared.launchIntent)
        mgr.updateAppWidget(appWidgetId, views)
    }

    /**
     * The spoken status for the widget's content description — the
     * only place state words remain on the widget (v0.4.10). It
     * follows the judge's title, and names the heat beside the
     * title when the battery is hot but heat is not itself the
     * verdict, mirroring the home screen's auxiliary heat line.
     * (The visible label this replaces had the same priority rule;
     * audit L-4.)
     */
    internal fun spokenStatusText(result: BatteryJudge.Result, isHot: Boolean): String =
        if (isHot && result.fixKind != BatteryJudge.FixKind.HEAT) {
            "発熱・${result.title}"
        } else result.title
}
