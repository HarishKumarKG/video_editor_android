package com.harish.videoeditor.ui.common

import java.util.Locale

/** 65_000 -> "1:05", 3_725_000 -> "1:02:05" */
fun formatTime(ms: Long): String {
    val total = ms.coerceAtLeast(0) / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
    else String.format(Locale.ROOT, "%d:%02d", m, s)
}

/** 4_300 -> "0:04.3", 75_250 -> "1:15.2": the playhead time with tenths of a second. */
fun formatTimeTenths(ms: Long): String = "${formatTime(ms)}.${(ms.coerceAtLeast(0) % 1000) / 100}"

/** 1.5f -> "1.5x", 2f -> "2x", 0.25f -> "0.25x" */
fun formatSpeed(speed: Float): String {
    val text = if (speed % 1f == 0f) speed.toInt().toString() else speed.toString().trimEnd('0')
    return "${text}x"
}

/** 900_000 -> "879 KB", 256_901_120 -> "245 MB", 1_288_490_189 -> "1.2 GB" */
fun formatSize(bytes: Long): String {
    val kb = 1024.0
    val mb = kb * 1024
    val gb = mb * 1024
    return when {
        bytes >= gb -> String.format(Locale.ROOT, "%.1f GB", bytes / gb)
        bytes >= mb -> String.format(Locale.ROOT, "%.0f MB", bytes / mb)
        else -> String.format(Locale.ROOT, "%.0f KB", bytes / kb)
    }
}
