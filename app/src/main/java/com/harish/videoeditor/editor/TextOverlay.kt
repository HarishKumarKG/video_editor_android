package com.harish.videoeditor.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.media3.common.OverlaySettings
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.StaticOverlaySettings
import com.harish.videoeditor.domain.model.TextItem

/**
 * One text drawn into the exported video, only between its start and end time.
 *
 * The words are painted once into a picture (bitmap) sized for the output video:
 * size 0.06 on a 1920-high video = 115 px letters. Media3 then lays that picture over every
 * frame, fully visible while the text is "on" and invisible (alpha 0) the rest of the time.
 */
class TextOverlay(
    private val item: TextItem,
    private val videoWidth: Int,
    private val videoHeight: Int
) : BitmapOverlay() {

    private val bitmap: Bitmap by lazy { draw(item, videoWidth, videoHeight) }

    // Position: y = 0 (top) .. 1 (bottom) -> Media3's -1 (bottom) .. 1 (top)
    private val visible: OverlaySettings = StaticOverlaySettings.Builder()
        .setBackgroundFrameAnchor(0f, 1f - 2f * item.position.y)
        .build()
    private val hidden: OverlaySettings = StaticOverlaySettings.Builder()
        .setBackgroundFrameAnchor(0f, 1f - 2f * item.position.y)
        .setAlphaScale(0f)
        .build()

    override fun getBitmap(presentationTimeUs: Long): Bitmap = bitmap

    override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings =
        if (item.isShownAt(presentationTimeUs / 1000)) visible else hidden

    companion object {
        /** Paints [item] the same way the preview shows it: bold, centred, shadow or dark box. */
        fun draw(item: TextItem, videoWidth: Int, videoHeight: Int): Bitmap {
            val textSize = (item.size * videoHeight).coerceAtLeast(8f)
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = item.color.toInt()
                this.textSize = textSize
                typeface = Typeface.DEFAULT_BOLD
                if (!item.box) setShadowLayer(textSize * 0.12f, 0f, textSize * 0.05f, Color.argb(200, 0, 0, 0))
            }
            val maxWidth = (videoWidth * 0.9f).toInt().coerceAtLeast(1)
            val text = item.text.ifBlank { " " }
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, maxWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .build()
            val textWidth = (0 until layout.lineCount).maxOf { layout.getLineWidth(it) }.coerceAtLeast(1f)
            val pad = textSize * 0.35f
            val width = (textWidth + pad * 2).toInt().coerceAtLeast(1)
            val height = (layout.height + pad * 2).toInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            if (item.box) {
                val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(150, 0, 0, 0) }
                canvas.drawRoundRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), pad, pad, boxPaint)
            }
            canvas.save()
            // StaticLayout centres each line inside maxWidth; shift so the text sits in our narrower picture
            canvas.translate(pad - (maxWidth - textWidth) / 2f, pad)
            layout.draw(canvas)
            canvas.restore()
            return bitmap
        }
    }
}
