package app.expressiveclock.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.core.graphics.ColorUtils
import kotlin.math.cos

/**
 * Draws a crisp anti-aliased moon phase disc tinted to match the active widget/app palette.
 */
object MoonPhaseBitmap {
    fun render(
        phaseFraction: Float,
        sizePx: Int = 96,
        litColor: Int = 0xFF9EA0A4.toInt(),
        shadowColor: Int = ColorUtils.setAlphaComponent(litColor, 42),
        rimColor: Int = ColorUtils.setAlphaComponent(litColor, 90),
    ): Bitmap {
        val phase = ((phaseFraction % 1f) + 1f) % 1f
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val r = sizePx * 0.44f
        val cx = sizePx / 2f
        val cy = sizePx / 2f

        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = shadowColor
            style = Paint.Style.FILL
        }
        val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = rimColor
            style = Paint.Style.STROKE
            strokeWidth = (sizePx * 0.04f).coerceAtLeast(1.5f)
        }
        val litPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = litColor
            style = Paint.Style.FILL
        }

        // Subtle tilt for a refined astronomical look.
        canvas.save()
        canvas.rotate(-25f, cx, cy)
        canvas.drawCircle(cx, cy, r, shadowPaint)

        val innerR = r * 0.86f
        val k = cos(phase * 2.0 * Math.PI).toFloat()
        val waxing = phase <= 0.5f
        val oval = RectF(cx - innerR, cy - innerR, cx + innerR, cy + innerR)
        val termW = kotlin.math.abs(k) * innerR
        val termOval = RectF(cx - termW, cy - innerR, cx + termW, cy + innerR)

        val path = Path()
        if (waxing) {
            path.arcTo(oval, -90f, 180f, true)
            if (k >= 0f) {
                path.arcTo(termOval, 90f, -180f, false)
            } else {
                path.arcTo(termOval, 90f, 180f, false)
            }
        } else {
            path.arcTo(oval, 90f, 180f, true)
            if (k >= 0f) {
                path.arcTo(termOval, -90f, -180f, false)
            } else {
                path.arcTo(termOval, -90f, 180f, false)
            }
        }
        path.close()
        canvas.drawPath(path, litPaint)
        canvas.drawCircle(cx, cy, r, rimPaint)
        canvas.restore()

        return bitmap
    }
}
