package com.taigashinohara.mochimori

import android.content.res.Resources
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.Paint
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.BitmapDrawable
import android.view.View
import androidx.core.content.res.ResourcesCompat

/** One theme-specific plate per activity. Intrinsic pixels must never size a control. */
internal class Workshop(private val res: Resources) {
    private val plate = BitmapFactory.decodeResource(res, R.drawable.woodland)
    private val wood = Rect(0, plate.height / 2, plate.width, plate.height)
    private val wash = ResourcesCompat.getColor(res, R.color.wood_wash, null)

    private val skyStrip = Rect(0, 0, plate.width, 100)

    fun sky() = LayerDrawable(arrayOf(
        object : BitmapDrawable(res, plate) {
            override fun draw(canvas: Canvas) = canvas.drawBitmap(plate, skyStrip, bounds, paint)
            override fun getIntrinsicHeight() = -1
            override fun getIntrinsicWidth() = -1
        },
        ColorDrawable(ResourcesCompat.getColor(res, R.color.m3_surface, null)).apply { alpha = 148 },
    ))

    // The horizon behind the title fades to the surface colour beneath the text.
    private val landscape = Rect(0, plate.height / 5, plate.width, plate.height * 2 / 5)

    fun horizon(): LayerDrawable {
        val surface = ResourcesCompat.getColor(res, R.color.m3_surface, null)
        return LayerDrawable(arrayOf(
            object : BitmapDrawable(res, plate) {
                override fun draw(canvas: Canvas) = canvas.drawBitmap(plate, landscape, bounds, paint)
                override fun getIntrinsicHeight() = -1
                override fun getIntrinsicWidth() = -1
            },
            GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(surface, surface, surface and 0x00ffffff)),
        ))
    }

    fun shelf() = LayerDrawable(arrayOf(
        tabletop(),
        requireNotNull(ResourcesCompat.getDrawable(res, R.drawable.shelf, null)),
    ))

    fun tabletop(face: View? = null): BitmapDrawable = object : BitmapDrawable(res, plate) {
        private val scene = Rect()
        private val tint = Paint().apply { color = wash }
        override fun getIntrinsicHeight() = -1
        override fun getIntrinsicWidth() = -1

        override fun draw(canvas: Canvas) {
            canvas.drawBitmap(plate, wood, bounds, paint)
            canvas.drawRect(bounds, tint)
            // The photographed horizon is at 40%. Keep it behind the base even
            // when the checklist opens and the model's slot shrinks.
            if (face != null && face.height > 0) {
                val height = ((face.top + face.height * 0.76f) / 0.40f).toInt()
                scene.set(0, 0, bounds.width(), height)
                canvas.drawBitmap(plate, null, scene, paint)
            }
        }
    }
}
