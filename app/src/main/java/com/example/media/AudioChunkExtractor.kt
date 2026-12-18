package com.example.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import com.example.model.AudioChunkSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.ceil
import kotlin.math.min

/**
 * Extracts the original audio track into sequential .m4a (AAC) chunks up to 4 minutes each
 * so videos up to 2 hours stay well within Gemini's inline audio payload limits without losing
 * timestamp continuity.
 */
object AudioChunkExtractor {

    private const val CHUNK_DURATION_MS = 240_000L // 4 minutes per chunk
    private const val TIMEOUT_US = 10_000L

    suspend fun extractChunks(
        context: Context,
        videoUri: Uri,
        durationMs: Long,
        workDir: File,
        onProgress: (percent: Int, detail: String) -> Unit,
    ): List<AudioChunkSpec> = withContext(Dispatchers.IO) {
        if (!workDir.exists()) workDir.mkdirs()

        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(context, videoUri, null)
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = fmt
                    break
                }
            }

            if (audioTrackIndex < 0 || audioFormat == null) {
                throw IllegalStateException("This video does not contain an audio track to translate.")
            }

            val totalDurationMs = if (durationMs > 0L) durationMs else {
                if (audioFormat.containsKey(MediaFormat.KEY_DURATION)) {
                    audioFormat.getLong(MediaFormat.KEY_DURATION) / 1000L
                } else {
                    60_000L
                }
            }

            val totalChunks = ceil(totalDurationMs.toDouble() / CHUNK_DURATION_MS.toDouble())
                .toInt()
                .coerceAtLeast(1)

            val mime = audioFormat.getString(MediaFormat.KEY_MIME).orEmpty()
            val isDirectAac = mime.equals(MediaFormat.MIMETYPE_AUDIO_AAC, ignoreCase = true)

            if (isDirectAac) {
                extractDirectAacChunks(
                    extractor = extractor,
                    audioTrackIndex = audioTrackIndex,
                    audioFormat = audioFormat,
                    totalDurationMs = totalDurationMs,
                    totalChunks = totalChunks,
                    workDir = workDir,
                    onProgress = onProgress,
                )
            } else {
                transcodeToAacChunks(
                    extractor = extractor,
                    audioTrackIndex = audioTrackIndex,
                    inputFormat = audioFormat,
                    totalDurationMs = totalDurationMs,
                    totalChunks = totalChunks,
                    workDir = workDir,
                    onProgress = onProgress,
                )
            }
        } finally {
            runCatching { extractor.release() }
        }
    }

    private suspend fun extractDirectAacChunks(
        extractor: MediaExtractor,
        audioTrackIndex: Int,
        audioFormat: MediaFormat,
        totalDurationMs: Long,
        totalChunks: Int,
        workDir: File,
        onProgress: (Int, String) -> Unit,
    ): List<AudioChunkSpec> = withContext(Dispatchers.IO) {
        extractor.selectTrack(audioTrackIndex)
        extractor.seekTo(0L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

        val maxBuf = if (audioFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
            audioFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(256 * 1024)
        } else {
            256 * 1024
        }
        val buffer = ByteBuffer.allocate(maxBuf)
        val bufferInfo = MediaCodec.BufferInfo()

        val chunks = mutableListOf<AudioChunkSpec>()
        var currentChunkIdx = 0
        var chunkFile = File(workDir, "chunk_0.m4a")
        var muxer = MediaMuxer(chunkFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxTrack = muxer.addTrack(audioFormat)
        muxer.start()
        var chunkHasSamples = false
        var chunkBaseUs = -1L

        try {
            while (true) {
                ensureActive()
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break

                val sampleTimeUs = extractor.sampleTime
                val sampleMs = sampleTimeUs / 1000L
                val targetChunkIdx = (sampleMs / CHUNK_DURATION_MS).toInt().coerceAtMost(totalChunks - 1)

                if (targetChunkIdx != currentChunkIdx && chunkHasSamples) {
                    runCatching {
                        muxer.stop()
                        muxer.release()
                    }
                    val startMs = currentChunkIdx * CHUNK_DURATION_MS
                    val endMs = min(totalDurationMs, (currentChunkIdx + 1) * CHUNK_DURATION_MS)
                    chunks += AudioChunkSpec(
                        index = currentChunkIdx,
                        totalChunks = totalChunks,
                        startMs = startMs,
                        endMs = endMs,
                        filePath = chunkFile.absolutePath,
                    )

                    currentChunkIdx = targetChunkIdx
                    chunkFile = File(workDir, "chunk_$currentChunkIdx.m4a")
                    muxer = MediaMuxer(chunkFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                    muxTrack = muxer.addTrack(audioFormat)
                    muxer.start()
                    chunkHasSamples = false
                    chunkBaseUs = sampleTimeUs
                }

                if (chunkBaseUs < 0L) chunkBaseUs = sampleTimeUs
                bufferInfo.offset = 0
                bufferInfo.size = sampleSize
                bufferInfo.presentationTimeUs = (sampleTimeUs - chunkBaseUs).coerceAtLeast(0L)
                bufferInfo.flags = extractor.sampleFlags
                muxer.writeSampleData(muxTrack, buffer, bufferInfo)
                chunkHasSamples = true

                val pct = ((sampleMs.toDouble() / totalDurationMs.coerceAtLeast(1L)) * 100.0)
                    .toInt()
                    .coerceIn(0, 99)
                onProgress(pct, "Extracting audio chunk ${currentChunkIdx + 1}/$totalChunks")
                extractor.advance()
            }
        } finally {
            runCatching {
                if (chunkHasSamples) muxer.stop()
                muxer.release()
            }
        }

        if (chunkHasSamples) {
            val startMs = currentChunkIdx * CHUNK_DURATION_MS
            val endMs = totalDurationMs.coerceAtLeast(startMs + 1000L)
            chunks += AudioChunkSpec(
                index = currentChunkIdx,
                totalChunks = chunks.size + 1,
                startMs = startMs,
                endMs = endMs,
                filePath = chunkFile.absolutePath,
            )
        }

        onProgress(100, "Audio extraction complete (${chunks.size} chunk(s))")
        chunks.mapIndexed { idx, spec -> spec.copy(index = idx, totalChunks = chunks.size) }
    }

    private suspend fun transcodeToAacChunks(
        extractor: MediaExtractor,
        audioTrackIndex: Int,
        inputFormat: MediaFormat,
        totalDurationMs: Long,
        totalChunks: Int,
        workDir: File,
        onProgress: (Int, String) -> Unit,
    ): List<AudioChunkSpec> = withContext(Dispatchers.IO) {
        extractor.selectTrack(audioTrackIndex)
        extractor.seekTo(0L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

        val inputMime = inputFormat.getString(MediaFormat.KEY_MIME)!!
        val sampleRate = if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
            inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        } else 44100
        val channelCount = if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
            inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
        } else 1

        val decoder = MediaCodec.createDecoderByType(inputMime)
        decoder.configure(inputFormat, null, null, 0)
        decoder.start()

        val encoderFormat = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC,
            sampleRate,
            channelCount,
        ).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 96_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
        }
        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        encoder.configure(encoderFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        encoder.start()

        val chunks = mutableListOf<AudioChunkSpec>()
        var currentChunkIdx = 0
        var chunkFile = File(workDir, "chunk_0.m4a")
        var muxer: MediaMuxer? = null
        var muxTrack = -1
        var muxStarted = false
        var chunkBaseUs = -1L

        val decInfo = MediaCodec.BufferInfo()
        val encInfo = MediaCodec.BufferInfo()
        var extractorEos = false
        var decoderEos = false
        var encoderEos = false

        try {
            while (!encoderEos) {
                ensureActive()

                if (!extractorEos) {
                    val inIdx = decoder.dequeueInputBuffer(TIMEOUT_US)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        if (sampleSize < 0) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            extractorEos = true
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                if (!decoderEos) {
                    val decOutIdx = decoder.dequeueOutputBuffer(decInfo, TIMEOUT_US)
                    if (decOutIdx >= 0) {
                        val decOutBuf = decoder.getOutputBuffer(decOutIdx)
                        if (decOutBuf != null && decInfo.size > 0) {
                            var offset = decInfo.offset
                            val end = decInfo.offset + decInfo.size
                            while (offset < end) {
                                val encInIdx = encoder.dequeueInputBuffer(TIMEOUT_US)
                                if (encInIdx >= 0) {
                                    val encInBuf = encoder.getInputBuffer(encInIdx)!!
                                    val toCopy = min(encInBuf.remaining(), end - offset)
                                    val slice = decOutBuf.duplicate().apply {
                                        position(offset)
                                        limit(offset + toCopy)
                                    }
                                    encInBuf.put(slice)
                                    encoder.queueInputBuffer(encInIdx, 0, toCopy, decInfo.presentationTimeUs, 0)
                                    offset += toCopy
                                }
                            }
                        }
                        val isEos = (decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        decoder.releaseOutputBuffer(decOutIdx, false)
                        if (isEos) {
                            decoderEos = true
                            val encInIdx = encoder.dequeueInputBuffer(TIMEOUT_US)
                            if (encInIdx >= 0) {
                                encoder.queueInputBuffer(
                                    encInIdx,
                                    0,
                                    0,
                                    decInfo.presentationTimeUs,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                                )
                            }
                        }
                    }
                }

                val encOutIdx = encoder.dequeueOutputBuffer(encInfo, TIMEOUT_US)
                when {
                    encOutIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (muxer == null) {
                            muxer = MediaMuxer(chunkFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                            muxTrack = muxer.addTrack(encoder.outputFormat)
                            muxer.start()
                            muxStarted = true
                        }
                    }

                    encOutIdx >= 0 -> {
                        val encOutBuf = encoder.getOutputBuffer(encOutIdx)
                        val isConfig = (encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                        if (!isConfig && encOutBuf != null && encInfo.size > 0) {
                            val sampleMs = encInfo.presentationTimeUs / 1000L
                            val targetChunk = (sampleMs / CHUNK_DURATION_MS).toInt().coerceAtMost(totalChunks - 1)
                            if (targetChunk != currentChunkIdx && muxStarted) {
                                runCatching {
                                    muxer?.stop()
                                    muxer?.release()
                                }
                                chunks += AudioChunkSpec(
                                    index = currentChunkIdx,
                                    totalChunks = totalChunks,
                                    startMs = currentChunkIdx * CHUNK_DURATION_MS,
                                    endMs = min(totalDurationMs, (currentChunkIdx + 1) * CHUNK_DURATION_MS),
                                    filePath = chunkFile.absolutePath,
                                )
                                currentChunkIdx = targetChunk
                                chunkFile = File(workDir, "chunk_$currentChunkIdx.m4a")
                                muxer = MediaMuxer(chunkFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                                muxTrack = muxer!!.addTrack(encoder.outputFormat)
                                muxer!!.start()
                                chunkBaseUs = encInfo.presentationTimeUs
                            }

                            if (chunkBaseUs < 0L) chunkBaseUs = encInfo.presentationTimeUs
                            if (muxStarted && muxTrack >= 0) {
                                val adjustedInfo = MediaCodec.BufferInfo().apply {
                                    offset = encInfo.offset
                                    size = encInfo.size
                                    presentationTimeUs = (encInfo.presentationTimeUs - chunkBaseUs).coerceAtLeast(0L)
                                    flags = encInfo.flags
                                }
                                muxer?.writeSampleData(muxTrack, encOutBuf, adjustedInfo)
                                val pct = ((sampleMs.toDouble() / totalDurationMs.coerceAtLeast(1L)) * 100.0)
                                    .toInt()
                                    .coerceIn(0, 99)
                                onProgress(pct, "Transcoding audio chunk ${currentChunkIdx + 1}/$totalChunks")
                            }
                        }

                        if ((encInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            encoderEos = true
                        }
                        encoder.releaseOutputBuffer(encOutIdx, false)
                    }
                }
            }
        } finally {
            runCatching {
                if (muxStarted) muxer?.stop()
                muxer?.release()
            }
            runCatching {
                decoder.stop()
                decoder.release()
            }
            runCatching {
                encoder.stop()
                encoder.release()
            }
        }

        if (chunkFile.exists() && chunkFile.length() > 0L) {
            val startMs = currentChunkIdx * CHUNK_DURATION_MS
            chunks += AudioChunkSpec(
                index = currentChunkIdx,
                totalChunks = chunks.size + 1,
                startMs = startMs,
                endMs = totalDurationMs.coerceAtLeast(startMs + 1000L),
                filePath = chunkFile.absolutePath,
            )
        }

        onProgress(100, "Audio extraction complete (${chunks.size} chunk(s))")
        chunks.mapIndexed { idx, spec -> spec.copy(index = idx, totalChunks = chunks.size) }
    }
}
