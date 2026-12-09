package com.harish.videoeditor.domain.model

/** Quality picked in the Export sheet. [shortSide] = the "p" number (1080 for 1080p). */
enum class ExportQuality(val label: String, val shortSide: Int) {
    HD_720("720p", 720),
    FULL_HD_1080("1080p", 1080),
    UHD_4K("4K", 2160)
}

enum class FrameRate(val label: String, val fps: Int) {
    FPS_30("30 fps", 30),
    FPS_60("60 fps", 60)
}

data class ExportOptions(
    val quality: ExportQuality = ExportQuality.FULL_HD_1080,
    val frameRate: FrameRate = FrameRate.FPS_30
)

/** Width x height of the finished video (always even numbers: video encoders need that). */
data class OutputSize(val width: Int, val height: Int)
