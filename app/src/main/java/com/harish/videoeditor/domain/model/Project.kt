package com.harish.videoeditor.domain.model

/**
 * Everything about one edit, in plain Kotlin (no Android types), so the rules are easy to test.
 *
 * Example: two clips (the second slowed to 0.5x), 9:16 canvas, a song at 70% and a title:
 *   Project(clips = [beach, sunset.copy(speed = 0.5f)], canvas = Canvas.PORTRAIT_9_16,
 *           music = [Music(...)], texts = [TextItem("Goa 2026", 0, 3000)])
 */
data class Project(
    val clips: List<Clip> = emptyList(),
    val canvas: Canvas = Canvas.ORIGINAL,
    val fit: FitMode = FitMode.FIT,
    /** The music track: songs placed along the video (they may overlap). */
    val music: List<Music> = emptyList(),
    val texts: List<TextItem> = emptyList(),
    val filter: Filter = Filter()
) {
    /** Length of the finished video, after trimming and speed changes. */
    val durationMs: Long get() = clips.sumOf { it.playMs }
}

/**
 * One video or photo on the timeline. Times are in the source file's own time (before speed changes).
 *
 * A photo has no length of its own: it shows for as long as you choose (3 s to start with).
 * It's stored like a video that is [Timeline.MAX_PHOTO_MS] long and trimmed to that time,
 * so split, move and the rest work the same for both.
 */
data class Clip(
    val id: Long,
    val uri: String,
    val name: String,
    /** Full length of the file. */
    val sourceDurationMs: Long,
    /** Picture size as it shows on screen (the file's rotation already applied). */
    val width: Int,
    val height: Int,
    /** Where the kept part starts and ends in the file. */
    val startMs: Long = 0,
    val endMs: Long = sourceDurationMs,
    /** 0.25 = 4x slower, 2 = twice as fast. */
    val speed: Float = 1f,
    /** Extra turn you added: 0, 90, 180 or 270 degrees clockwise. */
    val rotation: Int = 0,
    /** Mirror left-right. */
    val flipped: Boolean = false,
    /** Loudness of this clip's own sound: 0 = muted, 1 = as filmed, up to 2 = twice as loud. */
    val volume: Float = 1f,
    /** A photo (JPEG, PNG, HEIC…) instead of a video. */
    val isImage: Boolean = false,
    /** e.g. "video/mp4", "image/jpeg": tells the player how to open the file. */
    val mimeType: String = ""
) {
    val trimmedMs: Long get() = (endMs - startMs).coerceAtLeast(0)

    /** How long this clip plays in the finished video. 10 s at 2x = 5 s. */
    val playMs: Long get() = (trimmedMs / speed).toLong()

    /** Width / height on screen after your rotation (90° turns a 16:9 clip into 9:16). */
    val aspect: Float
        get() {
            if (width <= 0 || height <= 0) return 16f / 9f
            return if (rotation % 180 == 0) width.toFloat() / height else height.toFloat() / width
        }
}

/** The shape of the finished video. [ratio] = width / height; null = like the first clip. */
enum class Canvas(val label: String, val ratio: Float?) {
    ORIGINAL("Original", null),
    PORTRAIT_9_16("9:16", 9f / 16f),
    PORTRAIT_4_5("4:5", 4f / 5f),
    SQUARE("1:1", 1f),
    LANDSCAPE_16_9("16:9", 16f / 9f)
}

/** How a clip that doesn't match the canvas shape is placed. */
enum class FitMode(val label: String) {
    /** Whole picture visible, black bars on the sides / top. */
    FIT("Fit"),
    /** Fills the canvas, edges cut off. */
    FILL("Fill")
}

/**
 * One song on the music track. Several songs can be added, each placed where you like and
 * cut to the part you want; songs that overlap play together.
 *
 * Example: a 3:40 song, keep 0:30–1:10 of it, start it 5 s into the video
 *   Music(durationMs = 220_000, trimStartMs = 30_000, trimEndMs = 70_000, startMs = 5_000)
 *   -> plays from 0:05 to 0:45 in the video.
 */
data class Music(
    val id: Long,
    val uri: String,
    val name: String,
    /** Full length of the song file. */
    val durationMs: Long,
    /** Where the song starts in the finished video. */
    val startMs: Long = 0,
    /** The part of the song that is used. */
    val trimStartMs: Long = 0,
    val trimEndMs: Long = durationMs,
    /** 0..1 */
    val volume: Float = 0.8f,
    /** Gently fade in at its start and out at its end (up to 2 seconds each). */
    val fade: Boolean = true
) {
    val lengthMs: Long get() = (trimEndMs - trimStartMs).coerceAtLeast(0)
    val endMs: Long get() = startMs + lengthMs
}

/** Words shown on the video between [startMs] and [endMs] (times in the finished video). */
data class TextItem(
    val id: Long,
    val text: String,
    val startMs: Long,
    val endMs: Long,
    /** ARGB, e.g. 0xFFFFFFFF */
    val color: Long = 0xFFFFFFFF,
    /** Text height as a share of the video height: 0.06 = 6%. */
    val size: Float = 0.06f,
    val position: TextPosition = TextPosition.BOTTOM,
    /** Dark box behind the words instead of just a shadow. */
    val box: Boolean = false
) {
    fun isShownAt(timeMs: Long) = timeMs in startMs until endMs
}

enum class TextPosition(val label: String, /** Centre of the text, 0 = top .. 1 = bottom. */ val y: Float) {
    TOP("Top", 0.12f),
    CENTER("Centre", 0.5f),
    BOTTOM("Bottom", 0.85f)
}

/** Colour look. Brightness / contrast / saturation are -1..1 (0 = unchanged). */
data class Filter(
    val preset: FilterPreset = FilterPreset.NONE,
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f
) {
    val isNone: Boolean get() = preset == FilterPreset.NONE && brightness == 0f && contrast == 0f && saturation == 0f
}

enum class FilterPreset(val label: String) {
    NONE("None"),
    VIVID("Vivid"),
    WARM("Warm"),
    COOL("Cool"),
    MONO("B&W"),
    VINTAGE("Vintage")
}
