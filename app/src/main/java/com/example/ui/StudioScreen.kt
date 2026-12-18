package com.example.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AppPreferences
import com.example.model.PipelineStage
import com.example.model.PipelineState
import com.example.model.ProcessingMode
import com.example.model.StageProgress
import com.example.model.StageStatus
import com.example.model.VideoMetadata
import com.example.model.VoiceGender
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.DeepRoyalBlue
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioDeepNavy
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VividPurple
import com.example.util.SrtFormatter

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudioScreen(
    selectedVideo: VideoMetadata?,
    consentConfirmed: Boolean,
    pauseForReview: Boolean,
    preferences: AppPreferences,
    pipelineState: PipelineState,
    detectedLanguage: String,
    downloadProgress: Map<String, Int>,
    playableOutputUri: Uri?,
    onVideoPicked: (Uri) -> Unit,
    onConsentChanged: (Boolean) -> Unit,
    onPauseForReviewChanged: (Boolean) -> Unit,
    onDefaultVoiceGenderChanged: (VoiceGender) -> Unit,
    onBackgroundMixChanged: (Int) -> Unit,
    onStartProcessing: () -> Unit,
    onCancelProcessing: () -> Unit,
    onRetryProcessing: () -> Unit,
    onOpenScriptTab: () -> Unit,
    onOpenServerTab: () -> Unit,
    onDownloadVideo: () -> Unit,
    onDownloadAudio: () -> Unit,
    onDownloadSrt: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        uri?.let(onVideoPicked)
    }

    val documentPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        uri?.let(onVideoPicked)
    }

    val primaryGradient = Brush.horizontalGradient(listOf(ElectricViolet, ElectricBlue))

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 1. Hero Header Card
        item {
            Box(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(StudioCard)
                    .border(1.dp, StudioOutline, RoundedCornerShape(24.dp)),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.studio_hero_banner_1797576072361),
                    contentDescription = "HindiDub AI soundwave studio backdrop",
                    contentScale = ContentScale.Crop,
                    alpha = 0.42f,
                    modifier = Modifier
                        .matchParentSize(),
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color(0xBB070611),
                                    Color(0xE60D0B1E),
                                ),
                            ),
                        ),
                )

                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.app_icon_hindidub_1797576070537),
                            contentDescription = "HindiDub AI logo",
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .border(1.dp, ElectricViolet.copy(alpha = 0.6f), RoundedCornerShape(14.dp)),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "HindiDub AI",
                                style = MaterialTheme.typography.headlineMedium,
                                color = TextPrimary,
                            )
                            Text(
                                text = "100% Free • No Watermark • Up to 2 Hours",
                                style = MaterialTheme.typography.labelMedium,
                                color = CyanPulse,
                            )
                        }
                    }

                    Text(
                        text = "Upload any video in English, Japanese, Korean, Spanish & more. Automatically transcribe, translate into natural Hindi, generate expressive voices, and export Android-ready MP4.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        BadgePill("MP4 • MOV • MKV • WEBM")
                        BadgePill("Max 2 hrs")
                        BadgePill(
                            if (preferences.processingMode == ProcessingMode.SELF_HOSTED_GPU_SERVER) {
                                "Mode: GPU Lip-Sync Server"
                            } else {
                                "Mode: Built-in Free AI"
                            },
                        )
                    }
                }
            }
        }

        // 2. Upload Section
        item {
            Column(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(StudioCard)
                    .border(1.dp, StudioOutline, RoundedCornerShape(22.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Step 1 • Select Mobile Video",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(primaryGradient)
                        .testTag("upload_video_button")
                        .clickable {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly),
                            )
                        }
                        .padding(vertical = 16.dp, horizontal = 18.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.UploadFile,
                            contentDescription = "Upload video",
                            tint = Color.White,
                            modifier = Modifier.size(24.dp),
                        )
                        Text(
                            text = if (selectedVideo == null) {
                                stringResource(R.string.upload_video_cta)
                            } else {
                                "Choose Another Video"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        documentPickerLauncher.launch(
                            arrayOf("video/mp4", "video/quicktime", "video/x-matroska", "video/webm", "video/*"),
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("browse_files_button"),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Browse MKV / MOV / WEBM from Files")
                }

                if (selectedVideo != null) {
                    Spacer(Modifier.height(2.dp))
                    VideoPlayerBox(
                        videoUri = Uri.parse(selectedVideo.uriString),
                        label = "ORIGINAL • ${selectedVideo.formatLabel}",
                        testTagPrefix = "original_preview",
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MetadataChip("File", selectedVideo.displayName)
                        MetadataChip("Duration", SrtFormatter.formatClockDuration(selectedVideo.durationMs))
                        MetadataChip("Size", SrtFormatter.formatFileSize(selectedVideo.fileSizeBytes))
                        if (selectedVideo.width > 0 && selectedVideo.height > 0) {
                            MetadataChip("Resolution", "${selectedVideo.width}x${selectedVideo.height}")
                        }
                        MetadataChip("FPS", "${selectedVideo.frameRate.toInt()}")
                        if (detectedLanguage.isNotBlank()) {
                            MetadataChip("Spoken", detectedLanguage)
                        }
                    }
                }
            }
        }

        // 3. Voice, Mixing & Consent Controls
        item {
            Column(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(StudioCard)
                    .border(1.dp, StudioOutline, RoundedCornerShape(22.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Step 2 • Voice & Studio Settings",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )

                Text(
                    text = "Default Hindi Voice Style",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    VoiceGender.entries.forEach { gender ->
                        val selected = preferences.defaultVoiceGender == gender
                        FilterChip(
                            selected = selected,
                            onClick = { onDefaultVoiceGenderChanged(gender) },
                            label = { Text(gender.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = ElectricViolet.copy(alpha = 0.25f),
                                selectedLabelColor = TextPrimary,
                            ),
                            modifier = Modifier.height(48.dp),
                        )
                    }
                }

                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Preserve Background Music & SFX",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                        Text(
                            text = "${preferences.preserveBackgroundAudioPercent}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = CyanPulse,
                        )
                    }
                    Slider(
                        value = preferences.preserveBackgroundAudioPercent.toFloat(),
                        onValueChange = { onBackgroundMixChanged(it.toInt()) },
                        valueRange = 0f..40f,
                        colors = SliderDefaults.colors(
                            thumbColor = CyanPulse,
                            activeTrackColor = ElectricBlue,
                            inactiveTrackColor = StudioOutline,
                        ),
                    )
                }

                if (preferences.processingMode == ProcessingMode.ON_DEVICE_PLUS_GEMINI) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(StudioCardElevated)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Pause to edit Hindi script before voice synthesis",
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextPrimary,
                            )
                            Text(
                                text = "Review & refine translated lines & SRT first",
                                style = MaterialTheme.typography.labelSmall,
                                color = TextMuted,
                            )
                        }
                        Switch(
                            checked = pauseForReview,
                            onCheckedChange = onPauseForReviewChanged,
                            colors = SwitchDefaults.colors(checkedTrackColor = ElectricViolet),
                        )
                    }
                }

                // Lip-sync honesty disclosure
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            if (preferences.processingMode == ProcessingMode.SELF_HOSTED_GPU_SERVER) {
                                ElectricBlue.copy(alpha = 0.14f)
                            } else {
                                StudioDeepNavy
                            },
                        )
                        .border(1.dp, StudioOutline, RoundedCornerShape(14.dp))
                        .clickable { onOpenServerTab() }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = CyanPulse,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (preferences.processingMode == ProcessingMode.SELF_HOSTED_GPU_SERVER) {
                                "LatentSync Lip-Sync Active (Self-Hosted GPU)"
                            } else {
                                "Want Neural LatentSync Lip-Sync?"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary,
                        )
                        Text(
                            text = if (preferences.processingMode == ProcessingMode.SELF_HOSTED_GPU_SERVER) {
                                "Connected URL: ${preferences.backendUrl.ifBlank { "Not configured" }}"
                            } else {
                                "Built-in mode performs real AI translation, Hindi voice dubbing & MP4 export on your phone. Tap to connect a free self-hosted LatentSync GPU server."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary,
                        )
                    }
                }

                // Rights & Consent Checkbox
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(StudioDeepNavy)
                        .border(
                            1.dp,
                            if (consentConfirmed) StatusSuccess.copy(alpha = 0.6f) else StudioOutline,
                            RoundedCornerShape(14.dp),
                        )
                        .clickable { onConsentChanged(!consentConfirmed) }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = consentConfirmed,
                        onCheckedChange = onConsentChanged,
                        colors = CheckboxDefaults.colors(checkedColor = StatusSuccess),
                        modifier = Modifier.testTag("consent_checkbox"),
                    )
                    Text(
                        text = stringResource(R.string.consent_label),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary,
                    )
                }

                val isRunning = pipelineState is PipelineState.Running
                Button(
                    onClick = onStartProcessing,
                    enabled = selectedVideo != null && consentConfirmed && !isRunning,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ElectricViolet,
                        disabledContainerColor = StudioOutline,
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("start_dubbing_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = Color.White,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isRunning) "Processing Video..." else stringResource(R.string.start_dubbing_cta),
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        // 4. Live 9-Stage Processing Dashboard
        if (pipelineState !is PipelineState.Idle) {
            item {
                LiveProcessingDashboard(
                    pipelineState = pipelineState,
                    onCancel = onCancelProcessing,
                    onRetry = onRetryProcessing,
                    onOpenScriptTab = onOpenScriptTab,
                    modifier = Modifier.widthIn(max = 680.dp),
                )
            }
        }

        // 5. Download & Preview Section
        if (pipelineState is PipelineState.Completed) {
            item {
                DownloadOutputsCard(
                    outputs = pipelineState.outputs,
                    playableOutputUri = playableOutputUri,
                    downloadProgress = downloadProgress,
                    onDownloadVideo = onDownloadVideo,
                    onDownloadAudio = onDownloadAudio,
                    onDownloadSrt = onDownloadSrt,
                    onOpenInGalleryPlayer = {
                        playableOutputUri?.let { uri ->
                            val intent = Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(uri, "video/mp4")
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            runCatching { context.startActivity(Intent.createChooser(intent, "Play Hindi Video")) }
                        }
                    },
                    modifier = Modifier.widthIn(max = 680.dp),
                )
            }
        }
    }
}

@Composable
private fun LiveProcessingDashboard(
    pipelineState: PipelineState,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onOpenScriptTab: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val stages: List<StageProgress>
    val overallPercent: Int
    val statusText: String

    when (pipelineState) {
        is PipelineState.Running -> {
            stages = pipelineState.stages
            overallPercent = pipelineState.overallPercent
            statusText = pipelineState.statusMessage
        }
        is PipelineState.AwaitingReview -> {
            stages = pipelineState.stages
            overallPercent = 56
            statusText = "Script ready in Script & SRT tab (${pipelineState.detectedLanguage}). Edit or continue."
        }
        is PipelineState.Completed -> {
            stages = pipelineState.stages
            overallPercent = 100
            statusText = "Hindi dubbing complete!"
        }
        is PipelineState.Failed -> {
            stages = pipelineState.stages
            overallPercent = stages.count { it.status == StageStatus.COMPLETED } * 100 / 9
            statusText = pipelineState.message
        }
        PipelineState.Idle -> return
    }

    val animatedOverall by animateFloatAsState(
        targetValue = overallPercent / 100f,
        label = "overall_progress",
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(StudioCard)
            .border(1.dp, StudioOutline, RoundedCornerShape(22.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Live Processing Dashboard",
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
            )
            Text(
                text = "$overallPercent%",
                style = MaterialTheme.typography.titleMedium,
                color = CyanPulse,
                fontWeight = FontWeight.Bold,
            )
        }

        LinearProgressIndicator(
            progress = { animatedOverall },
            color = ElectricViolet,
            trackColor = StudioOutline,
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(999.dp)),
        )

        Text(
            text = statusText,
            style = MaterialTheme.typography.bodyMedium,
            color = if (pipelineState is PipelineState.Failed) StatusError else TextSecondary,
        )

        if (pipelineState is PipelineState.Running && pipelineState.totalChunks > 1) {
            Text(
                text = "Long-video chunk ${pipelineState.currentChunk}/${pipelineState.totalChunks} (timestamps synchronized)",
                style = MaterialTheme.typography.labelMedium,
                color = CyanPulse,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            stages.forEach { sp ->
                StageRow(sp)
            }
        }

        AnimatedVisibility(visible = pipelineState is PipelineState.Running) {
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("cancel_job_button"),
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(Icons.Rounded.Cancel, contentDescription = null, tint = StatusError)
                Spacer(Modifier.width(8.dp))
                Text("Cancel Processing", color = StatusError)
            }
        }

        if (pipelineState is PipelineState.AwaitingReview) {
            Button(
                onClick = onOpenScriptTab,
                colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("review_script_cta"),
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(Icons.Rounded.EditNote, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Review & Edit Hindi Script")
            }
        }

        if (pipelineState is PipelineState.Failed) {
            Button(
                onClick = onRetry,
                colors = ButtonDefaults.buttonColors(containerColor = ElectricViolet),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("retry_job_button"),
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Retry Failed Job")
            }
        }
    }
}

@Composable
private fun StageRow(item: StageProgress) {
    val icon = when (item.status) {
        StageStatus.COMPLETED -> Icons.Rounded.CheckCircle
        StageStatus.IN_PROGRESS -> Icons.Rounded.HourglassTop
        StageStatus.SKIPPED -> Icons.Rounded.SkipNext
        StageStatus.FAILED -> Icons.Rounded.ErrorOutline
        StageStatus.PENDING -> Icons.Rounded.HourglassTop
    }
    val tint = when (item.status) {
        StageStatus.COMPLETED -> StatusSuccess
        StageStatus.IN_PROGRESS -> CyanPulse
        StageStatus.SKIPPED -> StatusWarning
        StageStatus.FAILED -> StatusError
        StageStatus.PENDING -> TextMuted
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(StudioDeepNavy)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (item.status == StageStatus.IN_PROGRESS) {
            CircularProgressIndicator(
                strokeWidth = 2.5.dp,
                color = CyanPulse,
                modifier = Modifier.size(18.dp),
            )
        } else {
            Icon(
                imageVector = icon,
                contentDescription = item.status.name,
                tint = tint,
                modifier = Modifier.size(18.dp),
            )
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = "${item.stage.stepNumber}. ${item.stage.title}",
                style = MaterialTheme.typography.bodyMedium,
                color = if (item.status == StageStatus.PENDING) TextMuted else TextPrimary,
                fontWeight = if (item.status == StageStatus.IN_PROGRESS) FontWeight.SemiBold else FontWeight.Normal,
            )
            if (item.detail.isNotBlank()) {
                Text(
                    text = item.detail,
                    style = MaterialTheme.typography.labelSmall,
                    color = tint,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (item.status == StageStatus.IN_PROGRESS || item.status == StageStatus.COMPLETED) {
            Text(
                text = "${item.progressPercent}%",
                style = MaterialTheme.typography.labelMedium,
                color = tint,
            )
        }
    }
}

@Composable
private fun DownloadOutputsCard(
    outputs: com.example.model.DubbingOutputs,
    playableOutputUri: Uri?,
    downloadProgress: Map<String, Int>,
    onDownloadVideo: () -> Unit,
    onDownloadAudio: () -> Unit,
    onDownloadSrt: () -> Unit,
    onOpenInGalleryPlayer: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(StudioCard)
            .border(1.dp, StatusSuccess.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.VerifiedUser,
                contentDescription = null,
                tint = StatusSuccess,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Hindi Video Ready",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                )
                Text(
                    text = "Source Language: ${outputs.detectedLanguage}",
                    style = MaterialTheme.typography.labelMedium,
                    color = CyanPulse,
                )
            }
        }

        Text(
            text = outputs.lipSyncNotice,
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
        )

        if (playableOutputUri != null) {
            VideoPlayerBox(
                videoUri = playableOutputUri,
                label = if (outputs.lipSyncApplied) "FINAL HINDI • LIP-SYNCED" else "FINAL HINDI DUB • MP4",
                testTagPrefix = "final_preview",
            )
        }

        val videoPct = downloadProgress["video"]
        Button(
            onClick = onDownloadVideo,
            colors = ButtonDefaults.buttonColors(containerColor = DeepRoyalBlue),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("download_video_button"),
        ) {
            Icon(Icons.Rounded.VideoFile, contentDescription = null, tint = Color.White)
            Spacer(Modifier.width(8.dp))
            Text(
                text = when {
                    outputs.savedVideoUri != null -> "SAVED TO DOWNLOADS (${SrtFormatter.formatFileSize(outputs.finalVideoBytes)})"
                    videoPct != null -> "SAVING MP4... $videoPct%"
                    else -> "${stringResource(R.string.download_video_cta)} (${SrtFormatter.formatFileSize(outputs.finalVideoBytes)})"
                },
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
            )
        }

        if (playableOutputUri != null) {
            OutlinedButton(
                onClick = onOpenInGalleryPlayer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("open_player_button"),
            ) {
                Icon(Icons.Rounded.PlayCircle, contentDescription = null, tint = CyanPulse)
                Spacer(Modifier.width(8.dp))
                Text("Play in Mobile Video Player / Gallery")
            }
        }

        if (outputs.hindiAudioPath.isNotBlank()) {
            val audioPct = downloadProgress["audio"]
            OutlinedButton(
                onClick = onDownloadAudio,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("download_audio_button"),
            ) {
                Icon(Icons.Rounded.AudioFile, contentDescription = null, tint = ElectricViolet)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = when {
                        outputs.savedAudioUri != null -> "HINDI AUDIO SAVED (${SrtFormatter.formatFileSize(outputs.hindiAudioBytes)})"
                        audioPct != null -> "SAVING AUDIO... $audioPct%"
                        else -> "${stringResource(R.string.download_audio_cta)} (${SrtFormatter.formatFileSize(outputs.hindiAudioBytes)})"
                    },
                )
            }
        }

        if (outputs.srtPath.isNotBlank()) {
            val srtPct = downloadProgress["srt"]
            OutlinedButton(
                onClick = onDownloadSrt,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("download_srt_button"),
            ) {
                Icon(Icons.Rounded.Subtitles, contentDescription = null, tint = CyanPulse)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = when {
                        outputs.savedSrtUri != null -> "SRT SUBTITLES SAVED (${SrtFormatter.formatFileSize(outputs.srtBytes)})"
                        srtPct != null -> "SAVING SRT... $srtPct%"
                        else -> "${stringResource(R.string.download_subtitles_cta)} (${SrtFormatter.formatFileSize(outputs.srtBytes)})"
                    },
                )
            }
        }
    }
}

@Composable
private fun BadgePill(text: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(ElectricViolet.copy(alpha = 0.16f))
            .border(1.dp, ElectricViolet.copy(alpha = 0.4f), RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = TextPrimary,
        )
    }
}

@Composable
private fun MetadataChip(label: String, value: String) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(StudioDeepNavy)
            .border(1.dp, StudioOutline, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(text = "$label:", style = MaterialTheme.typography.labelSmall, color = TextMuted)
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            color = TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
