package com.harish.videoeditor.data.media

import android.content.Context
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import com.harish.videoeditor.domain.edit.Timeline
import com.harish.videoeditor.domain.model.Clip
import com.harish.videoeditor.domain.model.Music
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Reads what the editor needs to know about a picked file: name, length and picture size.
 * Works for videos and photos.
 * Example: a phone video filmed upright reports 1920 x 1080 + "rotation 90", so we store
 * 1080 x 1920, the way it actually looks.
 */
@Singleton
class MediaReader @Inject constructor(
    @ApplicationContext private val context: Context
) {
    /** A picked file: photo or video, told apart by its type. */
    suspend fun readMedia(uri: Uri, id: Long): Clip? {
        val type = context.contentResolver.getType(uri).orEmpty()
        return if (type.startsWith("image/")) readImage(uri, id, type) else readClip(uri, id)
    }

    /**
     * A photo: its size, turned the way the camera held it (EXIF orientation), shown for
     * [Timeline.DEFAULT_PHOTO_MS] to start with.
     */
    suspend fun readImage(uri: Uri, id: Long, type: String): Clip? = withContext(Dispatchers.IO) {
        try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
            val orientation = context.contentResolver.openInputStream(uri)?.use {
                runCatching { ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) }
                    .getOrDefault(ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
            val turned = orientation in setOf(
                ExifInterface.ORIENTATION_ROTATE_90, ExifInterface.ORIENTATION_ROTATE_270,
                ExifInterface.ORIENTATION_TRANSPOSE, ExifInterface.ORIENTATION_TRANSVERSE
            )
            Timeline.setPhotoDuration(
                Clip(
                    id = id,
                    uri = uri.toString(),
                    name = displayName(uri) ?: "Photo",
                    sourceDurationMs = Timeline.MAX_PHOTO_MS,
                    width = if (turned) bounds.outHeight else bounds.outWidth,
                    height = if (turned) bounds.outWidth else bounds.outHeight,
                    isImage = true,
                    mimeType = type.ifBlank { bounds.outMimeType ?: "image/jpeg" }
                ),
                Timeline.DEFAULT_PHOTO_MS
            )
        } catch (e: Exception) {
            Log.w(TAG, "Can't read photo $uri", e)
            null
        }
    }

    suspend fun readClip(uri: Uri, id: Long): Clip? = withContext(Dispatchers.IO) {
        retrieve(uri) { r ->
            val duration = r.long(MediaMetadataRetriever.METADATA_KEY_DURATION)
            val width = r.int(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
            val height = r.int(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
            val turned = r.int(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION) % 180 != 0
            if (duration <= 0) return@retrieve null
            Clip(
                id = id,
                uri = uri.toString(),
                name = displayName(uri) ?: "Video",
                sourceDurationMs = duration,
                width = if (turned) height else width,
                height = if (turned) width else height,
                mimeType = context.contentResolver.getType(uri) ?: "video/mp4"
            )
        }
    }

    suspend fun readMusic(uri: Uri, id: Long): Music? = withContext(Dispatchers.IO) {
        retrieve(uri) { r ->
            val duration = r.long(MediaMetadataRetriever.METADATA_KEY_DURATION)
            if (duration <= 0) return@retrieve null
            val title = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
            Music(
                id = id,
                uri = uri.toString(),
                name = title?.takeIf { it.isNotBlank() } ?: displayName(uri)?.substringBeforeLast('.') ?: "Song",
                durationMs = duration
            )
        }
    }

    private inline fun <T> retrieve(uri: Uri, block: (MediaMetadataRetriever) -> T?): T? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            block(retriever)
        } catch (e: Exception) {
            Log.w(TAG, "Can't read $uri", e)
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    private fun MediaMetadataRetriever.long(key: Int) = extractMetadata(key)?.toLongOrNull() ?: 0L
    private fun MediaMetadataRetriever.int(key: Int) = extractMetadata(key)?.toIntOrNull() ?: 0

    private companion object {
        const val TAG = "MediaReader"
    }
}
