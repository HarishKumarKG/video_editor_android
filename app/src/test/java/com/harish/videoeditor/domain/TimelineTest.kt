package com.harish.videoeditor.domain

import com.harish.videoeditor.domain.edit.Timeline
import com.harish.videoeditor.domain.model.Canvas
import com.harish.videoeditor.domain.model.Clip
import com.harish.videoeditor.domain.model.ExportOptions
import com.harish.videoeditor.domain.model.ExportQuality
import com.harish.videoeditor.domain.model.OutputSize
import com.harish.videoeditor.domain.model.Project
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TimelineTest {

    private fun clip(id: Long, ms: Long, w: Int = 1920, h: Int = 1080) =
        Clip(id = id, uri = "content://v/$id", name = "v$id", sourceDurationMs = ms, width = w, height = h)

    private val project = Project(clips = listOf(clip(1, 10_000), clip(2, 10_000).copy(speed = 2f)))

    @Test fun `speed changes how long a clip plays`() {
        assertEquals(15_000L, project.durationMs) // 10 s + 10 s at 2x
        assertEquals(10_000L, Timeline.clipStartTime(project, 1))
    }

    @Test fun `locate finds the clip and the spot in its file`() {
        assertEquals(Timeline.Position(0, 4_000), Timeline.locate(project, 4_000))
        // 2 s into the 2x clip = 4 s into its file
        assertEquals(Timeline.Position(1, 4_000), Timeline.locate(project, 12_000))
        // past the end: last clip, its end
        assertEquals(Timeline.Position(1, 10_000), Timeline.locate(project, 99_000))
    }

    @Test fun `split cuts at the playhead`() {
        val result = Timeline.split(project, 1, 12_000, newId = 9)!!
        assertEquals(3, result.clips.size)
        assertEquals(0L to 4_000L, result.clips[1].startMs to result.clips[1].endMs)
        assertEquals(4_000L to 10_000L, result.clips[2].startMs to result.clips[2].endMs)
        assertEquals(9L, result.clips[2].id)
        assertEquals(project.durationMs, result.durationMs) // nothing lost
    }

    @Test fun `split right at an edge is refused`() {
        assertNull(Timeline.split(project, 0, 100, newId = 9))
        assertNull(Timeline.split(project, 0, 9_900, newId = 9))
    }

    @Test fun `trim keeps a sensible range`() {
        val c = clip(1, 10_000)
        assertEquals(2_000L to 5_000L, Timeline.trim(c, 2_000, 5_000).let { it.startMs to it.endMs })
        val tiny = Timeline.trim(c, 5_000, 5_000)
        assertEquals(Timeline.MIN_CLIP_MS, tiny.trimmedMs)
        assertEquals(10_000L, Timeline.trim(c, 0, 99_000).endMs)
    }

    @Test fun `move, duplicate and delete`() {
        val moved = Timeline.move(project, 1, 0)
        assertEquals(listOf(2L, 1L), moved.clips.map { it.id })
        val copied = Timeline.duplicate(project, 0, newId = 7)
        assertEquals(listOf(1L, 7L, 2L), copied.clips.map { it.id })
        assertEquals(listOf(2L), Timeline.delete(project, 0).clips.map { it.id })
    }

    @Test fun `rotation turns the shape`() {
        val c = clip(1, 1_000)
        val turned = Timeline.rotate(c)
        assertEquals(90, turned.rotation)
        assertEquals(9f / 16f, turned.aspect, 1e-4f)
        assertEquals(0, Timeline.rotate(Timeline.rotate(Timeline.rotate(turned))).rotation)
    }

    @Test fun `output size uses the short side as the quality`() {
        val p916 = project.copy(canvas = Canvas.PORTRAIT_9_16)
        assertEquals(OutputSize(1080, 1920), Timeline.outputSize(p916, ExportOptions(ExportQuality.FULL_HD_1080)))
        assertEquals(OutputSize(1920, 1080), Timeline.outputSize(project, ExportOptions(ExportQuality.FULL_HD_1080)))
        assertEquals(OutputSize(2160, 2160), Timeline.outputSize(project.copy(canvas = Canvas.SQUARE), ExportOptions(ExportQuality.UHD_4K)))
        assertEquals(OutputSize(720, 900), Timeline.outputSize(project.copy(canvas = Canvas.PORTRAIT_4_5), ExportOptions(ExportQuality.HD_720)))
    }

    @Test fun `original canvas follows the first clip, even a phone video filmed upright`() {
        val upright = Project(clips = listOf(clip(1, 1_000, w = 1080, h = 1920)))
        assertEquals(OutputSize(1080, 1920), Timeline.outputSize(upright, ExportOptions(ExportQuality.FULL_HD_1080)))
    }

    @Test fun `bitrate grows with size and frame rate`() {
        val fhd = Timeline.videoBitrate(OutputSize(1920, 1080), 30)
        assertEquals(9_331_200, fhd)
        assert(Timeline.videoBitrate(OutputSize(3840, 2160), 60) <= 80_000_000)
    }

    @Test fun `photos show for a chosen time and join like clips`() {
        val photo = Timeline.setPhotoDuration(
            Clip(id = 5, uri = "content://p/5", name = "p", sourceDurationMs = Timeline.MAX_PHOTO_MS,
                width = 3000, height = 4000, isImage = true, mimeType = "image/jpeg"),
            Timeline.DEFAULT_PHOTO_MS
        )
        assertEquals(3_000L, photo.playMs)
        val p = Project(clips = listOf(clip(1, 10_000), photo))
        assertEquals(13_000L, p.durationMs)
        assertEquals(Timeline.Position(1, 1_000), Timeline.locate(p, 11_000))
        // limits: half a second to 15 seconds
        assertEquals(500L, Timeline.setPhotoDuration(photo, 100).playMs)
        assertEquals(15_000L, Timeline.setPhotoDuration(photo, 60_000).playMs)
        // drag the photo to the front
        assertEquals(listOf(5L, 1L), Timeline.move(p, 1, 0).clips.map { it.id })
    }

    @Test fun `songs sit anywhere on the music track and stop with the video`() {
        val song = com.harish.videoeditor.domain.model.Music(id = 3, uri = "content://a/3", name = "s", durationMs = 220_000)
        // video is 15 s long; a song placed at 5 s plays 10 s, then the video ends
        val placed = Timeline.placeSong(project, song, 5_000)
        assertEquals(5_000L, placed.startMs)
        assertEquals(10_000L, Timeline.songPlayMs(project, placed))
        // use 0:30–0:38 of the song: it plays 8 s, from 0:05 to 0:13
        val cut = Timeline.trimSong(placed, 30_000, 38_000)
        assertEquals(8_000L, Timeline.songPlayMs(project, cut))
        assertEquals(32_000L, Timeline.songPositionAt(project, cut, 7_000))
        assertNull(Timeline.songPositionAt(project, cut, 4_000))  // not started yet
        assertNull(Timeline.songPositionAt(project, cut, 13_000)) // already over
        // a start past the end of the video is pulled back inside it
        assertEquals(14_700L, Timeline.placeSong(project, song, 99_000).startMs)
    }

    @Test fun `dragging a song's edges and body`() {
        val m = com.harish.videoeditor.domain.model.Music(
            id = 3, uri = "content://a/3", name = "s", durationMs = 60_000,
            startMs = 2_000, trimStartMs = 10_000, trimEndMs = 20_000
        )
        // left edge right by 2 s: starts 2 s later in the video and in the song, same end
        val left = Timeline.dragSongStart(m, 2_000)
        assertEquals(4_000L to 12_000L, left.startMs to left.trimStartMs)
        assertEquals(m.endMs, left.endMs)
        // left edge can't go before the video's start
        assertEquals(0L, Timeline.dragSongStart(m, -9_000).startMs)
        // right edge: shorter, never past the end of the file
        assertEquals(15_000L, Timeline.dragSongEnd(m, -5_000).trimEndMs)
        assertEquals(60_000L, Timeline.dragSongEnd(m, 99_000).trimEndMs)
        // body: move along the video
        assertEquals(7_000L, Timeline.moveSong(project, m, 7_000).startMs)
        assertEquals(0L, Timeline.moveSong(project, m, -3_000).startMs)
    }

    @Test fun `split and duplicate a song`() {
        val m = com.harish.videoeditor.domain.model.Music(
            id = 3, uri = "content://a/3", name = "s", durationMs = 60_000,
            startMs = 2_000, trimStartMs = 10_000, trimEndMs = 20_000
        )
        val p = project.copy(music = listOf(m))
        val cut = Timeline.splitSong(p, 3, 6_000, newId = 4)!!
        assertEquals(2, cut.music.size)
        assertEquals(10_000L to 14_000L, cut.music[0].trimStartMs to cut.music[0].trimEndMs)
        assertEquals(6_000L, cut.music[1].startMs)
        assertEquals(14_000L to 20_000L, cut.music[1].trimStartMs to cut.music[1].trimEndMs)
        assertNull(Timeline.splitSong(p, 3, 2_100, newId = 4)) // too close to its start
        val copied = Timeline.duplicateSong(p, 3, newId = 5)
        assertEquals(12_000L, copied.music.last().startMs) // right after the original (2 s + 10 s)
    }

    @Test fun `apply one volume to every video clip, photos keep none`() {
        val photo = clip(9, 1_000).copy(isImage = true)
        val p = project.copy(clips = project.clips + photo)
        val all = Timeline.setAllVolumes(p, 0.4f)
        assertEquals(listOf(0.4f, 0.4f, 1f), all.clips.map { it.volume })
        assertEquals(2f, Timeline.setAllVolumes(p, 5f).clips.first().volume) // at most 200%
    }
}
