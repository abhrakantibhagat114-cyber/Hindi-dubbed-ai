package com.example.media

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import com.example.model.DialogueSegment
import com.example.model.SpeakerVoiceAssignment
import com.example.model.SpeakerVoiceOption
import com.example.model.VoiceGender
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Generates real Hindi speech WAV files per dialogue segment using Android's TextToSpeech engine
 * (hi-IN), supporting multiple installed voices, male/female matching, and emotion/duration pacing.
 */
class HindiTtsSynthesizer(private val context: Context) {

    private var tts: TextToSpeech? = null

    suspend fun initialize(): List<SpeakerVoiceOption> = withContext(Dispatchers.Main) {
        if (tts == null) {
            tts = suspendCancellableCoroutine { cont ->
                var instance: TextToSpeech? = null
                instance = TextToSpeech(context.applicationContext) { status ->
                    if (!cont.isActive) return@TextToSpeech
                    if (status == TextToSpeech.SUCCESS) {
                        val engine = instance!!
                        val hiLocale = Locale.forLanguageTag("hi-IN")
                        val langResult = engine.setLanguage(hiLocale)
                        if (langResult == TextToSpeech.LANG_MISSING_DATA ||
                            langResult == TextToSpeech.LANG_NOT_SUPPORTED
                        ) {
                            cont.resumeWithException(
                                IllegalStateException(
                                    "Hindi (hi-IN) TTS voice data is not installed on this device. " +
                                        "Enable Google Text-to-Speech Hindi voice in Android Settings.",
                                ),
                            )
                        } else {
                            cont.resume(engine)
                        }
                    } else {
                        cont.resumeWithException(
                            IllegalStateException("Android TextToSpeech engine failed to initialize (code $status)."),
                        )
                    }
                }
                cont.invokeOnCancellation {
                    runCatching { instance?.shutdown() }
                }
            }
        }
        listAvailableHindiVoices()
    }

    fun listAvailableHindiVoices(): List<SpeakerVoiceOption> {
        val engine = tts ?: return emptyList()
        val hiVoices = engine.voices
            ?.filter { it.locale.language.equals("hi", ignoreCase = true) }
            .orEmpty()
            .sortedBy { it.name }

        return hiVoices.mapIndexed { idx, voice ->
            val genderHint = inferVoiceGender(voice)
            val tag = when (genderHint) {
                VoiceGender.MALE -> "Male"
                VoiceGender.FEMALE -> "Female"
                VoiceGender.AUTO -> "Neutral"
            }
            val networkTag = if (voice.isNetworkConnectionRequired) "HD Online" else "On-device"
            SpeakerVoiceOption(
                voiceName = voice.name,
                displayLabel = "Hindi Voice ${idx + 1} ($tag • $networkTag)",
                genderHint = genderHint,
                isNetworkConnectionRequired = voice.isNetworkConnectionRequired,
            )
        }
    }

    suspend fun synthesizeSegments(
        segments: List<DialogueSegment>,
        assignments: Map<String, SpeakerVoiceAssignment>,
        defaultGender: VoiceGender,
        workDir: File,
        onProgress: (Int, String) -> Unit,
    ): List<AudioTimelineMixer.TimedWavClip> = withContext(Dispatchers.IO) {
        if (!workDir.exists()) workDir.mkdirs()
        initialize()
        val engine = tts ?: throw IllegalStateException("TTS engine unavailable.")
        val availableVoices = engine.voices
            ?.filter { it.locale.language.equals("hi", ignoreCase = true) }
            .orEmpty()

        val clips = mutableListOf<AudioTimelineMixer.TimedWavClip>()
        val total = segments.size.coerceAtLeast(1)

        segments.forEachIndexed { idx, seg ->
            ensureActive()
            val text = seg.hindiText.trim()
            if (text.isEmpty()) return@forEachIndexed

            val assignment = assignments[seg.speakerId]
            val targetGender = when {
                assignment != null && assignment.gender != VoiceGender.AUTO -> assignment.gender
                seg.speakerGender == "male" -> VoiceGender.MALE
                seg.speakerGender == "female" -> VoiceGender.FEMALE
                else -> defaultGender
            }

            val chosenVoice = pickVoice(availableVoices, assignment?.selectedVoiceName, targetGender)
            val (basePitch, baseRate) = emotionToProsody(seg.emotion, targetGender, chosenVoice)
            val finalPitch = (basePitch * (assignment?.pitch ?: 1.0f)).coerceIn(0.65f, 1.45f)

            // Adjust speech rate gently so Hindi speech fits within its video slot
            val slotSeconds = ((seg.endMs - seg.startMs).coerceAtLeast(900L)) / 1000f
            val wordCount = text.split(Regex("\\s+")).size.coerceAtLeast(1)
            val estimatedNaturalSeconds = wordCount / 2.6f
            val pacingFactor = if (estimatedNaturalSeconds > slotSeconds * 1.15f) {
                (estimatedNaturalSeconds / slotSeconds).coerceIn(1.0f, 1.32f)
            } else {
                1.0f
            }
            val finalRate = (baseRate * (assignment?.speed ?: 1.0f) * pacingFactor).coerceIn(0.75f, 1.45f)

            val wavFile = File(workDir, "tts_$idx.wav")
            synthesizeOne(
                engine = engine,
                text = text,
                voice = chosenVoice,
                pitch = finalPitch,
                rate = finalRate,
                outFile = wavFile,
                utteranceId = "utt_${seg.id}_$idx",
            )

            if (wavFile.exists() && wavFile.length() > 44L) {
                clips += AudioTimelineMixer.TimedWavClip(
                    startMs = seg.startMs,
                    endMs = seg.endMs,
                    wavFile = wavFile,
                )
            }

            val pct = (((idx + 1).toDouble() / total) * 100.0).toInt().coerceIn(0, 100)
            onProgress(pct, "Synthesizing Hindi voice ${idx + 1}/$total (${seg.speakerId})")
        }

        clips
    }

    private suspend fun synthesizeOne(
        engine: TextToSpeech,
        text: String,
        voice: Voice?,
        pitch: Float,
        rate: Float,
        outFile: File,
        utteranceId: String,
    ) = suspendCancellableCoroutine<Unit> { cont ->
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onDone(id: String?) {
                if (id == utteranceId && cont.isActive) cont.resume(Unit)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) {
                if (id == utteranceId && cont.isActive) {
                    cont.resumeWithException(IllegalStateException("TTS synthesis failed for utterance $id"))
                }
            }

            override fun onError(id: String?, errorCode: Int) {
                if (id == utteranceId && cont.isActive) {
                    cont.resumeWithException(IllegalStateException("TTS synthesis error $errorCode"))
                }
            }
        })

        if (voice != null) {
            runCatching { engine.voice = voice }
        }
        engine.setPitch(pitch)
        engine.setSpeechRate(rate)

        val params = Bundle()
        val res = engine.synthesizeToFile(text, params, outFile, utteranceId)
        if (res != TextToSpeech.SUCCESS && cont.isActive) {
            cont.resumeWithException(IllegalStateException("TTS synthesizeToFile rejected request (code $res)."))
        }
    }

    private fun pickVoice(
        voices: List<Voice>,
        explicitName: String?,
        gender: VoiceGender,
    ): Voice? {
        if (voices.isEmpty()) return null
        if (!explicitName.isNullOrBlank()) {
            voices.firstOrNull { it.name == explicitName }?.let { return it }
        }
        val offlinePreferred = voices.sortedBy { it.isNetworkConnectionRequired }
        return when (gender) {
            VoiceGender.MALE -> offlinePreferred.firstOrNull { inferVoiceGender(it) == VoiceGender.MALE }
                ?: offlinePreferred.firstOrNull()
            VoiceGender.FEMALE -> offlinePreferred.firstOrNull { inferVoiceGender(it) == VoiceGender.FEMALE }
                ?: offlinePreferred.firstOrNull()
            VoiceGender.AUTO -> offlinePreferred.firstOrNull()
        }
    }

    private fun inferVoiceGender(voice: Voice): VoiceGender {
        val lower = voice.name.lowercase()
        val features = voice.features?.joinToString(",").orEmpty().lowercase()
        return when {
            "male" in features && "female" !in features -> VoiceGender.MALE
            "female" in features -> VoiceGender.FEMALE
            // Common Google Hindi TTS voice identifiers
            "hid" in lower || "hie" in lower || "hia" in lower -> VoiceGender.FEMALE
            "hib" in lower || "hic" in lower -> VoiceGender.MALE
            else -> VoiceGender.AUTO
        }
    }

    private fun emotionToProsody(
        emotion: String,
        targetGender: VoiceGender,
        chosenVoice: Voice?,
    ): Pair<Float, Float> {
        val voiceGender = chosenVoice?.let { inferVoiceGender(it) } ?: VoiceGender.AUTO
        val genderPitchShift = when {
            targetGender == VoiceGender.MALE && voiceGender != VoiceGender.MALE -> 0.84f
            targetGender == VoiceGender.FEMALE && voiceGender != VoiceGender.FEMALE -> 1.12f
            else -> 1.0f
        }

        val (emotionPitch, emotionRate) = when (emotion) {
            "excited", "happy" -> 1.06f to 1.06f
            "serious" -> 0.94f to 0.96f
            "sad" -> 0.92f to 0.90f
            "calm" -> 0.98f to 0.95f
            else -> 1.0f to 1.0f
        }
        return (genderPitchShift * emotionPitch) to emotionRate
    }

    fun release() {
        runCatching { tts?.shutdown() }
        tts = null
    }
}
