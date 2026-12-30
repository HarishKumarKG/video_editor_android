package com.harish.videoeditor.editor

import android.net.Uri
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.effect.SpeedChangeEffect
import androidx.media3.effect.TextureOverlay
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import com.google.common.collect.ImmutableList
import com.harish.videoeditor.domain.edit.Timeline
import com.harish.videoeditor.domain.model.Clip
import com.harish.videoeditor.domain.model.ExportOptions
import com.harish.videoeditor.domain.model.FitMode
import com.harish.videoeditor.domain.model.FrameRate
import com.harish.videoeditor.domain.model.Music
import com.harish.videoeditor.domain.model.OutputSize
import com.harish.videoeditor.domain.model.Project

/**
 * Turns a [Project] into a Media3 "Composition": the recipe Transformer follows to write the
 * finished video.
 *
 *   Sequence 1 (video + its sound): clip 1 -> photo -> clip 2 ..., each video
 *       cut to its trim and sped up / slowed down, each photo shown for its chosen time,
 *       all turned / mirrored and fitted into the canvas
 *   One more sequence per song: silence until the song's start, then the chosen part of
 *       the song with its volume and fades (songs may overlap: Media3 mixes them)
 *   On top of everything: the colour filter and the texts
 *
 * Example: 9:16 at 1080p -> every clip becomes 1080 x 1920 (with black bars when "Fit"),
 * then the songs are mixed in underneath.
 */
object CompositionBuilder {

    private const val FADE_US = 2_000_000L

    fun build(project: Project, options: ExportOptions, size: OutputSize): Composition {
        val sequences = mutableListOf(videoSequence(project, size, options.frameRate.fps))
        // One extra track per song, so songs can sit anywhere and even overlap (they're mixed)
        project.music.forEach { song ->
            val playMs = Timeline.songPlayMs(project, song)
            if (playMs > 0) sequences += songSequence(song, playMs)
        }

        return Composition.Builder(sequences)
            .setEffects(Effects(emptyList(), compositionEffects(project, options, size)))
            .build()
    }

    // ------------------------------------------------------------------ clips

    private fun videoSequence(project: Project, size: OutputSize, fps: Int): EditedMediaItemSequence {
        val items = project.clips.map { clip ->
            if (clip.isImage) photoItem(clip, project, size, fps) else clipItem(clip, project, size)
        }
        return EditedMediaItemSequence.Builder(items)
            // Photos have no sound: fill their time with silence, so videos before and after
            // keep their sound and everything stays in sync
            .experimentalSetForceAudioTrack(project.clips.any { it.isImage })
            .build()
    }

    /** A photo becomes a still video of its chosen length, at the export's frame rate. */
    private fun photoItem(clip: Clip, project: Project, size: OutputSize, fps: Int): EditedMediaItem {
        val mediaItem = MediaItem.Builder()
            .setUri(Uri.parse(clip.uri))
            .setMimeType(clip.mimeType.ifBlank { "image/jpeg" })
            .setImageDurationMs(clip.trimmedMs)
            .build()
        return EditedMediaItem.Builder(mediaItem)
            .setFrameRate(fps)
            .setEffects(Effects(emptyList(), placement(clip, project, size)))
            .build()
    }

    /** Turn / mirror, then fit or fill the canvas: the same for videos and photos. */
    private fun placement(clip: Clip, project: Project, size: OutputSize): List<Effect> = buildList {
        if (clip.rotation != 0 || clip.flipped) {
            add(
                ScaleAndRotateTransformation.Builder()
                    .setScale(if (clip.flipped) -1f else 1f, 1f)
                    // Media3 turns counter-clockwise; our rotation is clockwise
                    .setRotationDegrees(((360 - clip.rotation) % 360).toFloat())
                    .build()
            )
        }
        // Every clip ends up exactly the canvas size, so clips of any shape join cleanly
        add(
            Presentation.createForWidthAndHeight(
                size.width, size.height,
                if (project.fit == FitMode.FIT) Presentation.LAYOUT_SCALE_TO_FIT else Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
            )
        )
    }

    private fun clipItem(clip: Clip, project: Project, size: OutputSize): EditedMediaItem {
        val mediaItem = MediaItem.Builder()
            .setUri(Uri.parse(clip.uri))
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(clip.startMs)
                    .setEndPositionMs(clip.endMs)
                    .build()
            )
            .build()

        val video = mutableListOf<Effect>()
        if (clip.speed != 1f) video += SpeedChangeEffect(clip.speed)
        video += placement(clip, project, size)

        val audio = mutableListOf<AudioProcessor>()
        if (clip.speed != 1f) audio += SonicAudioProcessor().apply { setSpeed(clip.speed) } // faster, same pitch
        if (clip.volume != 1f) audio += VolumeAudioProcessor(clip.volume) // this clip's own loudness, 0–200%

        return EditedMediaItem.Builder(mediaItem)
            .setEffects(Effects(audio, video))
            .build()
    }

    // ------------------------------------------------------------------ music track

    /**
     * One song: silence until its start time, then the chosen part of the song.
     *   song at 0:05, keeping 0:30–1:10 -> [5 s silence][song 0:30 → 1:10]
     * [playMs] is how long it plays (already cut to end with the video).
     */
    private fun songSequence(song: Music, playMs: Long): EditedMediaItemSequence {
        val mediaItem = MediaItem.Builder()
            .setUri(Uri.parse(song.uri))
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(song.trimStartMs)
                    .setEndPositionMs(song.trimStartMs + playMs)
                    .build()
            )
            .build()
        val playUs = playMs * 1000
        val fade = if (song.fade) FADE_US.coerceAtMost(playUs / 3) else 0L
        val item = EditedMediaItem.Builder(mediaItem)
            .setRemoveVideo(true) // album art etc. is not wanted
            .setEffects(
                Effects(
                    listOf(VolumeAudioProcessor(song.volume, fadeInUs = fade, endUs = playUs, fadeOutUs = fade)),
                    emptyList()
                )
            )
            .build()
        return EditedMediaItemSequence.Builder(emptyList<EditedMediaItem>())
            .experimentalSetForceAudioTrack(true) // sound-only track; needed when it starts with silence
            .apply { if (song.startMs > 0) addGap(song.startMs * 1000) }
            .addItem(item)
            .build()
    }

    // ------------------------------------------------------------------ whole video

    private fun compositionEffects(project: Project, options: ExportOptions, size: OutputSize): List<Effect> =
        buildList {
            addAll(FilterEffects.videoEffects(project.filter))
            if (options.frameRate == FrameRate.FPS_30) add(FrameDropEffect.createDefaultFrameDropEffect(30f))
            if (project.texts.isNotEmpty()) {
                val overlays = project.texts.map { TextOverlay(it, size.width, size.height) as TextureOverlay }
                add(OverlayEffect(ImmutableList.copyOf(overlays)))
            }
        }
}
