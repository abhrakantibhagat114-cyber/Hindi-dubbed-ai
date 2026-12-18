package com.example

import com.example.model.DialogueSegment
import com.example.util.SrtFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SrtFormatterTest {

    @Test
    fun formatSrtTimestamp_formatsHoursMinutesSecondsMillis() {
        assertEquals("00:00:01,250", SrtFormatter.formatSrtTimestamp(1250L))
        assertEquals("01:02:03,004", SrtFormatter.formatSrtTimestamp(3_723_004L))
    }

    @Test
    fun toSrt_sortsSegmentsAndProducesValidBlocks() {
        val segments = listOf(
            DialogueSegment(
                id = "2",
                startMs = 5000L,
                endMs = 7500L,
                speakerId = "Speaker 2",
                speakerGender = "female",
                emotion = "happy",
                originalText = "Welcome back!",
                hindiText = "वापसी पर स्वागत है!",
            ),
            DialogueSegment(
                id = "1",
                startMs = 1000L,
                endMs = 3200L,
                speakerId = "Speaker 1",
                speakerGender = "male",
                emotion = "neutral",
                originalText = "Hello everyone.",
                hindiText = "नमस्ते दोस्तों।",
            ),
        )
        val srt = SrtFormatter.toSrt(segments)
        assertTrue(srt.startsWith("1\n00:00:01,000 --> 00:00:03,200\nनमस्ते दोस्तों।"))
        assertTrue(srt.contains("2\n00:00:05,000 --> 00:00:07,500\nवापसी पर स्वागत है!"))
    }

    @Test
    fun formatClockDuration_handlesMinutesAndHours() {
        assertEquals("0:45", SrtFormatter.formatClockDuration(45_000L))
        assertEquals("1:30:05", SrtFormatter.formatClockDuration(5_405_000L))
    }
}
