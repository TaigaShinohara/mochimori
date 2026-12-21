package com.taigashinohara.mochimori

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.min

/** Shared miniature assets, window geometry and drawing helpers for the app and widget. */
object DioramaArt {

    enum class Part(val res: Int) {
        MILL(R.drawable.dio_mill),
        STARS(R.drawable.dio_stars),
        BODY_GRASS(R.drawable.dio_body_grass),
        EYES_OPEN(R.drawable.dio_eyes_open),
        EYES_CLOSED(R.drawable.dio_eyes_closed),
        MOUTH_SMILE(R.drawable.dio_mouth_smile),
        MOUTH_FLAT(R.drawable.dio_mouth_flat),
        MOUTH_OPEN(R.drawable.dio_mouth_open),
        MOUTH_ZIGZAG(R.drawable.dio_mouth_zigzag),
        LIGHTNING(R.drawable.dio_lightning),
    }

    /** Pure float rect returned by [computeStageBounds] (JVM unit-testable). */
    data class StageBounds(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
    ) {
        val width: Float get() = right - left
        val height: Float get() = bottom - top
    }

    /**
     * Geometry and face-placement contract for one integrated
     * battery + pedestal base image (window cut out, no face).
     */
    data class StageSpec(
        val bodyPart: Part,
        /** Natural image aspect ratio (width / height). */
        val aspectRatio: Float,
        /** Enclosed transparent window hole inside the image (0..1 fractions). */
        val winL: Float,
        val winT: Float,
        val winR: Float,
        val winB: Float,
        /** Tuck-under pad as a fraction of the battery body width. */
        val winPadOfBodyW: Float,
        /** Window clip corner radius / expanded window width. */
        val winRadiusRatio: Float,
        /** Battery body horizontal centre & width as fractions of image width. */
        val bodyCenterX: Float,
        val bodyWidthFrac: Float,
        /** Eye pair vertical centre as a fraction of image height. */
        val eyesCenterY: Float,
        /** Mouth vertical offset below eyes, as a fraction of body width. */
        val mouthOffsetYOfBodyW: Float,
        /** Extra headroom above the cap (fraction of stageH) for the top edge. */
        val headroomTopFrac: Float = 0.24f,
        /** Extra room below the pedestal (fraction of stageH) for its cast shadow. */
        val headroomBottomFrac: Float = 0.06f,
        /** Horizontal slack on each side (fraction of stageW) for the scenery. */
        val padSideFrac: Float = 0.06f,
        /** Soft cast-shadow ellipse under the circular pedestal (fractions of stage). */
        val pedestalShadowCenterY: Float = 0.975f,
        val pedestalShadowWidthFrac: Float = 0.88f,
        val pedestalShadowHeightFrac: Float = 0.13f,
    )

    // Both 887px plates include their scenery. Only the live window and face
    // are composited. Separate cache keys prevent stale art on theme changes.
    private val mill = StageSpec(
        bodyPart = Part.MILL, aspectRatio = 1f,
        winL = 370f / 887, winT = 239f / 887, winR = 532f / 887, winB = 560f / 887,
        winPadOfBodyW = 0.018f, winRadiusRatio = 0.30f,
        bodyCenterX = 452f / 887, bodyWidthFrac = 314f / 887,
        eyesCenterY = 165f / 887, mouthOffsetYOfBodyW = 0.065f,
        headroomTopFrac = 0.025f, headroomBottomFrac = 0.03f, padSideFrac = 0.01f,
    )
    private val stars = mill.copy(
        bodyPart = Part.STARS, winL = 350f / 887, winR = 512f / 887,
        bodyCenterX = 433f / 887,
    )

    fun miniature(dark: Boolean): StageSpec = if (dark) stars else mill

    // Integrated battery + grass pedestal (780x737, Nano Banana 3 native RGBA layers).
    val STAGE_GRASS = StageSpec(
        bodyPart = Part.BODY_GRASS,
        aspectRatio = 780f / 737f,
        winL = 0.4192f,
        winT = 0.2632f,
        winR = 0.5821f,
        winB = 0.6540f,
        winPadOfBodyW = 0.025f,
        winRadiusRatio = 0.320f,
        bodyCenterX = 390.5f / 780f,
        bodyWidthFrac = 259.3f / 780f,
        eyesCenterY = 128.5f / 737f,
        mouthOffsetYOfBodyW = 0.056f,
    )

    /**
     * Computes the inner [StageSpec] image rect inside an available box
     * `[availLeft..availRight, availTop..availBottom]`.
     * When [includePropHeadroom] is true, reserves [StageSpec.headroomTopFrac],
     * [StageSpec.headroomBottomFrac] and [StageSpec.padSideFrac] so the
     * parasol, cap steam and pedestal shadow never clip at the slot edges.
     */
    fun computeStageBounds(
        availLeft: Float,
        availTop: Float,
        availRight: Float,
        availBottom: Float,
        spec: StageSpec,
        includePropHeadroom: Boolean = true,
        maxStageH: Float = Float.POSITIVE_INFINITY,
    ): StageBounds {
        val availW = (availRight - availLeft).coerceAtLeast(1f)
        val availH = (availBottom - availTop).coerceAtLeast(1f)
        val wMult = if (includePropHeadroom) 1f + spec.padSideFrac * 2f else 1f
        val hMult = if (includePropHeadroom) 1f + spec.headroomTopFrac + spec.headroomBottomFrac else 1f
        val topPadFrac = if (includePropHeadroom) spec.headroomTopFrac else 0f

        var stageH = min(availH / hMult, maxStageH)
        var stageW = stageH * spec.aspectRatio
        if (stageW * wMult > availW) {
            stageW = availW / wMult
            stageH = stageW / spec.aspectRatio
        }
        val totalH = stageH * hMult
        val left = availLeft + (availW - stageW) / 2f
        val top = availTop + (availH - totalH) / 2f + stageH * topPadFrac
        return StageBounds(left, top, left + stageW, top + stageH)
    }

    // Approved face proportions relative to the battery body width (bw).
    const val SPLIT_EYE_DIAM_OF_BW = 0.095f
    const val SPLIT_EYE_SEP_OF_BW = 0.40f
    private const val EYE_OPEN_BEAD_PX = 121f
    private const val EYE_LEFT_CX_PX = 240f
    private const val EYE_RIGHT_CX_PX = 640f

    /** Per-mouth width as a fraction of the battery body width. */
    fun mouthWidthOfBody(mouth: DioramaScene.Mouth): Float = when (mouth) {
        DioramaScene.Mouth.SMILE -> 0.142f
        DioramaScene.Mouth.FLAT -> 0.138f
        DioramaScene.Mouth.OPEN -> 0.128f
        DioramaScene.Mouth.ZIGZAG -> 0.205f
    }

    /** Computes the liquid window rect (with tuck-under pad) inside [stageRect]. */
    fun computeWindowRect(stageRect: RectF, spec: StageSpec, out: RectF) {
        val sw = stageRect.width()
        val sh = stageRect.height()
        val pad = sw * spec.bodyWidthFrac * spec.winPadOfBodyW
        out.set(
            stageRect.left + sw * spec.winL - pad,
            stageRect.top + sh * spec.winT - pad,
            stageRect.left + sw * spec.winR + pad,
            stageRect.top + sh * spec.winB + pad,
        )
    }

    /** The part for a mouth decision. */
    fun mouthPart(d: DioramaScene.Mouth): Part = when (d) {
        DioramaScene.Mouth.SMILE -> Part.MOUTH_SMILE
        DioramaScene.Mouth.FLAT -> Part.MOUTH_FLAT
        DioramaScene.Mouth.OPEN -> Part.MOUTH_OPEN
        DioramaScene.Mouth.ZIGZAG -> Part.MOUTH_ZIGZAG
    }

    private class DrawScratch {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = RadialGradient(
                0f, 0f, 1f,
                intArrayOf(
                    Color.argb(255, 8, 18, 26),
                    Color.argb(150, 8, 18, 26),
                    Color.TRANSPARENT,
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        val dst = RectF()
        val src = Rect()
    }

    private val cache = HashMap<Part, Bitmap>()
    private val scratch = object : ThreadLocal<DrawScratch>() {
        override fun initialValue(): DrawScratch = DrawScratch()
    }

    private fun scratch(): DrawScratch = scratch.get()!!

    /** Releases cached bitmaps on memory pressure or when UI moves to background. */
    fun clearCache() {
        synchronized(cache) {
            cache.clear()
        }
    }

    fun bitmap(resources: Resources, part: Part): Bitmap? {
        // The live face draws on the UI thread and the widget on a
        // background thread; guard the lazy decode (the same rule
        // CoolObjectArt kept).
        synchronized(cache) {
            cache[part]?.let { if (!it.isRecycled) return it }
            val bmp = BitmapFactory.decodeResource(resources, part.res) ?: return null
            cache[part] = bmp
            return bmp
        }
    }

    /**
     * Draws [part] fit-centred in the rect (cx, cy, w, h) — the
     * bitmap's own aspect is preserved, so tight-cropped parts
     * of any shape land at their natural proportions. [alpha]
     * and an extra uniform [scale] about the centre are the
     * transform hooks the live face animates flames, sweat,
     * steam and sparkles with.
     */
    fun drawCentered(
        canvas: Canvas, resources: Resources, part: Part,
        cx: Float, cy: Float, w: Float, h: Float,
        alpha: Int = 255, scale: Float = 1f,
    ) {
        val bmp = bitmap(resources, part) ?: return
        val bw = bmp.width.toFloat()
        val bh = bmp.height.toFloat()
        if (bw <= 0f || bh <= 0f || w <= 0f || h <= 0f) return
        val s = minOf(w / bw, h / bh) * scale
        val dw = bw * s
        val dh = bh * s
        val sc = scratch()
        sc.dst.set(cx - dw / 2f, cy - dh / 2f, cx + dw / 2f, cy + dh / 2f)
        sc.paint.alpha = alpha
        canvas.drawBitmap(bmp, null, sc.dst, sc.paint)
        sc.paint.alpha = 255
    }

    /** Draws [part] stretched exactly into [rect] (the body). */
    fun drawInto(canvas: Canvas, resources: Resources, part: Part, rect: RectF) {
        val bmp = bitmap(resources, part) ?: return
        val sc = scratch()
        sc.paint.alpha = 255
        canvas.drawBitmap(bmp, null, rect, sc.paint)
    }

    /**
     * Draws the left and right halves of a canonical 880x320 eye-pair
     * bitmap ([Part.EYES_OPEN] or [Part.EYES_CLOSED]) separately so the
     * eye diameter ([SPLIT_EYE_DIAM_OF_BW]) and centre-to-centre
     * separation ([SPLIT_EYE_SEP_OF_BW]) match the approved diorama
     * proportions without modifying the source eye assets.
     */
    fun drawSplitEyes(
        canvas: Canvas, resources: Resources, part: Part,
        cx: Float, cy: Float, bodyW: Float,
    ) {
        val bmp = bitmap(resources, part) ?: return
        val bw = bmp.width
        val bh = bmp.height
        val halfW = bw / 2
        if (halfW <= 0 || bh <= 0 || bodyW <= 0f) return
        val scale = (bodyW * SPLIT_EYE_DIAM_OF_BW) / EYE_OPEN_BEAD_PX
        val dw = halfW * scale
        val dh = bh * scale
        val sep = bodyW * SPLIT_EYE_SEP_OF_BW
        val topY = cy - dh / 2f
        val sc = scratch()
        sc.paint.alpha = 255

        val leftX = (cx - sep / 2f) - (EYE_LEFT_CX_PX / halfW) * dw
        sc.src.set(0, 0, halfW, bh)
        sc.dst.set(leftX, topY, leftX + dw, topY + dh)
        canvas.drawBitmap(bmp, sc.src, sc.dst, sc.paint)

        val rightX = (cx + sep / 2f) - ((EYE_RIGHT_CX_PX - halfW) / halfW) * dw
        sc.src.set(halfW, 0, bw, bh)
        sc.dst.set(rightX, topY, rightX + dw, topY + dh)
        canvas.drawBitmap(bmp, sc.src, sc.dst, sc.paint)
    }

    /** Draws eyes + mouth on the forehead of an integrated [StageSpec] base. */
    fun drawStageFace(
        canvas: Canvas, resources: Resources,
        stageRect: RectF, spec: StageSpec,
        eyesPart: Part, mouth: DioramaScene.Mouth,
    ) {
        val bodyW = stageRect.width() * spec.bodyWidthFrac
        val bcx = stageRect.left + stageRect.width() * spec.bodyCenterX
        val eyeY = stageRect.top + stageRect.height() * spec.eyesCenterY
        val mouthY = eyeY + bodyW * spec.mouthOffsetYOfBodyW
        drawSplitEyes(canvas, resources, eyesPart, bcx, eyeY, bodyW)
        val mouthW = bodyW * mouthWidthOfBody(mouth)
        drawCentered(canvas, resources, mouthPart(mouth), bcx, mouthY, mouthW, mouthW)
    }

    /**
     * Zero-allocation radial contact shadow drawn as a scaled unit circle.
     * Works identically on hardware-accelerated View Canvas, Widget Bitmap
     * Canvas, and Robolectric without BlurMaskFilter.
     */
    fun drawContactShadow(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        alpha: Int,
    ) {
        if (rx <= 0.5f || ry <= 0.5f || alpha <= 0) return
        val sc = scratch()
        sc.shadowPaint.alpha = alpha.coerceIn(0, 255)
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(rx, ry)
        canvas.drawCircle(0f, 0f, 1f, sc.shadowPaint)
        canvas.restore()
        sc.shadowPaint.alpha = 255
    }

    /** Soft elliptical cast shadow beneath the circular pedestal base. */
    fun drawStagePedestalShadow(
        canvas: Canvas,
        stageRect: RectF,
        spec: StageSpec,
        darkTheme: Boolean,
    ) {
        val sw = stageRect.width()
        val sh = stageRect.height()
        if (sw <= 0f || sh <= 0f) return
        drawContactShadow(
            canvas = canvas,
            cx = stageRect.centerX(),
            cy = stageRect.top + sh * spec.pedestalShadowCenterY,
            rx = sw * spec.pedestalShadowWidthFrac * 0.5f,
            ry = sh * spec.pedestalShadowHeightFrac * 0.5f,
            alpha = if (darkTheme) 78 else 42,
        )
    }
}
