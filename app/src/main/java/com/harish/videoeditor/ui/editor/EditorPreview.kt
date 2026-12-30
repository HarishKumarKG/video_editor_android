package com.harish.videoeditor.ui.editor

import android.graphics.Bitmap
import android.view.TextureView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.harish.videoeditor.R
import com.harish.videoeditor.domain.edit.Timeline
import com.harish.videoeditor.domain.model.FitMode
import com.harish.videoeditor.domain.model.Project
import com.harish.videoeditor.domain.model.TextItem
import com.harish.videoeditor.editor.PreviewPlayer

/**
 * The preview, drawn the way the export will look:
 *  - a black box in the canvas shape (9:16, 1:1...)
 *  - the current clip inside it, fitted or filled, turned and mirrored like its settings
 *  - the texts that are "on" at this moment
 * Tap to play / pause.
 */
@Composable
fun EditorPreview(
    project: Project,
    preview: PreviewPlayer,
    clipIndex: Int,
    timeMs: Long,
    isPlaying: Boolean,
    photo: Bitmap?,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) {
        val ratio = Timeline.canvasRatio(project)
        val canvasW: Dp
        val canvasH: Dp
        if (maxWidth / maxHeight > ratio) {
            canvasH = maxHeight; canvasW = maxHeight * ratio
        } else {
            canvasW = maxWidth; canvasH = maxWidth / ratio
        }
        Box(
            modifier = Modifier
                .size(canvasW, canvasH)
                .clipToBounds()
                .background(Color.Black)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                    preview.togglePlay()
                }
        ) {
            val clip = project.clips.getOrNull(clipIndex)
            if (clip != null) {
                // Size of the clip on screen (after its rotation), fitted or filled into the canvas
                val a = clip.aspect
                val widthLimited = (a > ratio) != (project.fit == FitMode.FILL)
                val shownW = if (widthLimited) canvasW else canvasH * a
                val shownH = if (widthLimited) canvasW / a else canvasH
                // The video surface is laid out un-turned, then turned by graphicsLayer
                val turned = clip.rotation % 180 != 0
                val placed = Modifier
                    .align(Alignment.Center)
                    .requiredSize(if (turned) shownH else shownW, if (turned) shownW else shownH)
                    .graphicsLayer {
                        rotationZ = clip.rotation.toFloat()
                        scaleX = if (clip.flipped) -1f else 1f
                    }
                AndroidView(
                    factory = { context -> TextureView(context).also(preview::attach) },
                    onRelease = { preview.detach(it) },
                    modifier = placed
                )
                // Photos come from the player as pictures: drawn in the same place, same turn
                if (clip.isImage && photo != null) {
                    Image(photo.asImageBitmap(), contentDescription = null, contentScale = ContentScale.FillBounds, modifier = placed)
                }
            }

            project.texts.filter { it.isShownAt(timeMs) }.forEach { item ->
                PreviewText(item, canvasW, canvasH)
            }

            if (!isPlaying) {
                Icon(
                    painterResource(R.drawable.baseline_play_arrow_24),
                    contentDescription = "Play",
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(56.dp)
                        .background(Color.Black.copy(alpha = 0.35f), RoundedCornerShape(50))
                        .padding(8.dp)
                )
            }
        }
    }
}

/** One text, sized as a share of the canvas height like the exported video. */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.PreviewText(item: TextItem, canvasW: Dp, canvasH: Dp) {
    val density = LocalDensity.current
    val fontSize = with(density) { (canvasH * item.size).toSp() }
    val shadow = if (item.box) null else Shadow(Color.Black.copy(alpha = 0.8f), Offset(0f, 2f), 8f)
    Text(
        text = item.text,
        style = TextStyle(
            color = Color(item.color),
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            shadow = shadow
        ),
        modifier = Modifier
            .align(Alignment.Center)
            .offset(y = canvasH * (item.position.y - 0.5f))
            .widthIn(max = canvasW * 0.9f)
            .then(
                if (item.box) Modifier
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
                else Modifier
            )
    )
}
