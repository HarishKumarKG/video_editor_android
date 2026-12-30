package com.harish.videoeditor.ui.editor

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.harish.videoeditor.R
import com.harish.videoeditor.data.export.ExportState
import com.harish.videoeditor.data.media.ThumbnailLoader
import com.harish.videoeditor.domain.model.Clip
import com.harish.videoeditor.domain.model.Project
import com.harish.videoeditor.domain.model.TextItem
import com.harish.videoeditor.ui.common.formatSpeed
import com.harish.videoeditor.ui.common.formatTime
import com.harish.videoeditor.ui.theme.BrandBackground
import kotlin.math.roundToInt

/** Which tool sheet is open. */
private enum class Sheet { TRIM, PHOTO, SPEED, CANVAS, MUSIC, TEXT, FILTER, EXPORT }

/**
 * The editing screen:
 *   top:    back · Undo · Export
 *   middle: the preview (tap to play / pause) and the seek bar
 *   bottom: the clips in order (tap to select, long-press and drag to reorder, + to add more)
 *           and the tools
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
    val photo by viewModel.preview.photo.collectAsStateWithLifecycle()
    val exportState by viewModel.exportState.collectAsStateWithLifecycle()

    var sheet by rememberSaveable { mutableStateOf<Sheet?>(null) }
    var editingText by remember { mutableStateOf<TextItem?>(null) }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }
    // Leaving the editor stops the sound (the project is kept: Home shows "Continue editing")
    BackHandler { viewModel.preview.pause(); onBack() }

    val addVideos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        viewModel.addClips(uris)
    }
    val pickSong = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) viewModel.setMusic(uri)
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

            // ---------- seek bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp)
            ) {
                IconButton(onClick = viewModel.preview::togglePlay) {
                    Icon(
                        painterResource(if (isPlaying) R.drawable.baseline_pause_24 else R.drawable.baseline_play_arrow_24),
                        if (isPlaying) "Pause" else "Play"
                    )
                }
                Text(formatTime(timeMs), style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = if (project.durationMs > 0) timeMs.toFloat() / project.durationMs else 0f,
                    onValueChange = { viewModel.preview.seekTo((it * project.durationMs).toLong()) },
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.tertiary,
                        activeTrackColor = MaterialTheme.colorScheme.tertiary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                )
                Text(formatTime(project.durationMs), style = MaterialTheme.typography.labelMedium)
            }

            // ---------- clips
            ClipStrip(
                project = project,
                selected = selected,
                thumbnails = viewModel.thumbnails,
                onSelect = viewModel::select,
                onMove = viewModel::moveClip,
                onAdd = { addVideos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
            )

            // ---------- tools
            val selectedIsPhoto = project.clips.getOrNull(selected)?.isImage == true
            Tools(
                isPhoto = selectedIsPhoto,
                onTool = { tool ->
                    viewModel.preview.pause()
                    when (tool) {
                        Tool.TRIM -> sheet = if (selectedIsPhoto) Sheet.PHOTO else Sheet.TRIM
                        Tool.SPLIT -> viewModel.split()
                        Tool.SPEED -> if (selectedIsPhoto) viewModel.setSpeed(1f) else sheet = Sheet.SPEED // photo: explains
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
        Sheet.CANVAS -> CanvasSheet(project, viewModel::setCanvas, viewModel::setFit, close)
        Sheet.MUSIC -> MusicSheet(
            project = project,
            onPickSong = { pickSong.launch("audio/*") },
            onMusicVolume = viewModel::setMusicVolume,
            onVideoVolume = viewModel::setVideoVolume,
            onFade = viewModel::setMusicFade,
            onRemove = viewModel::removeMusic,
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

// ---------------------------------------------------------------- clip strip

/**
 * The clips in playing order. Tap to select; long-press and drag sideways to change the order:
 * the card lifts, the others slide out of its way, and it drops into the gap you let go at.
 */
@Composable
private fun ClipStrip(
    project: Project,
    selected: Int,
    thumbnails: ThumbnailLoader,
    onSelect: (Int) -> Unit,
    onMove: (from: Int, to: Int) -> Unit,
    onAdd: () -> Unit
) {
    val stepPx = with(LocalDensity.current) { CARD_STEP.toPx() }
    val haptics = LocalHapticFeedback.current
    var dragFrom by remember { mutableStateOf<Int?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val lastIndex by rememberUpdatedState(project.clips.lastIndex)
    val move by rememberUpdatedState(onMove)

    // Where the dragged card would land if dropped now
    fun targetOf(from: Int) = (from + (dragOffset / stepPx).roundToInt()).coerceIn(0, lastIndex)

    LazyRow(
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
        userScrollEnabled = dragFrom == null, // the strip stays still while a card is dragged
        modifier = Modifier.fillMaxWidth()
    ) {
        itemsIndexed(project.clips, key = { _, c -> c.id }) { i, clip ->
            val index by rememberUpdatedState(i)
            val from = dragFrom
            val target = from?.let(::targetOf)
            // Cards between the old and new place slide one step to make room
            val shift = when {
                from == null || target == null || i == from -> 0f
                from < target && i in (from + 1)..target -> -stepPx
                from > target && i in target until from -> stepPx
                else -> 0f
            }
            ClipCard(
                clip = clip,
                selected = i == selected,
                lifted = i == from,
                thumbnails = thumbnails,
                modifier = Modifier
                    .zIndex(if (i == from) 1f else 0f)
                    .graphicsLayer {
                        translationX = if (i == from) dragOffset else shift
                        if (i == from) { scaleX = 1.1f; scaleY = 1.1f }
                    },
                dragModifier = Modifier.pointerInput(clip.id) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            dragFrom = index
                            dragOffset = 0f
                        },
                        onDrag = { change, amount ->
                            change.consume()
                            dragOffset += amount.x
                        },
                        onDragEnd = {
                            val start = dragFrom
                            if (start != null) {
                                val end = targetOf(start)
                                if (end != start) move(start, end)
                            }
                            dragFrom = null
                            dragOffset = 0f
                        },
                        onDragCancel = {
                            dragFrom = null
                            dragOffset = 0f
                        }
                    )
                },
                onClick = { onSelect(i) }
            )
        }
        item(key = "add") {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable(onClick = onAdd)
            ) {
                Icon(painterResource(R.drawable.baseline_add_24), "Add videos", tint = MaterialTheme.colorScheme.tertiary)
            }
        }
    }
}

/** Width of one card plus the gap after it: how far a dragged card moves per place. */
private val CARD_STEP = 80.dp

@Composable
private fun ClipCard(
    clip: Clip,
    selected: Boolean,
    lifted: Boolean,
    thumbnails: ThumbnailLoader,
    modifier: Modifier,
    dragModifier: Modifier,
    onClick: () -> Unit
) {
    val sizePx = with(LocalDensity.current) { 72.dp.roundToPx() }
    val frame by produceState<android.graphics.Bitmap?>(null, clip.uri, clip.startMs) {
        value = if (clip.isImage) thumbnails.frame(clip.uri, 0, sizePx, isImage = true)
        else thumbnails.frame(clip.uri, clip.startMs + 500, sizePx)
    }
    Column(modifier.padding(end = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(72.dp)
                .shadow(if (lifted) 12.dp else 0.dp, RoundedCornerShape(12.dp))
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black)
                .border(
                    if (selected || lifted) 3.dp else 0.dp,
                    if (selected || lifted) MaterialTheme.colorScheme.tertiary else Color.Transparent,
                    RoundedCornerShape(12.dp)
                )
                .then(dragModifier)
                .clickable(onClick = onClick)
        ) {
            frame?.let {
                Image(it.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            if (clip.isImage) {
                Icon(
                    painterResource(R.drawable.baseline_photo_24),
                    contentDescription = "Photo",
                    tint = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(4.dp)
                        .size(16.dp)
                )
            }
            if (clip.speed != 1f) {
                Text(
                    formatSpeed(clip.speed),
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 4.dp)
                )
            }
        }
        Text(formatTime(clip.playMs), style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 2.dp))
    }
}

// ---------------------------------------------------------------- tools

private enum class Tool(val label: String, val icon: Int) {
    TRIM("Trim", R.drawable.baseline_crop_24),
    SPLIT("Split", R.drawable.baseline_content_cut_24),
    SPEED("Speed", R.drawable.baseline_speed_24),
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
                val dimmed = isPhoto && tool == Tool.SPEED
                val color = if (dimmed) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f) else MaterialTheme.colorScheme.onSurface
                Icon(painterResource(if (isPhoto && tool == Tool.TRIM) R.drawable.baseline_timer_24 else tool.icon), null, tint = color)
                Text(if (isPhoto && tool == Tool.TRIM) "Duration" else tool.label, style = MaterialTheme.typography.labelSmall, color = color)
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
