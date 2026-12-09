package com.harish.videoeditor.ui.editor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.harish.videoeditor.R
import com.harish.videoeditor.domain.model.Project
import com.harish.videoeditor.domain.model.TextItem
import com.harish.videoeditor.domain.model.TextPosition
import com.harish.videoeditor.ui.common.formatTime

/** Colours offered for text: white, off-white, yellow, red, sky blue, black. */
private val TextColors = listOf(0xFFFFFFFF, 0xFFF0EFED, 0xFFFFD54F, 0xFFE63946, 0xFF81D4FA, 0xFF000000)

/** All texts of the project; tap one to change it, or add a new one at the playhead. */
@Composable
fun TextSheet(
    project: Project,
    onAdd: () -> Unit,
    onEdit: (TextItem) -> Unit,
    onDelete: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    ToolSheet("Text", onDismiss) {
        if (project.texts.isEmpty()) {
            Text(
                "Titles and captions show on top of the video for the time you choose.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        project.texts.sortedBy { it.startMs }.forEach { item ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onEdit(item) }
                    .padding(vertical = 6.dp)
            ) {
                Icon(painterResource(R.drawable.baseline_text_fields_24), null, tint = MaterialTheme.colorScheme.tertiary)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(item.text, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text(
                        "${formatTime(item.startMs)} – ${formatTime(item.endMs)} · ${item.position.label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { onDelete(item.id) }) {
                    Icon(painterResource(R.drawable.baseline_delete_24), "Delete text")
                }
            }
        }
        OutlinedButton(onClick = onAdd, modifier = Modifier.padding(top = 8.dp)) {
            Icon(painterResource(R.drawable.baseline_add_24), null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Add text at the playhead")
        }
    }
}

/** Write / change one text: words, colour, size, place, box, and when it shows. */
@Composable
fun TextEditorDialog(
    initial: TextItem,
    videoDurationMs: Long,
    onSave: (TextItem) -> Unit,
    onDismiss: () -> Unit
) {
    var item by remember(initial.id) { mutableStateOf(initial) }
    val total = videoDurationMs.coerceAtLeast(1).toFloat()
    val sliderColors = SliderDefaults.colors(
        thumbColor = MaterialTheme.colorScheme.tertiary,
        activeTrackColor = MaterialTheme.colorScheme.tertiary
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.text.isEmpty()) "Add text" else "Edit text") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = item.text,
                    onValueChange = { item = item.copy(text = it) },
                    placeholder = { Text("Type here") },
                    modifier = Modifier.fillMaxWidth()
                )
                SectionLabel("Colour")
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    TextColors.forEach { c -> ColorDot(c, c == item.color) { item = item.copy(color = c) } }
                }
                SectionLabel("Size")
                Slider(
                    value = item.size,
                    onValueChange = { item = item.copy(size = it) },
                    valueRange = 0.03f..0.12f,
                    colors = sliderColors
                )
                SectionLabel("Place")
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    TextPosition.entries.forEach { p -> Choice(p.label, p == item.position) { item = item.copy(position = p) } }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Dark box behind", Modifier.weight(1f))
                    Switch(
                        checked = item.box,
                        onCheckedChange = { item = item.copy(box = it) },
                        colors = SwitchDefaults.colors(checkedTrackColor = MaterialTheme.colorScheme.tertiary)
                    )
                }
                SectionLabel("Shows ${formatTime(item.startMs)} – ${formatTime(item.endMs)}")
                RangeSlider(
                    value = item.startMs.toFloat().coerceIn(0f, total)..item.endMs.toFloat().coerceIn(0f, total),
                    onValueChange = { r -> item = item.copy(startMs = r.start.toLong(), endMs = maxOf(r.endInclusive.toLong(), r.start.toLong() + 300)) },
                    valueRange = 0f..total,
                    colors = sliderColors
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(item) }, enabled = item.text.isNotBlank()) {
                Text("Save", color = MaterialTheme.colorScheme.tertiary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
