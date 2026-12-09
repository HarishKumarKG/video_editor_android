package com.harish.videoeditor.data.export

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import androidx.media3.common.MimeTypes
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.harish.videoeditor.domain.edit.Timeline
import com.harish.videoeditor.domain.model.ExportOptions
import com.harish.videoeditor.domain.model.ExportQuality
import com.harish.videoeditor.domain.model.Project
import com.harish.videoeditor.editor.CompositionBuilder
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ExportState {
    data object Idle : ExportState
    /** [percent] 0..100 */
    data class Running(val percent: Int) : ExportState
    data class Done(val uri: Uri, val fileName: String) : ExportState
    data class Failed(val message: String) : ExportState
}

/**
 * Writes the finished video.
 *
 * 1. CompositionBuilder turns the project into Media3's recipe.
 * 2. Transformer decodes every clip, applies the edits on the GPU and encodes with the phone's
 *    hardware video encoder (H.264, or HEVC for 4K: half the file size at the same quality).
 * 3. The file is copied into Movies/Video Editor so it shows up in every gallery app.
 *
 * Lives as long as the app, so leaving the editor doesn't stop an export.
 */
@Singleton
class ExportManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) // Transformer needs the main thread
    private val _state = MutableStateFlow<ExportState>(ExportState.Idle)
    val state: StateFlow<ExportState> = _state.asStateFlow()

    private var transformer: Transformer? = null
    private var progressJob: Job? = null
    private var outputFile: File? = null

    fun start(project: Project, options: ExportOptions) {
        if (_state.value is ExportState.Running || project.clips.isEmpty()) return
        val size = Timeline.outputSize(project, options)
        val composition = CompositionBuilder.build(project, options, size)
        val name = "VideoEditor_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(Date()) + ".mp4"
        val dir = File(context.cacheDir, "export").apply { deleteRecursively(); mkdirs() } // old leftovers go
        val file = File(dir, name)
        outputFile = file

        val encoders = DefaultEncoderFactory.Builder(context)
            .setRequestedVideoEncoderSettings(
                VideoEncoderSettings.Builder()
                    .setBitrate(Timeline.videoBitrate(size, options.frameRate.fps))
                    .build()
            )
            .setEnableFallback(true) // phone can't do exactly that? use the closest it can
            .build()

        val t = Transformer.Builder(context)
            .setVideoMimeType(if (options.quality == ExportQuality.UHD_4K) MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .setEncoderFactory(encoders)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    finish(file, name)
                }

                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                    Log.e(TAG, "Export failed", exportException)
                    stopProgress()
                    file.delete()
                    _state.value = ExportState.Failed(messageFor(exportException))
                }
            })
            .build()
        transformer = t
        _state.value = ExportState.Running(0)
        t.start(composition, file.absolutePath)
        followProgress(t)
    }

    fun cancel() {
        transformer?.cancel()
        transformer = null
        stopProgress()
        outputFile?.delete()
        _state.value = ExportState.Idle
    }

    /** The result dialog was closed. */
    fun dismiss() {
        if (_state.value !is ExportState.Running) _state.value = ExportState.Idle
    }

    private fun followProgress(t: Transformer) {
        progressJob?.cancel()
        progressJob = scope.launch {
            val holder = ProgressHolder()
            while (isActive) {
                if (t.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) {
                    _state.value = ExportState.Running(holder.progress.coerceIn(0, 99))
                }
                delay(250)
            }
        }
    }

    private fun stopProgress() {
        progressJob?.cancel()
        progressJob = null
    }

    private fun finish(file: File, name: String) {
        stopProgress()
        transformer = null
        scope.launch {
            val uri = withContext(Dispatchers.IO) { runCatching { saveToMovies(file, name) }.getOrNull() }
            file.delete()
            _state.value = if (uri != null) ExportState.Done(uri, name)
            else ExportState.Failed("The video was made but couldn't be saved. Is the phone storage full?")
        }
    }

    /** Copies the file into Movies/Video Editor (no permission needed for files we add). */
    private fun saveToMovies(file: File, name: String): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, ExportedVideos.FOLDER)
            put(MediaStore.Video.Media.IS_PENDING, 1) // hidden from other apps until fully written
        }
        val uri = resolver.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values)
            ?: error("MediaStore insert failed")
        try {
            resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out, 1 shl 20) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        return uri
    }

    private fun messageFor(e: ExportException): String = when (e.errorCode) {
        ExportException.ERROR_CODE_ENCODER_INIT_FAILED,
        ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED ->
            "This phone can't make a video at that quality. Try 1080p or 30 fps."
        ExportException.ERROR_CODE_DECODER_INIT_FAILED,
        ExportException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
            "One of the clips is in a format this phone can't read."
        ExportException.ERROR_CODE_IO_FILE_NOT_FOUND ->
            "A clip or the song is no longer there. Was it moved or deleted?"
        else -> "Export failed (${e.errorCodeName}). Please try again."
    }

    private companion object {
        const val TAG = "ExportManager"
    }
}
