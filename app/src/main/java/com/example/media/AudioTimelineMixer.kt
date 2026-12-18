package com.example.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Streams synthesized Hindi TTS WAV clips onto an exact video-synchronized 44.1kHz mono PCM
 * timeline (with optional attenuated background audio from the original video) and encodes the
 * final continuous Hindi dubbing track into an AAC .m4a file using tiny constant memory.
 */
object AudioTimelineMixer {

    private const val TARGET_SAMPLE_RATE = 44_100
    private const val TARGET_CHANNELS = 1
    private const val WINDOW_MS = 100L
    private const val WINDOW_SAMPLES = (TARGET_SAMPLE_RATE * WINDOW_MS / 1000L).toInt() // 4410 samples
    private const val TIMEOUT_US = 10_000L

    data class TimedWavClip(
        val startMs: Long,
        val endMs: Long,
        val wavFile: File,
    )

    private data class ParsedWavHeader(
        val sampleRate: Int,
        val channels: Int,
        val bitsPerSample: Int,
        val dataOffset: Long,
        val dataSize: Long,
    )

    suspend fun mixToAac(
        context: Context,
        originalVideoUri: Uri?,
        totalDurationMs: Long,
        clips: List<TimedWavClip>,
        backgroundVolumePercent: Int,
        outputM4aFile: File,
        onProgress: (Int, String) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val safeDurationMs = totalDurationMs.coerceAtLeast(
            (clips.maxOfOrNull { it.endMs } ?: 1000L),
        )

        // Optional decoded background PCM stream at TARGET_SAMPLE_RATE mono
        val bgDecoder = if (originalVideoUri != null && backgroundVolumePercent > 0) {
            runCatching { BackgroundPcmStream(context, originalVideoUri, TARGET_SAMPLE_RATE) }.getOrNull()
        } else {
            null
        }

        val parsedClips = clips.mapNotNull { clip ->
            parseWavHeader(clip.wavFile)?.let { header ->
                Triple(clip, header, RandomAccessFile(clip.wavFile, "r"))
            }
        }

        val encoderFormat = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC,
            TARGET_SAMPLE_RATE,
            TARGET_CHANNELS,
        ).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, WINDOW_SAMPLES * 4)
        }

        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        encoder.configure(encoderFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        encoder.start()

        val muxer = MediaMuxer(outputM4aFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var trackIndex = -1
        var muxStarted = false

        val totalSamples = ((safeDurationMs * TARGET_SAMPLE_RATE) / 1000L).coerceAtLeast(WINDOW_SAMPLES.toLong())
        val mixBuffer = IntArray(WINDOW_SAMPLES)
        val bgGain = (backgroundVolumePercent.coerceIn(0, 50) / 100f)

        var currentSamplePos = 0L
        val encInfo = MediaCodec.BufferInfo()
        var eosSent = false
        var encoderDone = false

        fun drainEncoder(endOfStream: Boolean) {
            while (true) {
                val outIdx = encoder.dequeueOutputBuffer(encInfo, if (endOfStream) TIMEOUT_US else 0L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxStarted) {
                            trackIndex = muxer.addTrack(encoder.outputFormat)
                            muxer.start()
                            muxStarted = true
                        }
                    }

                    outIdx >= 0 -> {
                        val outBuf = encoder.getOutputBuffer(outIdx)
                        val isConfig = (encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                        if (!isConfig && outBuf != null && encInfo.size > 0 && muxStarted) {
                            muxer.writeSampleData(trackIndex, outBuf, encInfo)
                        }
                        val isEos = (encInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        encoder.releaseOutputBuffer(outIdx, false)
                        if (isEos) {
                            encoderDone = true
                            break
                        }
                    }

                    else -> break
                }
            }
        }

        try {
            while (!encoderDone) {
                ensureActive()

                if (!eosSent) {
                    val inIdx = encoder.dequeueInputBuffer(TIMEOUT_US)
                    if (inIdx >= 0) {
                        if (currentSamplePos >= totalSamples) {
                            val ptsUs = (currentSamplePos * 1_000_000L) / TARGET_SAMPLE_RATE
                            encoder.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            eosSent = true
                        } else {
                            val count = min(WINDOW_SAMPLES.toLong(), totalSamples - currentSamplePos).toInt()
                            mixBuffer.fill(0)

                            val windowStartMs = (currentSamplePos * 1000L) / TARGET_SAMPLE_RATE
                            val windowEndMs = ((currentSamplePos + count) * 1000L) / TARGET_SAMPLE_RATE

                            var speechActive = false
                            for ((clip, header, raf) in parsedClips) {
                                val clipStartSample = (clip.startMs * TARGET_SAMPLE_RATE) / 1000L
                                val clipTargetLengthSamples =
                                    ((header.dataSize / (header.channels * (header.bitsPerSample / 8))) *
                                        TARGET_SAMPLE_RATE.toLong() / header.sampleRate.coerceAtLeast(8000))
                                val clipEndSample = clipStartSample + clipTargetLengthSamples

                                if (currentSamplePos + count > clipStartSample && currentSamplePos < clipEndSample) {
                                    speechActive = true
                                    overlayClipSamples(
                                        raf = raf,
                                        header = header,
                                        clipStartSample = clipStartSample,
                                        windowStartSample = currentSamplePos,
                                        count = count,
                                        mixBuffer = mixBuffer,
                                    )
                                }
                            }

                            if (bgDecoder != null) {
                                val bgSamples = bgDecoder.readSamples(count)
                                val duckFactor = if (speechActive) bgGain * 0.45f else bgGain
                                for (i in 0 until count) {
                                    mixBuffer[i] += (bgSamples[i] * duckFactor).roundToInt()
                                }
                            }

                            val inBuf = encoder.getInputBuffer(inIdx)!!
                            inBuf.clear()
                            inBuf.order(ByteOrder.LITTLE_ENDIAN)
                            val byteCount = min(count * 2, inBuf.capacity())
                            val sampleLimit = byteCount / 2
                            for (i in 0 until sampleLimit) {
                                val clamped = mixBuffer[i].coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                                inBuf.putShort(clamped)
                            }

                            val ptsUs = (currentSamplePos * 1_000_000L) / TARGET_SAMPLE_RATE
                            encoder.queueInputBuffer(inIdx, 0, sampleLimit * 2, ptsUs, 0)
                            currentSamplePos += sampleLimit

                            val pct = ((currentSamplePos.toDouble() / totalSamples) * 100.0)
                                .toInt()
                                .coerceIn(0, 99)
                            onProgress(pct, "Mixing Hindi voice track (${windowEndMs / 1000L}s)")
                        }
                    }
                }

                drainEncoder(eosSent)
            }
        } finally {
            parsedClips.forEach { (_, _, raf) -> runCatching { raf.close() } }
            runCatching { bgDecoder?.close() }
            runCatching {
                if (muxStarted) muxer.stop()
                muxer.release()
            }
            runCatching {
                encoder.stop()
                encoder.release()
            }
        }

        onProgress(100, "Hindi audio track ready")
        outputM4aFile
    }

    private fun overlayClipSamples(
        raf: RandomAccessFile,
        header: ParsedWavHeader,
        clipStartSample: Long,
        windowStartSample: Long,
        count: Int,
        mixBuffer: IntArray,
    ) {
        if (header.bitsPerSample != 16) return
        val bytesPerSrcFrame = header.channels * 2
        val totalSrcFrames = header.dataSize / bytesPerSrcFrame
        if (totalSrcFrames <= 0L) return

        val ratio = header.sampleRate.toDouble() / TARGET_SAMPLE_RATE.toDouble()
        for (i in 0 until count) {
            val outSample = windowStartSample + i
            val relOutSample = outSample - clipStartSample
            if (relOutSample < 0L) continue
            val srcFrame = (relOutSample * ratio).toLong()
            if (srcFrame >= totalSrcFrames) break

            val bytePos = header.dataOffset + srcFrame * bytesPerSrcFrame
            raf.seek(bytePos)
            val b0 = raf.read()
            val b1 = raf.read()
            if (b0 < 0 || b1 < 0) break
            val pcm = ((b1 shl 8) or b0).toShort().toInt()
            mixBuffer[i] += pcm
        }
    }

    private fun parseWavHeader(file: File): ParsedWavHeader? {
        if (!file.exists() || file.length() < 44L) return null
        return RandomAccessFile(file, "r").use { raf ->
            val header = ByteArray(12)
            raf.readFully(header)
            if (String(header, 0, 4) != "RIFF" || String(header, 8, 4) != "WAVE") return null

            var sampleRate = 22050
            var channels = 1
            var bitsPerSample = 16
            var dataOffset = 44L
            var dataSize = max(0L, file.length() - 44L)

            val chunkHeader = ByteArray(8)
            while (raf.filePointer + 8 <= raf.length()) {
                raf.readFully(chunkHeader)
                val chunkId = String(chunkHeader, 0, 4)
                val chunkSize = ByteBuffer.wrap(chunkHeader, 4, 4)
                    .order(ByteOrder.LITTLE_ENDIAN)
                    .int.toLong() and 0xFFFFFFFFL

                if (chunkId == "fmt ") {
                    val fmtBytes = ByteArray(min(chunkSize, 40L).toInt())
                    raf.readFully(fmtBytes)
                    val bb = ByteBuffer.wrap(fmtBytes).order(ByteOrder.LITTLE_ENDIAN)
                    if (fmtBytes.size >= 16) {
                        bb.short // audioFormat
                        channels = bb.short.toInt().coerceAtLeast(1)
                        sampleRate = bb.int.coerceAtLeast(8000)
                        bb.int // byteRate
                        bb.short // blockAlign
                        bitsPerSample = bb.short.toInt()
                    }
                    if (chunkSize > fmtBytes.size) {
                        raf.seek(raf.filePointer + (chunkSize - fmtBytes.size))
                    }
                } else if (chunkId == "data") {
                    dataOffset = raf.filePointer
                    dataSize = min(chunkSize, raf.length() - dataOffset)
                    break
                } else {
                    raf.seek(raf.filePointer + chunkSize)
                }
            }

            ParsedWavHeader(
                sampleRate = sampleRate,
                channels = channels,
                bitsPerSample = bitsPerSample,
                dataOffset = dataOffset,
                dataSize = dataSize,
            )
        }
    }

    /**
     * Incrementally decodes the original video's audio track and resamples linearly to mono
     * at [targetSampleRate] so background music/SFX can be mixed without holding PCM in RAM.
     */
    private class BackgroundPcmStream(
        context: Context,
        uri: Uri,
        private val targetSampleRate: Int,
    ) : AutoCloseable {

        private val extractor = MediaExtractor()
        private var decoder: MediaCodec? = null
        private var srcSampleRate = 44100
        private var srcChannels = 1
        private var eosReached = false
        private var extractorEos = false
        private val decInfo = MediaCodec.BufferInfo()
        private var pendingMono = ShortArray(0)
        private var pendingIndex = 0

        init {
            extractor.setDataSource(context, uri, null)
            var audioIdx = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioIdx = i
                    format = fmt
                    break
                }
            }
            if (audioIdx >= 0 && format != null) {
                extractor.selectTrack(audioIdx)
                srcSampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                    format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                } else 44100
                srcChannels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                    format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                } else 1
                val mime = format.getString(MediaFormat.KEY_MIME)!!
                decoder = MediaCodec.createDecoderByType(mime).apply {
                    configure(format, null, null, 0)
                    start()
                }
            } else {
                eosReached = true
            }
        }

        fun readSamples(count: Int): ShortArray {
            val out = ShortArray(count)
            var filled = 0
            while (filled < count) {
                if (pendingIndex < pendingMono.size) {
                    val avail = min(count - filled, pendingMono.size - pendingIndex)
                    System.arraycopy(pendingMono, pendingIndex, out, filled, avail)
                    pendingIndex += avail
                    filled += avail
                } else if (eosReached || decoder == null) {
                    break
                } else {
                    pumpDecoder()
                }
            }
            return out
        }

        private fun pumpDecoder() {
            val codec = decoder ?: return
            for (attempt in 0 until 8) {
                if (!extractorEos) {
                    val inIdx = codec.dequeueInputBuffer(5_000L)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx)!!
                        val sz = extractor.readSampleData(buf, 0)
                        if (sz < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            extractorEos = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sz, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = codec.dequeueOutputBuffer(decInfo, 5_000L)
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val fmt = codec.outputFormat
                    if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        srcSampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    }
                    if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        srcChannels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                    }
                } else if (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && decInfo.size > 0) {
                        outBuf.position(decInfo.offset)
                        outBuf.limit(decInfo.offset + decInfo.size)
                        val shortCount = decInfo.size / 2
                        val frameCount = shortCount / srcChannels
                        val monoSrc = ShortArray(frameCount)
                        val le = outBuf.slice().order(ByteOrder.LITTLE_ENDIAN)
                        for (f in 0 until frameCount) {
                            var sum = 0
                            for (c in 0 until srcChannels) {
                                sum += le.short.toInt()
                            }
                            monoSrc[f] = (sum / srcChannels).toShort()
                        }
                        pendingMono = resampleNearest(monoSrc, srcSampleRate, targetSampleRate)
                        pendingIndex = 0
                    }
                    val isEos = (decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                    codec.releaseOutputBuffer(outIdx, false)
                    if (isEos) eosReached = true
                    if (pendingMono.isNotEmpty()) return
                }
            }
        }

        private fun resampleNearest(src: ShortArray, fromRate: Int, toRate: Int): ShortArray {
            if (src.isEmpty() || fromRate == toRate) return src
            val outLen = ((src.size.toLong() * toRate) / fromRate.coerceAtLeast(8000)).toInt().coerceAtLeast(1)
            val ratio = fromRate.toDouble() / toRate.toDouble()
            return ShortArray(outLen) { i ->
                val idx = (i * ratio).toInt().coerceIn(0, src.lastIndex)
                src[idx]
            }
        }

        override fun close() {
            runCatching {
                decoder?.stop()
                decoder?.release()
            }
            runCatching { extractor.release() }
        }
    }
}
