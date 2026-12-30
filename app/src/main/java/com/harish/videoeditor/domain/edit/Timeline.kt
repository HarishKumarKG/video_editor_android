package com.harish.videoeditor.domain.edit

import com.harish.videoeditor.domain.model.Clip
import com.harish.videoeditor.domain.model.ExportOptions
import com.harish.videoeditor.domain.model.Music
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

    /** Loudest a clip's own sound can be set: 200%. */
    const val MAX_CLIP_VOLUME = 2f

    /** Sets every video clip's own sound to [volume] ("Apply to all"); photos have no sound. */
    fun setAllVolumes(project: Project, volume: Float): Project =
        project.copy(clips = project.clips.map { if (it.isImage) it else it.copy(volume = volume.coerceIn(0f, MAX_CLIP_VOLUME)) })

    /** Turns the clip a quarter turn clockwise: 0 -> 90 -> 180 -> 270 -> 0. */
    fun rotate(clip: Clip): Clip = clip.copy(rotation = (clip.rotation + 90) % 360)

    // ---------------------------------------------------------------- music track

    /**
     * How long [song] really plays: its chosen part, but never past the end of the video.
     * A song placed at 0:50 in a 1:00 video plays at most 10 s. 0 = starts after the video ends.
     */
    fun songPlayMs(project: Project, song: Music): Long =
        song.lengthMs.coerceAtMost(project.durationMs - song.startMs).coerceAtLeast(0)

    /** A new song starts at [atMs] (the playhead), from the beginning of the song. */
    fun placeSong(project: Project, song: Music, atMs: Long): Music =
        song.copy(startMs = atMs.coerceIn(0, (project.durationMs - MIN_CLIP_MS).coerceAtLeast(0)))

    /** Keeps [startMs]..[endMs] of the song file (at least half a second). */
    fun trimSong(song: Music, startMs: Long, endMs: Long): Music {
        val start = startMs.coerceIn(0, (song.durationMs - MIN_CLIP_MS).coerceAtLeast(0))
        val end = endMs.coerceIn(start + MIN_CLIP_MS, song.durationMs.coerceAtLeast(start + MIN_CLIP_MS))
        return song.copy(trimStartMs = start, trimEndMs = end)
    }

    /** Drag the whole song along the video: it starts at [startMs] (never before 0 or after the end). */
    fun moveSong(project: Project, song: Music, startMs: Long): Music =
        song.copy(startMs = startMs.coerceIn(0, (project.durationMs - MIN_CLIP_MS).coerceAtLeast(0)))

    /**
     * Drag the song's LEFT edge by [deltaMs]: the song now begins later (or earlier) in the file
     * AND later (or earlier) in the video, so its end stays where it was.
     * Example: drag right by 2 s -> the first 2 s of that part are cut, the song starts 2 s later.
     */
    fun dragSongStart(song: Music, deltaMs: Long): Music {
        val d = deltaMs
            .coerceAtLeast(-song.trimStartMs)          // can't go before the start of the file
            .coerceAtLeast(-song.startMs)              // ...or before the start of the video
            .coerceAtMost(song.lengthMs - MIN_CLIP_MS) // keep at least a little of the song
        return song.copy(trimStartMs = song.trimStartMs + d, startMs = song.startMs + d)
    }

    /** Drag the song's RIGHT edge by [deltaMs]: it ends sooner (or later, up to the file's end). */
    fun dragSongEnd(song: Music, deltaMs: Long): Music =
        song.copy(trimEndMs = (song.trimEndMs + deltaMs).coerceIn(song.trimStartMs + MIN_CLIP_MS, song.durationMs))

    /** Cuts a song in two at video time [timeMs]. null when the playhead isn't well inside it. */
    fun splitSong(project: Project, songId: Long, timeMs: Long, newId: Long): Project? {
        val song = project.music.firstOrNull { it.id == songId } ?: return null
        val into = timeMs - song.startMs
        if (into < MIN_CLIP_MS || into > songPlayMs(project, song) - MIN_CLIP_MS) return null
        val first = song.copy(trimEndMs = song.trimStartMs + into)
        val second = song.copy(id = newId, startMs = timeMs, trimStartMs = song.trimStartMs + into)
        return project.copy(music = project.music.flatMap { if (it.id == songId) listOf(first, second) else listOf(it) })
    }

    /** Puts a copy of the song right after it (if the video is long enough, otherwise where it fits). */
    fun duplicateSong(project: Project, songId: Long, newId: Long): Project {
        val song = project.music.firstOrNull { it.id == songId } ?: return project
        val copy = moveSong(project, song.copy(id = newId), song.startMs + songPlayMs(project, song))
        return project.copy(music = project.music + copy)
    }

    /** Where in the song file the music is at video time [timeMs], or null if the song isn't playing then. */
    fun songPositionAt(project: Project, song: Music, timeMs: Long): Long? {
        val into = timeMs - song.startMs
        return if (into >= 0 && into < songPlayMs(project, song)) song.trimStartMs + into else null
    }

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
