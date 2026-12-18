package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.DialogueSegment
import com.example.model.PipelineState
import com.example.model.SpeakerVoiceAssignment
import com.example.model.SpeakerVoiceOption
import com.example.model.VoiceGender
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.StudioCard
import com.example.ui.theme.StudioCardElevated
import com.example.ui.theme.StudioDeepNavy
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.util.SrtFormatter

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScriptEditorScreen(
    detectedLanguage: String,
    segments: List<DialogueSegment>,
    availableVoices: List<SpeakerVoiceOption>,
    speakerAssignments: Map<String, SpeakerVoiceAssignment>,
    pipelineState: PipelineState,
    onUpdateHindiText: (segmentId: String, newHindi: String) -> Unit,
    onUpdateSpeakerVoice: (speakerId: String, gender: VoiceGender, voiceName: String?) -> Unit,
    onRenderWithEdits: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showRawSrt by remember { mutableStateOf(false) }

    if (segments.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(StudioCard)
                    .border(1.dp, StudioOutline, RoundedCornerShape(22.dp))
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Translate,
                    contentDescription = null,
                    tint = ElectricViolet,
                    modifier = Modifier.size(44.dp),
                )
                Text(
                    text = "No Hindi Script Yet",
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                )
                Text(
                    text = "Select a video in the Studio tab and tap Start Hindi Translation. Once dialogue is transcribed and translated, every Hindi line and speaker voice appears here for editing.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                )
            }
        }
        return
    }

    val speakers = remember(segments) { segments.map { it.speakerId }.distinct() }
    val srtPreview = remember(segments) { SrtFormatter.toSrt(segments) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Header + View Mode Toggle + Render CTA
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
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Hindi Script & SRT Editor",
                            style = MaterialTheme.typography.titleLarge,
                            color = TextPrimary,
                        )
                        Text(
                            text = "Detected: ${detectedLanguage.ifBlank { "Auto" }} • ${segments.size} dialogue segments",
                            style = MaterialTheme.typography.labelMedium,
                            color = CyanPulse,
                        )
                    }
                    FilterChip(
                        selected = showRawSrt,
                        onClick = { showRawSrt = !showRawSrt },
                        leadingIcon = {
                            Icon(Icons.Rounded.Subtitles, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text(if (showRawSrt) "Editor" else "SRT View") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = ElectricBlue.copy(alpha = 0.28f),
                            selectedLabelColor = TextPrimary,
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("toggle_srt_view"),
                    )
                }

                val isRunning = pipelineState is PipelineState.Running
                Button(
                    onClick = onRenderWithEdits,
                    enabled = !isRunning,
                    colors = ButtonDefaults.buttonColors(containerColor = ElectricViolet),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("render_edited_script_button"),
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, tint = Color.White)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (pipelineState is PipelineState.AwaitingReview) {
                            "Continue & Generate Hindi Voice + MP4"
                        } else {
                            "Re-render Hindi Voice & MP4 with Edits"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
        }

        // Speaker Voice Assignments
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
                    Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, tint = CyanPulse)
                    Text(
                        text = "Multi-Speaker Hindi Voice Casting",
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                    )
                }

                speakers.forEach { speakerId ->
                    val assignment = speakerAssignments[speakerId] ?: SpeakerVoiceAssignment(speakerId)
                    var dropdownExpanded by remember(speakerId) { mutableStateOf(false) }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(StudioDeepNavy)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = speakerId,
                            style = MaterialTheme.typography.labelLarge,
                            color = TextPrimary,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            VoiceGender.entries.forEach { gender ->
                                FilterChip(
                                    selected = assignment.gender == gender,
                                    onClick = {
                                        onUpdateSpeakerVoice(speakerId, gender, assignment.selectedVoiceName)
                                    },
                                    label = { Text(gender.label) },
                                    modifier = Modifier.height(48.dp),
                                )
                            }
                        }

                        if (availableVoices.isNotEmpty()) {
                            Box {
                                OutlinedButton(
                                    onClick = { dropdownExpanded = true },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(8.dp))
                                    val chosenLabel = availableVoices.firstOrNull {
                                        it.voiceName == assignment.selectedVoiceName
                                    }?.displayLabel ?: "Auto-pick device Hindi voice (${availableVoices.size} available)"
                                    Text(chosenLabel, maxLines = 1)
                                }
                                DropdownMenu(
                                    expanded = dropdownExpanded,
                                    onDismissRequest = { dropdownExpanded = false },
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Auto-pick by speaker gender") },
                                        onClick = {
                                            dropdownExpanded = false
                                            onUpdateSpeakerVoice(speakerId, assignment.gender, null)
                                        },
                                    )
                                    availableVoices.forEach { option ->
                                        DropdownMenuItem(
                                            text = { Text(option.displayLabel) },
                                            onClick = {
                                                dropdownExpanded = false
                                                onUpdateSpeakerVoice(speakerId, assignment.gender, option.voiceName)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showRawSrt) {
            item {
                Column(
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(StudioCardElevated)
                        .border(1.dp, StudioOutline, RoundedCornerShape(18.dp))
                        .padding(16.dp),
                ) {
                    Text(
                        text = srtPreview,
                        style = MaterialTheme.typography.labelMedium,
                        color = TextPrimary,
                    )
                }
            }
        } else {
            itemsIndexed(segments, key = { _, seg -> seg.id }) { idx, seg ->
                Column(
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(StudioCard)
                        .border(1.dp, StudioOutline, RoundedCornerShape(18.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "#${idx + 1} • ${SrtFormatter.formatClockDuration(seg.startMs)} → ${SrtFormatter.formatClockDuration(seg.endMs)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = CyanPulse,
                        )
                        Text(
                            text = "${seg.speakerId} • ${seg.emotion}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                        )
                    }

                    Text(
                        text = seg.originalText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )

                    OutlinedTextField(
                        value = seg.hindiText,
                        onValueChange = { onUpdateHindiText(seg.id, it) },
                        label = { Text("Hindi Dubbing Line") },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricViolet,
                            unfocusedBorderColor = StudioOutline,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("hindi_line_input_$idx"),
                    )
                }
            }
        }
    }
}
