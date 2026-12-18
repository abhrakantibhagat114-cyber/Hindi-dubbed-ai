package com.example.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer

/**
 * Combines the original video stream with the newly synthesized Hindi AAC audio stream into a
 * standard H.264/AAC MP4 file playable on all Android phones. Fast-copies compatible video packets
 * directly (preserving original resolution, FPS, and quality) and transcodes VP8/VP9 (WEBM) to
 * H.264 when needed.
 */
object VideoDubMuxer {

    private const val TIMEOUT_US = 10_000L

    suspend fun muxVideoWithHindiAudio(
        context: Context,
        originalVideoUri: Uri,
        hindiAudioM4a: File,
        totalDurationMs: Long,
        outputMp4: File,
        onProgress: (Int, String) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var muxStarted = false

        val rotationDegrees = readRotationDegrees(context, originalVideoUri)

        try {
            videoExtractor.setDataSource(context, originalVideoUri, null)
            var videoTrackIdx = -1
            var videoFormat: MediaFormat? = null
            for (i in 0 until videoExtractor.trackCount) {
                val fmt = videoExtractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/")) {
                    videoTrackIdx = i
                    videoFormat = fmt
                    break
                }
            }
            if (videoTrackIdx < 0 || videoFormat == null) {
                throw IllegalStateException("Original file contains no video stream.")
            }

            audioExtractor.setDataSource(hindiAudioM4a.absolutePath)
            var audioTrackIdx = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until audioExtractor.trackCount) {
                val fmt = audioExtractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIdx = i
                    audioFormat = fmt
                    break
                }
            }
            if (audioTrackIdx < 0 || audioFormat == null) {
                throw IllegalStateException("Synthesized Hindi audio track could not be opened.")
            }

            val videoMime = videoFormat.getString(MediaFormat.KEY_MIME).orEmpty()
            val canCopyVideoDirectly = videoMime.equals(MediaFormat.MIMETYPE_VIDEO_AVC, true) ||
                videoMime.equals(MediaFormat.MIMETYPE_VIDEO_HEVC, true) ||
                videoMime.equals(MediaFormat.MIMETYPE_VIDEO_MPEG4, true)

            if (canCopyVideoDirectly) {
                muxer = MediaMuxer(outputMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                if (rotationDegrees != 0) {
                    muxer.setOrientationHint(rotationDegrees)
                }
                val outVideoTrack = muxer.addTrack(videoFormat)
                val outAudioTrack = muxer.addTrack(audioFormat)
                muxer.start()
                muxStarted = true

                videoExtractor.selectTrack(videoTrackIdx)
                audioExtractor.selectTrack(audioTrackIdx)

                val maxBuf = if (videoFormat.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                    videoFormat.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(1024 * 1024)
                } else {
                    1024 * 1024
                }
                val buf = ByteBuffer.allocate(maxBuf)
                val info = MediaCodec.BufferInfo()
                val safeTotalUs = (totalDurationMs.coerceAtLeast(1000L)) * 1000L

                while (true) {
                    ensureActive()
                    val sz = videoExtractor.readSampleData(buf, 0)
                    if (sz < 0) break
                    info.offset = 0
                    info.size = sz
                    info.presentationTimeUs = videoExtractor.sampleTime
                    info.flags = videoExtractor.sampleFlags
                    muxer.writeSampleData(outVideoTrack, buf, info)

                    val pct = ((info.presentationTimeUs.toDouble() / safeTotalUs) * 70.0)
                        .toInt()
                        .coerceIn(0, 70)
                    onProgress(pct, "Copying original video frames...")
                    videoExtractor.advance()
                }

                while (true) {
                    ensureActive()
                    val sz = audioExtractor.readSampleData(buf, 0)
                    if (sz < 0) break
                    info.offset = 0
                    info.size = sz
                    info.presentationTimeUs = audioExtractor.sampleTime
                    info.flags = audioExtractor.sampleFlags
                    muxer.writeSampleData(outAudioTrack, buf, info)

                    val pct = 70 + ((info.presentationTimeUs.toDouble() / safeTotalUs) * 30.0)
                        .toInt()
                        .coerceIn(0, 29)
                    onProgress(pct, "Muxing Hindi audio track...")
                    audioExtractor.advance()
                }
            } else {
                // Transcode VP8/VP9 (e.g., WEBM) to H.264 MP4 via surface pipeline
                transcodeVideoAndMux(
                    videoExtractor = videoExtractor,
                    videoTrackIdx = videoTrackIdx,
                    inputVideoFormat = videoFormat,
                    audioExtractor = audioExtractor,
                    audioTrackIdx = audioTrackIdx,
                    audioFormat = audioFormat,
                    rotationDegrees = rotationDegrees,
                    totalDurationMs = totalDurationMs,
                    outputMp4 = outputMp4,
                    onProgress = onProgress,
                )
            }
        } finally {
            runCatching {
                if (muxStarted) muxer?.stop()
                muxer?.release()
            }
            runCatching { videoExtractor.release() }
            runCatching { audioExtractor.release() }
        }

        onProgress(100, "Final MP4 rendered")
        outputMp4
    }

    private suspend fun transcodeVideoAndMux(
        videoExtractor: MediaExtractor,
        videoTrackIdx: Int,
        inputVideoFormat: MediaFormat,
        audioExtractor: MediaExtractor,
        audioTrackIdx: Int,
        audioFormat: MediaFormat,
        rotationDegrees: Int,
        totalDurationMs: Long,
        outputMp4: File,
        onProgress: (Int, String) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val width = inputVideoFormat.getInteger(MediaFormat.KEY_WIDTH)
        val height = inputVideoFormat.getInteger(MediaFormat.KEY_HEIGHT)
        val fps = if (inputVideoFormat.containsKey(MediaFormat.KEY_FRAME_RATE)) {
            inputVideoFormat.getInteger(MediaFormat.KEY_FRAME_RATE).coerceIn(15, 60)
        } else 30

        val encFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, (width * height * 4).coerceIn(1_500_000, 10_000_000))
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
        }

        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        encoder.configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val inputSurface = encoder.createInputSurface()
        encoder.start()

        val decMime = inputVideoFormat.getString(MediaFormat.KEY_MIME)!!
        val decoder = MediaCodec.createDecoderByType(decMime)
        decoder.configure(inputVideoFormat, inputSurface, null, 0)
        decoder.start()

        videoExtractor.selectTrack(videoTrackIdx)
        audioExtractor.selectTrack(audioTrackIdx)

        var muxer: MediaMuxer? = null
        var outVideoTrack = -1
        var outAudioTrack = -1
        var muxStarted = false

        val decInfo = MediaCodec.BufferInfo()
        val encInfo = MediaCodec.BufferInfo()
        var extractorEos = false
        var decoderEos = false
        var encoderEos = false
        val safeTotalUs = (totalDurationMs.coerceAtLeast(1000L)) * 1000L

        try {
            while (!encoderEos) {
                ensureActive()
                if (!extractorEos) {
                    val inIdx = decoder.dequeueInputBuffer(TIMEOUT_US)
                    if (inIdx >= 0) {
                        val buf = decoder.getInputBuffer(inIdx)!!
                        val sz = videoExtractor.readSampleData(buf, 0)
                        if (sz < 0) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            extractorEos = true
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, sz, videoExtractor.sampleTime, 0)
                            videoExtractor.advance()
                        }
                    }
                }

                if (!decoderEos) {
                    val decOutIdx = decoder.dequeueOutputBuffer(decInfo, TIMEOUT_US)
                    if (decOutIdx >= 0) {
                        val render = decInfo.size > 0
                        decoder.releaseOutputBuffer(decOutIdx, render)
                        if ((decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            decoderEos = true
                            encoder.signalEndOfInputStream()
                        }
                    }
                }

                val encOutIdx = encoder.dequeueOutputBuffer(encInfo, TIMEOUT_US)
                when {
                    encOutIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxStarted) {
                            muxer = MediaMuxer(outputMp4.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                            if (rotationDegrees != 0) muxer.setOrientationHint(rotationDegrees)
                            outVideoTrack = muxer.addTrack(encoder.outputFormat)
                            outAudioTrack = muxer.addTrack(audioFormat)
                            muxer.start()
                            muxStarted = true
                        }
                    }

                    encOutIdx >= 0 -> {
                        val outBuf = encoder.getOutputBuffer(encOutIdx)
                        val isConfig = (encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                        if (!isConfig && outBuf != null && encInfo.size > 0 && muxStarted) {
                            muxer?.writeSampleData(outVideoTrack, outBuf, encInfo)
                            val pct = ((encInfo.presentationTimeUs.toDouble() / safeTotalUs) * 80.0)
                                .toInt()
                                .coerceIn(0, 80)
                            onProgress(pct, "Encoding H.264 video stream...")
                        }
                        if ((encInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            encoderEos = true
                        }
                        encoder.releaseOutputBuffer(encOutIdx, false)
                    }
                }
            }

            if (muxStarted && outAudioTrack >= 0) {
                val buf = ByteBuffer.allocate(256 * 1024)
                val info = MediaCodec.BufferInfo()
                while (true) {
                    ensureActive()
                    val sz = audioExtractor.readSampleData(buf, 0)
                    if (sz < 0) break
                    info.offset = 0
                    info.size = sz
                    info.presentationTimeUs = audioExtractor.sampleTime
                    info.flags = audioExtractor.sampleFlags
                    muxer?.writeSampleData(outAudioTrack, buf, info)
                    audioExtractor.advance()
                }
                onProgress(98, "Finalizing MP4 container...")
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
                inputSurface.release()
            }
        }
    }

    private fun readRotationDegrees(context: Context, uri: Uri): Int {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
        } catch (_: Exception) {
            0
        } finally {
            runCatching { retriever.release() }
        }
    }
}
