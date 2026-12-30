package com.harish.videoeditor.editor

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.view.TextureView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.image.ImageOutput
import com.harish.videoeditor.domain.edit.Timeline
import com.harish.videoeditor.domain.model.Filter
import com.harish.videoeditor.domain.model.Project
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Plays the project while you edit, without making a file.
 *
 * The clips go into ExoPlayer as a playlist, each cut to its trim. Speed is switched as each
 * clip starts, the song plays in a second player kept in step, and the colour filter runs
 * live on the GPU (the same effects the export uses). Canvas, rotation and texts are drawn
 * by the screen on top.
 *
 * "Time" here is the finished video's time (after speed changes), like everywhere else.
 */
class PreviewPlayer(context: Context, private val scope: CoroutineScope) {

    val player: ExoPlayer = ExoPlayer.Builder(context).build()
    private val music: ExoPlayer = ExoPlayer.Builder(context).build().apply { repeatMode = Player.REPEAT_MODE_ONE }

    private var project = Project()
    private var clipKeys: List<String> = emptyList()
    private var musicUri: String? = null
    private var filter = Filter()
    private var effectsOn = false

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _timeMs = MutableStateFlow(0L)
    val timeMs: StateFlow<Long> = _timeMs.asStateFlow()

    /** The clip showing right now (for rotation in the preview). */
    private val _clipIndex = MutableStateFlow(0)
    val clipIndex: StateFlow<Int> = _clipIndex.asStateFlow()

    /** The photo on screen while a photo clip plays (ExoPlayer hands photos over as pictures). */
    private val _photo = MutableStateFlow<Bitmap?>(null)
    val photo: StateFlow<Bitmap?> = _photo.asStateFlow()

    init {
        player.setImageOutput(object : ImageOutput {
            override fun onImageAvailable(presentationTimeUs: Long, bitmap: Bitmap) {
                _photo.value = bitmap
            }

            override fun onDisabled() {
                _photo.value = null
            }
        })
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                _clipIndex.value = player.currentMediaItemIndex
                if (project.clips.getOrNull(player.currentMediaItemIndex)?.isImage != true) _photo.value = null
                applySpeed()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                _isPlaying.value = isPlaying
                if (isPlaying) music.play() else music.pause()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    player.playWhenReady = false
                    _timeMs.value = project.durationMs
                }
            }
        })
        // Moves the time while playing (20 times a second: smooth enough for the seek bar)
        scope.launch {
            while (isActive) {
                if (player.isPlaying) _timeMs.value = currentTime()
                delay(50)
            }
        }
    }

    fun attach(view: TextureView) = player.setVideoTextureView(view)
    fun detach(view: TextureView) = player.clearVideoTextureView(view)

    /** Called after every edit: only what changed is reloaded. */
    fun setProject(p: Project) {
        val keys = p.clips.map { "${it.uri}|${it.startMs}|${it.endMs}|${it.isImage}" }
        val keepTime = _timeMs.value
        project = p
        if (keys != clipKeys) {
            clipKeys = keys
            player.setMediaItems(p.clips.map { clip ->
                if (clip.isImage) {
                    // A photo plays as a still picture for its chosen time
                    MediaItem.Builder()
                        .setUri(Uri.parse(clip.uri))
                        .setMimeType(clip.mimeType.ifBlank { "image/jpeg" })
                        .setImageDurationMs(clip.trimmedMs)
                        .build()
                } else {
                    MediaItem.Builder()
                        .setUri(Uri.parse(clip.uri))
                        .setClippingConfiguration(
                            MediaItem.ClippingConfiguration.Builder()
                                .setStartPositionMs(clip.startMs)
                                .setEndPositionMs(clip.endMs)
                                .build()
                        )
                        .build()
                }
            })
            player.prepare()
            if (p.clips.isNotEmpty()) seekTo(keepTime.coerceAtMost((p.durationMs - 1).coerceAtLeast(0)))
        }
        applySpeed()
        player.volume = p.videoVolume

        val song = p.music
        if (song?.uri != musicUri) {
            musicUri = song?.uri
            if (song == null) music.clearMediaItems()
            else {
                music.setMediaItem(MediaItem.fromUri(Uri.parse(song.uri)))
                music.prepare()
                syncMusic()
            }
        }
        music.volume = song?.volume ?: 0f

        if (p.filter != filter) {
            filter = p.filter
            // The effects pipeline is only switched on once a filter is used (it costs a little battery)
            if (!filter.isNone || effectsOn) {
                effectsOn = true
                runCatching { player.setVideoEffects(FilterEffects.videoEffects(filter)) }
            }
        }
    }

    fun togglePlay() {
        if (player.isPlaying) {
            player.pause()
        } else {
            if (_timeMs.value >= project.durationMs - 50) seekTo(0)
            player.play()
        }
    }

    fun pause() = player.pause()

    fun seekTo(timeMs: Long) {
        val pos = Timeline.locate(project, timeMs) ?: return
        val clip = project.clips[pos.clipIndex]
        player.seekTo(pos.clipIndex, pos.sourceMs - clip.startMs)
        _timeMs.value = timeMs
        _clipIndex.value = pos.clipIndex
        applySpeed()
        syncMusic()
    }

    fun release() {
        player.release()
        music.release()
    }

    private fun currentTime(): Long {
        val index = player.currentMediaItemIndex
        val clip = project.clips.getOrNull(index) ?: return 0
        return Timeline.clipStartTime(project, index) + (player.currentPosition / clip.speed).toLong()
    }

    private fun applySpeed() {
        val clip = project.clips.getOrNull(player.currentMediaItemIndex) ?: return
        if (player.playbackParameters.speed != clip.speed) player.playbackParameters = PlaybackParameters(clip.speed)
    }

    /** Puts the song at the matching spot (it repeats, so the spot wraps around). */
    private fun syncMusic() {
        val song = project.music ?: return
        if (song.durationMs > 0) music.seekTo(_timeMs.value % song.durationMs)
    }
}
