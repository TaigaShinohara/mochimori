package com.taigashinohara.mochimori

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import java.text.DateFormat
import java.util.Date
import androidx.core.content.ContextCompat

/**
 * Builds and pushes the home-screen widget's RemoteViews (v0.3.12).
 *
 * The judgement is [BatteryJudge] with exactly the inputs MainActivity
 * uses — the widget never re-implements the rules. The face is a still
 * Bitmap from [WidgetFaceRenderer]. Since v0.3.27 the still also
 * carries the checklist heat scene (HeatScene over the shared
 * ChecklistReader reads), judged the same way as the home screen.
 *
 * Update timing (honest limits, also in DESIGN.md §9):
 *  - the system's widget schedule: every 30 min (updatePeriodMillis —
 *    1800000 is the platform minimum, it cannot be shorter),
 *  - whenever the app's own periodic battery check runs
 *    ([BatteryCheckReceiver], ~15 min), it calls [updateAll].
 * There is no instant push: plugging in the charger does not refresh
 * the widget until the next scheduled moment.
 */
object WidgetUpdater {

    fun updateAll(context: Context) {
        val mgr = AppWidgetManager.getInstance(context) ?: return
        val ids = mgr.getAppWidgetIds(ComponentName(context, MochiWidgetProvider::class.java))
        for (id in ids) updateOne(context, mgr, id)
    }

    fun updateOne(context: Context, mgr: AppWidgetManager, appWidgetId: Int) {
        val prefs = UserRules.read(context)
        val snap = BatterySnapshot.read(context)
        // The checklist reads come first: the judge's brightness
        // verdict needs the brightness mode from the same reads
        // (audit M-1), so both judgements below share one input.
        val checklistInput = ChecklistReader.read(
            context, snap,
            autoSavingEnabled = prefs.getBoolean("auto_saving", true),
        )
        val result = BatteryJudge.judge(
            BatteryJudge.Input(
                levelPercent = snap.levelPercent,
                tempC = if (snap.tempKnown) snap.tempC else 0f,
                brightness = snap.brightness,
                autoSavingEnabled = prefs.getBoolean("auto_saving", true),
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
        val labelColorRes = when (result.state) {
            BatteryJudge.State.SAVING, BatteryJudge.State.CHARGING -> R.color.mochi_state_cool
            BatteryJudge.State.EMERGENCY -> R.color.m3_error
            BatteryJudge.State.UNKNOWN -> R.color.m3_onSurfaceVariant
            BatteryJudge.State.NOT_SAVING -> R.color.mochi_warning
        }
        val labelText = compactLabel(result)
        val spokenStatus = if (snap.isHot && result.fixKind != BatteryJudge.FixKind.HEAT) {
            "発熱・${result.title}"
        } else result.title
        val views = RemoteViews(context.packageName, R.layout.widget_mochi)
        views.setImageViewBitmap(
            R.id.widget_face,
            WidgetFaceRenderer.render(context, result.state, snap.levelPercent, scene),
        )
        views.setTextViewText(R.id.widget_label, labelText)
        views.setTextColor(R.id.widget_label, ContextCompat.getColor(context, labelColorRes))
        views.setTextViewText(
            R.id.widget_percent,
            if (snap.levelKnown) "${snap.levelPercent}%" else "--%",
        )
        val updateTime = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date())
        val levelText = if (snap.levelKnown) "残量 ${snap.levelPercent}%" else "残量を確認中"
        views.setContentDescription(R.id.widget_root, "$levelText、$spokenStatus、$updateTime 更新")
        views.setTextViewText(R.id.widget_updated, "$updateTime 更新")
        val height = mgr.getAppWidgetOptions(appWidgetId).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
        views.setViewVisibility(R.id.widget_updated, if (height >= 150) View.VISIBLE else View.GONE)
        // Tap anywhere on the widget opens the app's home screen.
        val launch = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context, 0, launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        views.setOnClickPendingIntent(R.id.widget_root, pi)
        mgr.updateAppWidget(appWidgetId, views)
    }

    /**
     * The widget's one-word label. It follows the judge's title —
     * which already folds heat in with the same priority as the
     * home screen — with only the widget's compact synonyms for
     * the two longest titles. Heat used to override everything
     * here, so a charging-and-hot battery read 「発熱」 on the
     * widget while the home screen's main label said 「充電中」
     * (audit L-4; DESIGN §9 requires the label to match home).
     * The spoken status still names the heat beside the title,
     * mirroring the home screen's auxiliary heat line.
     */
    internal fun compactLabel(result: BatteryJudge.Result): String = when {
        result.state == BatteryJudge.State.EMERGENCY -> "低残量"
        result.profileActive -> "節電中"
        else -> result.title
    }
}
