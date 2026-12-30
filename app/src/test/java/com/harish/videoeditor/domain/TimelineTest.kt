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
}
