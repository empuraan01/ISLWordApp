package com.example.islwordapp.camera

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.example.islwordapp.R

/**
 * Draws the detected hand skeleton over a front-camera PreviewView.
 *
 * Landmarks come from the un-mirrored analysis image; PreviewView shows the
 * front camera mirrored and scaled with FILL_CENTER, so points are scaled
 * the same way and flipped horizontally. Assumes the preview and analysis
 * streams share an aspect ratio (CameraX defaults: both 4:3).
 */
class HandOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private var frame: HandFrame? = null

    private val density = resources.displayMetrics.density

    private val bonePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.camera_on_scrim)
        strokeWidth = 3f * density
        strokeCap = Paint.Cap.ROUND
        alpha = 220
    }

    private val jointPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.camera_landmark)
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun show(frame: HandFrame) {
        this.frame = frame
        invalidate()
    }

    fun clear() {
        frame = null
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val f = frame ?: return
        if (f.hands.isEmpty() || f.imageWidth == 0 || f.imageHeight == 0) return

        val scale = maxOf(width.toFloat() / f.imageWidth, height.toFloat() / f.imageHeight)
        val dx = (width - f.imageWidth * scale) / 2f
        val dy = (height - f.imageHeight * scale) / 2f

        fun px(x: Float) = width - (x * f.imageWidth * scale + dx) // mirrored
        fun py(y: Float) = y * f.imageHeight * scale + dy

        val radius = 4f * density
        for (hand in f.hands) {
            val points = hand.size / 2
            for ((a, b) in CONNECTIONS) {
                if (a >= points || b >= points) continue
                canvas.drawLine(
                    px(hand[2 * a]), py(hand[2 * a + 1]),
                    px(hand[2 * b]), py(hand[2 * b + 1]),
                    bonePaint
                )
            }
            for (i in 0 until points) {
                canvas.drawCircle(px(hand[2 * i]), py(hand[2 * i + 1]), radius, jointPaint)
            }
        }
    }

    private companion object {
        /** MediaPipe's 21-landmark hand topology. */
        val CONNECTIONS = listOf(
            0 to 1, 1 to 2, 2 to 3, 3 to 4,
            0 to 5, 5 to 6, 6 to 7, 7 to 8,
            5 to 9, 9 to 10, 10 to 11, 11 to 12,
            9 to 13, 13 to 14, 14 to 15, 15 to 16,
            13 to 17, 0 to 17, 17 to 18, 18 to 19, 19 to 20
        )
    }
}
