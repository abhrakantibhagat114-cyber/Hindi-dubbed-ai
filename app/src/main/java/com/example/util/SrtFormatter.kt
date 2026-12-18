package com.example.util

import com.example.model.DialogueSegment
import java.util.Locale

object SrtFormatter {

    fun toSrt(segments: List<DialogueSegment>): String {
        if (segments.isEmpty()) return ""
        val sb = StringBuilder()
        segments.sortedBy { it.startMs }.forEachIndexed { index, seg ->
            val start = formatSrtTimestamp(seg.startMs.coerceAtLeast(0L))
            val end = formatSrtTimestamp(seg.endMs.coerceAtLeast(seg.startMs + 400L))
            sb.append(index + 1).append('\n')
            sb.append(start).append(" --> ").append(end).append('\n')
            sb.append(seg.hindiText.trim()).append("\n\n")
        }
        return sb.toString().trimEnd() + "\n"
    }

    fun formatSrtTimestamp(ms: Long): String {
        val totalSeconds = ms / 1000L
        val millis = ms % 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.US, "%02d:%02d:%02d,%03d", hours, minutes, seconds, millis)
    }

    fun formatClockDuration(ms: Long): String {
        if (ms <= 0L) return "0:00"
        val totalSeconds = ms / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }
}
