package com.harish.videoeditor.domain.edit

import com.harish.videoeditor.domain.model.Clip
import com.harish.videoeditor.domain.model.ExportOptions
import com.harish.videoeditor.domain.model.OutputSize
import com.harish.videoeditor.domain.model.Project
import kotlin.math.roundToInt

/**
 * The editing rules, as small pure functions on [Project]. The screen calls these and shows
 * the result; nothing here touches Android, so every rule has a unit test.
 *
 * Times called "time" are in the FINISHED video (after speed changes).
 * Example: clips of 10 s (1x) and 10 s (2x) -> finished video is 10 + 5 = 15 s;
 * time 12 s is 2 s into the second clip's playback = 4 s into its file.
 */
object Timeline {

    /** Shortest piece trim / split may leave, so a clip never becomes a single frame. */
    const val MIN_CLIP_MS = 300L

    val SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1f, 1.5f, 2f, 3f, 4f)

    /** How long a photo shows: 3 s to start with, anything from half a second to 15 s. */
    const val DEFAULT_PHOTO_MS = 3_000L
    const val MIN_PHOTO_MS = 500L
    const val MAX_PHOTO_MS = 15_000L

    /** Changes how long a photo shows (the photo keeps starting at 0). */
    fun setPhotoDuration(clip: Clip, ms: Long): Clip =
        clip.copy(startMs = 0, endMs = ms.coerceIn(MIN_PHOTO_MS, MAX_PHOTO_MS), speed = 1f)

    /** When clip [index] starts in the finished video. */
    fun clipStartTime(project: Project, index: Int): Long =
        project.clips.take(index.coerceIn(0, project.clips.size)).sumOf { it.playMs }

    /** Which clip plays at [timeMs], and where in that clip's FILE that is. */
    fun locate(project: Project, timeMs: Long): Position? {
        if (project.clips.isEmpty()) return null
        var start = 0L
        project.clips.forEachIndexed { i, clip ->
            val end = start + clip.playMs
            if (timeMs < end || i == project.clips.lastIndex) {
                val intoPlay = (timeMs - start).coerceIn(0, clip.playMs)
                return Position(i, clip.startMs + (intoPlay * clip.speed).toLong())
            }
            start = end
        }
        return null
    }

    data class Position(val clipIndex: Int, val sourceMs: Long)

    /** Cuts clip [index] in two at [timeMs]. null if too close to either end. */
    fun split(project: Project, index: Int, timeMs: Long, newId: Long): Project? {
        val clip = project.clips.getOrNull(index) ?: return null
        val into = timeMs - clipStartTime(project, index)
        val cutAt = clip.startMs + (into * clip.speed).toLong()
        if (cutAt - clip.startMs < MIN_CLIP_MS || clip.endMs - cutAt < MIN_CLIP_MS) return null
        val first = clip.copy(endMs = cutAt)
        val second = clip.copy(id = newId, startMs = cutAt)
        return project.copy(clips = project.clips.toMutableList().apply { set(index, first); add(index + 1, second) })
    }

    /** Keeps only [startMs]..[endMs] of the clip's file (at least [MIN_CLIP_MS] long). */
    fun trim(clip: Clip, startMs: Long, endMs: Long): Clip {
        val start = startMs.coerceIn(0, (clip.sourceDurationMs - MIN_CLIP_MS).coerceAtLeast(0))
        val end = endMs.coerceIn(start + MIN_CLIP_MS, clip.sourceDurationMs.coerceAtLeast(start + MIN_CLIP_MS))
        return clip.copy(startMs = start, endMs = end)
    }

    fun move(project: Project, from: Int, to: Int): Project {
        if (from !in project.clips.indices || to !in project.clips.indices || from == to) return project
        val list = project.clips.toMutableList()
        list.add(to, list.removeAt(from))
        return project.copy(clips = list)
    }

    fun delete(project: Project, index: Int): Project =
        if (index in project.clips.indices) project.copy(clips = project.clips.filterIndexed { i, _ -> i != index })
        else project

    fun duplicate(project: Project, index: Int, newId: Long): Project {
        val clip = project.clips.getOrNull(index) ?: return project
        return project.copy(clips = project.clips.toMutableList().apply { add(index + 1, clip.copy(id = newId)) })
    }

    fun updateClip(project: Project, index: Int, change: (Clip) -> Clip): Project =
        if (index in project.clips.indices)
            project.copy(clips = project.clips.toMutableList().apply { set(index, change(get(index))) })
        else project

    /** Turns the clip a quarter turn clockwise: 0 -> 90 -> 180 -> 270 -> 0. */
    fun rotate(clip: Clip): Clip = clip.copy(rotation = (clip.rotation + 90) % 360)

    // ---------------------------------------------------------------- output

    /** Width / height of the finished video: the canvas, or the first clip's shape for "Original". */
    fun canvasRatio(project: Project): Float =
        project.canvas.ratio ?: project.clips.firstOrNull()?.aspect ?: (16f / 9f)

    /**
     * Pixel size of the finished video. The quality's number is the SHORT side:
     * 1080p in 9:16 = 1080 x 1920; 1080p in 16:9 = 1920 x 1080; 4K square = 2160 x 2160.
     */
    fun outputSize(project: Project, options: ExportOptions): OutputSize {
        val ratio = canvasRatio(project)
        val short = options.quality.shortSide
        return if (ratio >= 1f) OutputSize(even(short * ratio), even(short.toFloat()))
        else OutputSize(even(short.toFloat()), even(short / ratio))
    }

    /** Bits per second for good quality: about 0.15 bits per pixel per frame (1080p30 ≈ 9 Mbit/s). */
    fun videoBitrate(size: OutputSize, fps: Int): Int =
        (size.width.toLong() * size.height * fps * 0.15).toLong().coerceIn(2_000_000, 80_000_000).toInt()

    private fun even(value: Float): Int = (value / 2f).roundToInt() * 2
}
