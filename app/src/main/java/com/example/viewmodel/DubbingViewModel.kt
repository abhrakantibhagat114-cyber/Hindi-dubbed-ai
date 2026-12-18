package com.example.viewmodel

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.GeminiDubbingService
import com.example.data.SettingsRepository
import com.example.media.AudioChunkExtractor
import com.example.media.AudioTimelineMixer
import com.example.media.HindiTtsSynthesizer
import com.example.media.MediaDownloadSaver
import com.example.media.VideoDubMuxer
import com.example.media.VideoInspector
import com.example.model.AppPreferences
import com.example.model.AudioChunkSpec
import com.example.model.DialogueSegment
import com.example.model.DubbingOutputs
import com.example.model.PipelineStage
import com.example.model.PipelineState
import com.example.model.ProcessingMode
import com.example.model.SpeakerVoiceAssignment
import com.example.model.SpeakerVoiceOption
import com.example.model.StageProgress
import com.example.model.StageStatus
import com.example.model.VideoMetadata
import com.example.model.VoiceGender
import com.example.network.SelfHostedBackendClient
import com.example.network.ServerHealthResponse
import com.example.util.SrtFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface ServerHealthUiState {
    data object Idle : ServerHealthUiState
    data object Checking : ServerHealthUiState
    data class Connected(val health: ServerHealthResponse) : ServerHealthUiState
    data class Error(val message: String) : ServerHealthUiState
}

class DubbingViewModel(application: Application) : AndroidViewModel(application) {

    companion object {
        private const val TAG = "DubbingViewModel"
    }

    private val appContext = application.applicationContext
    private val settingsRepository = SettingsRepository(appContext)
    private val geminiService = GeminiDubbingService()
    private val ttsSynthesizer = HindiTtsSynthesizer(appContext)
    private val backendClient = SelfHostedBackendClient()

    val preferences: StateFlow<AppPreferences> = settingsRepository.preferences.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = AppPreferences(),
    )

    private val _selectedVideo = MutableStateFlow<VideoMetadata?>(null)
    val selectedVideo: StateFlow<VideoMetadata?> = _selectedVideo.asStateFlow()

    private val _consentConfirmed = MutableStateFlow(false)
    val consentConfirmed: StateFlow<Boolean> = _consentConfirmed.asStateFlow()

    private val _pauseForReview = MutableStateFlow(false)
    val pauseForReview: StateFlow<Boolean> = _pauseForReview.asStateFlow()

    private val _pipelineState = MutableStateFlow<PipelineState>(PipelineState.Idle)
    val pipelineState: StateFlow<PipelineState> = _pipelineState.asStateFlow()

    private val _segments = MutableStateFlow<List<DialogueSegment>>(emptyList())
    val segments: StateFlow<List<DialogueSegment>> = _segments.asStateFlow()

    private val _detectedLanguage = MutableStateFlow("")
    val detectedLanguage: StateFlow<String> = _detectedLanguage.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<SpeakerVoiceOption>>(emptyList())
    val availableVoices: StateFlow<List<SpeakerVoiceOption>> = _availableVoices.asStateFlow()

    private val _speakerAssignments = MutableStateFlow<Map<String, SpeakerVoiceAssignment>>(emptyMap())
    val speakerAssignments: StateFlow<Map<String, SpeakerVoiceAssignment>> = _speakerAssignments.asStateFlow()

    private val _downloadProgress = MutableStateFlow<Map<String, Int>>(emptyMap())
    val downloadProgress: StateFlow<Map<String, Int>> = _downloadProgress.asStateFlow()

    private val _serverHealth = MutableStateFlow<ServerHealthUiState>(ServerHealthUiState.Idle)
    val serverHealth: StateFlow<ServerHealthUiState> = _serverHealth.asStateFlow()

    private val _userMessage = MutableStateFlow<String?>(null)
    val userMessage: StateFlow<String?> = _userMessage.asStateFlow()

    private var activeJob: Job? = null
    private var activeJobDir: File? = null
    private var activeRemoteJobId: String? = null
    private var activeRemoteBaseUrl: String? = null
    private var cachedAudioChunks: List<AudioChunkSpec> = emptyList()

    init {
        viewModelScope.launch {
            val prefs = settingsRepository.preferences.first()
            withContext(Dispatchers.IO) {
                MediaDownloadSaver.cleanupExpiredTempFiles(appContext, prefs.autoDeleteTempHours)
            }
            runCatching {
                _availableVoices.value = ttsSynthesizer.initialize()
            }.onFailure { err ->
                Log.w(TAG, "Initial Hindi TTS discovery warning: ${err.message}")
            }
        }
    }

    fun clearUserMessage() {
        _userMessage.value = null
    }

    fun setConsentConfirmed(confirmed: Boolean) {
        _consentConfirmed.value = confirmed
    }

    fun setPauseForReview(pause: Boolean) {
        _pauseForReview.value = pause
    }

    fun setProcessingMode(mode: ProcessingMode) {
        viewModelScope.launch { settingsRepository.setProcessingMode(mode) }
    }

    fun setBackendUrl(url: String) {
        viewModelScope.launch { settingsRepository.setBackendUrl(url) }
    }

    fun setBackgroundVolumePercent(percent: Int) {
        viewModelScope.launch { settingsRepository.setPreserveBackgroundPercent(percent) }
    }

    fun setDefaultVoiceGender(gender: VoiceGender) {
        viewModelScope.launch { settingsRepository.setDefaultVoiceGender(gender) }
    }

    fun setAutoDeleteHours(hours: Int) {
        viewModelScope.launch { settingsRepository.setAutoDeleteHours(hours) }
    }

    fun setEnableLipSyncOnServer(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setEnableLipSync(enabled) }
    }

    fun testServerConnection(url: String) {
        viewModelScope.launch {
            settingsRepository.setBackendUrl(url)
            val trimmed = url.trim().trimEnd('/')
            if (trimmed.isBlank()) {
                _serverHealth.value = ServerHealthUiState.Error("Enter your FastAPI server URL first.")
                return@launch
            }
            _serverHealth.value = ServerHealthUiState.Checking
            try {
                val resp = backendClient.checkHealth(trimmed)
                _serverHealth.value = ServerHealthUiState.Connected(resp)
            } catch (e: Exception) {
                Log.e(TAG, "Server health check failed", e)
                _serverHealth.value = ServerHealthUiState.Error(
                    e.localizedMessage ?: "Unable to connect to server.",
                )
            }
        }
    }

    fun onVideoSelected(uri: Uri) {
        activeJob?.cancel()
        viewModelScope.launch {
            try {
                val meta = VideoInspector.inspect(appContext, uri)
                if (meta.durationMs > VideoInspector.MAX_DURATION_MS) {
                    _userMessage.value = "Video exceeds the 2-hour maximum supported duration."
                    return@launch
                }
                if (!meta.hasAudioTrack) {
                    _userMessage.value = "This video has no audio track to translate."
                    return@launch
                }
                _selectedVideo.value = meta
                _segments.value = emptyList()
                _detectedLanguage.value = ""
                _speakerAssignments.value = emptyMap()
                _pipelineState.value = PipelineState.Idle
                _downloadProgress.value = emptyMap()
            } catch (e: Exception) {
                Log.e(TAG, "Video inspection failed", e)
                _userMessage.value = e.localizedMessage ?: "Could not inspect selected video."
            }
        }
    }

    fun updateSegmentHindiText(segmentId: String, newHindi: String) {
        _segments.value = _segments.value.map { seg ->
            if (seg.id == segmentId) seg.copy(hindiText = newHindi) else seg
        }
    }

    fun updateSpeakerAssignment(
        speakerId: String,
        gender: VoiceGender,
        voiceName: String?,
    ) {
        val current = _speakerAssignments.value[speakerId] ?: SpeakerVoiceAssignment(speakerId)
        _speakerAssignments.value = _speakerAssignments.value + (
            speakerId to current.copy(gender = gender, selectedVoiceName = voiceName)
            )
    }

    fun startProcessing() {
        val video = _selectedVideo.value
        if (video == null) {
            _userMessage.value = "Please upload a video first."
            return
        }
        if (!_consentConfirmed.value) {
            _userMessage.value = "Please confirm you have rights/consent for faces and voices in this video."
            return
        }

        val prefs = preferences.value
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            if (prefs.processingMode == ProcessingMode.SELF_HOSTED_GPU_SERVER) {
                if (prefs.backendUrl.isBlank()) {
                    _userMessage.value = "Set your FastAPI GPU Server URL in the GPU Server tab first."
                    return@launch
                }
                runSelfHostedPipeline(video, prefs)
            } else {
                runBuiltInGeminiPipeline(video, prefs)
            }
        }
    }

    fun continueRenderingFromEditedScript() {
        val video = _selectedVideo.value ?: return
        val currentSegments = _segments.value
        if (currentSegments.isEmpty()) {
            _userMessage.value = "No dialogue segments available to render."
            return
        }
        val prefs = preferences.value
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            val jobDir = activeJobDir ?: createJobDir()
            activeJobDir = jobDir
            val stages = initialStages().map { stage ->
                if (stage.stage.stepNumber <= 5) {
                    stage.copy(status = StageStatus.COMPLETED, progressPercent = 100, detail = "Ready")
                } else {
                    stage
                }
            }.toMutableList()
            renderVoiceAndVideoStages(
                video = video,
                prefs = prefs,
                segments = currentSegments,
                detectedLang = _detectedLanguage.value.ifBlank { "Auto" },
                jobDir = jobDir,
                stages = stages,
            )
        }
    }

    fun cancelProcessing() {
        val job = activeJob
        activeJob = null
        job?.cancel()
        val remoteId = activeRemoteJobId
        val remoteUrl = activeRemoteBaseUrl
        if (remoteId != null && remoteUrl != null) {
            viewModelScope.launch {
                backendClient.cancelJob(remoteUrl, remoteId)
            }
        }
        activeRemoteJobId = null
        _pipelineState.value = PipelineState.Idle
        _userMessage.value = "Processing cancelled."
    }

    fun retryFailedProcessing() {
        startProcessing()
    }

    fun clearAllTempFiles() {
        viewModelScope.launch(Dispatchers.IO) {
            File(appContext.cacheDir, "hindidub_jobs").deleteRecursively()
            _userMessage.value = "Temporary processing files cleared."
        }
    }

    private fun initialStages(): List<StageProgress> =
        PipelineStage.entries.map { StageProgress(stage = it) }

    private fun createJobDir(): File {
        val root = File(appContext.cacheDir, "hindidub_jobs")
        val dir = File(root, "job_${System.currentTimeMillis()}")
        dir.mkdirs()
        return dir
    }

    private fun updateStage(
        stages: MutableList<StageProgress>,
        stage: PipelineStage,
        status: StageStatus,
        percent: Int,
        detail: String,
    ) {
        val idx = stages.indexOfFirst { it.stage == stage }
        if (idx >= 0) {
            stages[idx] = StageProgress(stage, status, percent.coerceIn(0, 100), detail)
        }
    }

    private fun computeOverallPercent(stages: List<StageProgress>): Int {
        val sum = stages.sumOf {
            when (it.status) {
                StageStatus.COMPLETED, StageStatus.SKIPPED -> 100
                StageStatus.IN_PROGRESS -> it.progressPercent
                else -> 0
            }
        }
        return (sum / stages.size.coerceAtLeast(1)).coerceIn(0, 100)
    }

    private fun emitRunning(
        stages: MutableList<StageProgress>,
        activeStage: PipelineStage,
        message: String,
        currentChunk: Int = 0,
        totalChunks: Int = 0,
    ) {
        _pipelineState.value = PipelineState.Running(
            overallPercent = computeOverallPercent(stages),
            activeStage = activeStage,
            statusMessage = message,
            stages = stages.toList(),
            currentChunk = currentChunk,
            totalChunks = totalChunks,
        )
    }

    private suspend fun runBuiltInGeminiPipeline(
        video: VideoMetadata,
        prefs: AppPreferences,
    ) {
        val stages = initialStages().toMutableList()
        var currentStage = PipelineStage.UPLOADING
        val jobDir = createJobDir()
        activeJobDir = jobDir

        try {
            // Stage 1: Prepare & validate local video stream
            currentStage = PipelineStage.UPLOADING
            updateStage(stages, currentStage, StageStatus.IN_PROGRESS, 35, "Inspecting ${video.displayName}...")
            emitRunning(stages, currentStage, "Preparing video stream (${video.formatLabel})")
            val videoUri = Uri.parse(video.uriString)
            updateStage(stages, currentStage, StageStatus.COMPLETED, 100, "${SrtFormatter.formatFileSize(video.fileSizeBytes)} ready")

            // Stage 2: Extract audio into <= 4 min chunks
            currentStage = PipelineStage.EXTRACTING_AUDIO
            updateStage(stages, currentStage, StageStatus.IN_PROGRESS, 0, "Extracting original audio...")
            emitRunning(stages, currentStage, "Extracting original audio track")
            val chunksDir = File(jobDir, "chunks")
            val chunks = AudioChunkExtractor.extractChunks(
                context = appContext,
                videoUri = videoUri,
                durationMs = video.durationMs,
                workDir = chunksDir,
            ) { pct, detail ->
                updateStage(stages, PipelineStage.EXTRACTING_AUDIO, StageStatus.IN_PROGRESS, pct, detail)
                emitRunning(stages, PipelineStage.EXTRACTING_AUDIO, detail)
            }
            cachedAudioChunks = chunks
            updateStage(stages, currentStage, StageStatus.COMPLETED, 100, "${chunks.size} chunk(s) extracted")

            // Stages 3, 4, 5: Language detection, transcription & Hindi translation via Firebase AI Logic
            currentStage = PipelineStage.DETECTING_LANGUAGE
            updateStage(stages, PipelineStage.DETECTING_LANGUAGE, StageStatus.IN_PROGRESS, 15, "Identifying spoken language...")
            updateStage(stages, PipelineStage.TRANSCRIBING, StageStatus.IN_PROGRESS, 0, "Queued for transcription")
            updateStage(stages, PipelineStage.TRANSLATING, StageStatus.IN_PROGRESS, 0, "Queued for Hindi translation")
            emitRunning(stages, PipelineStage.DETECTING_LANGUAGE, "Detecting language & analyzing speech", 1, chunks.size)

            val allSegments = mutableListOf<DialogueSegment>()
            var detectedLang = ""

            for ((idx, chunk) in chunks.withIndex()) {
                val chunkNum = idx + 1
                val chunkPct = ((idx.toDouble() / chunks.size.coerceAtLeast(1)) * 100.0).toInt()
                updateStage(
                    stages,
                    PipelineStage.TRANSCRIBING,
                    StageStatus.IN_PROGRESS,
                    chunkPct,
                    "Transcribing chunk $chunkNum/${chunks.size}",
                )
                updateStage(
                    stages,
                    PipelineStage.TRANSLATING,
                    StageStatus.IN_PROGRESS,
                    chunkPct,
                    "Translating chunk $chunkNum/${chunks.size} to Hindi",
                )
                emitRunning(
                    stages,
                    if (idx == 0) PipelineStage.DETECTING_LANGUAGE else PipelineStage.TRANSLATING,
                    "Processing dialogue chunk $chunkNum of ${chunks.size}...",
                    chunkNum,
                    chunks.size,
                )

                val chunkRes = geminiService.transcribeAndTranslateChunk(
                    chunk = chunk,
                    previousSegmentsContext = allSegments,
                    detectedLanguageHint = detectedLang.ifBlank { null },
                ) { statusText ->
                    emitRunning(stages, PipelineStage.TRANSCRIBING, statusText, chunkNum, chunks.size)
                }

                if (detectedLang.isBlank() && chunkRes.detectedLanguage.isNotBlank()) {
                    detectedLang = chunkRes.detectedLanguage
                    _detectedLanguage.value = detectedLang
                    updateStage(
                        stages,
                        PipelineStage.DETECTING_LANGUAGE,
                        StageStatus.COMPLETED,
                        100,
                        "Detected: $detectedLang",
                    )
                }

                allSegments += chunkRes.segments
                _segments.value = allSegments.sortedBy { it.startMs }
                ensureSpeakerAssignments(allSegments, prefs.defaultVoiceGender)
            }

            if (detectedLang.isBlank()) {
                detectedLang = "Auto-detected"
                _detectedLanguage.value = detectedLang
                updateStage(stages, PipelineStage.DETECTING_LANGUAGE, StageStatus.COMPLETED, 100, detectedLang)
            }

            val finalSegments = allSegments.sortedBy { it.startMs }
            if (finalSegments.isEmpty()) {
                throw IllegalStateException("No spoken dialogue was detected in this video's audio track.")
            }
            _segments.value = finalSegments

            updateStage(
                stages,
                PipelineStage.TRANSCRIBING,
                StageStatus.COMPLETED,
                100,
                "${finalSegments.size} dialogue lines transcribed",
            )
            updateStage(
                stages,
                PipelineStage.TRANSLATING,
                StageStatus.COMPLETED,
                100,
                "Translated ${finalSegments.size} lines into natural Hindi",
            )

            if (_pauseForReview.value) {
                _pipelineState.value = PipelineState.AwaitingReview(
                    detectedLanguage = detectedLang,
                    segments = finalSegments,
                    stages = stages.toList(),
                )
                return
            }

            renderVoiceAndVideoStages(
                video = video,
                prefs = prefs,
                segments = finalSegments,
                detectedLang = detectedLang,
                jobDir = jobDir,
                stages = stages,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Pipeline failed at $currentStage", e)
            updateStage(stages, currentStage, StageStatus.FAILED, 0, e.localizedMessage ?: "Failed")
            _pipelineState.value = PipelineState.Failed(
                failedStage = currentStage,
                message = e.localizedMessage ?: "Processing failed. Please retry.",
                stages = stages.toList(),
            )
        }
    }

    private suspend fun renderVoiceAndVideoStages(
        video: VideoMetadata,
        prefs: AppPreferences,
        segments: List<DialogueSegment>,
        detectedLang: String,
        jobDir: File,
        stages: MutableList<StageProgress>,
    ) {
        var currentStage = PipelineStage.GENERATING_VOICE
        try {
            // Stage 6: Synthesize Hindi speech + mix synchronized AAC track
            currentStage = PipelineStage.GENERATING_VOICE
            updateStage(stages, currentStage, StageStatus.IN_PROGRESS, 5, "Initializing Hindi voice engine...")
            emitRunning(stages, currentStage, "Generating natural Hindi voices...")

            val ttsDir = File(jobDir, "tts")
            val clips = ttsSynthesizer.synthesizeSegments(
                segments = segments,
                assignments = _speakerAssignments.value,
                defaultGender = prefs.defaultVoiceGender,
                workDir = ttsDir,
            ) { pct, detail ->
                val scaled = (pct * 0.65).toInt()
                updateStage(stages, PipelineStage.GENERATING_VOICE, StageStatus.IN_PROGRESS, scaled, detail)
                emitRunning(stages, PipelineStage.GENERATING_VOICE, detail)
            }

            val hindiAudioFile = File(jobDir, "hindi_dub_audio.m4a")
            AudioTimelineMixer.mixToAac(
                context = appContext,
                originalVideoUri = Uri.parse(video.uriString),
                totalDurationMs = video.durationMs,
                clips = clips,
                backgroundVolumePercent = prefs.preserveBackgroundAudioPercent,
                outputM4aFile = hindiAudioFile,
            ) { pct, detail ->
                val scaled = 65 + (pct * 0.35).toInt()
                updateStage(stages, PipelineStage.GENERATING_VOICE, StageStatus.IN_PROGRESS, scaled, detail)
                emitRunning(stages, PipelineStage.GENERATING_VOICE, detail)
            }
            updateStage(stages, currentStage, StageStatus.COMPLETED, 100, "Hindi speech synthesized")

            // Stage 7: Lip-sync disclosure in on-device mode
            currentStage = PipelineStage.LIP_SYNC
            updateStage(
                stages,
                PipelineStage.LIP_SYNC,
                StageStatus.SKIPPED,
                100,
                "Skipped on-device (connect Self-Hosted GPU Server for LatentSync lip-sync)",
            )

            // Stage 8: Render final MP4 video
            currentStage = PipelineStage.RENDERING_VIDEO
            updateStage(stages, currentStage, StageStatus.IN_PROGRESS, 0, "Muxing original video with Hindi audio...")
            emitRunning(stages, currentStage, "Rendering final MP4 video...")
            val finalMp4 = File(jobDir, "HindiDub_${timestampTag()}.mp4")
            VideoDubMuxer.muxVideoWithHindiAudio(
                context = appContext,
                originalVideoUri = Uri.parse(video.uriString),
                hindiAudioM4a = hindiAudioFile,
                totalDurationMs = video.durationMs,
                outputMp4 = finalMp4,
            ) { pct, detail ->
                updateStage(stages, PipelineStage.RENDERING_VIDEO, StageStatus.IN_PROGRESS, pct, detail)
                emitRunning(stages, PipelineStage.RENDERING_VIDEO, detail)
            }
            updateStage(stages, currentStage, StageStatus.COMPLETED, 100, "MP4 rendered (H.264/AAC)")

            // Stage 9: Write SRT & prepare download
            currentStage = PipelineStage.DOWNLOAD_READY
            val srtText = SrtFormatter.toSrt(segments)
            val srtFile = File(jobDir, "HindiDub_${timestampTag()}.srt").apply {
                writeText(srtText, Charsets.UTF_8)
            }
            updateStage(stages, currentStage, StageStatus.COMPLETED, 100, "Ready to save to Android Downloads")

            val outputs = DubbingOutputs(
                finalVideoPath = finalMp4.absolutePath,
                finalVideoBytes = finalMp4.length(),
                hindiAudioPath = hindiAudioFile.absolutePath,
                hindiAudioBytes = hindiAudioFile.length(),
                srtContent = srtText,
                srtPath = srtFile.absolutePath,
                srtBytes = srtFile.length(),
                detectedLanguage = detectedLang,
                lipSyncApplied = false,
                lipSyncNotice = "Rendered via Built-in On-Device + Gemini AI Pipeline. Connect a self-hosted GPU server (LatentSync) in the GPU Server tab for neural lip-sync.",
            )
            _pipelineState.value = PipelineState.Completed(outputs, stages.toList())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Render stage failed at $currentStage", e)
            updateStage(stages, currentStage, StageStatus.FAILED, 0, e.localizedMessage ?: "Failed")
            _pipelineState.value = PipelineState.Failed(
                failedStage = currentStage,
                message = e.localizedMessage ?: "Rendering failed. Please retry.",
                stages = stages.toList(),
            )
        }
    }

    private suspend fun runSelfHostedPipeline(
        video: VideoMetadata,
        prefs: AppPreferences,
    ) {
        val stages = initialStages().toMutableList()
        var currentStage = PipelineStage.UPLOADING
        val jobDir = createJobDir()
        activeJobDir = jobDir
        val baseUrl = prefs.backendUrl.trim().trimEnd('/')
        activeRemoteBaseUrl = baseUrl

        try {
            // Stage 1: Chunked resumable upload
            updateStage(stages, PipelineStage.UPLOADING, StageStatus.IN_PROGRESS, 0, "Connecting to GPU server...")
            emitRunning(stages, PipelineStage.UPLOADING, "Uploading video in 4 MB resumable chunks...")

            val uploadId = backendClient.uploadVideoResumable(
                context = appContext,
                baseUrl = baseUrl,
                uri = Uri.parse(video.uriString),
                metadata = video,
            ) { pct, detail ->
                updateStage(stages, PipelineStage.UPLOADING, StageStatus.IN_PROGRESS, pct, detail)
                emitRunning(stages, PipelineStage.UPLOADING, detail)
            }
            updateStage(stages, PipelineStage.UPLOADING, StageStatus.COMPLETED, 100, "Uploaded to GPU server")

            // Start backend pipeline
            val started = backendClient.startJob(
                baseUrl = baseUrl,
                uploadId = uploadId,
                enableLipSync = prefs.enableLipSyncOnServer,
                backgroundVolumePercent = prefs.preserveBackgroundAudioPercent,
            )
            activeRemoteJobId = started.jobId

            var latest = started
            while (true) {
                if (latest.status == "completed") break
                if (latest.status == "failed") {
                    throw IllegalStateException(latest.error ?: "GPU server job failed.")
                }
                if (latest.status == "cancelled") {
                    throw CancellationException("Remote job cancelled.")
                }

                val mappedStage = PipelineStage.entries.firstOrNull { it.stepNumber == latest.stageNumber }
                    ?: PipelineStage.EXTRACTING_AUDIO
                currentStage = mappedStage

                PipelineStage.entries.forEach { st ->
                    when {
                        st.stepNumber < mappedStage.stepNumber ->
                            updateStage(stages, st, StageStatus.COMPLETED, 100, "Completed")
                        st == mappedStage ->
                            updateStage(stages, st, StageStatus.IN_PROGRESS, latest.stageProgressPercent, latest.message)
                        else ->
                            updateStage(stages, st, StageStatus.PENDING, 0, "")
                    }
                }
                if (latest.detectedLanguage.isNotBlank()) {
                    _detectedLanguage.value = latest.detectedLanguage
                }
                val queueSuffix = if (latest.queuePosition > 0) " (Queue #${latest.queuePosition})" else ""
                emitRunning(
                    stages = stages,
                    activeStage = mappedStage,
                    message = "${latest.message.ifBlank { mappedStage.title }}$queueSuffix",
                    currentChunk = latest.currentChunk,
                    totalChunks = latest.totalChunks,
                )

                delay(1500L)
                latest = backendClient.pollJob(baseUrl, started.jobId)
            }

            // Mark stages 1..8 complete and download artifacts for mobile playback & export
            PipelineStage.entries.filter { it != PipelineStage.DOWNLOAD_READY }.forEach { st ->
                updateStage(stages, st, StageStatus.COMPLETED, 100, "Completed")
            }
            currentStage = PipelineStage.DOWNLOAD_READY
            updateStage(stages, currentStage, StageStatus.IN_PROGRESS, 10, "Fetching dubbed video from GPU server...")
            emitRunning(stages, currentStage, "Downloading final lip-synced MP4...")

            val videoOut = File(jobDir, "HindiDub_LipSync_${timestampTag()}.mp4")
            val audioOut = File(jobDir, "HindiDub_Audio_${timestampTag()}.mp3")
            val srtOut = File(jobDir, "HindiDub_Subtitles_${timestampTag()}.srt")

            val videoPath = latest.videoDownloadPath ?: "/api/jobs/${started.jobId}/artifact/video"
            backendClient.downloadArtifact(baseUrl, videoPath, videoOut) { pct ->
                updateStage(stages, currentStage, StageStatus.IN_PROGRESS, pct, "Downloading MP4 ($pct%)")
                emitRunning(stages, currentStage, "Downloading dubbed MP4 ($pct%)")
            }

            latest.audioDownloadPath?.let { p ->
                runCatching { backendClient.downloadArtifact(baseUrl, p, audioOut) }
            }
            latest.srtDownloadPath?.let { p ->
                runCatching { backendClient.downloadArtifact(baseUrl, p, srtOut) }
            }

            val srtContent = if (srtOut.exists()) srtOut.readText(Charsets.UTF_8) else ""
            updateStage(stages, currentStage, StageStatus.COMPLETED, 100, "Ready to save to Downloads")

            val outputs = DubbingOutputs(
                finalVideoPath = videoOut.absolutePath,
                finalVideoBytes = videoOut.length(),
                hindiAudioPath = if (audioOut.exists()) audioOut.absolutePath else "",
                hindiAudioBytes = if (audioOut.exists()) audioOut.length() else 0L,
                srtContent = srtContent,
                srtPath = if (srtOut.exists()) srtOut.absolutePath else "",
                srtBytes = if (srtOut.exists()) srtOut.length() else 0L,
                detectedLanguage = latest.detectedLanguage.ifBlank { "Auto-detected" },
                lipSyncApplied = prefs.enableLipSyncOnServer,
                lipSyncNotice = if (prefs.enableLipSyncOnServer) {
                    "Neural LatentSync lip synchronization applied on your GPU server."
                } else {
                    "Dubbed on your self-hosted server (lip-sync toggle was disabled)."
                },
            )
            _pipelineState.value = PipelineState.Completed(outputs, stages.toList())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Self-hosted pipeline failed", e)
            updateStage(stages, currentStage, StageStatus.FAILED, 0, e.localizedMessage ?: "Server error")
            _pipelineState.value = PipelineState.Failed(
                failedStage = currentStage,
                message = e.localizedMessage ?: "Self-hosted server processing failed.",
                stages = stages.toList(),
            )
        } finally {
            activeRemoteJobId = null
        }
    }

    fun downloadVideoToDevice() {
        val completed = _pipelineState.value as? PipelineState.Completed ?: return
        val source = File(completed.outputs.finalVideoPath)
        viewModelScope.launch {
            try {
                val uri = MediaDownloadSaver.saveToDownloads(
                    context = appContext,
                    sourceFile = source,
                    displayName = source.name,
                    mimeType = "video/mp4",
                ) { pct ->
                    _downloadProgress.value = _downloadProgress.value + ("video" to pct)
                }
                _pipelineState.value = completed.copy(
                    outputs = completed.outputs.copy(savedVideoUri = uri.toString()),
                )
                _userMessage.value = "Saved ${source.name} to Downloads/HindiDubAI"
            } catch (e: Exception) {
                Log.e(TAG, "Failed saving MP4", e)
                _userMessage.value = e.localizedMessage ?: "Could not save video to Downloads."
            }
        }
    }

    fun downloadAudioToDevice() {
        val completed = _pipelineState.value as? PipelineState.Completed ?: return
        val path = completed.outputs.hindiAudioPath
        if (path.isBlank()) {
            _userMessage.value = "Separate audio track was not provided for this job."
            return
        }
        val source = File(path)
        val mime = if (source.extension.equals("mp3", true)) "audio/mpeg" else "audio/mp4"
        viewModelScope.launch {
            try {
                val uri = MediaDownloadSaver.saveToDownloads(
                    context = appContext,
                    sourceFile = source,
                    displayName = "HindiDub_Audio_${timestampTag()}.${source.extension}",
                    mimeType = mime,
                ) { pct ->
                    _downloadProgress.value = _downloadProgress.value + ("audio" to pct)
                }
                _pipelineState.value = completed.copy(
                    outputs = completed.outputs.copy(savedAudioUri = uri.toString()),
                )
                _userMessage.value = "Saved Hindi audio to Downloads/HindiDubAI"
            } catch (e: Exception) {
                Log.e(TAG, "Failed saving audio", e)
                _userMessage.value = e.localizedMessage ?: "Could not save audio to Downloads."
            }
        }
    }

    fun downloadSrtToDevice() {
        val completed = _pipelineState.value as? PipelineState.Completed ?: return
        val path = completed.outputs.srtPath
        if (path.isBlank()) {
            _userMessage.value = "SRT subtitles were not generated for this job."
            return
        }
        val source = File(path)
        viewModelScope.launch {
            try {
                val uri = MediaDownloadSaver.saveToDownloads(
                    context = appContext,
                    sourceFile = source,
                    displayName = source.name,
                    mimeType = "application/x-subrip",
                ) { pct ->
                    _downloadProgress.value = _downloadProgress.value + ("srt" to pct)
                }
                _pipelineState.value = completed.copy(
                    outputs = completed.outputs.copy(savedSrtUri = uri.toString()),
                )
                _userMessage.value = "Saved Hindi subtitles (.srt) to Downloads/HindiDubAI"
            } catch (e: Exception) {
                Log.e(TAG, "Failed saving SRT", e)
                _userMessage.value = e.localizedMessage ?: "Could not save SRT to Downloads."
            }
        }
    }

    fun getPlayableOutputUri(): Uri? {
        val completed = _pipelineState.value as? PipelineState.Completed ?: return null
        val saved = completed.outputs.savedVideoUri
        if (!saved.isNullOrBlank()) return Uri.parse(saved)
        val file = File(completed.outputs.finalVideoPath)
        return if (file.exists()) MediaDownloadSaver.uriForFile(appContext, file) else null
    }

    private fun ensureSpeakerAssignments(
        segs: List<DialogueSegment>,
        defaultGender: VoiceGender,
    ) {
        val updated = _speakerAssignments.value.toMutableMap()
        segs.map { it.speakerId }.distinct().forEach { speakerId ->
            if (!updated.containsKey(speakerId)) {
                val inferred = when (segs.firstOrNull { it.speakerId == speakerId }?.speakerGender) {
                    "male" -> VoiceGender.MALE
                    "female" -> VoiceGender.FEMALE
                    else -> defaultGender
                }
                updated[speakerId] = SpeakerVoiceAssignment(speakerId = speakerId, gender = inferred)
            }
        }
        _speakerAssignments.value = updated
    }

    private fun timestampTag(): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

    override fun onCleared() {
        super.onCleared()
        ttsSynthesizer.release()
    }
}
