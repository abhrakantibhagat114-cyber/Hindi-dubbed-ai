package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.AppPreferences
import com.example.model.ProcessingMode
import com.example.network.SelfHostedServerBlueprint
import com.example.ui.theme.CyanPulse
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
import com.example.viewmodel.ServerHealthUiState

@Composable
fun ServerSetupScreen(
    preferences: AppPreferences,
    serverHealth: ServerHealthUiState,
    onModeSelected: (ProcessingMode) -> Unit,
    onBackendUrlChanged: (String) -> Unit,
    onTestConnection: (String) -> Unit,
    onEnableLipSyncChanged: (Boolean) -> Unit,
    onAutoDeleteHoursChanged: (Int) -> Unit,
    onClearTempFiles: () -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val clipboard = LocalClipboardManager.current
    var urlDraft by remember(preferences.backendUrl) { mutableStateOf(preferences.backendUrl) }
    var showServerCode by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 1. Processing Mode Switcher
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
                    text = "AI Processing Engine",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                )
                Text(
                    text = "HindiDub AI is 100% free forever — zero subscriptions, watermarks, or per-minute fees. Choose how your video is processed:",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )

                ProcessingMode.entries.forEach { mode ->
                    val selected = preferences.processingMode == mode
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selected) ElectricViolet.copy(alpha = 0.14f) else StudioDeepNavy)
                            .border(
                                1.dp,
                                if (selected) ElectricViolet else StudioOutline,
                                RoundedCornerShape(16.dp),
                            )
                            .clickable { onModeSelected(mode) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = { onModeSelected(mode) },
                            colors = RadioButtonDefaults.colors(selectedColor = ElectricViolet),
                        )
                        Icon(
                            imageVector = if (mode == ProcessingMode.ON_DEVICE_PLUS_GEMINI) {
                                Icons.Rounded.Smartphone
                            } else {
                                Icons.Rounded.Dns
                            },
                            contentDescription = null,
                            tint = if (selected) CyanPulse else TextSecondary,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                            )
                            Text(
                                text = mode.subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextSecondary,
                            )
                        }
                    }
                }
            }
        }

        // 2. Self-Hosted GPU Server Connection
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.Memory, contentDescription = null, tint = CyanPulse)
                    Text(
                        text = "Self-Hosted LatentSync GPU Server",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                }

                Text(
                    text = "Neural lip-sync (LatentSync) requires a CUDA GPU. We never fake lip-sync or pretend unlimited cloud GPUs are free—host the open-source FastAPI backend on your own PC, Colab, or Kaggle GPU and connect it here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )

                OutlinedTextField(
                    value = urlDraft,
                    onValueChange = {
                        urlDraft = it
                        onBackendUrlChanged(it)
                    },
                    label = { Text("FastAPI Server URL") },
                    placeholder = { Text("http://192.168.1.50:8000 or https://...") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricBlue,
                        unfocusedBorderColor = StudioOutline,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("server_url_input"),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(StudioDeepNavy)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Enable LatentSync Lip-Sync",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextPrimary,
                        )
                        Text(
                            text = "Synchronizes speaker mouth movements across full video",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                        )
                    }
                    Switch(
                        checked = preferences.enableLipSyncOnServer,
                        onCheckedChange = onEnableLipSyncChanged,
                        colors = SwitchDefaults.colors(checkedTrackColor = ElectricBlue),
                    )
                }

                Button(
                    onClick = { onTestConnection(urlDraft) },
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("test_server_button"),
                ) {
                    if (serverHealth is ServerHealthUiState.Checking) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Checking Server...", color = Color.White)
                    } else {
                        Text("Test Server Connection", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }

                when (serverHealth) {
                    is ServerHealthUiState.Connected -> {
                        val h = serverHealth.health
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(StatusSuccess.copy(alpha = 0.14f))
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = StatusSuccess)
                            Column {
                                Text(
                                    text = "Connected • ${h.gpuName}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = StatusSuccess,
                                )
                                Text(
                                    text = "GPU: ${if (h.gpuAvailable) "Ready" else "CPU only"} • Queue: ${h.queueLength}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextPrimary,
                                )
                            }
                        }
                    }

                    is ServerHealthUiState.Error -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(StatusError.copy(alpha = 0.14f))
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = StatusError)
                            Text(
                                text = serverHealth.message,
                                style = MaterialTheme.typography.bodyMedium,
                                color = StatusError,
                            )
                        }
                    }

                    else -> Unit
                }
            }
        }

        // 3. Open-Source FastAPI + LatentSync Blueprint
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
                    text = "Free Open-Source Backend Setup",
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                )
                Text(
                    text = SelfHostedServerBlueprint.setupInstructions,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    OutlinedButton(
                        onClick = { showServerCode = !showServerCode },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(if (showServerCode) "Hide server.py" else "View server.py")
                    }
                    OutlinedButton(
                        onClick = {
                            clipboard.setText(
                                AnnotatedString(
                                    "# requirements.txt\n${SelfHostedServerBlueprint.requirementsTxt}\n\n# server.py\n${SelfHostedServerBlueprint.serverPySnippet}",
                                ),
                            )
                            onNotify("Copied FastAPI + LatentSync backend code")
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("copy_backend_code_button"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Copy Code")
                    }
                }

                if (showServerCode) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(StudioCardElevated)
                            .border(1.dp, StudioOutline, RoundedCornerShape(14.dp))
                            .padding(12.dp),
                    ) {
                        Text(
                            text = SelfHostedServerBlueprint.serverPySnippet,
                            style = MaterialTheme.typography.labelSmall,
                            color = CyanPulse,
                        )
                    }
                }
            }
        }

        // 4. Privacy & Temp Retention
        item {
            Column(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(StudioCard)
                    .border(1.dp, StudioOutline, RoundedCornerShape(22.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Rounded.Lock, contentDescription = null, tint = StatusWarning)
                    Text(
                        text = "Privacy & Temporary File Retention",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                }

                Text(
                    text = "Videos are kept private on your phone (or your own server). Auto-delete temporary chunk caches after ${preferences.autoDeleteTempHours} hours.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )

                Slider(
                    value = preferences.autoDeleteTempHours.toFloat(),
                    onValueChange = { onAutoDeleteHoursChanged(it.toInt()) },
                    valueRange = 1f..72f,
                    colors = SliderDefaults.colors(
                        thumbColor = ElectricViolet,
                        activeTrackColor = ElectricViolet,
                        inactiveTrackColor = StudioOutline,
                    ),
                )

                OutlinedButton(
                    onClick = onClearTempFiles,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("clear_temp_files_button"),
                ) {
                    Icon(Icons.Rounded.DeleteSweep, contentDescription = null, tint = StatusWarning)
                    Spacer(Modifier.width(8.dp))
                    Text("Delete Temporary Cache Now")
                }
            }
        }
    }
}
