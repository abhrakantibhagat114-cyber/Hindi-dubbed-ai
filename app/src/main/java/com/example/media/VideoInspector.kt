package com.example.media

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.example.model.VideoMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object VideoInspector {

    const val MAX_DURATION_MS = 2L * 60L * 60L * 1000L // 2 hours

    suspend fun inspect(context: Context, uri: Uri): VideoMetadata = withContext(Dispatchers.IO) {
        var displayName = "selected_video.mp4"
        var fileSizeBytes = 0L

        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) displayName = cursor.getString(nameIdx) ?: displayName
                if (sizeIdx >= 0) fileSizeBytes = cursor.getLong(sizeIdx)
            }
        }

        if (fileSizeBytes <= 0L) {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { afd ->
                if (afd.length > 0) fileSizeBytes = afd.length
            }
        }

        val mimeType = context.contentResolver.getType(uri) ?: guessMimeFromName(displayName)

        val retriever = MediaMetadataRetriever()
        var durationMs = 0L
        var width = 0
        var height = 0
        var captureFps = 0f

        try {
            retriever.setDataSource(context, uri)
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L
            width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0
            captureFps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
                ?.toFloatOrNull() ?: 0f
        } finally {
            runCatching { retriever.release() }
        }

        var hasAudio = false
        var extractorFps = 0f
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, uri, null)
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val trackMime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (trackMime.startsWith("audio/")) {
                    hasAudio = true
                } else if (trackMime.startsWith("video/")) {
                    if (width == 0 && format.containsKey(MediaFormat.KEY_WIDTH)) {
                        width = format.getInteger(MediaFormat.KEY_WIDTH)
                    }
                    if (height == 0 && format.containsKey(MediaFormat.KEY_HEIGHT)) {
                        height = format.getInteger(MediaFormat.KEY_HEIGHT)
                    }
                    if (format.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                        extractorFps = format.getInteger(MediaFormat.KEY_FRAME_RATE).toFloat()
                    }
                }
            }
        } finally {
            runCatching { extractor.release() }
        }

        val resolvedFps = when {
            captureFps > 0f -> captureFps
            extractorFps > 0f -> extractorFps
            else -> 30f
        }

        VideoMetadata(
            uriString = uri.toString(),
            displayName = displayName,
            fileSizeBytes = fileSizeBytes,
            durationMs = durationMs,
            width = width,
            height = height,
            frameRate = resolvedFps,
            mimeType = mimeType,
            hasAudioTrack = hasAudio,
            formatLabel = resolveFormatLabel(displayName, mimeType),
        )
    }

    private fun guessMimeFromName(name: String): String {
        val lower = name.lowercase()
        return when {
            lower.endsWith(".mov") -> "video/quicktime"
            lower.endsWith(".mkv") -> "video/x-matroska"
            lower.endsWith(".webm") -> "video/webm"
            else -> "video/mp4"
        }
    }

    private fun resolveFormatLabel(name: String, mime: String): String {
        val lowerName = name.lowercase()
        val lowerMime = mime.lowercase()
        return when {
            lowerName.endsWith(".mov") || "quicktime" in lowerMime -> "MOV"
            lowerName.endsWith(".mkv") || "matroska" in lowerMime -> "MKV"
            lowerName.endsWith(".webm") || "webm" in lowerMime -> "WEBM"
            else -> "MP4"
        }
    }
}
