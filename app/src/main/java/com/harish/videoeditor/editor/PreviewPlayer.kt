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
import kotlin.math.abs

/**
 * Plays the project while you edit, without making a file.
 *
 * The clips go into ExoPlayer as a playlist, each cut to its trim. Speed is switched as each
 * clip starts, each song plays in its own small player kept in step, and the colour filter runs
 * live on the GPU (the same effects the export uses). Canvas, rotation and texts are drawn
 * by the screen on top.
 *
 * "Time" here is the finished video's time (after speed changes), like everywhere else.
 */
class PreviewPlayer(private val context: Context, private val scope: CoroutineScope) {

    val player: ExoPlayer = ExoPlayer.Builder(context).build()
    /** One small player per song on the music track, started and stopped as the playhead passes. */
    private val songPlayers = HashMap<Long, ExoPlayer>()
    private val songUris = HashMap<Long, String>()

    private var project = Project()
    private var clipKeys: List<String> = emptyList()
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
                syncSongs(force = true)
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
                syncSongs(force = false)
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

        updateSongPlayers(p)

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
        syncSongs(force = true)
    }

    fun release() {
        player.release()
        songPlayers.values.forEach { it.release() }
        songPlayers.clear()
    }

    private fun currentTime(): Long {
        val index = player.currentMediaItemIndex
        val clip = project.clips.getOrNull(index) ?: return 0
        return Timeline.clipStartTime(project, index) + (player.currentPosition / clip.speed).toLong()
    }

    /** Speed and loudness of the clip playing now (each clip has its own). */
    private fun applySpeed() {
        val clip = project.clips.getOrNull(player.currentMediaItemIndex) ?: return
        if (player.playbackParameters.speed != clip.speed) player.playbackParameters = PlaybackParameters(clip.speed)
        // The phone's player stops at 100%; above that the preview plays at 100%, the export is louder
        player.volume = clip.volume.coerceIn(0f, 1f)
    }

    /** A player for each song (new songs get one, removed songs give theirs back). */
    private fun updateSongPlayers(p: Project) {
        val ids = p.music.map { it.id }.toSet()
        songPlayers.keys.filter { it !in ids }.forEach { id ->
            songPlayers.remove(id)?.release()
            songUris.remove(id)
        }
        p.music.forEach { song ->
            val sp = songPlayers.getOrPut(song.id) { ExoPlayer.Builder(context).build() }
            if (songUris[song.id] != song.uri) {
                songUris[song.id] = song.uri
                sp.setMediaItem(MediaItem.fromUri(Uri.parse(song.uri)))
                sp.prepare()
            }
            sp.volume = song.volume
        }
        syncSongs(force = true)
    }

    /**
     * Keeps every song in step with the video: playing (at the right spot) while the playhead is
     * inside it, paused otherwise. Small drifts are ignored; more than 0.3 s is corrected.
     */
    private fun syncSongs(force: Boolean) {
        val time = _timeMs.value
        val playing = player.isPlaying
        project.music.forEach { song ->
            val sp = songPlayers[song.id] ?: return@forEach
            val at = Timeline.songPositionAt(project, song, time)
            if (at != null && playing) {
                val drifted = sp.isPlaying && abs(sp.currentPosition - at) > 300
                if (force || !sp.playWhenReady || drifted) sp.seekTo(at)
                sp.play()
            } else {
                if (sp.playWhenReady) sp.pause()
                if (force) sp.seekTo(at ?: song.trimStartMs)
            }
        }
    }
}
