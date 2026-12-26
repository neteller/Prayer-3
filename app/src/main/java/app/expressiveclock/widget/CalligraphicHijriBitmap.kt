package app.expressiveclock.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import app.expressiveclock.R
import kotlin.math.ceil

/**
 * Renders an Arabic Hijri date using the bundled Aref Ruqaa calligraphy font into a crisp
 * transparent bitmap with subtle depth shadow and generous vertical headroom for harakat/tashkeel.
 */
object CalligraphicHijriBitmap {

    fun render(
        context: Context,
        text: String,
        textColor: Int,
        shadowColor: Int = ColorUtils.setAlphaComponent(textColor, 56),
        maxWidthPx: Int,
        heightPx: Int,
        sizeScale: Float = 1.0f,
    ): Bitmap {
        val typeface = ResourcesCompat.getFont(context, R.font.adoody)
            ?: ResourcesCompat.getFont(context, R.font.aref_ruqaa_bold)
            ?: ResourcesCompat.getFont(context, R.font.aref_ruqaa)
            ?: Typeface.DEFAULT

        val paint = TextPaint(
            Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG
        ).apply {
            this.typeface = typeface
            this.color = textColor
            this.isFakeBoldText = false
        }

        val digitPaint = TextPaint(
            Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG or Paint.LINEAR_TEXT_FLAG
        ).apply {
            this.color = textColor
            this.textSize = 32f
            this.fontFeatureSettings = "tnum"
            this.typeface = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                Typeface.create(Typeface.DEFAULT, 700, false)
            } else {
                Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            }
        }
        val spanned = PrayerWidgetArtwork.withWesternDigitFont(text, digitPaint)

        val targetH = heightPx.coerceAtLeast(32)
        var sizePx = targetH * 0.72f * sizeScale.coerceIn(0.75f, 1.60f)
        paint.textSize = sizePx

        val measuredW = Layout.getDesiredWidth(spanned, paint).coerceAtLeast(1f)
        val availW = (maxWidthPx - 10).coerceAtLeast(24).toFloat()
        if (measuredW > availW) {
            sizePx *= availW / measuredW
            paint.textSize = sizePx
        }

        val finalTextW = ceil(Layout.getDesiredWidth(spanned, paint)).toInt().coerceAtLeast(1)
        val bmpW = (finalTextW + 14).coerceAtMost(maxWidthPx.coerceAtLeast(finalTextW + 14))
        val fm = paint.fontMetrics
        val glyphHeight = ceil(fm.bottom - fm.top).toInt().coerceAtLeast(1)
        val bmpH = maxOf(targetH, glyphHeight + 6)

        val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val layout = StaticLayout.Builder
            .obtain(spanned, 0, spanned.length, paint, bmpW)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setTextDirection(TextDirectionHeuristics.RTL)
            .setIncludePad(false)
            .setMaxLines(1)
            .build()

        val dy = ((bmpH - layout.height) / 2).coerceAtLeast(0).toFloat()
        canvas.save()
        canvas.translate(-4f, dy)
        layout.draw(canvas)
        canvas.restore()

        return bitmap
    }
}
