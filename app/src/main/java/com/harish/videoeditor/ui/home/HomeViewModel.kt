package com.harish.videoeditor.ui.home

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.harish.videoeditor.data.export.ExportState
import com.harish.videoeditor.data.export.ExportedVideo
import com.harish.videoeditor.data.export.ExportManager
import com.harish.videoeditor.data.export.ExportedVideos
import com.harish.videoeditor.data.media.MediaReader
import com.harish.videoeditor.data.project.ProjectSession
import com.harish.videoeditor.data.settings.ThemeRepository
import com.harish.videoeditor.domain.model.Project
import com.harish.videoeditor.domain.model.ThemeMode
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val session: ProjectSession,
    private val mediaReader: MediaReader,
    private val exportedVideos: ExportedVideos,
    private val themeRepository: ThemeRepository,
    exportManager: ExportManager
) : ViewModel() {

    /** The project still open from before (offered as "Continue editing"). */
    val project: StateFlow<Project?> = session.project
    val themeMode: StateFlow<ThemeMode> = themeRepository.themeMode

    private val _videos = MutableStateFlow<List<ExportedVideo>>(emptyList())
    val videos: StateFlow<List<ExportedVideo>> = _videos.asStateFlow()

    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading.asStateFlow()

    /** Fires once the picked videos are read and the editor can open. */
    private val _openEditor = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val openEditor: SharedFlow<Unit> = _openEditor.asSharedFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 2)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        refresh()
        // A finished export shows up in the list right away
        viewModelScope.launch {
            exportManager.state.collect { if (it is ExportState.Done) refresh() }
        }
    }

    fun refresh() {
        viewModelScope.launch { _videos.value = exportedVideos.list() }
    }

    /** New project from the videos and photos picked in Android's picker, in the order picked. */
    fun newProject(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _loading.value = true
            val clips = uris.mapNotNull { mediaReader.readMedia(it, session.newId()) }
            _loading.value = false
            if (clips.isEmpty()) {
                _messages.tryEmit("Those files couldn't be opened")
                return@launch
            }
            if (clips.size < uris.size) _messages.tryEmit("Some files couldn't be opened")
            session.start(Project(clips = clips))
            _openEditor.tryEmit(Unit)
        }
    }

    fun closeProject() = session.close()

    fun toggleDarkMode(isDarkNow: Boolean) =
        themeRepository.setThemeMode(if (isDarkNow) ThemeMode.LIGHT else ThemeMode.DARK)
}
