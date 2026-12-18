package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.StudioDeepNavy
import com.example.ui.theme.StudioObsidian
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.DubbingViewModel
import kotlinx.coroutines.launch

enum class AppTab(val label: String, val tag: String) {
    STUDIO("Studio", "tab_studio"),
    SCRIPT("Script & SRT", "tab_script"),
    SERVER("GPU Server", "tab_server"),
}

@Composable
fun HindiDubApp(viewModel: DubbingViewModel) {
    var activeTab by rememberSaveable { mutableStateOf(AppTab.STUDIO) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val selectedVideo by viewModel.selectedVideo.collectAsStateWithLifecycle()
    val consentConfirmed by viewModel.consentConfirmed.collectAsStateWithLifecycle()
    val pauseForReview by viewModel.pauseForReview.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val pipelineState by viewModel.pipelineState.collectAsStateWithLifecycle()
    val segments by viewModel.segments.collectAsStateWithLifecycle()
    val detectedLanguage by viewModel.detectedLanguage.collectAsStateWithLifecycle()
    val availableVoices by viewModel.availableVoices.collectAsStateWithLifecycle()
    val speakerAssignments by viewModel.speakerAssignments.collectAsStateWithLifecycle()
    val downloadProgress by viewModel.downloadProgress.collectAsStateWithLifecycle()
    val serverHealth by viewModel.serverHealth.collectAsStateWithLifecycle()
    val userMessage by viewModel.userMessage.collectAsStateWithLifecycle()

    LaunchedEffect(userMessage) {
        val msg = userMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.clearUserMessage()
    }

    BackHandler(enabled = activeTab != AppTab.STUDIO) {
        activeTab = AppTab.STUDIO
    }

    val studioBackground = Brush.verticalGradient(
        listOf(
            StudioObsidian,
            StudioDeepNavy,
            Color(0xFF0A081A),
        ),
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(studioBackground),
    ) {
        val useRail = maxWidth >= 700.dp

        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = StudioDeepNavy.copy(alpha = 0.96f),
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { activeTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab, selected),
                                        contentDescription = tab.label,
                                    )
                                },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = CyanPulse,
                                    selectedTextColor = TextPrimary,
                                    indicatorColor = ElectricViolet.copy(alpha = 0.25f),
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary,
                                ),
                                modifier = Modifier.testTag(tab.tag),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = StudioDeepNavy.copy(alpha = 0.96f),
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = activeTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { activeTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab, selected),
                                        contentDescription = tab.label,
                                    )
                                },
                                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = CyanPulse,
                                    selectedTextColor = TextPrimary,
                                    indicatorColor = ElectricViolet.copy(alpha = 0.25f),
                                    unselectedIconColor = TextSecondary,
                                    unselectedTextColor = TextSecondary,
                                ),
                                modifier = Modifier.testTag(tab.tag),
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    when (activeTab) {
                        AppTab.STUDIO -> StudioScreen(
                            selectedVideo = selectedVideo,
                            consentConfirmed = consentConfirmed,
                            pauseForReview = pauseForReview,
                            preferences = preferences,
                            pipelineState = pipelineState,
                            detectedLanguage = detectedLanguage,
                            downloadProgress = downloadProgress,
                            playableOutputUri = viewModel.getPlayableOutputUri(),
                            onVideoPicked = viewModel::onVideoSelected,
                            onConsentChanged = viewModel::setConsentConfirmed,
                            onPauseForReviewChanged = viewModel::setPauseForReview,
                            onDefaultVoiceGenderChanged = viewModel::setDefaultVoiceGender,
                            onBackgroundMixChanged = viewModel::setBackgroundVolumePercent,
                            onStartProcessing = viewModel::startProcessing,
                            onCancelProcessing = viewModel::cancelProcessing,
                            onRetryProcessing = viewModel::retryFailedProcessing,
                            onOpenScriptTab = { activeTab = AppTab.SCRIPT },
                            onOpenServerTab = { activeTab = AppTab.SERVER },
                            onDownloadVideo = viewModel::downloadVideoToDevice,
                            onDownloadAudio = viewModel::downloadAudioToDevice,
                            onDownloadSrt = viewModel::downloadSrtToDevice,
                        )

                        AppTab.SCRIPT -> ScriptEditorScreen(
                            detectedLanguage = detectedLanguage,
                            segments = segments,
                            availableVoices = availableVoices,
                            speakerAssignments = speakerAssignments,
                            pipelineState = pipelineState,
                            onUpdateHindiText = viewModel::updateSegmentHindiText,
                            onUpdateSpeakerVoice = viewModel::updateSpeakerAssignment,
                            onRenderWithEdits = {
                                activeTab = AppTab.STUDIO
                                viewModel.continueRenderingFromEditedScript()
                            },
                        )

                        AppTab.SERVER -> ServerSetupScreen(
                            preferences = preferences,
                            serverHealth = serverHealth,
                            onModeSelected = viewModel::setProcessingMode,
                            onBackendUrlChanged = viewModel::setBackendUrl,
                            onTestConnection = viewModel::testServerConnection,
                            onEnableLipSyncChanged = viewModel::setEnableLipSyncOnServer,
                            onAutoDeleteHoursChanged = viewModel::setAutoDeleteHours,
                            onClearTempFiles = viewModel::clearAllTempFiles,
                            onNotify = { msg ->
                                scope.launch { snackbarHostState.showSnackbar(msg) }
                            },
                        )
                    }
                }
            }
        }
    }
}

private fun tabIcon(tab: AppTab, selected: Boolean) = when (tab) {
    AppTab.STUDIO -> if (selected) Icons.Filled.AutoAwesome else Icons.Outlined.AutoAwesome
    AppTab.SCRIPT -> if (selected) Icons.Filled.Subtitles else Icons.Outlined.Subtitles
    AppTab.SERVER -> if (selected) Icons.Filled.Dns else Icons.Outlined.Dns
}
