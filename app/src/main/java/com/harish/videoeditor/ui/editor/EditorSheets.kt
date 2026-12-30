package com.harish.videoeditor.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import com.harish.videoeditor.data.media.ThumbnailLoader
import androidx.compose.foundation.shape.RoundedCornerShape
import com.harish.videoeditor.R
import com.harish.videoeditor.domain.edit.Timeline
import com.harish.videoeditor.domain.model.Canvas
import com.harish.videoeditor.domain.model.Clip
import com.harish.videoeditor.domain.model.ExportOptions
import com.harish.videoeditor.domain.model.ExportQuality
import com.harish.videoeditor.domain.model.Filter
import com.harish.videoeditor.domain.model.FilterPreset
import com.harish.videoeditor.domain.model.FitMode
import com.harish.videoeditor.domain.model.FrameRate
import com.harish.videoeditor.domain.model.Music
import com.harish.videoeditor.domain.model.Project
import com.harish.videoeditor.ui.common.formatSize
import com.harish.videoeditor.ui.common.formatSpeed
import com.harish.videoeditor.ui.common.formatTime

/** Bottom sheet with a title, used by every tool. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolSheet(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 16.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
    )
}

@Composable
fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.tertiary,
            selectedLabelColor = MaterialTheme.colorScheme.onTertiary
        ),
        modifier = Modifier.padding(end = 8.dp)
    )
}

@Composable
private fun ChoiceRow(content: @Composable () -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState())) { content() }
}

@Composable
private fun accentSlider() = SliderDefaults.colors(
    thumbColor = MaterialTheme.colorScheme.tertiary,
    activeTrackColor = MaterialTheme.colorScheme.tertiary
)

@Composable
private fun DoneButton(onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp)
    ) { Text("Done") }
}

// ---------------------------------------------------------------- trim

/** Two handles on the clip's full length; the preview jumps to the frame being dragged. */
@Composable
fun TrimSheet(clip: Clip, onPreview: (Long) -> Unit, onDone: (Long, Long) -> Unit, onDismiss: () -> Unit) {
    var range by remember(clip.id) {
        mutableStateOf(clip.startMs.toFloat()..clip.endMs.toFloat())
    }
    ToolSheet("Trim", onDismiss) {
        Text(clip.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        RangeSlider(
            value = range,
            onValueChange = { new ->
                // preview the handle that moved
                if (new.start != range.start) onPreview(new.start.toLong()) else onPreview(new.endInclusive.toLong())
                range = new
            },
            valueRange = 0f..clip.sourceDurationMs.toFloat().coerceAtLeast(1f),
            colors = accentSlider()
        )
        Row(Modifier.fillMaxWidth()) {
            Text("Start ${formatTime(range.start.toLong())}")
            Spacer(Modifier.weight(1f))
            Text("Length ${formatTime((range.endInclusive - range.start).toLong())}", fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text("End ${formatTime(range.endInclusive.toLong())}")
        }
        DoneButton { onDone(range.start.toLong(), range.endInclusive.toLong()) }
    }
}

// ---------------------------------------------------------------- photo duration

/** How long a photo shows: half a second to 15 seconds, in half-second steps. */
@Composable
fun PhotoDurationSheet(clip: Clip, onDone: (Long) -> Unit, onDismiss: () -> Unit) {
    var seconds by remember(clip.id) { mutableFloatStateOf(clip.trimmedMs / 1000f) }
    val min = Timeline.MIN_PHOTO_MS / 1000f
    val max = Timeline.MAX_PHOTO_MS / 1000f
    ToolSheet("Photo duration", onDismiss) {
        Text(clip.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SectionLabel("Shows for ${"%.1f".format(seconds)} s")
        Slider(
            value = seconds,
            onValueChange = { seconds = (Math.round(it * 2) / 2f).coerceIn(min, max) }, // half-second steps
            valueRange = min..max,
            colors = accentSlider()
        )
        Row {
            listOf(2f, 3f, 5f, 8f).forEach { s -> Choice("${s.toInt()} s", seconds == s) { seconds = s } }
        }
        DoneButton { onDone((seconds * 1000).toLong()) }
    }
}

// ---------------------------------------------------------------- speed

@Composable
fun SpeedSheet(current: Float, onPick: (Float) -> Unit, onDismiss: () -> Unit) {
    ToolSheet("Speed", onDismiss) {
        Text(
            "Below 1x is slow motion, above 1x is fast. The sound keeps its normal pitch.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(8.dp))
        ChoiceRow {
            Timeline.SPEEDS.forEach { s -> Choice(formatSpeed(s), s == current) { onPick(s) } }
        }
        DoneButton(onDismiss)
    }
}

// ---------------------------------------------------------------- canvas

@Composable
fun CanvasSheet(project: Project, onCanvas: (Canvas) -> Unit, onFit: (FitMode) -> Unit, onDismiss: () -> Unit) {
    ToolSheet("Canvas", onDismiss) {
        SectionLabel("Shape")
        ChoiceRow {
            Canvas.entries.forEach { c -> Choice(c.label, c == project.canvas) { onCanvas(c) } }
        }
        Text(
            "9:16 for Reels, Shorts and Status · 1:1 and 4:5 for posts · 16:9 for YouTube",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        SectionLabel("Clips that don't match the shape")
        ChoiceRow {
            Choice("Fit (black bars)", project.fit == FitMode.FIT) { onFit(FitMode.FIT) }
            Choice("Fill (crop edges)", project.fit == FitMode.FILL) { onFit(FitMode.FILL) }
        }
        DoneButton(onDismiss)
    }
}

// ---------------------------------------------------------------- music & volume

/**
 * The music track: every song, where it plays in the video, tap one to change it.
 * Below that, the volume of the clips' own sound.
 */
@Composable
fun MusicSheet(
    project: Project,
    onAddSong: () -> Unit,
    onEditSong: (Music) -> Unit,
    onDeleteSong: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    ToolSheet("Music", onDismiss) {
        SectionLabel("Songs")
        if (project.music.isEmpty()) {
            Text(
                "Add songs from the phone. Each starts at the playhead; you can move it, cut it, and add more. Songs that overlap play together.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        project.music.sortedBy { it.startMs }.forEach { song ->
            val plays = Timeline.songPlayMs(project, song)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onEditSong(song) }
                    .padding(vertical = 6.dp)
            ) {
                Icon(painterResource(R.drawable.baseline_music_note_24), null, tint = MaterialTheme.colorScheme.tertiary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(song.name, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(
                        if (plays > 0) "Plays ${formatTime(song.startMs)} – ${formatTime(song.startMs + plays)} · ${(song.volume * 100).toInt()}%"
                        else "Starts after the video ends: move it earlier",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (plays > 0) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                    )
                }
                IconButton(onClick = { onDeleteSong(song.id) }) {
                    Icon(painterResource(R.drawable.baseline_delete_24), "Remove song")
                }
            }
        }
        OutlinedButton(onClick = onAddSong, modifier = Modifier.padding(top = 4.dp)) {
            Icon(painterResource(R.drawable.baseline_add_24), null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Add a song at the playhead")
        }
        Text(
            "The clips' own sound is set per clip with the Volume tool (or tap 🔊 on a clip).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp)
        )
        DoneButton(onDismiss)
    }
}

// ---------------------------------------------------------------- clip volume

/**
 * Each clip's own sound, 0–200%. Pick a clip in the row (photos have no sound and are greyed),
 * slide, or tap the speaker to mute / unmute. "Apply to all" gives every clip this volume.
 * Above 100% the export is louder; the preview can only play up to 100%.
 */
@Composable
fun VolumeSheet(
    project: Project,
    selected: Int,
    thumbnails: ThumbnailLoader,
    onSelect: (Int) -> Unit,
    onVolume: (Float) -> Unit,
    onApplyToAll: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val clip = project.clips.getOrNull(selected)
    // The slider moves freely; the edit (and its Undo step) is saved when you let go
    var volume by remember(clip?.id) { mutableFloatStateOf(clip?.volume ?: 1f) }
    ToolSheet("Volume", onDismiss) {
        if (clip == null || clip.isImage) {
            Text(
                "Photos have no sound. Pick a video below.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = {
                    volume = if (volume == 0f) 1f else 0f
                    onVolume(volume)
                }) {
                    Icon(
                        painterResource(if (volume == 0f) R.drawable.baseline_volume_off_24 else R.drawable.baseline_volume_up_24),
                        if (volume == 0f) "Unmute" else "Mute",
                        tint = MaterialTheme.colorScheme.tertiary
                    )
                }
                Slider(
                    value = volume,
                    onValueChange = { volume = (Math.round(it * 20) / 20f) }, // 5% steps
                    onValueChangeFinished = { onVolume(volume) },
                    valueRange = 0f..Timeline.MAX_CLIP_VOLUME,
                    colors = accentSlider(),
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "${(volume * 100).toInt()}%",
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.width(52.dp).padding(start = 8.dp)
                )
            }
            if (volume > 1f) {
                Text(
                    "Above 100% is louder in the exported video (the preview plays at 100%).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        // Clips to choose from
        Row(
            Modifier
                .horizontalScroll(rememberScrollState())
                .padding(top = 12.dp)
        ) {
            project.clips.forEachIndexed { i, c ->
                VolumeClipThumb(c, i == selected, thumbnails) { if (!c.isImage) onSelect(i) }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
            TextButton(onClick = { onApplyToAll(volume) }, enabled = clip != null && !clip.isImage) {
                Icon(painterResource(R.drawable.baseline_done_all_24), null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Apply ${(volume * 100).toInt()}% to all clips")
            }
        }
        DoneButton(onDismiss)
    }
}

@Composable
private fun VolumeClipThumb(clip: Clip, selected: Boolean, thumbnails: ThumbnailLoader, onClick: () -> Unit) {
    val sizePx = with(LocalDensity.current) { 64.dp.roundToPx() }
    val frame by produceState<android.graphics.Bitmap?>(null, clip.uri, clip.startMs) {
        value = thumbnails.frame(clip.uri, if (clip.isImage) 0 else clip.startMs + 500, sizePx, isImage = clip.isImage)
    }
    Box(
        modifier = Modifier
            .padding(end = 8.dp)
            .size(64.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.Black)
            .border(
                if (selected) 3.dp else 0.dp,
                if (selected) MaterialTheme.colorScheme.tertiary else Color.Transparent,
                RoundedCornerShape(10.dp)
            )
            .graphicsLayer { alpha = if (clip.isImage) 0.4f else 1f }
            .clickable(onClick = onClick)
    ) {
        frame?.let { Image(it.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
        Text(
            if (clip.isImage) "🖼" else if (clip.volume == 0f) "🔇" else "${(clip.volume * 100).toInt()}%",
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(3.dp)
                .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                .padding(horizontal = 3.dp)
        )
    }
}

/**
 * Change one song: where it starts in the video, which part of the song plays, volume, fade.
 * Moving "Starts at" jumps the preview there, so you can line the song up with the picture.
 */
@Composable
fun SongEditorDialog(
    initial: Music,
    project: Project,
    onPreview: (Long) -> Unit,
    onSave: (Music) -> Unit,
    onDismiss: () -> Unit
) {
    var song by remember(initial.id) { mutableStateOf(initial) }
    val videoMs = project.durationMs.coerceAtLeast(1).toFloat()
    val plays = Timeline.songPlayMs(project, song)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(song.name, maxLines = 1) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SectionLabel("Starts at ${formatTime(song.startMs)} in the video")
                Slider(
                    value = song.startMs.toFloat().coerceIn(0f, videoMs),
                    onValueChange = { song = song.copy(startMs = it.toLong()) },
                    onValueChangeFinished = { onPreview(song.startMs) },
                    valueRange = 0f..videoMs,
                    colors = accentSlider()
                )
                SectionLabel("Part of the song ${formatTime(song.trimStartMs)} – ${formatTime(song.trimEndMs)}")
                RangeSlider(
                    value = song.trimStartMs.toFloat()..song.trimEndMs.toFloat(),
                    onValueChange = { r -> song = Timeline.trimSong(song, r.start.toLong(), r.endInclusive.toLong()) },
                    valueRange = 0f..song.durationMs.toFloat().coerceAtLeast(1f),
                    colors = accentSlider()
                )
                Text(
                    if (plays > 0) "Plays ${formatTime(song.startMs)} → ${formatTime(song.startMs + plays)}" +
                        if (plays < song.lengthMs) " (cut where the video ends)" else ""
                    else "Starts after the video ends",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SectionLabel("Volume ${(song.volume * 100).toInt()}%")
                Slider(
                    value = song.volume,
                    onValueChange = { song = song.copy(volume = it) },
                    colors = accentSlider()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Fade in and out", Modifier.weight(1f))
                    Switch(
                        checked = song.fade,
                        onCheckedChange = { song = song.copy(fade = it) },
                        colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.tertiary)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(song) }) { Text("Save", color = MaterialTheme.colorScheme.tertiary) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

// ---------------------------------------------------------------- filter

@Composable
fun FilterSheet(filter: Filter, onChange: (Filter) -> Unit, onDismiss: () -> Unit) {
    var brightness by remember { mutableFloatStateOf(filter.brightness) }
    var contrast by remember { mutableFloatStateOf(filter.contrast) }
    var saturation by remember { mutableFloatStateOf(filter.saturation) }
    fun commit(preset: FilterPreset = filter.preset) =
        onChange(Filter(preset, brightness, contrast, saturation))

    ToolSheet("Filter", onDismiss) {
        ChoiceRow {
            FilterPreset.entries.forEach { p -> Choice(p.label, p == filter.preset) { commit(p) } }
        }
        AdjustSlider("Brightness", brightness, { brightness = it }) { commit() }
        AdjustSlider("Contrast", contrast, { contrast = it }) { commit() }
        AdjustSlider("Saturation", saturation, { saturation = it }) { commit() }
        Row {
            TextButton(onClick = {
                brightness = 0f; contrast = 0f; saturation = 0f
                onChange(Filter())
            }) { Text("Reset") }
        }
        DoneButton(onDismiss)
    }
}

@Composable
private fun AdjustSlider(label: String, value: Float, onValue: (Float) -> Unit, onDone: () -> Unit) {
    SectionLabel("$label ${if (value > 0) "+" else ""}${(value * 100).toInt()}")
    Slider(
        value = value,
        onValueChange = onValue,
        onValueChangeFinished = onDone,
        valueRange = -1f..1f,
        colors = accentSlider()
    )
}

// ---------------------------------------------------------------- export

@Composable
fun ExportSheet(project: Project, onExport: (ExportOptions) -> Unit, onDismiss: () -> Unit) {
    var options by remember { mutableStateOf(ExportOptions()) }
    val size = Timeline.outputSize(project, options)
    val bytes = Timeline.videoBitrate(size, options.frameRate.fps).toLong() / 8 * project.durationMs / 1000
    ToolSheet("Export", onDismiss) {
        SectionLabel("Quality")
        ChoiceRow {
            ExportQuality.entries.forEach { q -> Choice(q.label, q == options.quality) { options = options.copy(quality = q) } }
        }
        SectionLabel("Frame rate")
        ChoiceRow {
            FrameRate.entries.forEach { f -> Choice(f.label, f == options.frameRate) { options = options.copy(frameRate = f) } }
        }
        Text(
            "${size.width} x ${size.height} · ${formatTime(project.durationMs)} · about ${formatSize(bytes)}" +
                if (options.frameRate == FrameRate.FPS_60) "\n60 fps keeps smooth clips smooth; 30 fps clips stay 30." else "",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp)
        )
        Button(
            onClick = { onExport(options) },
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp)
        ) {
            Icon(painterResource(R.drawable.baseline_save_alt_24), null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Export video")
        }
    }
}

/** Colour dot used in the text editor. */
@Composable
fun ColorDot(color: Long, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .padding(end = 10.dp)
            .size(32.dp)
            .clip(CircleShape)
            .background(Color(color))
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outline,
                shape = CircleShape
            )
            .clickable(onClick = onClick)
    )
}

