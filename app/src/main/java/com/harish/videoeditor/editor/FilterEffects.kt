package com.harish.videoeditor.editor

import androidx.media3.common.Effect
import androidx.media3.effect.Brightness
import androidx.media3.effect.Contrast
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.RgbAdjustment
import androidx.media3.effect.RgbFilter
import androidx.media3.effect.RgbMatrix
import com.harish.videoeditor.domain.model.Filter
import com.harish.videoeditor.domain.model.FilterPreset

/**
 * Turns the Filter settings into Media3 colour effects. The same list is used for the live
 * preview and for the exported video, so what you see is what you get.
 */
object FilterEffects {

    fun videoEffects(filter: Filter): List<Effect> = buildList {
        when (filter.preset) {
            FilterPreset.NONE -> Unit
            FilterPreset.VIVID -> {
                add(HslAdjustment.Builder().adjustSaturation(30f).build())
                add(Contrast(0.12f))
            }
            FilterPreset.WARM -> add(RgbAdjustment.Builder().setRedScale(1.08f).setGreenScale(1.02f).setBlueScale(0.88f).build())
            FilterPreset.COOL -> add(RgbAdjustment.Builder().setRedScale(0.9f).setGreenScale(1.0f).setBlueScale(1.1f).build())
            FilterPreset.MONO -> add(RgbFilter.createGrayscaleFilter())
            FilterPreset.VINTAGE -> {
                add(SepiaMatrix)
                add(Contrast(-0.08f))
            }
        }
        // Sliders: -1..1 each, kept gentle so the ends still look natural
        if (filter.brightness != 0f) add(Brightness(filter.brightness * 0.4f))
        if (filter.contrast != 0f) add(Contrast(filter.contrast * 0.5f))
        if (filter.saturation != 0f) add(HslAdjustment.Builder().adjustSaturation(filter.saturation * 60f).build())
    }

    /** Old-photo brown tint. 4x4 colour matrix, column by column (OpenGL order). */
    private object SepiaMatrix : RgbMatrix {
        private val matrix = floatArrayOf(
            0.393f, 0.349f, 0.272f, 0f,
            0.769f, 0.686f, 0.534f, 0f,
            0.189f, 0.168f, 0.131f, 0f,
            0f, 0f, 0f, 1f
        )

        override fun getMatrix(presentationTimeUs: Long, useHdr: Boolean): FloatArray = matrix
    }
}
