package com.harish.videoeditor.editor

import org.junit.Assert.assertEquals
import org.junit.Test

class VolumeAudioProcessorTest {

    private fun gain(timeS: Double) =
        VolumeAudioProcessor.gainAt((timeS * 1_000_000).toLong(), 0.8f, 2_000_000, 60_000_000, 2_000_000)

    @Test fun `song fades in, stays, and fades out at the end of the video`() {
        assertEquals(0f, gain(0.0), 1e-4f)
        assertEquals(0.4f, gain(1.0), 1e-4f)   // halfway through the fade-in
        assertEquals(0.8f, gain(30.0), 1e-4f)
        assertEquals(0.4f, gain(59.0), 1e-4f)  // halfway through the fade-out
        assertEquals(0f, gain(60.0), 1e-4f)
    }

    @Test fun `no fades means the same volume all the way`() {
        assertEquals(0.5f, VolumeAudioProcessor.gainAt(0, 0.5f, 0, 0, 0), 1e-4f)
        assertEquals(0.5f, VolumeAudioProcessor.gainAt(99_000_000, 0.5f, 0, 0, 0), 1e-4f)
    }
}
