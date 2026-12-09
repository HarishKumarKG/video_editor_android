package com.harish.videoeditor

import com.harish.videoeditor.ui.common.formatSize
import com.harish.videoeditor.ui.common.formatSpeed
import com.harish.videoeditor.ui.common.formatTime
import org.junit.Assert.assertEquals
import org.junit.Test

class FormattersTest {
    @Test fun times() {
        assertEquals("0:00", formatTime(0))
        assertEquals("1:05", formatTime(65_000))
        assertEquals("1:02:05", formatTime(3_725_000))
    }

    @Test fun speeds() {
        assertEquals("2x", formatSpeed(2f))
        assertEquals("0.5x", formatSpeed(0.5f))
        assertEquals("0.25x", formatSpeed(0.25f))
        assertEquals("1.5x", formatSpeed(1.5f))
    }

    @Test fun sizes() {
        assertEquals("245 MB", formatSize(256_901_120))
        assertEquals("1.2 GB", formatSize(1_288_490_189))
    }
}
