package com.harish.videoeditor.data.media

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import android.util.Size
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Small still pictures of a clip for the timeline, kept in memory once made. */
@Singleton
class ThumbnailLoader @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val cache = LruCache<String, Bitmap>(120)

    /** A frame from [uri] at [timeMs] (or the photo itself), about [sizePx] tall. */
    suspend fun frame(uri: String, timeMs: Long, sizePx: Int, isImage: Boolean = false): Bitmap? {
        val key = "$uri@$timeMs@$sizePx"
        cache.get(key)?.let { return it }
        if (isImage) return withContext(Dispatchers.IO) {
            runCatching { context.contentResolver.loadThumbnail(Uri.parse(uri), Size(sizePx * 2, sizePx * 2), null) }
                .getOrNull()?.also { cache.put(key, it) }
        }
        return withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, Uri.parse(uri))
                val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: sizePx
                val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: sizePx
                val scale = sizePx.toFloat() / maxOf(1, minOf(w, h))
                retriever.getScaledFrameAtTime(
                    timeMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    (w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1)
                )?.also { cache.put(key, it) }
            } catch (e: Exception) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }
    }
}
