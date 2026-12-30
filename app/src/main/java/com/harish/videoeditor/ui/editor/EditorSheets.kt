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

@Composable
fun MusicSheet(
    project: Project,
    onPickSong: () -> Unit,
    onMusicVolume: (Float) -> Unit,
    onVideoVolume: (Float) -> Unit,
    onFade: (Boolean) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit
) {
    val music = project.music
    // Sliders move freely; the edit (and its Undo step) is saved when you let go
    var videoVolume by remember { mutableFloatStateOf(project.videoVolume) }
    var musicVolume by remember(music?.uri) { mutableFloatStateOf(music?.volume ?: 0.8f) }
    ToolSheet("Music & sound", onDismiss) {
        SectionLabel("Song")
        if (music == null) {
            OutlinedButton(onClick = onPickSong) {
                Icon(painterResource(R.drawable.baseline_music_note_24), null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Add a song from the phone")
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.baseline_music_note_24), null, tint = MaterialTheme.colorScheme.tertiary)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(music.name, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(
                        if (music.durationMs < project.durationMs) "${formatTime(music.durationMs)} · repeats to fill the video"
                        else formatTime(music.durationMs),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = onPickSong) { Text("Change") }
                IconButton(onClick = onRemove) { Icon(painterResource(R.drawable.baseline_delete_24), "Remove song") }
            }
            SectionLabel("Song volume ${(musicVolume * 100).toInt()}%")
            Slider(
                value = musicVolume,
                onValueChange = { musicVolume = it },
                onValueChangeFinished = { onMusicVolume(musicVolume) },
                colors = accentSlider()
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Fade in and out", Modifier.weight(1f))
                Switch(
                    checked = music.fade,
                    onCheckedChange = onFade,
                    colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.tertiary)
                )
            }
        }
        SectionLabel(if (videoVolume == 0f) "Video's own sound: muted" else "Video's own sound ${(videoVolume * 100).toInt()}%")
        Slider(
            value = videoVolume,
            onValueChange = { videoVolume = it },
            onValueChangeFinished = { onVideoVolume(videoVolume) },
            colors = accentSlider()
        )
        DoneButton(onDismiss)
    }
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

