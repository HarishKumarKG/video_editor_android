package com.harish.videoeditor.ui.editor

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.harish.videoeditor.data.export.ExportManager
import com.harish.videoeditor.data.export.ExportState
import com.harish.videoeditor.data.media.MediaReader
import com.harish.videoeditor.data.media.ThumbnailLoader
import com.harish.videoeditor.data.project.ProjectSession
import com.harish.videoeditor.domain.edit.Timeline
import com.harish.videoeditor.domain.model.Canvas
import com.harish.videoeditor.domain.model.ExportOptions
import com.harish.videoeditor.domain.model.Filter
import com.harish.videoeditor.domain.model.FitMode
import com.harish.videoeditor.domain.model.Music
import com.harish.videoeditor.domain.model.Project
import com.harish.videoeditor.domain.model.TextItem
import com.harish.videoeditor.editor.PreviewPlayer
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch

/**
 * The editor: every button ends up here as a small edit on the project
 * (see Timeline for the rules), and the preview follows each change.
 */
@HiltViewModel
class EditorViewModel @Inject constructor(
    @ApplicationContext context: Context,
    private val session: ProjectSession,
    private val mediaReader: MediaReader,
    val thumbnails: ThumbnailLoader,
    private val exportManager: ExportManager
) : ViewModel() {

    val project: StateFlow<Project?> = session.project
    val canUndo: StateFlow<Boolean> = session.canUndo
    val exportState: StateFlow<ExportState> = exportManager.state

    val preview = PreviewPlayer(context, viewModelScope)

    private val _selected = MutableStateFlow(0)
    /** Index of the clip the clip tools act on. */
    val selected: StateFlow<Int> = _selected.asStateFlow()

    private val _selectedSong = MutableStateFlow<Long?>(null)
    /** The song selected on the timeline (then the toolbar shows song tools), or null. */
    val selectedSong: StateFlow<Long?> = _selectedSong.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        viewModelScope.launch {
            project.filterNotNull().collect { p ->
                preview.setProject(p)
                _selected.value = _selected.value.coerceIn(0, (p.clips.size - 1).coerceAtLeast(0))
                if (p.music.none { it.id == _selectedSong.value }) _selectedSong.value = null // deleted / undone
            }
        }
    }

    private val current: Project? get() = project.value
    private val index: Int get() = _selected.value

    fun select(i: Int) {
        val p = current ?: return
        if (i !in p.clips.indices) return
        _selectedSong.value = null
        _selected.value = i
        preview.seekTo(Timeline.clipStartTime(p, i)) // show the start of the tapped clip
    }

    fun undo() = session.undo()

    // ------------------------------------------------------------------ clips

    fun addClips(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val clips = uris.mapNotNull { mediaReader.readMedia(it, session.newId()) }
            if (clips.size < uris.size) _messages.tryEmit("Some files couldn't be opened")
            if (clips.isNotEmpty()) session.edit { it.copy(clips = it.clips + clips) }
        }
    }

    /** Cuts the selected clip at the playhead. */
    fun split() {
        val p = current ?: return
        val time = preview.timeMs.value
        val at = Timeline.locate(p, time)?.clipIndex ?: return
        val result = Timeline.split(p, at, time, session.newId())
        if (result == null) {
            _messages.tryEmit("Move the playhead inside a clip (not right at its start or end) to split it")
            return
        }
        session.edit { result }
        _selected.value = at + 1
    }

    fun delete() {
        val p = current ?: return
        if (p.clips.size <= 1) {
            _messages.tryEmit("A project needs at least one clip")
            return
        }
        session.edit { Timeline.delete(it, index) }
    }

    fun duplicate() = session.edit { Timeline.duplicate(it, index, session.newId()) }

    fun moveLeft() = move(-1)
    fun moveRight() = move(+1)

    private fun move(step: Int) = moveClip(index, index + step)

    /** Drag and drop in the clip strip: [from] goes to [to], the others shift over. */
    fun moveClip(from: Int, to: Int) {
        val p = current ?: return
        if (from !in p.clips.indices || to !in p.clips.indices || from == to) return
        session.edit { Timeline.move(it, from, to) }
        _selected.value = to
    }

    fun rotate() = session.edit { Timeline.updateClip(it, index, Timeline::rotate) }
    fun flip() = session.edit { Timeline.updateClip(it, index) { c -> c.copy(flipped = !c.flipped) } }
    fun setSpeed(speed: Float) {
        if (current?.clips?.getOrNull(index)?.isImage == true) {
            _messages.tryEmit("Speed is for videos. For a photo, use Duration to choose how long it shows")
            return
        }
        session.edit { Timeline.updateClip(it, index) { c -> c.copy(speed = speed) } }
    }

    /** How long the selected photo shows. */
    fun setPhotoDuration(ms: Long) =
        session.edit { Timeline.updateClip(it, index) { c -> if (c.isImage) Timeline.setPhotoDuration(c, ms) else c } }

    fun trim(startMs: Long, endMs: Long) =
        session.edit { Timeline.updateClip(it, index) { c -> Timeline.trim(c, startMs, endMs) } }

    /** While dragging the trim handles: show that frame. */
    fun previewSource(sourceMs: Long) {
        val p = current ?: return
        val clip = p.clips.getOrNull(index) ?: return
        val into = ((sourceMs - clip.startMs).coerceAtLeast(0) / clip.speed).toLong()
        preview.seekTo(Timeline.clipStartTime(p, index) + into.coerceAtMost(clip.playMs))
    }

    // ------------------------------------------------------------------ whole project

    fun setCanvas(canvas: Canvas) = session.edit { it.copy(canvas = canvas) }
    fun setFit(fit: FitMode) = session.edit { it.copy(fit = fit) }
    fun setFilter(filter: Filter) = session.edit { it.copy(filter = filter) }
    /** The selected clip's own sound, 0–200%. */
    fun setClipVolume(volume: Float) = session.edit {
        Timeline.updateClip(it, index) { c -> c.copy(volume = volume.coerceIn(0f, Timeline.MAX_CLIP_VOLUME)) }
    }

    /** "Apply to all": every video clip gets this loudness. */
    fun setAllVolumes(volume: Float) = session.edit { Timeline.setAllVolumes(it, volume) }

    /** Adds a song to the music track, starting at the playhead. */
    fun addSong(uri: Uri) {
        val at = preview.timeMs.value
        viewModelScope.launch {
            val song = mediaReader.readMusic(uri, session.newId())
            if (song == null) _messages.tryEmit("That song couldn't be opened")
            else {
                session.edit { p -> p.copy(music = p.music + Timeline.placeSong(p, song, at)) }
                _selectedSong.value = song.id // ready to move / cut right away
            }
        }
    }

    /** Saves changes made in the song editor (start, part of the song, volume, fade). */
    fun saveSong(song: Music) =
        session.edit { p -> p.copy(music = p.music.map { if (it.id == song.id) song else it }) }

    fun deleteSong(id: Long) = session.edit { p -> p.copy(music = p.music.filterNot { it.id == id }) }

    fun selectSong(id: Long?) {
        _selectedSong.value = id
    }

    /** Cuts the selected song in two at the playhead. */
    fun splitSong() {
        val id = _selectedSong.value ?: return
        val p = current ?: return
        val result = Timeline.splitSong(p, id, preview.timeMs.value, session.newId())
        if (result == null) _messages.tryEmit("Move the playhead inside the song (not right at its start or end) to split it")
        else session.edit { result }
    }

    /** A copy of the selected song, placed right after it. */
    fun duplicateSong() {
        val id = _selectedSong.value ?: return
        val newId = session.newId()
        session.edit { Timeline.duplicateSong(it, id, newId) }
        _selectedSong.value = newId
    }

    fun deleteSelectedSong() {
        val id = _selectedSong.value ?: return
        _selectedSong.value = null
        deleteSong(id)
    }

    /** While dragging in the song editor: show / hear the video at that time. */
    fun previewAt(timeMs: Long) = preview.seekTo(timeMs)

    /** A new text at the playhead, shown for 3 seconds. */
    fun newText(): TextItem {
        val p = current
        val start = preview.timeMs.value
        val end = (start + 3_000).coerceAtMost(p?.durationMs ?: start + 3_000)
        return TextItem(id = session.newId(), text = "", startMs = start, endMs = maxOf(end, start + 500))
    }

    fun saveText(item: TextItem) = session.edit { p ->
        val exists = p.texts.any { it.id == item.id }
        p.copy(texts = if (exists) p.texts.map { if (it.id == item.id) item else it } else p.texts + item)
    }

    fun deleteText(id: Long) = session.edit { p -> p.copy(texts = p.texts.filterNot { it.id == id }) }

    // ------------------------------------------------------------------ export

    fun export(options: ExportOptions) {
        val p = current ?: return
        preview.pause()
        exportManager.start(p, options)
    }

    fun cancelExport() = exportManager.cancel()
    fun dismissExport() = exportManager.dismiss()

    override fun onCleared() {
        preview.release()
    }
}
