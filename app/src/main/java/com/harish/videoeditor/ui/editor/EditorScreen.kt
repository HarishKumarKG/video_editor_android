package com.harish.videoeditor.ui.editor

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.harish.videoeditor.R
import com.harish.videoeditor.data.export.ExportState
import com.harish.videoeditor.domain.model.Music
import com.harish.videoeditor.domain.model.TextItem
import com.harish.videoeditor.ui.common.formatTimeTenths
import com.harish.videoeditor.ui.theme.BrandBackground

/** Which tool sheet is open. */
private enum class Sheet { TRIM, PHOTO, SPEED, VOLUME, CANVAS, MUSIC, TEXT, FILTER, EXPORT }

/**
 * The editing screen:
 *   top:    back · Undo · Export
 *   middle: the preview (tap to play / pause), play button and time
 *   bottom: the timeline (songs over clips, scroll / pinch, tap to select, drag to move) and
 *           the tools for what's selected
 */
@Composable
fun EditorScreen(onBack: () -> Unit, viewModel: EditorViewModel = hiltViewModel()) {
    val project = viewModel.project.collectAsStateWithLifecycle().value
    if (project == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val context = LocalContext.current
    val selected by viewModel.selected.collectAsStateWithLifecycle()
    val canUndo by viewModel.canUndo.collectAsStateWithLifecycle()
    val timeMs by viewModel.preview.timeMs.collectAsStateWithLifecycle()
    val isPlaying by viewModel.preview.isPlaying.collectAsStateWithLifecycle()
    val clipIndex by viewModel.preview.clipIndex.collectAsStateWithLifecycle()
    val selectedSong by viewModel.selectedSong.collectAsStateWithLifecycle()
    val photo by viewModel.preview.photo.collectAsStateWithLifecycle()
    val exportState by viewModel.exportState.collectAsStateWithLifecycle()

    var sheet by rememberSaveable { mutableStateOf<Sheet?>(null) }
    var editingText by remember { mutableStateOf<TextItem?>(null) }
    var editingSong by remember { mutableStateOf<Music?>(null) }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }
    // Leaving the editor stops the sound (the project is kept: Home shows "Continue editing")
    BackHandler { viewModel.preview.pause(); onBack() }

    val addVideos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        viewModel.addClips(uris)
    }
    val pickSong = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) viewModel.addSong(uri)
    }

    BrandBackground(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            // ---------- top bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 4.dp)
            ) {
                IconButton(onClick = { viewModel.preview.pause(); onBack() }) {
                    Icon(painterResource(R.drawable.baseline_arrow_back_24), "Back")
                }
                Text("Edit", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = viewModel::undo, enabled = canUndo) {
                    Icon(painterResource(R.drawable.baseline_undo_24), "Undo")
                }
                Button(
                    onClick = { viewModel.preview.pause(); sheet = Sheet.EXPORT },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary),
                    modifier = Modifier.padding(end = 8.dp)
                ) { Text("Export") }
            }

            // ---------- preview
            EditorPreview(
                project = project,
                preview = viewModel.preview,
                clipIndex = clipIndex,
                timeMs = timeMs,
                isPlaying = isPlaying,
                photo = photo,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            )

            // ---------- play button and time
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Text(formatTimeTenths(timeMs), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                IconButton(onClick = viewModel.preview::togglePlay) {
                    Icon(
                        painterResource(if (isPlaying) R.drawable.baseline_pause_24 else R.drawable.baseline_play_arrow_24),
                        if (isPlaying) "Pause" else "Play",
                        modifier = Modifier.size(32.dp)
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    formatTimeTenths(project.durationMs),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // ---------- timeline: songs, clips and the ruler on one scrolling, zoomable time scale
            EditorTimeline(
                project = project,
                timeMs = timeMs,
                isPlaying = isPlaying,
                selectedClip = selected,
                selectedSongId = selectedSong,
                thumbnails = viewModel.thumbnails,
                onSeek = viewModel.preview::seekTo,
                onUserScroll = viewModel.preview::pause,
                onSelectClip = viewModel::select,
                onMoveClip = viewModel::moveClip,
                onSelectSong = { viewModel.preview.pause(); viewModel.selectSong(it) },
                onSongChange = viewModel::saveSong,
                onAdd = { addVideos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
                onVideoVolume = { i -> viewModel.preview.pause(); viewModel.select(i); sheet = Sheet.VOLUME },
                modifier = Modifier.padding(vertical = 6.dp)
            )

            // ---------- tools
            val selectedIsPhoto = project.clips.getOrNull(selected)?.isImage == true
            val song = project.music.firstOrNull { it.id == selectedSong }
            if (song != null) SongTools(
                onTool = { tool ->
                    viewModel.preview.pause()
                    when (tool) {
                        SongTool.EDIT -> editingSong = song
                        SongTool.SPLIT -> viewModel.splitSong()
                        SongTool.COPY -> viewModel.duplicateSong()
                        SongTool.DELETE -> viewModel.deleteSelectedSong()
                        SongTool.DONE -> viewModel.selectSong(null)
                    }
                }
            ) else Tools(
                isPhoto = selectedIsPhoto,
                onTool = { tool ->
                    viewModel.preview.pause()
                    when (tool) {
                        Tool.TRIM -> sheet = if (selectedIsPhoto) Sheet.PHOTO else Sheet.TRIM
                        Tool.SPLIT -> viewModel.split()
                        Tool.SPEED -> if (selectedIsPhoto) viewModel.setSpeed(1f) else sheet = Sheet.SPEED // photo: explains
                        Tool.VOLUME -> sheet = Sheet.VOLUME
                        Tool.ROTATE -> viewModel.rotate()
                        Tool.FLIP -> viewModel.flip()
                        Tool.COPY -> viewModel.duplicate()
                        Tool.LEFT -> viewModel.moveLeft()
                        Tool.RIGHT -> viewModel.moveRight()
                        Tool.DELETE -> viewModel.delete()
                        Tool.CANVAS -> sheet = Sheet.CANVAS
                        Tool.MUSIC -> sheet = Sheet.MUSIC
                        Tool.TEXT -> sheet = Sheet.TEXT
                        Tool.FILTER -> sheet = Sheet.FILTER
                    }
                }
            )
        }
    }

    // ---------- sheets
    val clip = project.clips.getOrNull(selected)
    val close = { sheet = null }
    when (sheet) {
        Sheet.TRIM -> if (clip != null) TrimSheet(
            clip = clip,
            onPreview = viewModel::previewSource,
            onDone = { s, e -> viewModel.trim(s, e); close() },
            onDismiss = close
        )
        Sheet.PHOTO -> if (clip != null && clip.isImage) PhotoDurationSheet(
            clip = clip,
            onDone = { viewModel.setPhotoDuration(it); close() },
            onDismiss = close
        )
        Sheet.SPEED -> if (clip != null) SpeedSheet(clip.speed, viewModel::setSpeed, close)
        Sheet.VOLUME -> VolumeSheet(
            project = project,
            selected = selected,
            thumbnails = viewModel.thumbnails,
            onSelect = viewModel::select,
            onVolume = viewModel::setClipVolume,
            onApplyToAll = viewModel::setAllVolumes,
            onDismiss = close
        )
        Sheet.CANVAS -> CanvasSheet(project, viewModel::setCanvas, viewModel::setFit, close)
        Sheet.MUSIC -> MusicSheet(
            project = project,
            onAddSong = { pickSong.launch("audio/*") },
            onEditSong = { editingSong = it },
            onDeleteSong = viewModel::deleteSong,
            onDismiss = close
        )
        Sheet.TEXT -> TextSheet(
            project = project,
            onAdd = { editingText = viewModel.newText() },
            onEdit = { editingText = it },
            onDelete = viewModel::deleteText,
            onDismiss = close
        )
        Sheet.FILTER -> FilterSheet(project.filter, viewModel::setFilter, close)
        Sheet.EXPORT -> ExportSheet(project, onExport = { viewModel.export(it); close() }, onDismiss = close)
        null -> Unit
    }

    editingSong?.let { song ->
        SongEditorDialog(
            initial = song,
            project = project,
            onPreview = viewModel::previewAt,
            onSave = { viewModel.saveSong(it); editingSong = null },
            onDismiss = { editingSong = null }
        )
    }

    editingText?.let { item ->
        TextEditorDialog(
            initial = item,
            videoDurationMs = project.durationMs,
            onSave = { viewModel.saveText(it); editingText = null },
            onDismiss = { editingText = null }
        )
    }

    ExportDialog(
        state = exportState,
        onCancel = viewModel::cancelExport,
        onClose = viewModel::dismissExport,
        onOpen = { uri ->
            context.startActivity(
                Intent(Intent.ACTION_VIEW).setDataAndType(uri, "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            )
        },
        onShare = { uri ->
            context.startActivity(
                Intent.createChooser(
                    Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, uri)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                    "Share video"
                )
            )
        }
    )
}

// ---------------------------------------------------------------- tools

private enum class Tool(val label: String, val icon: Int) {
    TRIM("Trim", R.drawable.baseline_crop_24),
    SPLIT("Split", R.drawable.baseline_content_cut_24),
    SPEED("Speed", R.drawable.baseline_speed_24),
    VOLUME("Volume", R.drawable.baseline_volume_up_24),
    ROTATE("Rotate", R.drawable.baseline_rotate_right_24),
    FLIP("Flip", R.drawable.baseline_flip_24),
    COPY("Copy", R.drawable.baseline_content_copy_24),
    LEFT("Move", R.drawable.baseline_chevron_left_24),
    RIGHT("Move", R.drawable.baseline_chevron_right_24),
    DELETE("Delete", R.drawable.baseline_delete_24),
    CANVAS("Canvas", R.drawable.baseline_aspect_ratio_24),
    MUSIC("Music", R.drawable.baseline_music_note_24),
    TEXT("Text", R.drawable.baseline_text_fields_24),
    FILTER("Filter", R.drawable.baseline_tune_24)
}

/**
 * One scrolling row: clip tools (act on the selected clip), then whole-video tools.
 * For a photo, Trim becomes Duration and Speed is greyed out.
 */
@Composable
private fun Tools(isPhoto: Boolean, onTool: (Tool) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Tool.entries.forEach { tool ->
            if (tool == Tool.CANVAS) {
                Box(
                    Modifier
                        .padding(horizontal = 6.dp)
                        .width(1.dp)
                        .height(36.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant)
                )
            }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onTool(tool) }
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                val dimmed = isPhoto && (tool == Tool.SPEED || tool == Tool.VOLUME)
                val color = if (dimmed) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f) else MaterialTheme.colorScheme.onSurface
                Icon(painterResource(if (isPhoto && tool == Tool.TRIM) R.drawable.baseline_timer_24 else tool.icon), null, tint = color)
                Text(if (isPhoto && tool == Tool.TRIM) "Duration" else tool.label, style = MaterialTheme.typography.labelSmall, color = color)
            }
        }
    }
}

/** Tools for the song selected on the timeline. */
private enum class SongTool(val label: String, val icon: Int) {
    EDIT("Edit", R.drawable.baseline_tune_24),
    SPLIT("Split", R.drawable.baseline_content_cut_24),
    COPY("Copy", R.drawable.baseline_content_copy_24),
    DELETE("Delete", R.drawable.baseline_delete_24),
    DONE("Done", R.drawable.baseline_check_24)
}

/** Edit (start, part, volume, fade) · Split at the playhead · Copy · Delete · Done (back to clip tools). */
@Composable
private fun SongTools(onTool: (SongTool) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painterResource(R.drawable.baseline_music_note_24), null,
            tint = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
        SongTool.entries.forEach { tool ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onTool(tool) }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Icon(
                    painterResource(tool.icon), null,
                    tint = if (tool == SongTool.DONE) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface
                )
                Text(tool.label, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

// ---------------------------------------------------------------- export progress / result

@Composable
private fun ExportDialog(
    state: ExportState,
    onCancel: () -> Unit,
    onClose: () -> Unit,
    onOpen: (Uri) -> Unit,
    onShare: (Uri) -> Unit
) {
    when (state) {
        ExportState.Idle -> Unit
        is ExportState.Running -> AlertDialog(
            onDismissRequest = {}, // stays until finished or cancelled
            title = { Text("Making your video… ${state.percent}%") },
            text = {
                Column {
                    LinearProgressIndicator(
                        progress = { state.percent / 100f },
                        color = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "Keep the app open until it's done.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } }
        )
        is ExportState.Done -> AlertDialog(
            onDismissRequest = onClose,
            title = { Text("Saved") },
            text = { Text("${state.fileName}\nis in Movies › Video Editor and your gallery.") },
            confirmButton = {
                Row {
                    TextButton(onClick = { onShare(state.uri) }) { Text("Share") }
                    TextButton(onClick = { onOpen(state.uri) }) { Text("Play", color = MaterialTheme.colorScheme.tertiary) }
                }
            },
            dismissButton = { TextButton(onClick = onClose) { Text("Close") } }
        )
        is ExportState.Failed -> AlertDialog(
            onDismissRequest = onClose,
            title = { Text("Couldn't export") },
            text = { Text(state.message) },
            confirmButton = { TextButton(onClick = onClose) { Text("OK") } }
        )
    }
}
