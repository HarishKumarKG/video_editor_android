package com.harish.videoeditor.ui.editor

import android.graphics.Bitmap
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.harish.videoeditor.R
import com.harish.videoeditor.data.media.ThumbnailLoader
import com.harish.videoeditor.domain.edit.Timeline
import com.harish.videoeditor.domain.model.Clip
import com.harish.videoeditor.domain.model.Music
import com.harish.videoeditor.domain.model.Project
import com.harish.videoeditor.ui.common.formatSpeed
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/** How wide one second is at first, and how far pinching can zoom out / in. */
private const val START_DP_PER_SECOND = 60f
private const val MIN_DP_PER_SECOND = 8f
private const val MAX_DP_PER_SECOND = 240f

private val SONG_ROW = 30.dp
private val ROW_GAP = 4.dp
private val VIDEO_TRACK = 56.dp
private val RULER = 22.dp

/**
 * The editing timeline, all on one time scale:
 *
 *   ♪ Song B        [■■■■■■■■■■■]              <- songs, overlapping ones on their own rows
 *   ♪ Song A  [■■■■■■■■■■■■■■■■■■■]
 *   video     [clip 1   |photo|clip 2      ] ＋
 *   ruler     00:00 · 00:02 · 00:04 · 00:06
 *                         │ <- playhead, fixed in the middle
 *
 * Scroll it sideways to move through the video (the preview follows); while playing it scrolls
 * by itself. Pinch with two fingers to zoom. Tap a clip or song to select it. Drag a selected
 * song's white edges to cut it, long-press and drag a song to move it, long-press and drag a
 * clip to change the order.
 */
@Composable
fun EditorTimeline(
    project: Project,
    timeMs: Long,
    isPlaying: Boolean,
    selectedClip: Int,
    selectedSongId: Long?,
    thumbnails: ThumbnailLoader,
    onSeek: (Long) -> Unit,
    onUserScroll: () -> Unit,
    onSelectClip: (Int) -> Unit,
    onMoveClip: (from: Int, to: Int) -> Unit,
    onSelectSong: (Long) -> Unit,
    onSongChange: (Music) -> Unit,
    onAdd: () -> Unit,
    onVideoVolume: (clipIndex: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    var dpPerSecond by rememberSaveable { mutableFloatStateOf(START_DP_PER_SECOND) }
    val pxPerMs = with(density) { dpPerSecond.dp.toPx() } / 1000f
    val scroll = rememberScrollState()
    var expectedScroll by remember { mutableIntStateOf(0) }
    var zooming by remember { mutableStateOf(false) }
    val totalMs = project.durationMs
    val seek by rememberUpdatedState(onSeek)
    val total by rememberUpdatedState(totalMs)

    // A song being dragged is drawn from here until it's dropped (then it becomes one edit / Undo step)
    var draggedSong by remember { mutableStateOf<Music?>(null) }
    val songs = project.music.map { if (it.id == draggedSong?.id) draggedSong!! else it }
    val rows = songRows(project, songs)
    val rowCount = if (songs.isEmpty()) 0 else rows.values.max() + 1
    val songsHeight = if (rowCount == 0) 0.dp else SONG_ROW * rowCount + ROW_GAP * rowCount
    val tracksHeight = songsHeight + VIDEO_TRACK

    // ---- the playhead follows the player (while playing, after a seek, after zooming,
    //      and once the timeline has been laid out and can scroll that far)
    LaunchedEffect(timeMs, pxPerMs, scroll.maxValue) {
        val target = (timeMs * pxPerMs).roundToInt()
        if (abs(target - scroll.value) > 2) {
            expectedScroll = target
            scroll.scrollTo(target)
        }
    }
    // ---- ...and the player follows your finger
    LaunchedEffect(pxPerMs) {
        snapshotFlow { scroll.value }.collect { v ->
            // Not laid out yet (scroll can't reach the playhead): that's not you scrolling
            if (scroll.maxValue < expectedScroll) return@collect
            if (v != expectedScroll && !zooming) seek((v / pxPerMs).toLong().coerceIn(0, total))
        }
    }
    val dragged by scroll.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragged) { if (dragged) onUserScroll() }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            // Two fingers = zoom; caught before the scroll sees them, one finger still scrolls
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.changes.count { it.pressed } >= 2) {
                            zooming = true
                            val zoom = event.calculateZoom()
                            if (zoom != 1f) dpPerSecond = (dpPerSecond * zoom).coerceIn(MIN_DP_PER_SECOND, MAX_DP_PER_SECOND)
                            event.changes.forEach { it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                    zooming = false
                }
            }
    ) {
        val viewportPx = constraints.maxWidth.toFloat()
        val halfPx = viewportPx / 2f
        val contentPx = totalMs * pxPerMs + viewportPx
        fun Float.pxToDp(): Dp = with(density) { this@pxToDp.toDp() }
        fun xOf(ms: Long): Float = halfPx + ms * pxPerMs

        Box(Modifier.horizontalScroll(scroll)) {
            Box(Modifier.width(contentPx.pxToDp()).height(tracksHeight + RULER)) {
                // ---------- songs
                songs.forEach { song ->
                    val playMs = Timeline.songPlayMs(project, song)
                    if (playMs <= 0) return@forEach
                    SongBar(
                        song = project.music.first { it.id == song.id },
                        shown = song,
                        x = xOf(song.startMs).pxToDp(),
                        y = (SONG_ROW + ROW_GAP) * (rowCount - 1 - (rows[song.id] ?: 0)),
                        width = (playMs * pxPerMs).pxToDp(),
                        selected = song.id == selectedSongId,
                        pxPerMs = pxPerMs,
                        project = project,
                        onSelect = { onSelectSong(song.id) },
                        onDrag = { draggedSong = it },
                        onDrop = { draggedSong = null; onSongChange(it) }
                    )
                }

                // ---------- video track
                project.clips.forEachIndexed { i, clip ->
                    ClipBlock(
                        clip = clip,
                        index = i,
                        project = project,
                        x = xOf(Timeline.clipStartTime(project, i)).pxToDp(),
                        y = songsHeight,
                        width = (clip.playMs * pxPerMs).pxToDp(),
                        selected = i == selectedClip && selectedSongId == null,
                        pxPerMs = pxPerMs,
                        thumbnails = thumbnails,
                        onSelect = { onSelectClip(i) },
                        onMove = onMoveClip,
                        onVolume = { onVideoVolume(i) }
                    )
                }
                // ＋ after the last clip
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .offset(x = (xOf(totalMs) + with(density) { 10.dp.toPx() }).pxToDp(), y = songsHeight + 6.dp)
                        .size(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable(onClick = onAdd)
                ) {
                    Icon(painterResource(R.drawable.baseline_add_24), "Add videos or photos", tint = MaterialTheme.colorScheme.tertiary)
                }

                // ---------- ruler (only the visible part is drawn, so long videos stay smooth)
                val rulerColor = MaterialTheme.colorScheme.onSurfaceVariant
                Canvas(
                    Modifier
                        .offset(y = tracksHeight)
                        .fillMaxWidth()
                        .height(RULER)
                ) {
                    val stepMs = rulerStepMs(dpPerSecond)
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = rulerColor.toArgb()
                        textSize = 10.sp.toPx()
                        textAlign = Paint.Align.CENTER
                    }
                    val fromMs = ((scroll.value - halfPx) / pxPerMs).toLong().coerceAtLeast(0) / stepMs * stepMs
                    val toMs = ((scroll.value + viewportPx) / pxPerMs).toLong().coerceAtMost(totalMs)
                    var t = fromMs
                    while (t <= toMs) {
                        val x = xOf(t)
                        drawContext.canvas.nativeCanvas.drawText(rulerLabel(t, stepMs), x, size.height * 0.75f, paint)
                        // a small dot halfway to the next label
                        val mid = xOf(t + stepMs / 2)
                        if (t + stepMs / 2 <= totalMs) drawCircle(rulerColor, 1.5.dp.toPx(), androidx.compose.ui.geometry.Offset(mid, size.height * 0.55f))
                        t += stepMs
                    }
                }
            }
        }

        // ---------- the playhead: fixed in the middle, over the tracks
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .width(2.dp)
                .height(tracksHeight + 4.dp)
                .background(MaterialTheme.colorScheme.onSurface)
        )
    }
}

/** Overlapping songs go on separate rows (row 0 = nearest the video). */
private fun songRows(project: Project, songs: List<Music>): Map<Long, Int> {
    val ends = mutableListOf<Long>()
    return songs.sortedBy { it.startMs }.associate { song ->
        val row = ends.indexOfFirst { it <= song.startMs }.takeIf { it >= 0 } ?: ends.size.also { ends.add(0) }
        ends[row] = song.startMs + Timeline.songPlayMs(project, song)
        song.id to row
    }
}

/** Label spacing that keeps labels about 60 dp apart at any zoom. */
private fun rulerStepMs(dpPerSecond: Float): Long {
    val steps = longArrayOf(500, 1_000, 2_000, 5_000, 10_000, 15_000, 30_000, 60_000, 120_000, 300_000)
    return steps.firstOrNull { it / 1000f * dpPerSecond >= 60f } ?: steps.last()
}

/** "00:04", or "00:04.5" when zoomed in to half seconds. */
private fun rulerLabel(ms: Long, stepMs: Long): String {
    val s = ms / 1000
    val base = String.format(Locale.ROOT, "%02d:%02d", s / 60, s % 60)
    return if (stepMs < 1_000) "$base.${(ms % 1000) / 100}" else base
}

// ---------------------------------------------------------------- one song

/**
 * A song's bar. Tap to select. Selected: white outline and two white handles; drag a handle to
 * cut the song at that end. Long-press anywhere on it and drag to move it along the video.
 * [song] is the saved version (drags start from it), [shown] is what's drawn during a drag.
 */
@Composable
private fun SongBar(
    song: Music,
    shown: Music,
    x: Dp,
    y: Dp,
    width: Dp,
    selected: Boolean,
    pxPerMs: Float,
    project: Project,
    onSelect: () -> Unit,
    onDrag: (Music) -> Unit,
    onDrop: (Music) -> Unit
) {
    val current by rememberUpdatedState(song)
    val scale by rememberUpdatedState(pxPerMs)
    val proj by rememberUpdatedState(project)
    val haptics = LocalHapticFeedback.current
    var latest by remember { mutableStateOf(song) }
    val handleW = 14.dp

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = Modifier
            .offset(x = x, y = y)
            .width(width.coerceAtLeast(4.dp))
            .height(SONG_ROW)
            .zIndex(if (selected) 2f else 1f)
            .clip(RoundedCornerShape(6.dp))
            .background(MaterialTheme.colorScheme.tertiary.copy(alpha = if (selected) 1f else 0.8f))
            .then(if (selected) Modifier.border(2.dp, Color.White, RoundedCornerShape(6.dp)) else Modifier)
            .pointerInput(song.id) {
                var dx = 0f
                detectDragGesturesAfterLongPress(
                    onDragStart = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        dx = 0f
                        latest = current
                        onSelect()
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        dx += amount.x
                        latest = Timeline.moveSong(proj, current, current.startMs + (dx / scale).toLong())
                        onDrag(latest)
                    },
                    onDragEnd = { onDrop(latest) },
                    onDragCancel = { onDrop(current) }
                )
            }
            .clickable(onClick = onSelect)
            .padding(horizontal = if (selected) handleW else 6.dp)
    ) {
        Text(
            "♪ ${shown.name}",
            color = MaterialTheme.colorScheme.onTertiary,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
    if (selected) {
        // left handle: cut the start   |   right handle: cut the end
        EdgeHandle(x = x, y = y, onStart = { latest = current }, onDelta = { dx ->
            latest = Timeline.dragSongStart(current, (dx / scale).toLong()); onDrag(latest)
        }, onEnd = { onDrop(latest) })
        EdgeHandle(x = x + width.coerceAtLeast(4.dp) - handleW, y = y, onStart = { latest = current }, onDelta = { dx ->
            latest = Timeline.dragSongEnd(current, (dx / scale).toLong()); onDrag(latest)
        }, onEnd = { onDrop(latest) })
    }
}

/** A white grip on a song's edge. [onDelta] gets how far it has been dragged in total (px). */
@Composable
private fun EdgeHandle(x: Dp, y: Dp, onStart: () -> Unit, onDelta: (Float) -> Unit, onEnd: () -> Unit) {
    val start by rememberUpdatedState(onStart)
    val delta by rememberUpdatedState(onDelta)
    val end by rememberUpdatedState(onEnd)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .offset(x = x, y = y)
            .zIndex(3f)
            .width(14.dp)
            .height(SONG_ROW)
            .background(Color.White, RoundedCornerShape(4.dp))
            .pointerInput(Unit) {
                var total = 0f
                detectHorizontalDragGestures(
                    onDragStart = { total = 0f; start() },
                    onHorizontalDrag = { change, amount -> change.consume(); total += amount; delta(total) },
                    onDragEnd = { end() },
                    onDragCancel = { end() }
                )
            }
    ) {
        Box(Modifier.width(3.dp).height(12.dp).background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(2.dp)))
    }
}

// ---------------------------------------------------------------- one clip

/**
 * A clip on the video track, as wide as it plays: frames from it side by side, its volume, a
 * photo badge or speed badge. Tap to select; long-press and drag to move it before / after others.
 */
@Composable
private fun ClipBlock(
    clip: Clip,
    index: Int,
    project: Project,
    x: Dp,
    y: Dp,
    width: Dp,
    selected: Boolean,
    pxPerMs: Float,
    thumbnails: ThumbnailLoader,
    onSelect: () -> Unit,
    onMove: (Int, Int) -> Unit,
    onVolume: () -> Unit
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val idx by rememberUpdatedState(index)
    val proj by rememberUpdatedState(project)
    val scale by rememberUpdatedState(pxPerMs)
    val move by rememberUpdatedState(onMove)
    var dragPx by remember { mutableFloatStateOf(0f) }
    var lifted by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .offset(x = x, y = y + 2.dp)
            .width(width.coerceAtLeast(8.dp))
            .height(VIDEO_TRACK - 4.dp)
            .zIndex(if (lifted) 5f else 0f)
            .graphicsLayer {
                translationX = dragPx
                if (lifted) { scaleY = 1.08f; alpha = 0.9f }
            }
            .shadow(if (lifted) 10.dp else 0.dp, RoundedCornerShape(8.dp))
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black)
            .then(if (selected || lifted) Modifier.border(2.dp, MaterialTheme.colorScheme.tertiary, RoundedCornerShape(8.dp)) else Modifier)
            .pointerInput(clip.id) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); lifted = true; dragPx = 0f },
                    onDrag = { change, amount -> change.consume(); dragPx += amount.x },
                    onDragEnd = {
                        // Where its middle was let go -> the clip there takes its place
                        val p = proj
                        val c = p.clips.getOrNull(idx)
                        if (c != null) {
                            val mid = Timeline.clipStartTime(p, idx) + c.playMs / 2 + (dragPx / scale).toLong()
                            val target = Timeline.locate(p, mid.coerceIn(0, (p.durationMs - 1).coerceAtLeast(0)))?.clipIndex ?: idx
                            if (target != idx) move(idx, target)
                        }
                        lifted = false
                        dragPx = 0f
                    },
                    onDragCancel = { lifted = false; dragPx = 0f }
                )
            }
            .clickable(onClick = onSelect)
    ) {
        // Frames along the clip (one every ~40 dp, at most 40)
        val tilePx = with(density) { 40.dp.toPx() }
        val widthPx = with(density) { width.toPx() }
        val tiles = ceil(widthPx / tilePx).toInt().coerceIn(1, 40)
        Row(Modifier.fillMaxSize()) {
            repeat(tiles) { i ->
                val sourceMs = if (clip.isImage) 0L
                else (clip.startMs + (i + 0.5) * clip.trimmedMs / tiles).toLong() / 500 * 500 // round: more cache hits
                Tile(clip, sourceMs, thumbnails, Modifier.weight(1f).fillMaxHeight())
            }
        }
        // Loudness of this clip's own sound (tap to change it)
        if (!clip.isImage) {
            Text(
                if (clip.volume == 0f) "🔇 0%" else "🔊 ${(clip.volume * 100).toInt()}%",
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(3.dp)
                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                    .clickable(onClick = onVolume)
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            )
        } else {
            Icon(
                painterResource(R.drawable.baseline_photo_24), "Photo", tint = Color.White,
                modifier = Modifier.align(Alignment.BottomStart).padding(3.dp).size(14.dp)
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
                    .padding(3.dp)
                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 4.dp)
            )
        }
    }
}

@Composable
private fun Tile(clip: Clip, sourceMs: Long, thumbnails: ThumbnailLoader, modifier: Modifier) {
    val sizePx = with(LocalDensity.current) { 56.dp.roundToPx() }
    val frame by produceState<Bitmap?>(null, clip.uri, sourceMs) {
        value = thumbnails.frame(clip.uri, sourceMs, sizePx, isImage = clip.isImage)
    }
    Box(modifier.background(Color(0xFF222222))) {
        frame?.let { Image(it.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
    }
}
