package com.harish.videoeditor.data.export

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A video this app made. */
data class ExportedVideo(val uri: Uri, val name: String, val durationMs: Long, val sizeBytes: Long, val addedSec: Long)

/** Lists the videos saved by this app (Movies/Video Editor), newest first. */
@Singleton
class ExportedVideos @Inject constructor(
    @ApplicationContext private val context: Context
) {
    suspend fun list(): List<ExportedVideo> = withContext(Dispatchers.IO) {
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE, MediaStore.Video.Media.DATE_ADDED
        )
        runCatching {
            context.contentResolver.query(
                collection, projection,
                "${MediaStore.Video.Media.RELATIVE_PATH} LIKE ?", arrayOf("$FOLDER%"),
                "${MediaStore.Video.Media.DATE_ADDED} DESC"
            )?.use { c ->
                buildList {
                    while (c.moveToNext()) {
                        add(
                            ExportedVideo(
                                uri = ContentUris.withAppendedId(collection, c.getLong(0)),
                                name = c.getString(1) ?: "Video",
                                durationMs = c.getLong(2),
                                sizeBytes = c.getLong(3),
                                addedSec = c.getLong(4)
                            )
                        )
                    }
                }
            }
        }.getOrNull().orEmpty()
    }

    companion object {
        /** Where finished videos go (shows as an album called "Video Editor" in gallery apps). */
        const val FOLDER = "Movies/Video Editor/"
    }
}
