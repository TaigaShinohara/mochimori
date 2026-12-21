package com.taigashinohara.mochimori

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.ContextThemeWrapper
import androidx.core.graphics.ColorUtils
import com.google.android.material.color.MaterialColors
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * Static face for the home-screen widget (v0.3.12).
 *
 * A widget cannot host the animated custom View, so this renders ONE
 * still frame of the face into a Bitmap with plain Canvas calls.
 * State comes from [BatteryJudge] via the caller — this renderer never
 * judges anything itself.
 *
 * Uses the same day/night miniature, window and face as BatteryFaceView.
 */
object WidgetFaceRenderer {

    private enum class Kind { SAVING, HOT, CHARGING, UNKNOWN }

    // Virtual canvas the face is composed in; the bitmap is this space
    // scaled up. Square 160x160 matches widget_mochi.xml's 76dp x 76dp slot.
    private const val VW = 160f
    private const val VH = 160f

    fun render(
        context: Context,
        state: BatteryJudge.State,
        levelPercent: Int,
        scene: HeatScene.Scene? = null,
        darkTheme: Boolean = context.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES,
    ): Bitmap {
        val kind = when (state) {
            BatteryJudge.State.SAVING -> Kind.SAVING
            BatteryJudge.State.CHARGING -> Kind.CHARGING
            BatteryJudge.State.NOT_SAVING, BatteryJudge.State.EMERGENCY -> Kind.HOT
            BatteryJudge.State.UNKNOWN -> Kind.UNKNOWN
        }
        val density = context.resources.displayMetrics.density
        // 76dp x 76dp on screen, rendered at 2x for crispness.
        val pxW = (76f * density * 2f).toInt().coerceAtLeast(152)
        val pxH = (pxW * VH / VW).toInt()
        val bitmap = Bitmap.createBitmap(pxW, pxH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(pxW / VW, pxH / VH)
        draw(canvas, context, kind, levelPercent.coerceIn(0, 100), scene, darkTheme)
        return bitmap
    }

    private fun draw(canvas: Canvas, context: Context, kind: Kind, level: Int, scene: HeatScene.Scene?, darkTheme: Boolean) {
        val res = context.resources
        val themed = ContextThemeWrapper(context, R.style.Theme_MochiMori)

        fun attr(attrRes: Int, fallback: Int): Int =
            MaterialColors.getColor(themed, attrRes, fallback)

        // The liquid's accent: the theme's fixed state colours,
        // with the heat override the still has always had — while
        // a heat verdict exists, the liquid follows the heat
        // (HeatScene.liquidColor); charging keeps the plain cool
        // face. (The shell / cavity / outline colours this block
        // also resolved until v0.3.29 are retired: the body is a
        // photograph now.)
        var accent = when (kind) {
            Kind.SAVING, Kind.CHARGING ->
                HeatScene.liquidColor(0f)
            Kind.HOT ->
                attr(R.attr.colorMochiWarning, Color.rgb(0xE6, 0x51, 0x00))
            Kind.UNKNOWN -> attr(
                com.google.android.material.R.attr.colorOnSurfaceVariant,
                Color.rgb(0x90, 0x90, 0x90),
            )
        }
        val heat = scene?.liquidHeat
        if (heat != null && (kind == Kind.SAVING || kind == Kind.HOT)) {
            accent = HeatScene.liquidColor(heat)
        }

        val dio = DioramaScene.of(
            scene,
            charging = kind == Kind.CHARGING,
            saving = kind == Kind.SAVING,
            unknown = kind == Kind.UNKNOWN,
        )

        val spec = DioramaArt.miniature(darkTheme)
        val margin = 4f
        val bounds = DioramaArt.computeStageBounds(
            availLeft = margin,
            availTop = margin,
            availRight = VW - margin,
            availBottom = VH - margin,
            spec = spec,
        )
        val stage = RectF(bounds.left, bounds.top, bounds.right, bounds.bottom)
        val win = RectF()
        DioramaArt.computeWindowRect(stage, spec, win)
        val bodyW = stage.width() * spec.bodyWidthFrac
        val k = (bodyW / 156f).coerceAtLeast(0.32f)
        val u: (Float) -> Float = { v -> v * k }
        DioramaArt.drawStagePedestalShadow(canvas, stage, spec, darkTheme)
        drawLiquid(canvas, kind, level, accent, win, spec.winRadiusRatio, u)
        DioramaArt.drawInto(canvas, res, spec.bodyPart, stage)
        if (kind == Kind.CHARGING) {
            val h = win.height() * 0.58f
            DioramaArt.drawCentered(
                canvas, res, DioramaArt.Part.LIGHTNING,
                win.centerX(), win.centerY(), h, h,
            )
        }
        DioramaArt.drawStageFace(canvas, res, stage, spec, DioramaArt.Part.EYES_OPEN, dio.mouth)
    }

    /**
     * The still's liquid: fills the window from the bottom by
     * level, under one gentle still wave (per-state amplitude,
     * frozen phase — the recipe this renderer has always used),
     * with the live face's gradient stops, a few fixed-seed
     * bubbles and the bright meniscus line.
     */
    private fun drawLiquid(
        canvas: Canvas, kind: Kind, level: Int, accent: Int,
        win: RectF, radiusRatio: Float, u: (Float) -> Float,
    ) {
        if (win.width() <= 0f || win.height() <= 0f) return
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        val radius = win.width() * radiusRatio
        val clip = Path().apply { addRoundRect(win, radius, radius, Path.Direction.CW) }
        canvas.save()
        canvas.clipPath(clip)
        canvas.drawColor(0xFFD6E7EA.toInt())

        // Subtle glass cavity cylindrical shading (visible above liquid too)
        fill.shader = LinearGradient(
            win.left, 0f, win.right, 0f,
            intArrayOf(
                Color.argb(38, 10, 24, 38),
                Color.argb(8, 10, 24, 38),
                Color.TRANSPARENT,
                Color.argb(10, 10, 24, 38),
                Color.argb(44, 10, 24, 38),
            ),
            floatArrayOf(0f, 0.14f, 0.50f, 0.86f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawRect(win, fill)
        fill.shader = null

        val fillH = win.height() * (level / 100f)
        if (fillH > 0.5f) {
            val isWarm = Color.red(accent) > Color.blue(accent) + 25
            val lightTint = if (isWarm) Color.rgb(0xFF, 0xF2, 0xD8) else Color.rgb(0xE8, 0xF8, 0xFF)
            val baseAmp = when (kind) {
                Kind.HOT -> u(2.1f)
                Kind.CHARGING -> u(1.5f)
                Kind.SAVING -> u(1.1f)
                Kind.UNKNOWN -> 0f
            }
            val phase0 = 0.9f
            val kf1 = (2 * Math.PI / (win.width() * 0.9f)).toFloat()
            val kf2 = (2 * Math.PI / (win.width() * 0.45f)).toFloat()
            val baseY = win.bottom - fillH
            val depthH = win.width() * 0.065f
            val climbMax = u(2.0f)

            val steps = LIQUID_STEPS
            val xs = FloatArray(steps + 1)
            val fy = FloatArray(steps + 1)
            val by = FloatArray(steps + 1)
            for (i in 0..steps) {
                val t = i / steps.toFloat()
                val dx = win.width() * t
                val climb = -climbMax * LIQUID_CLIMB_EXP[i]
                xs[i] = win.left + dx
                fy[i] = baseY +
                    baseAmp * sin((dx * kf1 - phase0).toDouble()).toFloat() +
                    baseAmp * 0.45f * sin((dx * kf2 + phase0 * 0.63f + 1.7f).toDouble()).toFloat() + climb
                by[i] = baseY - depthH +
                    baseAmp * 0.80f * sin((dx * kf1 - phase0 + 1.55f).toDouble()).toFloat() +
                    baseAmp * 0.35f * sin((dx * kf2 + phase0 * 0.63f + 3.2f).toDouble()).toFloat() + climb * 0.75f
            }

            // Back liquid surface
            val backWave = Path().apply {
                moveTo(win.left - 2f, win.bottom + 2f)
                lineTo(win.left - 2f, by[0])
                for (i in 1..steps) lineTo(xs[i], by[i])
                lineTo(win.right + 2f, win.bottom + 2f)
                close()
            }
            fill.color = ColorUtils.setAlphaComponent(ColorUtils.blendARGB(accent, Color.BLACK, 0.14f), 145)
            canvas.drawPath(backWave, fill)
            fill.alpha = 255

            // Front liquid body (vertical depth + cylinder curvature + caustic glow)
            val wave = Path().apply {
                moveTo(win.left - 2f, win.bottom + 2f)
                lineTo(win.left - 2f, fy[0])
                for (i in 1..steps) lineTo(xs[i], fy[i])
                lineTo(win.right + 2f, win.bottom + 2f)
                close()
            }
            fill.shader = LinearGradient(
                0f, win.top, 0f, win.bottom,
                intArrayOf(
                    ColorUtils.blendARGB(accent, lightTint, 0.42f),
                    ColorUtils.blendARGB(accent, lightTint, 0.14f),
                    accent,
                    ColorUtils.blendARGB(accent, Color.BLACK, 0.34f),
                ),
                floatArrayOf(0f, 0.32f, 0.72f, 1f), Shader.TileMode.CLAMP,
            )
            canvas.drawPath(wave, fill)
            fill.shader = LinearGradient(
                win.left, 0f, win.right, 0f,
                intArrayOf(
                    Color.argb(72, 0, 10, 20),
                    Color.argb(62, 255, 255, 255),
                    Color.TRANSPARENT,
                    Color.TRANSPARENT,
                    Color.argb(44, 255, 255, 255),
                    Color.argb(82, 0, 10, 20),
                ),
                floatArrayOf(0f, 0.08f, 0.20f, 0.82f, 0.92f, 1f), Shader.TileMode.CLAMP,
            )
            canvas.drawPath(wave, fill)
            fill.shader = RadialGradient(
                win.left + win.width() * 0.48f, win.top + win.height() * 0.78f,
                maxOf(win.width() * 0.56f, 1f),
                intArrayOf(
                    ColorUtils.setAlphaComponent(ColorUtils.blendARGB(accent, lightTint, 0.72f), 85),
                    ColorUtils.setAlphaComponent(ColorUtils.blendARGB(accent, lightTint, 0.40f), 32),
                    Color.TRANSPARENT,
                ),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
            )
            canvas.drawPath(wave, fill)
            fill.shader = null

            // 3D Meniscus top surface ribbon
            val ribbon = Path().apply {
                moveTo(xs[0], by[0])
                for (i in 1..steps) lineTo(xs[i], by[i])
                for (i in steps downTo 0) lineTo(xs[i], fy[i])
                close()
            }
            fill.color = ColorUtils.setAlphaComponent(ColorUtils.blendARGB(accent, lightTint, 0.56f), 110)
            canvas.drawPath(ribbon, fill)
            fill.alpha = 255

            // 3D rim-lit specular bubbles
            if (kind != Kind.UNKNOWN && fillH > u(18f)) {
                val fillCol = ColorUtils.blendARGB(accent, Color.WHITE, 0.45f)
                val rimCol = ColorUtils.blendARGB(accent, Color.WHITE, 0.86f)
                stroke.strokeWidth = maxOf(u(0.7f), 0.7f)
                val seeds = BUBBLE_SEEDS
                val count = when (kind) {
                    Kind.HOT -> 12
                    Kind.CHARGING -> 8
                    else -> 4
                }
                for (i in 0 until count) {
                    val seed = seeds[i]
                    val xF = 0.08f + 0.84f * frac(seed * 7.31f + i * 0.3819f)
                    val yF = frac(seed * 3.97f + i * 0.618f)
                    val x = win.left + win.width() * xF
                    val idx = (xF * steps).toInt().coerceIn(0, steps)
                    val y = (win.bottom - u(4f)) - yF * (fillH - u(10f))
                    val r = u(0.9f + 1.4f * frac(seed * 3.7f))
                    if (y > fy[idx] + r + u(2f)) {
                        fill.color = fillCol
                        fill.alpha = 55
                        canvas.drawCircle(x, y, r, fill)
                        stroke.color = rimCol
                        stroke.alpha = 155
                        canvas.drawCircle(x, y, r, stroke)
                        fill.color = Color.WHITE
                        fill.alpha = 215
                        canvas.drawCircle(x - r * 0.32f, y - r * 0.32f, maxOf(0.5f, r * 0.30f), fill)
                    }
                }
                fill.alpha = 255
                stroke.alpha = 255
            }

            // Crisp bright front meniscus line
            val edge = Path().apply {
                moveTo(xs[0], fy[0])
                for (i in 1..steps) lineTo(xs[i], fy[i])
            }
            stroke.color = ColorUtils.blendARGB(accent, Color.WHITE, 0.80f)
            stroke.alpha = 235
            stroke.strokeWidth = u(2.0f)
            canvas.drawPath(edge, stroke)
            stroke.alpha = 255
        }

        // Front glass tube vertical highlights
        val glX = win.left + win.width() * 0.10f
        val glW = win.width() * 0.078f
        fill.shader = LinearGradient(
            0f, win.top, 0f, win.bottom,
            intArrayOf(Color.TRANSPARENT, Color.argb(84, 255, 255, 255), Color.argb(52, 255, 255, 255), Color.TRANSPARENT),
            floatArrayOf(0.05f, 0.18f, 0.80f, 0.94f), Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(
            RectF(glX, win.top + win.height() * 0.05f, glX + glW, win.bottom - win.height() * 0.07f),
            glW * 0.5f, glW * 0.5f, fill,
        )
        val grX = win.right - win.width() * 0.12f
        val grW = win.width() * 0.034f
        fill.shader = LinearGradient(
            0f, win.top, 0f, win.bottom,
            intArrayOf(Color.TRANSPARENT, Color.argb(46, 255, 255, 255), Color.argb(28, 255, 255, 255), Color.TRANSPARENT),
            floatArrayOf(0.08f, 0.24f, 0.78f, 0.92f), Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(
            RectF(grX, win.top + win.height() * 0.09f, grX + grW, win.bottom - win.height() * 0.09f),
            grW * 0.5f, grW * 0.5f, fill,
        )
        fill.shader = null
        canvas.restore()
    }

    private fun frac(v: Float): Float = v - kotlin.math.floor(v)

    private const val LIQUID_STEPS = 28
    private val LIQUID_CLIMB_EXP = FloatArray(LIQUID_STEPS + 1) { i ->
        val t = i / LIQUID_STEPS.toFloat()
        exp((-min(t, 1f - t) / 0.06f).toDouble()).toFloat()
    }
    private val BUBBLE_SEEDS = floatArrayOf(
        0.11f, 0.53f, 0.83f, 0.31f, 0.67f, 0.23f, 0.97f, 0.41f, 0.19f, 0.73f, 0.59f, 0.37f,
    )
    private val COOL_OBJECTS = HeatScene.CoolObject.values()
}
