package com.harish.videoeditor.data.project

import com.harish.videoeditor.domain.model.Project
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The project being edited, kept for as long as the app runs. Leaving the editor (Back) keeps
 * it, so Home can offer "Continue editing". Also remembers earlier versions for Undo.
 */
@Singleton
class ProjectSession @Inject constructor() {

    private val _project = MutableStateFlow<Project?>(null)
    val project: StateFlow<Project?> = _project.asStateFlow()

    private val history = ArrayDeque<Project>()
    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

    private var nextId = 1L

    /** Unique ids for clips / texts. */
    fun newId(): Long = nextId++

    fun start(project: Project) {
        history.clear()
        _canUndo.value = false
        _project.value = project
    }

    /** Applies an edit; the previous version is kept for Undo (up to 50 steps). */
    fun edit(change: (Project) -> Project) {
        val current = _project.value ?: return
        val updated = change(current)
        if (updated == current) return
        history.addLast(current)
        if (history.size > MAX_UNDO) history.removeFirst()
        _canUndo.value = true
        _project.value = updated
    }

    fun undo() {
        val previous = history.removeLastOrNull() ?: return
        _project.value = previous
        _canUndo.value = history.isNotEmpty()
    }

    fun close() {
        history.clear()
        _canUndo.value = false
        _project.value = null
    }

    private companion object {
        const val MAX_UNDO = 50
    }
}
