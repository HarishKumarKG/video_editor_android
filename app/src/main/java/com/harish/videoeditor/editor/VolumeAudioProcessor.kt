package com.harish.videoeditor.editor

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import java.nio.ByteBuffer

/**
 * Sets the loudness of one sound (the clips' own sound or the song), with optional fades.
 *
 * Example for a song under a 60 s video, volume 0.8, 2 s fades:
 *   0–2 s   rises 0% -> 80%
 *   2–58 s  stays at 80%
 *   58–60 s falls 80% -> 0%
 *
 * It counts the audio it has processed to know "where" it is, so it works the same when the
 * song repeats (the fade-out still happens at the end of the video, not the end of the song).
 */
class VolumeAudioProcessor(
    private val volume: Float,
    private val fadeInUs: Long = 0,
    /** When the fade-out ENDS (= length of the video), or 0 for no fade-out. */
    private val endUs: Long = 0,
    private val fadeOutUs: Long = 0
) : BaseAudioProcessor() {

    private var framesDone = 0L

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT -> inputAudioFormat
            else -> throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val output = replaceOutputBuffer(size)
        val channels = inputAudioFormat.channelCount
        val float = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val frames = size / (channels * if (float) 4 else 2)
        val rate = inputAudioFormat.sampleRate.toLong()
        for (i in 0 until frames) {
            val timeUs = (framesDone + i) * 1_000_000L / rate
            val g = gainAt(timeUs, volume, fadeInUs, endUs, fadeOutUs)
            repeat(channels) {
                if (float) {
                    output.putFloat((inputBuffer.getFloat() * g).coerceIn(-1f, 1f))
                } else {
                    val s = (inputBuffer.getShort() * g).toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    output.putShort(s.toShort())
                }
            }
        }
        framesDone += frames
        inputBuffer.position(inputBuffer.limit())
        output.flip()
    }

    override fun onReset() {
        framesDone = 0
    }

    companion object {
        /** Loudness at [timeUs]: [volume], scaled down near the start / end when fading. */
        internal fun gainAt(timeUs: Long, volume: Float, fadeInUs: Long, endUs: Long, fadeOutUs: Long): Float {
            var g = volume
            if (fadeInUs > 0 && timeUs < fadeInUs) g *= timeUs.toFloat() / fadeInUs
            if (endUs > 0 && fadeOutUs > 0) {
                val left = endUs - timeUs
                if (left < fadeOutUs) g *= (left.coerceAtLeast(0).toFloat() / fadeOutUs)
            }
            return g
        }
    }
}
