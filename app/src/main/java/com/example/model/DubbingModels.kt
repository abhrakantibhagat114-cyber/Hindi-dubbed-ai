package com.example.model

enum class ProcessingMode(val label: String, val subtitle: String) {
    ON_DEVICE_PLUS_GEMINI(
        label = "Built-in Free AI Studio",
        subtitle = "On-device audio/MP4 + Gemini AI translation + Hindi TTS (no GPU server needed)",
    ),
    SELF_HOSTED_GPU_SERVER(
        label = "Self-Hosted GPU Server",
        subtitle = "Connect your FastAPI backend (faster-whisper + IndicTrans2 + LatentSync lip-sync)",
    ),
}

enum class VoiceGender(val label: String) {
    AUTO("Auto-match"),
    MALE("Male"),
    FEMALE("Female"),
}

enum class PipelineStage(val stepNumber: Int, val title: String) {
    UPLOADING(1, "Uploading / preparing video"),
    EXTRACTING_AUDIO(2, "Extracting original audio"),
    DETECTING_LANGUAGE(3, "Detecting spoken language"),
    TRANSCRIBING(4, "Transcribing dialogue"),
    TRANSLATING(5, "Translating into Hindi"),
    GENERATING_VOICE(6, "Generating Hindi voice"),
    LIP_SYNC(7, "Synchronizing lip movements"),
    RENDERING_VIDEO(8, "Rendering final video"),
    DOWNLOAD_READY(9, "Download ready"),
}

enum class StageStatus {
    PENDING,
    IN_PROGRESS,
    COMPLETED,
    SKIPPED,
    FAILED,
}

data class StageProgress(
    val stage: PipelineStage,
    val status: StageStatus = StageStatus.PENDING,
    val progressPercent: Int = 0,
    val detail: String = "",
)

data class VideoMetadata(
    val uriString: String,
    val displayName: String,
    val fileSizeBytes: Long,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val frameRate: Float,
    val mimeType: String,
    val hasAudioTrack: Boolean,
    val formatLabel: String,
)

data class DialogueSegment(
    val id: String,
    val startMs: Long,
    val endMs: Long,
    val speakerId: String,
    val speakerGender: String,
    val emotion: String,
    val originalText: String,
    val hindiText: String,
)

data class SpeakerVoiceOption(
    val voiceName: String,
    val displayLabel: String,
    val genderHint: VoiceGender,
    val isNetworkConnectionRequired: Boolean,
)

data class SpeakerVoiceAssignment(
    val speakerId: String,
    val gender: VoiceGender = VoiceGender.AUTO,
    val selectedVoiceName: String? = null,
    val pitch: Float = 1.0f,
    val speed: Float = 1.0f,
)

data class AudioChunkSpec(
    val index: Int,
    val totalChunks: Int,
    val startMs: Long,
    val endMs: Long,
    val filePath: String,
)

data class DubbingOutputs(
    val finalVideoPath: String,
    val finalVideoBytes: Long,
    val hindiAudioPath: String,
    val hindiAudioBytes: Long,
    val srtContent: String,
    val srtPath: String,
    val srtBytes: Long,
    val detectedLanguage: String,
    val lipSyncApplied: Boolean,
    val lipSyncNotice: String,
    val savedVideoUri: String? = null,
    val savedAudioUri: String? = null,
    val savedSrtUri: String? = null,
)

data class AppPreferences(
    val processingMode: ProcessingMode = ProcessingMode.ON_DEVICE_PLUS_GEMINI,
    val backendUrl: String = "",
    val preserveBackgroundAudioPercent: Int = 15,
    val defaultVoiceGender: VoiceGender = VoiceGender.AUTO,
    val autoDeleteTempHours: Int = 24,
    val enableLipSyncOnServer: Boolean = true,
)

sealed interface PipelineState {
    data object Idle : PipelineState
    data class Running(
        val overallPercent: Int,
        val activeStage: PipelineStage,
        val statusMessage: String,
        val stages: List<StageProgress>,
        val currentChunk: Int = 0,
        val totalChunks: Int = 0,
    ) : PipelineState

    data class AwaitingReview(
        val detectedLanguage: String,
        val segments: List<DialogueSegment>,
        val stages: List<StageProgress>,
    ) : PipelineState

    data class Completed(
        val outputs: DubbingOutputs,
        val stages: List<StageProgress>,
    ) : PipelineState

    data class Failed(
        val failedStage: PipelineStage,
        val message: String,
        val stages: List<StageProgress>,
    ) : PipelineState
}
