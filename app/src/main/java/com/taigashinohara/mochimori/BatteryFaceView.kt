package com.taigashinohara.mochimori

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import androidx.core.graphics.ColorUtils
import com.google.android.material.color.MaterialColors
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The home and onboarding miniature shares its stage, window and face
 * geometry with [WidgetFaceRenderer]. The live view also responds to tilt,
 * animates the liquid and blinks. Keep the liquid behind the transparent
 * window and the charging bolt above it in both day and night scenes.
 *
 * Colours are resolved from the theme's fixed state roles, so Dynamic
 * Color never changes what the faces mean. State is never carried by
 * colour alone: the mouth's shape and the liquid's motion differ too.
 *
 * Performance: all Paints/Paths are fields and reused; gradients are
 * built in onSizeChanged only; particles are a fixed small set computed
 * from deterministic per-index offsets (no allocation in onDraw).
 */
class BatteryFaceView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    var saving: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            onStateChanged()
        }
    /** Charging face: cool colours + the bolt (the only state with a bolt). */
    var charging: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            onStateChanged()
        }
    /** Unknown state: neutral grey face, never a guessed verdict (R7). */
    var unknownState: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            onStateChanged()
        }
    var levelPercent: Int = 80
        set(value) {
            val clamped = value.coerceIn(0, 100)
            if (field == clamped) return
            field = clamped
            liquidSim.setFillLevel(field / 100f)
            updateDescription()
            invalidate()
        }

    /**
     * Motion-synced haptic feedback (v0.3.5, user request). Set from the
     * "haptics" rule pref by MainActivity; defaults to false here so the
     * view never buzzes unless the screen explicitly enables it.
     */
    var hapticsEnabled: Boolean = false

    /**
     * The burning → cooling scene (v0.3.27), decided by [HeatScene]
     * from the normal checklist's verdicts and set by MainActivity.
     * Null (never set) keeps the plain v0.3.23 face; a scene whose
     * heat is null (nothing could be judged) does the same, except
     * that its earned cooling objects still show.
     */
    var heatScene: HeatScene.Scene? = null
        set(value) {
            if (field == value) return
            field = value
            if (lastW > 0 && lastH > 0) {
                val spec = DioramaArt.miniature(isDarkTheme())
                if (spec != activeSpec) updateGeometry(lastW, lastH, spec)
            }
            invalidate()
        }

    private fun currentDecision(kind: FaceKind): DioramaScene.Decision = DioramaScene.of(
        heatScene,
        charging = kind == FaceKind.CHARGING,
        saving = kind == FaceKind.SAVING,
        unknown = kind == FaceKind.UNKNOWN,
    )

    private enum class FaceKind { SAVING, HOT, CHARGING, UNKNOWN }

    private fun currentKind(): FaceKind = when {
        unknownState -> FaceKind.UNKNOWN
        charging -> FaceKind.CHARGING
        saving -> FaceKind.SAVING
        else -> FaceKind.HOT
    }

    // ---- Motion state (M3: emphasized easing, medium durations) ----
    private var phase = 0f
    private var animator: ValueAnimator? = null
    private var animatorMode = -1 // 0 hot, 1 charging, 2 saving — restart when it changes

    private var targetKind = currentKind()
    private var fromKind: FaceKind? = null
    private var transT = 1f
    private var transAnimator: ValueAnimator? = null
    private var enterT = 1f
    private var enterAnimator: ValueAnimator? = null
    private var hasEntered = false
    /** Set by the host when this instance replaces a face whose
     *  entrance already played in the same activity (transition
     *  review M-4): the screen is rebuilt on every navigation, and
     *  the entrance crossfade is a first-arrival gesture, not a
     *  per-rebuild one. */
    var entranceAlreadyPlayed: Boolean = false

    // ---- Haptics state (v0.3.5): phase tracking for pulse timing. ----
    private var lastPhase = 0f
    private var pulseLoop = 0
    private var vibrator: Vibrator? = null
    private var vibratorChecked = false

    // ---- Tilt / sloshing & shallow-water fluid engine ----
    // The accelerometer needs no permission (SENSOR_DELAY_GAME is ~50 Hz,
    // well below the 200 Hz HIGH_SAMPLING_RATE_SENSORS platform cap).
    // Readings feed [LiquidPhysics] (shallow-water solver + wall-impact
    // splash jets + airborne/wall-clinging droplets + advected bubbles).
    private var sensorManager: SensorManager? = null
    private var accelSensor: Sensor? = null
    private var sensorChecked = false
    private var sensorRegistered = false
    private var gravX = 0f
    private var gravY = 9.81f
    private var gravZ = 0f
    private var tiltTarget = 0f
    private var sloshAngle = 0f
    private var lastFrameNanos = 0L

    private var linAccelX = 0f
    private var linAccelY = 0f
    private var splashEnergy = 0f // 0 calm … 1 full splash
    private var splashClock = 0f // seconds of animation time; drives diorama & blink
    private var splashHapticCoolNanos = 0L // refractory so splash pulses never machine-gun

    private val liquidSim = LiquidPhysics(SURFACE_STEPS).apply { reset(0.80f) }
    private val dropRect = RectF() // scratch for droplet drawing

    private val sensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            // Low-pass filter: keeps gravity, drops hand jitter.
            val a = 0.14f
            gravX += a * (event.values[0] - gravX)
            gravY += a * (event.values[1] - gravY)
            gravZ += a * (event.values[2] - gravZ)
            // Linear acceleration (shakes & sharp lateral flicks) drives
            // inertial sloshing and wall-impact splashes in LiquidPhysics.
            linAccelX = event.values[0] - gravX
            linAccelY = event.values[1] - gravY
            // In-plane magnitude factor: ~1 held upright, ~0 lying flat.
            val mag = sqrt(gravX * gravX + gravY * gravY) / 9.81f
            val factor = min(1f, mag)
            tiltTarget = (atan2(-gravX.toDouble(), gravY.toDouble()).toFloat() * factor)
                .coerceIn(-0.95f, 0.95f)
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private fun ensureSensor() {
        if (sensorChecked) return
        sensorChecked = true
        try {
            sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
            accelSensor = sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        } catch (e: Exception) {
            sensorManager = null
            accelSensor = null
        }
    }

    /** Registered only while the face is on screen; see lifecycle below. */
    private fun registerSensor() {
        if (sensorRegistered || motionReduced()) return
        ensureSensor()
        val sm = sensorManager ?: return
        val sensor = accelSensor ?: return // no accelerometer: ambient waves only
        try {
            // SENSOR_DELAY_GAME (~50 Hz) is well below the 200 Hz platform cap,
            // so no HIGH_SAMPLING_RATE_SENSORS permission is involved, while
            // capturing quick shakes and wall slams cleanly.
            if (sm.registerListener(sensorListener, sensor, SensorManager.SENSOR_DELAY_GAME)) {
                sensorRegistered = true
            }
        } catch (e: Exception) {
            // Sensor is decoration: never let it break the face.
        }
    }

    private fun unregisterSensor() {
        if (!sensorRegistered) return
        sensorRegistered = false
        try {
            sensorManager?.unregisterListener(sensorListener)
        } catch (e: Exception) {
            // Already gone: fine.
        }
        // Come to rest level instead of freezing mid-tilt.
        tiltTarget = 0f
        linAccelX = 0f
        linAccelY = 0f
    }

    /**
     * Advances [LiquidPhysics] using the real animator frame interval.
     */
    private fun stepSlosh(nowNanos: Long) {
        if (lastFrameNanos == 0L) {
            lastFrameNanos = nowNanos
            return
        }
        val dt = ((nowNanos - lastFrameNanos) / 1e9f).coerceIn(0.001f, 0.05f)
        lastFrameNanos = nowNanos
        splashClock += dt

        val kind = targetKind
        val heatActivity = heatScene?.takeIf { it.heat != null }?.particleActivity
        val bubbleCount: Int
        val bubbleRate: Float
        when {
            kind == FaceKind.UNKNOWN -> { bubbleCount = 0; bubbleRate = 0f }
            kind != FaceKind.CHARGING && heatActivity != null -> {
                bubbleCount = heatBubbleCount(heatActivity)
                bubbleRate = 0.35f + 1.05f * heatActivity
            }
            kind == FaceKind.HOT -> { bubbleCount = BUBBLE_COUNTS[0]; bubbleRate = 1.4f }
            kind == FaceKind.CHARGING -> { bubbleCount = BUBBLE_COUNTS[1]; bubbleRate = 0.9f }
            else -> { bubbleCount = BUBBLE_COUNTS[2]; bubbleRate = 0.35f }
        }
        val aspect = if (innerRect.width() > 0f) {
            (innerRect.height() / innerRect.width()).coerceIn(0.8f, 3.0f)
        } else {
            1.72f
        }
        liquidSim.step(
            dtSeconds = dt,
            tiltRad = tiltTarget,
            lateralAccelNorm = linAccelX,
            verticalAccelNorm = linAccelY,
            liveliness = splashScale(),
            bubbleCount = bubbleCount,
            bubbleRate = bubbleRate,
            aspect = aspect,
        )
        // Decay linear impulse between sensor callbacks
        val decay = (1f - min(1f, dt * 8f))
        linAccelX *= decay
        linAccelY *= decay
        sloshAngle = liquidSim.effectiveTilt
        splashEnergy = liquidSim.splashEnergy
        maybeSplashHaptic(nowNanos)
    }

    /** Splash strength for the current face: the cool face stays calm, hot splashes freely. */
    private fun splashScale(): Float = when (targetKind) {
        FaceKind.SAVING -> 0.55f
        FaceKind.CHARGING -> 0.75f
        FaceKind.HOT -> 1.0f
        FaceKind.UNKNOWN -> 0f
    }

    private fun splashLevel(): Float = splashEnergy

    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density

    // ---- State colours from the theme's fixed state roles (fallbacks are
    // the art-direction literals, used only if a theme lacks the attrs).
    // Since v0.4.0 these colours feed ONLY the liquid (the shell,
    // cavity, cap and bolt they used to paint are in the body
    // photograph now).
    private val cool = HeatScene.liquidColor(0f)
    private val hot = MaterialColors.getColor(context, R.attr.colorMochiWarning, Color.rgb(0xE6, 0x51, 0x00))
    private val neutral = MaterialColors.getColor(
        context, com.google.android.material.R.attr.colorOnSurfaceVariant, Color.rgb(0x90, 0x90, 0x90),
    )

    /** One state's palette: liquid depth gradient, 3D meniscus tints, and caustic glow. */
    private inner class Palette(var accent: Int) {
        var liquid: Shader? = null
        var caustic: Shader? = null
        var backLiquidColor: Int = Color.TRANSPARENT
        var meniscusFillColor: Int = Color.TRANSPARENT
        var backEdgeColor: Int = Color.TRANSPARENT
        var underEdgeColor: Int = Color.TRANSPARENT
        var frontEdgeColor: Int = Color.TRANSPARENT
        var dropBodyColor: Int = Color.TRANSPARENT
        var dropRimColor: Int = Color.TRANSPARENT
        var bubbleFillColor: Int = Color.TRANSPARENT
        var bubbleRimColor: Int = Color.TRANSPARENT

        fun build(inner: RectF) {
            if (inner.width() <= 0f || inner.height() <= 0f) return
            // Warm liquids blend toward warm sunlight (#FFF2D8) instead of
            // pure white so deep reds stay amber-translucent rather than pink.
            val isWarm = Color.red(accent) > Color.blue(accent) + 25
            val lightTint = if (isWarm) Color.rgb(0xFF, 0xF2, 0xD8) else Color.rgb(0xE8, 0xF8, 0xFF)
            val topCol = ColorUtils.blendARGB(accent, lightTint, 0.42f)
            val upperMid = ColorUtils.blendARGB(accent, lightTint, 0.14f)
            val deepCol = ColorUtils.blendARGB(accent, Color.BLACK, 0.34f)
            liquid = LinearGradient(
                0f, inner.top, 0f, inner.bottom,
                intArrayOf(topCol, upperMid, accent, deepCol),
                floatArrayOf(0f, 0.32f, 0.72f, 1f), Shader.TileMode.CLAMP,
            )
            backLiquidColor = ColorUtils.setAlphaComponent(
                ColorUtils.blendARGB(accent, Color.BLACK, 0.14f), 145,
            )
            meniscusFillColor = ColorUtils.setAlphaComponent(
                ColorUtils.blendARGB(accent, lightTint, 0.56f), 110,
            )
            backEdgeColor = ColorUtils.blendARGB(accent, Color.WHITE, 0.55f)
            underEdgeColor = ColorUtils.blendARGB(accent, Color.BLACK, 0.35f)
            frontEdgeColor = ColorUtils.blendARGB(accent, Color.WHITE, 0.80f)
            dropBodyColor = ColorUtils.blendARGB(accent, Color.WHITE, 0.30f)
            dropRimColor = frontEdgeColor
            bubbleFillColor = ColorUtils.blendARGB(accent, Color.WHITE, 0.45f)
            bubbleRimColor = ColorUtils.blendARGB(accent, Color.WHITE, 0.86f)
            val cx = inner.left + inner.width() * 0.48f
            val cy = inner.top + inner.height() * 0.78f
            val rad = maxOf(inner.width() * 0.56f, 1f)
            caustic = RadialGradient(
                cx, cy, rad,
                intArrayOf(
                    ColorUtils.setAlphaComponent(ColorUtils.blendARGB(accent, lightTint, 0.72f), 85),
                    ColorUtils.setAlphaComponent(ColorUtils.blendARGB(accent, lightTint, 0.40f), 32),
                    Color.TRANSPARENT,
                ),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP,
            )
        }
    }

    private val coolPalette = Palette(cool)
    private val hotPalette = Palette(hot)
    private val neutralPalette = Palette(neutral)

    /**
     * The heat palette (v0.3.27): while a heat verdict exists, the
     * saving / not-saving faces take their accent from the heat
     * (HeatScene.liquidColor — pale blue → pale peach → deep red).
     * The accent is cached so the liquid shader is rebuilt only
     * when the colour actually moves.
     */
    private val heatPalette = Palette(cool)
    private var heatAccentCache: Int? = null

    private fun paletteFor(kind: FaceKind): Palette {
        if (kind == FaceKind.SAVING || kind == FaceKind.HOT) {
            val heat = heatScene?.liquidHeat
            if (heat != null) {
                val accent = HeatScene.liquidColor(heat)
                if (accent != heatAccentCache) {
                    heatAccentCache = accent
                    heatPalette.accent = accent
                    if (innerRect.width() > 0f) {
                        heatPalette.build(innerRect)
                    }
                }
                return heatPalette
            }
        }
        return when (kind) {
            FaceKind.SAVING, FaceKind.CHARGING -> coolPalette
            FaceKind.HOT -> hotPalette
            FaceKind.UNKNOWN -> neutralPalette
        }
    }

    // ---- Shared optical shaders for the glass tube & cylinder shading ----
    private var cavityCylShader: Shader? = null
    private var liquidCylShader: Shader? = null
    private var glassLeftShader: Shader? = null
    private var glassRightShader: Shader? = null

    private fun buildGlassShaders(inner: RectF) {
        if (inner.width() <= 0f || inner.height() <= 0f) return
        cavityCylShader = LinearGradient(
            inner.left, 0f, inner.right, 0f,
            intArrayOf(
                Color.argb(38, 10, 24, 38),
                Color.argb(8, 10, 24, 38),
                Color.TRANSPARENT,
                Color.argb(10, 10, 24, 38),
                Color.argb(44, 10, 24, 38),
            ),
            floatArrayOf(0f, 0.14f, 0.50f, 0.86f, 1f), Shader.TileMode.CLAMP,
        )
        // Cylinder curvature shadow + thin bright glass-wall refraction rims
        liquidCylShader = LinearGradient(
            inner.left, 0f, inner.right, 0f,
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
        glassLeftShader = LinearGradient(
            0f, inner.top, 0f, inner.bottom,
            intArrayOf(
                Color.TRANSPARENT,
                Color.argb(86, 255, 255, 255),
                Color.argb(54, 255, 255, 255),
                Color.TRANSPARENT,
            ),
            floatArrayOf(0.05f, 0.18f, 0.80f, 0.94f), Shader.TileMode.CLAMP,
        )
        glassRightShader = LinearGradient(
            0f, inner.top, 0f, inner.bottom,
            intArrayOf(
                Color.TRANSPARENT,
                Color.argb(48, 255, 255, 255),
                Color.argb(30, 255, 255, 255),
                Color.TRANSPARENT,
            ),
            floatArrayOf(0.08f, 0.24f, 0.78f, 0.92f), Shader.TileMode.CLAMP,
        )
    }

    // ---- Paints (reused). Only the liquid still paints with
    // these: since v0.4.0 everything else is a diorama image
    // (DioramaArt has its own bitmap paint).
    private val liquidPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val liquidEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val bubblePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val bubbleRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    // ---- Paths (reused; rewound each use, never allocated in onDraw).
    private val wavePath = Path()
    private val backWavePath = Path()
    private val ribbonPath = Path()
    private val edgePath = Path()
    private val underEdgePath = Path()
    private val backEdgePath = Path()
    private val glintPath = Path()
    private val clipPath = Path()
    private val glassRect = RectF() // scratch rect (glass highlight bar)

    // ---- Geometry cached in onSizeChanged.
    /** Slot height relative to the full-size 320dp slot (v0.3.19):
     *  1 at 320dp and above, shrinking with the slot; decorative
     *  sizes scale by it so the face keeps its proportions. */
    private var sizeScale = 1f
    private val bodyRect = RectF()
    private val stageRect = RectF()
    private val innerRect = RectF()
    private val layerRect = RectF()
    private var activeSpec: DioramaArt.StageSpec = DioramaArt.STAGE_GRASS
    private var lastW = 0
    private var lastH = 0

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        lastW = w
        lastH = h
        val spec = DioramaArt.miniature(isDarkTheme())
        updateGeometry(w, h, spec)
    }

    private fun updateGeometry(w: Int, h: Int, spec: DioramaArt.StageSpec) {
        sizeScale = (h / density / 320f).coerceIn(0.45f, 1f)
        layerRect.set(0f, 0f, w.toFloat(), h.toFloat())
        activeSpec = spec
        val stageDp = stageRectDp(w / density, h / density, spec)
        stageRect.set(
            stageDp.left * density, stageDp.top * density,
            stageDp.right * density, stageDp.bottom * density,
        )
        bodyRect.set(stageRect)
        DioramaArt.computeWindowRect(stageRect, spec, innerRect)
        buildGlassShaders(innerRect)
        coolPalette.build(innerRect)
        hotPalette.build(innerRect)
        neutralPalette.build(innerRect)
        heatPalette.build(innerRect)
    }

    /** Spoken description of the face itself (R9). */
    private fun updateDescription() {
        contentDescription = when {
            unknownState -> "バッテリー。状態を確認中です"
            charging -> "充電中のバッテリー。残量 $levelPercent パーセント"
            saving -> "バッテリー。節電できています。残量 $levelPercent パーセント"
            else -> "バッテリー。節電できていません。残量 $levelPercent パーセント"
        }
    }

    private var motionReducedCached: Boolean? = null

    private fun refreshMotionReduced(): Boolean {
        val reduced = try {
            android.provider.Settings.Global.getFloat(
                context.contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        } catch (e: Exception) {
            false
        }
        motionReducedCached = reduced
        return reduced
    }

    /** True when the user asked the OS to reduce motion (animator scale 0). */
    private fun motionReduced(): Boolean = motionReducedCached ?: refreshMotionReduced()

    /** M3 emphasized easing: cubic-bezier(0.2, 0.0, 0, 1.0). */
    private fun emphasized() = EMPHASIZED_INTERPOLATOR

    private fun isVisibleForAnimation(): Boolean =
        isAttachedToWindow && windowVisibility == View.VISIBLE && visibility == View.VISIBLE

    private fun onStateChanged() {
        val newKind = currentKind()
        if (newKind != targetKind) {
            val old = targetKind
            targetKind = newKind
            if (isAttachedToWindow && hasEntered && !motionReduced()) {
                // Crossfade + slight scale between faces (M3 medium, emphasized).
                fromKind = old
                transT = 0f
                transAnimator?.cancel()
                transAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 350L
                    interpolator = emphasized()
                    addUpdateListener { transT = it.animatedValue as Float; invalidate() }
                    addListener(object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            fromKind = null; transT = 1f; invalidate()
                        }
                    })
                    start()
                }
            } else {
                fromKind = null; transT = 1f
            }
        }
        updateAnimator()
        updateDescription()
        invalidate()
    }

    private fun updateAnimator() {
        val mode = when (targetKind) {
            FaceKind.UNKNOWN -> -1
            FaceKind.HOT -> 0
            FaceKind.CHARGING -> 1
            FaceKind.SAVING -> 2
        }
        if (mode >= 0 && isVisibleForAnimation() && !motionReduced()) {
            if (animator == null || animatorMode != mode) {
                animator?.cancel()
                animatorMode = mode
                lastPhase = 0f
                pulseLoop = 0
                lastFrameNanos = 0L
                animator = ValueAnimator.ofFloat(0f, (2 * Math.PI).toFloat()).apply {
                    duration = when (mode) {
                        0 -> 1500L // hot face: lively waves
                        1 -> 2600L // charging pulse: slow
                        else -> 6800L // cool face: one slow, quiet loop
                    }
                    repeatCount = ValueAnimator.INFINITE
                    interpolator = LinearInterpolator()
                    addUpdateListener { anim ->
                        val newPhase = anim.animatedValue as Float
                        maybeHapticPulse(newPhase)
                        phase = newPhase
                        stepSlosh(System.nanoTime())
                        invalidate()
                    }
                    start()
                }
            } else if (animator?.isPaused == true) {
                lastFrameNanos = 0L
                animator?.resume()
            }
        } else {
            animator?.cancel(); animator = null; animatorMode = -1
        }
    }

    // ---------------- Haptics (v0.3.5, user request) ----------------
    //
    // One very weak pulse per animation loop, fired at the moment the
    // motion peaks. The same phase drives the liquid's surface waves and
    // the waves' growth, so the pulse lands on the liquid's biggest
    // sway / wave peak:
    //   hot face (mode 0, ~1.5 s): at the wave "grow" peak (phase = π/4),
    //     with a small per-loop jitter so the rhythm never feels mechanical,
    //     and a slight per-loop amplitude variation for the same reason.
    //   charging (mode 1, ~2.6 s): at the glow pulse peak (phase = π/2).
    //   cool (mode 2, ~6.8 s): at the breath peak (phase = π), weakest.
    // Pulses only ever originate from the animator's update callback, so
    // they stop on their own when the animator stops: view detached (tab
    // change), motion reduced (animator never starts), or frames paused.
    // fireHapticPulse additionally re-checks visibility at fire time.

    private fun maybeHapticPulse(newPhase: Float) {
        if (newPhase < lastPhase) pulseLoop++ // wrapped into a new loop
        val threshold = pulseThreshold()
        if (threshold >= 0f && lastPhase < threshold && newPhase >= threshold) {
            fireHapticPulse()
        }
        lastPhase = newPhase
    }

    private fun pulseThreshold(): Float = when (animatorMode) {
        0 -> (Math.PI / 4 + (frac(pulseLoop * 0.618f) - 0.5f) * 0.6f).toFloat()
        1 -> (Math.PI / 2).toFloat()
        2 -> Math.PI.toFloat()
        else -> -1f
    }

    /**
     * Every haptic stop condition in one place (v0.3.5 spec): the rule
     * switch, reduced motion, the face actually being on screen
     * (attached, window visible, shown), a vibrator that exists, and
     * the OS haptic-feedback setting. Returns the vibrator when a
     * pulse may fire, null when it must stay silent.
     */
    private fun hapticsAllowed(): Vibrator? {
        if (!hapticsEnabled || motionReduced()) return null
        if (!isAttachedToWindow || windowVisibility != View.VISIBLE || !isShown) return null
        val vib = vibrator() ?: return null
        return try {
            if (!vib.hasVibrator()) return null
            // Respect the OS haptic-feedback setting: stay silent when off.
            val osHapticsOn = try {
                android.provider.Settings.System.getInt(
                    context.contentResolver,
                    android.provider.Settings.System.HAPTIC_FEEDBACK_ENABLED,
                    1,
                ) == 1
            } catch (e: Exception) {
                true
            }
            if (osHapticsOn) vib else null
        } catch (e: Exception) {
            null
        }
    }

    private fun fireHapticPulse() {
        val vib = hapticsAllowed() ?: return
        try {
            // Deliberately low amplitudes (of 255). Devices without
            // amplitude control get a much shorter duration instead, so the
            // pulse stays a whisper either way.
            val ampControl = vib.hasAmplitudeControl()
            val (durationMs, amplitude) = when (animatorMode) {
                0 -> if (ampControl) {
                    32L to 44 + (frac(pulseLoop * 0.618f) * 12).toInt() // 44..56
                } else {
                    18L to VibrationEffect.DEFAULT_AMPLITUDE
                }
                1 -> if (ampControl) 30L to 30 else 16L to VibrationEffect.DEFAULT_AMPLITUDE
                else -> if (ampControl) 24L to 20 else 12L to VibrationEffect.DEFAULT_AMPLITUDE
            }
            vib.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
        } catch (e: Exception) {
            // Haptics are decoration: never let them break the face.
        }
    }

    /**
     * Splash-synced haptics (v0.3.8): when the splash energy crosses
     * its peak band, one pulse lands on the liquid's biggest sway /
     * bounce-back moment. Amplitude scales with the (state-scaled)
     * splash energy and stays in the same whisper band as the loop
     * pulses (≤76 of 255, vs the flame loop's 44–56); a ~450ms
     * refractory keeps shakes from turning into a buzz-saw. Devices
     * without amplitude control get a short fixed pulse instead.
     */
    private fun maybeSplashHaptic(nowNanos: Long) {
        val level = maxOf(splashLevel(), liquidSim.lastWallImpact.coerceAtMost(1f))
        if (level < 0.42f) return
        if (nowNanos - splashHapticCoolNanos < 380_000_000L) return
        val vib = hapticsAllowed() ?: return
        splashHapticCoolNanos = nowNanos
        try {
            if (vib.hasAmplitudeControl()) {
                val amp = (34f + 42f * level).toInt().coerceIn(34, 76)
                vib.vibrate(VibrationEffect.createOneShot(36L, amp))
            } else {
                vib.vibrate(VibrationEffect.createOneShot(20L, VibrationEffect.DEFAULT_AMPLITUDE))
            }
        } catch (e: Exception) {
            // Haptics are decoration: never let them break the face.
        }
    }

    private fun vibrator(): Vibrator? {
        if (!vibratorChecked) {
            vibratorChecked = true
            vibrator = try {
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } catch (e: Exception) {
                null
            }
        }
        return vibrator
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        refreshMotionReduced()
        updateAnimator()
        registerSensor()
        if (!hasEntered) {
            hasEntered = true
            if (!motionReduced() && !entranceAlreadyPlayed) {
                // Gentle entrance: fade + slight scale (M3 short/medium, emphasized).
                enterT = 0f
                enterAnimator?.cancel()
                enterAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                    duration = 250L
                    interpolator = emphasized()
                    addUpdateListener { enterT = it.animatedValue as Float; invalidate() }
                    start()
                }
            } else {
                enterT = 1f
            }
        }
    }

    override fun onDetachedFromWindow() {
        animator?.cancel(); animator = null; animatorMode = -1
        transAnimator?.cancel(); enterAnimator?.cancel()
        // Leaving the screen stops the tilt sensor and haptics immediately.
        unregisterSensor()
        try {
            vibrator?.cancel()
        } catch (e: Exception) {
            // Nothing to stop, or no vibrator: fine.
        }
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == View.VISIBLE) {
            refreshMotionReduced()
            registerSensor()
            updateAnimator()
        } else {
            // Backgrounded: stop sampling and pause animation so
            // a battery-saving app never burns CPU/GPU off-screen.
            unregisterSensor()
            animator?.pause()
            lastFrameNanos = 0L
        }
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == View.VISIBLE) {
            if (isVisibleForAnimation()) {
                registerSensor()
                updateAnimator()
            }
        } else {
            unregisterSensor()
            animator?.pause()
            lastFrameNanos = 0L
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = bodyRect.centerX()
        val cy = bodyRect.centerY()

        // Entrance transform (whole face).
        if (enterT < 1f) {
            val s = 0.98f + 0.02f * enterT
            canvas.save()
            canvas.scale(s, s, cx, cy)
            canvas.saveLayerAlpha(layerRect, (140 + 115 * enterT).toInt(), Canvas.ALL_SAVE_FLAG)
            drawFace(canvas, targetKind)
            canvas.restore()
            canvas.restore()
            return
        }

        val from = fromKind
        if (from != null && transT < 1f) {
            // Outgoing face fades out; incoming face fades in while growing
            // from 97% — a crossfade with a slight scale (M3 state change).
            canvas.saveLayerAlpha(layerRect, ((1f - transT) * 255).toInt(), Canvas.ALL_SAVE_FLAG)
            drawFace(canvas, from)
            canvas.restore()
            canvas.save()
            val s = 0.97f + 0.03f * transT
            canvas.scale(s, s, cx, cy)
            canvas.saveLayerAlpha(layerRect, (transT * 255).toInt(), Canvas.ALL_SAVE_FLAG)
            drawFace(canvas, targetKind)
            canvas.restore()
            canvas.restore()
        } else {
            drawFace(canvas, targetKind)
        }
    }

    private fun isDarkTheme(): Boolean =
        (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES

    private fun drawFace(canvas: Canvas, kind: FaceKind) {
        val palette = paletteFor(kind)
        val dio = currentDecision(kind)
        val spec = DioramaArt.miniature(isDarkTheme())
        if (spec != activeSpec && lastW > 0 && lastH > 0) {
            updateGeometry(lastW, lastH, spec)
        }
        val dark = isDarkTheme()
        DioramaArt.drawStagePedestalShadow(canvas, stageRect, spec, dark)
        drawLiquid(canvas, palette, kind)
        DioramaArt.drawInto(canvas, resources, spec.bodyPart, stageRect)
        if (kind == FaceKind.CHARGING) {
            drawLightning(canvas)
        }
        val eyes = if (blinkScale() < 0.55f) DioramaArt.Part.EYES_CLOSED else DioramaArt.Part.EYES_OPEN
        DioramaArt.drawStageFace(canvas, resources, stageRect, spec, eyes, dio.mouth)
    }

    /** The charging marker: the lightning part over the window,
     *  breathing very slightly on the animation clock. */
    private fun drawLightning(canvas: Canvas) {
        val h = innerRect.height() * 0.58f
        val pulse = 1f + 0.03f * sin(splashClock * 2.2f).toFloat()
        DioramaArt.drawCentered(
            canvas, resources, DioramaArt.Part.LIGHTNING,
            innerRect.centerX(), innerRect.centerY(), h, h, scale = pulse,
        )
    }

    /** Vertical squash of the dot eyes: 1 open, ~0.12 mid-blink. */
    private fun blinkScale(): Float {
        // One blink every ~4.6 s of animation time, closed for a
        // ~0.28 s dip shaped by a sine so it eases shut and open.
        // splashClock only advances while the animator runs, so a
        // still face (reduced motion, unknown state) keeps its
        // eyes open.
        val cycle = 4.6f
        val t = splashClock % cycle
        val window = 0.28f
        if (t < cycle - window) return 1f
        val p = (t - (cycle - window)) / window
        return 1f - sin(p * Math.PI).toFloat() * 0.88f
    }

    /** Bubble count for a heat activity: 5 (calm) … 22 (hottest). */
    private fun heatBubbleCount(activity: Float): Int =
        (5f + 17f * activity).roundToInt().coerceIn(0, BUBBLE_POOL)

    // Surface sample buffers (fields, reused every frame — no onDraw
    // allocation). SURFACE_STEPS + 1 points across the inner width.
    private val surfX = FloatArray(SURFACE_STEPS + 1)
    private val surfY = FloatArray(SURFACE_STEPS + 1)
    private val backSurfY = FloatArray(SURFACE_STEPS + 1)

    /** Appends a smoothed surface curve (midpoint quadratics) to a path. */
    private fun traceCurve(path: Path, ys: FloatArray) {
        var px = surfX[0]; var py = ys[0]
        for (i in 1..SURFACE_STEPS) {
            val mx = (px + surfX[i]) / 2f; val my = (py + ys[i]) / 2f
            path.quadTo(px, py, mx, my)
            px = surfX[i]; py = ys[i]
        }
        path.lineTo(px, py)
    }

    /** Appends a smoothed surface curve in reverse (right → left) to close a ribbon. */
    private fun traceCurveReverse(path: Path, ys: FloatArray) {
        var px = surfX[SURFACE_STEPS]; var py = ys[SURFACE_STEPS]
        for (i in SURFACE_STEPS - 1 downTo 0) {
            val mx = (px + surfX[i]) / 2f; val my = (py + ys[i]) / 2f
            path.quadTo(px, py, mx, my)
            px = surfX[i]; py = ys[i]
        }
        path.lineTo(px, py)
    }

    /**
     * Droplet particles from [LiquidPhysics]:
     *  - Airborne splashes stretch along their real 2D velocity vector and
     *    carry a specular glint dot.
     *  - Wall-clinging glass droplets elongate vertically as they slide
     *    slowly back down into the liquid.
     */
    private fun drawDropParticles(canvas: Canvas, palette: Palette) {
        val iw = innerRect.width()
        val ih = innerRect.height()
        if (iw <= 0f || ih <= 0f) return
        val bodyCol = palette.dropBodyColor
        val rimCol = palette.dropRimColor
        bubbleRimPaint.strokeWidth = maxOf(dp(0.55f), dp(0.75f) * sizeScale)
        for (d in liquidSim.drops) {
            if (!d.active) continue
            val px = innerRect.left + d.x * iw
            val py = innerRect.bottom - d.y * ih
            val rad = (d.r * iw).coerceIn(dp(0.9f), dp(4.8f))
            if (d.clinging) {
                // Elongated teardrop clinging to the glass wall
                val wHalf = rad * 0.78f
                val hHalf = rad * 1.45f
                dropRect.set(px - wHalf, py - hHalf, px + wHalf, py + hHalf)
                bubblePaint.color = bodyCol
                bubblePaint.alpha = 195
                canvas.drawOval(dropRect, bubblePaint)
                bubbleRimPaint.color = rimCol
                bubbleRimPaint.alpha = 150
                canvas.drawOval(dropRect, bubbleRimPaint)
                bubblePaint.color = Color.WHITE
                bubblePaint.alpha = 220
                canvas.drawCircle(px - wHalf * 0.25f, py - hHalf * 0.32f, maxOf(dp(0.5f), rad * 0.28f), bubblePaint)
            } else {
                val speed = sqrt(d.vx * d.vx + d.vy * d.vy)
                val stretch = 1f + min(speed * 0.45f, 0.75f)
                val wHalf = rad / sqrt(stretch)
                val hHalf = rad * sqrt(stretch)
                val angleDeg = if (speed > 0.08f) {
                    Math.toDegrees(atan2(d.vx.toDouble(), d.vy.toDouble())).toFloat()
                } else {
                    0f
                }
                canvas.save()
                canvas.translate(px, py)
                canvas.rotate(angleDeg)
                dropRect.set(-wHalf, -hHalf, wHalf, hHalf)
                bubblePaint.color = bodyCol
                bubblePaint.alpha = 225
                canvas.drawOval(dropRect, bubblePaint)
                bubblePaint.color = Color.WHITE
                bubblePaint.alpha = 230
                canvas.drawCircle(-wHalf * 0.26f, -hHalf * 0.26f, maxOf(dp(0.55f), rad * 0.30f), bubblePaint)
                canvas.restore()
            }
        }
        bubblePaint.alpha = 255
        bubbleRimPaint.alpha = 255
    }

    /**
     * Realistic glass-enclosed shallow-water liquid driven by [LiquidPhysics]:
     *  1. Subtle cylindrical glass cavity shading (visible above liquid too)
     *  2. Lagged back surface (2.5D depth)
     *  3. Front shallow-water body with wall-impact splash crest runup:
     *     vertical depth gradient + cylindrical wall shading & rims + caustic glow
     *  4. 3D meniscus top ribbon + underside refraction shadow + bright edge + crest glint
     *  5. Velocity-stretched splash droplets, wall-clinging glass drops, & 3D bubbles
     *  6. Front glass tube vertical highlights shifting subtly with tilt
     */
    private fun drawLiquid(canvas: Canvas, palette: Palette, kind: FaceKind) {
        if (innerRect.width() <= 0f || innerRect.height() <= 0f) return
        val innerRadius = innerRect.width() * activeSpec.winRadiusRatio

        clipPath.reset()
        clipPath.addRoundRect(innerRect, innerRadius, innerRadius, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clipPath)

        canvas.drawColor(0xFFD6E7EA.toInt())
        // Layer 0: Subtle glass cavity cylinder shading
        cavityCylShader?.let {
            liquidPaint.shader = it
            canvas.drawRect(innerRect, liquidPaint)
            liquidPaint.shader = null
        }

        val fillH = innerRect.height() * (levelPercent / 100f)
        if (fillH > 0.5f) {
            val iw = innerRect.width()
            val ih = innerRect.height()
            val steps = SURFACE_STEPS
            val depthH = iw * (0.062f + 0.022f * splashLevel())
            val meniscusClimb = dp(2.2f) * maxOf(sizeScale, 0.6f)
            val leftJetPx = liquidSim.leftJetH * ih
            val rightJetPx = liquidSim.rightJetH * ih
            // Subtle micro-ripple overlay so even calm water shimmers organically
            val microAmp = when (kind) {
                FaceKind.HOT -> dp(1.2f)
                FaceKind.CHARGING -> dp(0.8f)
                FaceKind.SAVING -> dp(0.55f)
                FaceKind.UNKNOWN -> 0f
            } * maxOf(sizeScale, 0.6f)
            val wavePhase = phase * (if (kind == FaceKind.HOT) 2.2f else 0.9f)

            val hasJet = leftJetPx > 0.001f || rightJetPx > 0.001f
            val topLimit = innerRect.top - dp(4f)
            val bottomLimit = innerRect.bottom + dp(2f)
            val invSteps = 1f / steps
            for (i in 0..steps) {
                val u = i * invSteps
                surfX[i] = innerRect.left + iw * u
                // Surface tension slight upward climb right at the glass walls (precomputed exp)
                val climb = -meniscusClimb * CLIMB_EXP[i]
                // Wall-impact splash tongue rising sharply up the glass walls
                val jetLift = if (hasJet) {
                    -(leftJetPx * LEFT_JET_EXP[i] + rightJetPx * RIGHT_JET_EXP[i])
                } else {
                    0f
                }
                val baseAngle = u * 8.7962f - wavePhase
                val microF = if (microAmp != 0f) microAmp * sin(baseAngle.toDouble()).toFloat() else 0f
                val microB = if (microAmp != 0f) microAmp * 0.8f * sin((baseAngle + 1.6f).toDouble()).toFloat() else 0f
                val hFront = liquidSim.surfaceAt(u)
                val hBack = liquidSim.backSurfaceAt(u)
                surfY[i] = (innerRect.bottom - hFront * ih + climb + jetLift + microF)
                    .coerceIn(topLimit, bottomLimit)
                backSurfY[i] = (innerRect.bottom - hBack * ih - depthH + climb * 0.75f + jetLift * 0.55f + microB)
                    .coerceIn(topLimit, bottomLimit)
            }

            // Layer 1: Back liquid surface
            backWavePath.reset()
            backWavePath.moveTo(innerRect.left - dp(2f), innerRect.bottom + dp(2f))
            backWavePath.lineTo(innerRect.left - dp(2f), backSurfY[0])
            traceCurve(backWavePath, backSurfY)
            backWavePath.lineTo(innerRect.right + dp(2f), backSurfY[steps])
            backWavePath.lineTo(innerRect.right + dp(2f), innerRect.bottom + dp(2f))
            backWavePath.close()
            liquidPaint.color = palette.backLiquidColor
            canvas.drawPath(backWavePath, liquidPaint)
            liquidPaint.alpha = 255

            // Layer 2: Front liquid body (depth + cylinder curvature + caustic)
            wavePath.reset()
            wavePath.moveTo(innerRect.left - dp(2f), innerRect.bottom + dp(2f))
            wavePath.lineTo(innerRect.left - dp(2f), surfY[0])
            traceCurve(wavePath, surfY)
            wavePath.lineTo(innerRect.right + dp(2f), surfY[steps])
            wavePath.lineTo(innerRect.right + dp(2f), innerRect.bottom + dp(2f))
            wavePath.close()

            liquidPaint.shader = palette.liquid
            canvas.drawPath(wavePath, liquidPaint)
            liquidCylShader?.let {
                liquidPaint.shader = it
                canvas.drawPath(wavePath, liquidPaint)
            }
            palette.caustic?.let {
                liquidPaint.shader = it
                canvas.drawPath(wavePath, liquidPaint)
            }
            liquidPaint.shader = null

            // Layer 3: 3D Meniscus top surface ribbon + refraction underside + bright edge
            ribbonPath.reset()
            ribbonPath.moveTo(surfX[0], backSurfY[0])
            traceCurve(ribbonPath, backSurfY)
            ribbonPath.lineTo(surfX[steps], surfY[steps])
            traceCurveReverse(ribbonPath, surfY)
            ribbonPath.close()
            liquidPaint.color = palette.meniscusFillColor
            canvas.drawPath(ribbonPath, liquidPaint)
            liquidPaint.alpha = 255

            // Back edge (subtle)
            backEdgePath.reset()
            backEdgePath.moveTo(surfX[0], backSurfY[0])
            traceCurve(backEdgePath, backSurfY)
            liquidEdgePaint.color = palette.backEdgeColor
            liquidEdgePaint.alpha = 115
            liquidEdgePaint.strokeWidth = dp(1.2f) * maxOf(sizeScale, 0.6f)
            canvas.drawPath(backEdgePath, liquidEdgePaint)

            // Front meniscus underside shadow (refraction thickness)
            val underDy = dp(1.6f) * maxOf(sizeScale, 0.6f)
            underEdgePath.reset()
            underEdgePath.moveTo(surfX[0], surfY[0] + underDy)
            var ux = surfX[0]; var uy = surfY[0] + underDy
            for (i in 1..steps) {
                val nx = surfX[i]; val ny = surfY[i] + underDy
                underEdgePath.quadTo(ux, uy, (ux + nx) / 2f, (uy + ny) / 2f)
                ux = nx; uy = ny
            }
            underEdgePath.lineTo(ux, uy)
            liquidEdgePaint.color = palette.underEdgeColor
            liquidEdgePaint.alpha = 72
            liquidEdgePaint.strokeWidth = dp(2.0f) * maxOf(sizeScale, 0.6f)
            canvas.drawPath(underEdgePath, liquidEdgePaint)

            // Layer 4: Airborne splash droplets, wall-clinging drops & 3D bubbles
            drawDropParticles(canvas, palette)
            drawBubbles(canvas, palette, kind, fillH)

            // Crisp bright front meniscus line
            edgePath.reset()
            edgePath.moveTo(surfX[0], surfY[0])
            traceCurve(edgePath, surfY)
            liquidEdgePaint.color = palette.frontEdgeColor
            liquidEdgePaint.alpha = 235
            liquidEdgePaint.strokeWidth = dp(2.0f) * maxOf(sizeScale, 0.6f)
            canvas.drawPath(edgePath, liquidEdgePaint)

            // Pure white specular glint across the left-center wave crest
            val gStart = steps / 6
            val gEnd = (steps * 5) / 11
            glintPath.reset()
            glintPath.moveTo(surfX[gStart], surfY[gStart])
            var gx = surfX[gStart]; var gy = surfY[gStart]
            for (i in (gStart + 1)..gEnd) {
                val nx = surfX[i]; val ny = surfY[i]
                glintPath.quadTo(gx, gy, (gx + nx) / 2f, (gy + ny) / 2f)
                gx = nx; gy = ny
            }
            glintPath.lineTo(gx, gy)
            liquidEdgePaint.color = Color.WHITE
            liquidEdgePaint.alpha = 210
            liquidEdgePaint.strokeWidth = dp(1.5f) * maxOf(sizeScale, 0.6f)
            canvas.drawPath(glintPath, liquidEdgePaint)
            liquidEdgePaint.alpha = 255
        }

        // Layer 5: Front glass tube highlights (subtle parallax with tilt)
        drawGlassHighlights(canvas)
        canvas.restore()
    }

    /** Vertical glass tube specular bars over the cavity & liquid. */
    private fun drawGlassHighlights(canvas: Canvas) {
        val iw = innerRect.width()
        val ih = innerRect.height()
        val tiltShift = (sloshAngle * iw * 0.032f).coerceIn(-iw * 0.04f, iw * 0.04f)
        glassLeftShader?.let { shader ->
            val glX = innerRect.left + iw * 0.10f + tiltShift
            val glW = iw * 0.078f
            glassRect.set(glX, innerRect.top + ih * 0.05f, glX + glW, innerRect.bottom - ih * 0.07f)
            liquidPaint.shader = shader
            canvas.drawRoundRect(glassRect, glW * 0.5f, glW * 0.5f, liquidPaint)
            // Narrower crisp specular core
            val coreW = glW * 0.36f
            glassRect.set(glX + glW * 0.24f, innerRect.top + ih * 0.08f, glX + glW * 0.24f + coreW, innerRect.bottom - ih * 0.11f)
            canvas.drawRoundRect(glassRect, coreW * 0.5f, coreW * 0.5f, liquidPaint)
        }
        glassRightShader?.let { shader ->
            val grX = innerRect.right - iw * 0.12f + tiltShift * 0.5f
            val grW = iw * 0.034f
            glassRect.set(grX, innerRect.top + ih * 0.09f, grX + grW, innerRect.bottom - ih * 0.09f)
            liquidPaint.shader = shader
            canvas.drawRoundRect(glassRect, grW * 0.5f, grW * 0.5f, liquidPaint)
        }
        liquidPaint.shader = null
    }

    /**
     * 3D rim-lit bubble particles advected by [LiquidPhysics]: translucent
     * interior, bright thin rim, and a tiny upper-left specular dot.
     */
    private fun drawBubbles(canvas: Canvas, palette: Palette, kind: FaceKind, fillH: Float) {
        val heatActivity = heatScene?.takeIf { it.heat != null }?.particleActivity
        val baseCount: Int
        val baseAlpha: Int
        when {
            kind == FaceKind.UNKNOWN -> return
            kind != FaceKind.CHARGING && heatActivity != null -> {
                baseCount = heatBubbleCount(heatActivity)
                baseAlpha = (115f + 65f * heatActivity).toInt()
            }
            kind == FaceKind.HOT -> { baseCount = BUBBLE_COUNTS[0]; baseAlpha = 175 }
            kind == FaceKind.CHARGING -> { baseCount = BUBBLE_COUNTS[1]; baseAlpha = 155 }
            else -> { baseCount = BUBBLE_COUNTS[2]; baseAlpha = 115 }
        }
        val count = (baseCount + (liquidSim.aeration * 8f).toInt()).coerceIn(0, BUBBLE_POOL)
        if (count == 0 || fillH < dp(20f)) return
        val fillCol = palette.bubbleFillColor
        val rimCol = palette.bubbleRimColor
        bubbleRimPaint.strokeWidth = maxOf(dp(0.65f), dp(0.85f) * sizeScale)
        val iw = innerRect.width()
        val ih = innerRect.height()
        for (i in 0 until count) {
            val b = liquidSim.bubbles[i]
            if (!b.init) continue
            val r = (b.r * iw).coerceIn(dp(0.75f), dp(3.4f))
            val x = (innerRect.left + iw * b.x +
                sin(splashClock * 1.4f + b.wob).toFloat() * dp(1.2f))
                .coerceIn(innerRect.left + r + dp(2f), innerRect.right - r - dp(2f))
            val y = innerRect.bottom - b.y * ih
            val sIdx = (((x - innerRect.left) / iw).coerceIn(0f, 1f) * SURFACE_STEPS).toInt()
            val localSurf = surfY[sIdx] + r + dp(2f)
            if (y <= localSurf || y >= innerRect.bottom - r) continue
            val depthFrac = ((innerRect.bottom - y) / maxOf(1f, innerRect.bottom - localSurf)).coerceIn(0f, 1f)
            val fade = sin(Math.PI * min(depthFrac * 1.15f, 1f)).toFloat()
            val a = (baseAlpha * fade).toInt().coerceIn(0, 255)
            if (a < 8) continue
            bubblePaint.color = fillCol
            bubblePaint.alpha = (a * 0.35f).toInt()
            canvas.drawCircle(x, y, r, bubblePaint)
            bubbleRimPaint.color = rimCol
            bubbleRimPaint.alpha = a
            canvas.drawCircle(x, y, r, bubbleRimPaint)
            bubblePaint.color = Color.WHITE
            bubblePaint.alpha = (a * 1.15f).toInt().coerceAtMost(235)
            val sr = maxOf(dp(0.45f), r * 0.30f)
            canvas.drawCircle(x - r * 0.32f, y - r * 0.32f, sr, bubblePaint)
        }
        bubblePaint.alpha = 255
        bubbleRimPaint.alpha = 255
    }

    // The drawn charging bolt that stood here until v0.3.29 was
    // retired in v0.4.0: the diorama lightning part carries the
    // charging state now (drawLightning, in drawFace's helpers).
    // The snow crystals and layered flames that carried the state
    // around the body until v0.3.22 were removed in v0.3.23; the
    // heat expression of v0.3.27 (driven by the checklist's heat
    // rather than the judge's verdict) lives in the heat section
    // above. See the class doc.

    private fun frac(v: Float): Float = v - kotlin.math.floor(v)

    companion object {
        /**
         * Rect (dp) for an integrated battery + pedestal base image inside
         * the face slot. Delegates to [DioramaArt.computeStageBounds] so
         * both the live face and widget reserve room for the pedestal shadow.
         */
        fun stageRectDp(
            slotWDp: Float,
            slotHDp: Float,
            spec: DioramaArt.StageSpec,
            includePropHeadroom: Boolean = true,
        ): RectF {
            val zoneScale = (slotHDp / 320f).coerceAtMost(1f)
            val topZone = 10f * zoneScale
            val bottomZone = 14f * zoneScale
            val maxW = slotWDp * 0.90f
            val sideInset = (slotWDp - maxW) / 2f
            val b = DioramaArt.computeStageBounds(
                availLeft = sideInset,
                availTop = topZone,
                availRight = slotWDp - sideInset,
                availBottom = (slotHDp - bottomZone).coerceAtLeast(topZone + 30f),
                spec = spec,
                includePropHeadroom = includePropHeadroom,
                maxStageH = 340f,
            )
            return RectF(b.left, b.top, b.right, b.bottom)
        }

        /** Legacy aspect-only overload kept for callers passing a bare aspect ratio. */
        fun stageRectDp(slotWDp: Float, slotHDp: Float, aspectRatio: Float): RectF =
            stageRectDp(slotWDp, slotHDp, DioramaArt.STAGE_GRASS.copy(aspectRatio = aspectRatio), includePropHeadroom = false)

        /**
         * The battery body's rect (dp) inside a slot of the given
         * size — the single source for the face's geometry (v0.3.19).
         * onSizeChanged draws from it. (The home screen's glass plate
         * mirrored it too until the plate was removed in v0.3.21.)
         * The headroom above the body (cap; flames until v0.3.22)
         * and the shadow zone below scale with the slot height relative to the
         * full-size 320dp slot; at 320dp every value is exactly the
         * pre-v0.3.19 geometry (top zone 58dp, shadow zone 20dp,
         * body capped at 272dp tall and 60% of the slot wide, top
         * biased 0.35 into the leftover height).
         */
        fun bodyRectDp(slotWDp: Float, slotHDp: Float): RectF {
            val zoneScale = (slotHDp / 320f).coerceAtMost(1f)
            val topZone = 58f * zoneScale
            val bottomZone = 20f * zoneScale
            val availH = (slotHDp - topZone - bottomZone).coerceAtLeast(30f)
            var bodyH = min(availH, 272f)
            var bodyW = bodyH / 1.55f
            val maxBodyW = slotWDp * 0.60f
            if (bodyW > maxBodyW) {
                bodyW = maxBodyW
                bodyH = bodyW * 1.55f
            }
            val left = (slotWDp - bodyW) / 2f
            val top = topZone + (availH - bodyH) * 0.35f
            return RectF(left, top, left + bodyW, top + bodyH)
        }

        // Bubble counts per state: hot / charging / saving.
        private val BUBBLE_COUNTS = intArrayOf(20, 12, 5)
        // Surface sampling for the smoothed liquid curve.
        private const val SURFACE_STEPS = LiquidPhysics.DEFAULT_COLS
        private const val BUBBLE_POOL = LiquidPhysics.BUBBLE_POOL

        private val EMPHASIZED_INTERPOLATOR by lazy(LazyThreadSafetyMode.NONE) {
            PathInterpolator(0.2f, 0f, 0f, 1f)
        }
        private val CLIMB_EXP = FloatArray(SURFACE_STEPS + 1) { i ->
            val u = i / SURFACE_STEPS.toFloat()
            exp((-min(u, 1f - u) / 0.055f).toDouble()).toFloat()
        }
        private val LEFT_JET_EXP = FloatArray(SURFACE_STEPS + 1) { i ->
            val u = i / SURFACE_STEPS.toFloat()
            exp((-u / 0.068f).toDouble()).toFloat()
        }
        private val RIGHT_JET_EXP = FloatArray(SURFACE_STEPS + 1) { i ->
            val u = i / SURFACE_STEPS.toFloat()
            exp((-(1f - u) / 0.068f).toDouble()).toFloat()
        }
    }
}
