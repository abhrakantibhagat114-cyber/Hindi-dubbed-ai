package com.example.ai

import android.util.Log
import com.example.model.AudioChunkSpec
import com.example.model.DialogueSegment
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.io.File
import java.util.UUID

class GeminiDubbingService {

    companion object {
        private const val TAG = "GeminiDubbingService"
        private const val PRIMARY_TIMEOUT_MS = 40_000L
        private const val FALLBACK_TIMEOUT_MS = 45_000L
        private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
        private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
        private val TRANSIENT_PHRASES = listOf(
            "unavailable",
            "overloaded",
            "high demand",
            "resource exhausted",
            "resource_exhausted",
            "quota",
            "rate limit",
            "too many requests",
            "deadline exceeded",
        )
    }

    data class ChunkTranslationResult(
        val detectedLanguage: String,
        val segments: List<DialogueSegment>,
    )

    private val dubbingSchema = Schema.obj(
        properties = mapOf(
            "detectedLanguage" to Schema.string(
                description = "Primary language spoken in the audio (e.g. English, Japanese, Korean, Spanish, French, German, Mandarin, Hindi).",
            ),
            "segments" to Schema.array(
                description = "Ordered list of every spoken sentence or dialogue turn in this audio chunk without skipping any speech.",
                items = Schema.obj(
                    properties = mapOf(
                        "startSec" to Schema.double(description = "Start offset in seconds relative to the beginning of this audio chunk."),
                        "endSec" to Schema.double(description = "End offset in seconds relative to the beginning of this audio chunk."),
                        "speakerId" to Schema.string(description = "Consistent speaker label such as Speaker 1, Speaker 2."),
                        "speakerGender" to Schema.enumeration(
                            values = listOf("male", "female", "neutral"),
                            description = "Estimated vocal gender of the speaker.",
                        ),
                        "emotion" to Schema.enumeration(
                            values = listOf("neutral", "excited", "calm", "serious", "happy", "sad"),
                            description = "Emotional tone of the spoken line.",
                        ),
                        "originalText" to Schema.string(description = "Accurate verbatim transcription in the original spoken language."),
                        "hindiText" to Schema.string(description = "Natural, conversational Hindi translation in Devanagari script matching the original emotion and speaking duration."),
                    ),
                ),
            ),
        ),
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = dubbingSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
        )
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) ||
                TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary Gemini model timed out; failing over to flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary Gemini model transient failure; failing over to flash-lite", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun transcribeAndTranslateChunk(
        chunk: AudioChunkSpec,
        previousSegmentsContext: List<DialogueSegment>,
        detectedLanguageHint: String?,
        onStreamingStatus: (String) -> Unit,
    ): ChunkTranslationResult {
        val audioFile = File(chunk.filePath)
        if (!audioFile.exists() || audioFile.length() == 0L) {
            throw IllegalStateException("Audio chunk ${chunk.index + 1} is missing or empty.")
        }

        val audioBytes = audioFile.readBytes()
        if (audioBytes.size > 19 * 1024 * 1024) {
            throw IllegalStateException("Audio chunk ${chunk.index + 1} exceeds 19 MB limit.")
        }

        val contextBlock = if (previousSegmentsContext.isEmpty()) {
            "This is the first chunk of the video."
        } else {
            val recent = previousSegmentsContext.takeLast(2).joinToString("\n") {
                "- [${it.speakerId}]: \"${it.originalText}\" -> \"${it.hindiText}\""
            }
            "Previous dialogue context for speaker/tone continuity (do NOT repeat these lines):\n$recent"
        }

        val langHint = if (!detectedLanguageHint.isNullOrBlank()) {
            "Previously detected language: $detectedLanguageHint (verify against this chunk)."
        } else {
            "Automatically detect the spoken language (e.g. English, Japanese, Korean, Chinese, Spanish, French, German, Arabic, etc.)."
        }

        val promptText = """
            You are an expert film dubbing director and Hindi translator.
            Analyze the attached audio track carefully from start to finish.
            $langHint
            $contextBlock

            Requirements:
            1. Transcribe EVERY spoken sentence or dialogue turn in strict chronological order without skipping any speech.
            2. Provide accurate startSec and endSec timestamps relative to the start of this audio clip.
            3. Identify distinct speakers consistently (Speaker 1, Speaker 2, ...) along with speakerGender and emotion.
            4. Translate each line into natural, spoken, emotionally authentic Hindi (Devanagari script) suitable for voiceover dubbing—preserve meaning, emotion, and approximate syllable length so it syncs cleanly with video timing.
            5. If the audio is already Hindi, transcribe and polish natural Hindi dialogue cleanly.
            6. If the chunk contains only music or silence with no speech, return an empty segments array.
        """.trimIndent()

        val inputContent = content {
            inlineData(audioBytes, "audio/mp4")
            text(promptText)
        }

        onStreamingStatus("Analyzing chunk ${chunk.index + 1}/${chunk.totalChunks} with Gemini AI...")

        val jsonText = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(inputContent).collect { responseChunk ->
                val delta = responseChunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (jsonText.isBlank()) {
            throw IllegalStateException("AI returned an empty response for chunk ${chunk.index + 1}.")
        }

        return parseChunkResult(jsonText, chunk)
    }

    private fun parseChunkResult(
        jsonString: String,
        chunk: AudioChunkSpec,
    ): ChunkTranslationResult {
        val root = JSONObject(jsonString)
        val language = root.optString("detectedLanguage", "Unknown").ifBlank { "Unknown" }
        val segmentsArray = root.optJSONArray("segments")
        val chunkDurationMs = (chunk.endMs - chunk.startMs).coerceAtLeast(1000L)

        val result = mutableListOf<DialogueSegment>()
        if (segmentsArray != null) {
            for (i in 0 until segmentsArray.length()) {
                val obj = segmentsArray.optJSONObject(i) ?: continue
                val orig = obj.optString("originalText", "").trim()
                val hindi = obj.optString("hindiText", "").trim()
                if (orig.isEmpty() && hindi.isEmpty()) continue

                val relStartMs = (obj.optDouble("startSec", 0.0) * 1000.0).toLong()
                    .coerceIn(0L, chunkDurationMs)
                val relEndMs = (obj.optDouble("endSec", (relStartMs / 1000.0) + 1.5) * 1000.0).toLong()
                    .coerceIn(relStartMs + 350L, chunkDurationMs + 500L)

                result += DialogueSegment(
                    id = UUID.randomUUID().toString(),
                    startMs = chunk.startMs + relStartMs,
                    endMs = chunk.startMs + relEndMs,
                    speakerId = obj.optString("speakerId", "Speaker 1").ifBlank { "Speaker 1" },
                    speakerGender = obj.optString("speakerGender", "neutral").lowercase(),
                    emotion = obj.optString("emotion", "neutral").lowercase(),
                    originalText = orig.ifEmpty { hindi },
                    hindiText = hindi.ifEmpty { orig },
                )
            }
        }

        return ChunkTranslationResult(
            detectedLanguage = language,
            segments = result.sortedBy { it.startMs },
        )
    }
}
