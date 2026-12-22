package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.InstrumentCatalog
import com.example.model.StudioProject
import com.example.model.StudioTrack
import com.example.model.SynthParams
import com.example.ui.components.HardwarePillToggle
import com.example.ui.components.RotaryKnob
import com.example.ui.theme.LocalStudioPalette
import com.example.ui.theme.StudioModuleHeaderStyle
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.TrackColors

@Composable
fun ChannelRackScreen(
    project: StudioProject,
    selectedTrackId: String,
    currentStep: Int,
    isPlaying: Boolean,
    isWideLayout: Boolean,
    onSelectTrack: (String) -> Unit,
    onToggleStep: (String, Int) -> Unit,
    onTrackMixChange: (String, Float?, Float?, Boolean?, Boolean?) -> Unit,
    onOpenPianoRoll: (String) -> Unit,
    onOpenBrowser: () -> Unit,
    onOpenFpcPads: () -> Unit = {},
    onSetStepCount: (Int) -> Unit,
    onSetSwing: (Float) -> Unit,
    onUpdateSynthParams: (String, SynthParams) -> Unit,
    onRandomizeTrack: (String) -> Unit = {},
    onClearTrackSteps: (String) -> Unit = {},
    onDuplicateTrack: (String) -> Unit = {},
    onDeleteTrack: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = LocalStudioPalette.current
    val haptic = LocalHapticFeedback.current
    val horizontalScroll = rememberScrollState()
    val selectedTrack = project.tracks.firstOrNull { it.id == selectedTrackId } ?: project.tracks.firstOrNull()

    Row(modifier = modifier.fillMaxSize().background(palette.bg)) {
        Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
            // Rack header bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.panel)
                    .border(0.75.dp, palette.border)
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "CHANNEL RACK",
                        style = StudioModuleHeaderStyle,
                        color = palette.accent
                    )
                    HardwarePillToggle(
                        label = "16",
                        active = project.stepCount == 16,
                        onClick = { onSetStepCount(16) }
                    )
                    HardwarePillToggle(
                        label = "32",
                        active = project.stepCount == 32,
                        onClick = { onSetStepCount(32) }
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilledTonalButton(
                        onClick = onOpenBrowser,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = palette.accentDim,
                            contentColor = palette.accentBright
                        ),
                        modifier = Modifier.testTag("add_plugin_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("إضافة آلة (1000)", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            // Quick actions strip for selected track
            if (selectedTrack != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.recessed.copy(alpha = 0.7f))
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = selectedTrack.name,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = TrackColors[selectedTrack.colorIndex % TrackColors.size],
                        maxLines = 1
                    )
                    HardwarePillToggle(
                        label = "إيقاع ذكي",
                        active = false,
                        activeColor = palette.ledCyan,
                        onClick = { onRandomizeTrack(selectedTrack.id) },
                        modifier = Modifier.testTag("randomize_track_steps")
                    )
                    HardwarePillToggle(
                        label = "مسح",
                        active = false,
                        activeColor = palette.ledAmber,
                        onClick = { onClearTrackSteps(selectedTrack.id) },
                        modifier = Modifier.testTag("clear_track_steps")
                    )
                    HardwarePillToggle(
                        label = "نسخ القناة",
                        active = false,
                        activeColor = palette.ledBlue,
                        onClick = { onDuplicateTrack(selectedTrack.id) },
                        modifier = Modifier.testTag("duplicate_track_button")
                    )
                    HardwarePillToggle(
                        label = "حذف",
                        active = false,
                        activeColor = palette.ledRed,
                        onClick = { onDeleteTrack(selectedTrack.id) },
                        modifier = Modifier.testTag("delete_track_button")
                    )
                }
            }

            // Step ruler
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.recessed)
                    .padding(vertical = 4.dp)
            ) {
                Box(modifier = Modifier.width(if (isWideLayout) 196.dp else 150.dp).padding(horizontal = 10.dp)) {
                    Text(
                        text = "القناة / الآلة",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textMuted
                    )
                }
                Row(
                    modifier = Modifier.horizontalScroll(horizontalScroll).padding(end = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    for (s in 0 until project.stepCount) {
                        val isPlayhead = isPlaying && s == currentStep
                        val isBeatStart = s % 4 == 0
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .width(34.dp)
                                .height(20.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(
                                    when {
                                        isPlayhead -> palette.accent
                                        isBeatStart -> palette.panelAlt
                                        else -> Color.Transparent
                                    }
                                )
                        ) {
                            Text(
                                text = (s + 1).toString(),
                                style = StudioMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                color = when {
                                    isPlayhead -> palette.onAccent
                                    isBeatStart -> palette.textPrimary
                                    else -> palette.textMuted
                                }
                            )
                        }
                    }
                }
            }

            // Track Rows or Clean Blank Empty State
            if (project.tracks.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize().padding(24.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(palette.panel)
                            .border(1.dp, palette.border, RoundedCornerShape(12.dp))
                            .padding(horizontal = 24.dp, vertical = 22.dp)
                    ) {
                        Text(
                            text = "مشروع فارغ جاهز — C Major • ${project.bpm} BPM",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = palette.textPrimary
                        )
                        Text(
                            text = "ابدأ بإضافة آلة من 1,000 بلقن، أو افتح لوحة FPC/MPC للقرع الحي، أو اختر نوعاً موسيقياً عالمياً.",
                            style = MaterialTheme.typography.bodySmall,
                            color = palette.textSecondary
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            FilledTonalButton(
                                onClick = onOpenBrowser,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = palette.accentDim,
                                    contentColor = palette.accentBright
                                ),
                                modifier = Modifier.testTag("empty_open_browser")
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("الآلات والأنواع العالمية")
                            }
                            FilledTonalButton(
                                onClick = onOpenFpcPads,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = palette.ledCyan.copy(alpha = 0.18f),
                                    contentColor = palette.ledCyan
                                ),
                                modifier = Modifier.testTag("empty_open_fpc")
                            ) {
                                Text("فتح FPC / MPC Pads")
                            }
                        }
                    }
                }
            } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(project.tracks, key = { it.id }) { track ->
                    val isSelected = track.id == selectedTrackId
                    val trackColor = TrackColors[track.colorIndex % TrackColors.size]
                    val preset = InstrumentCatalog.findById(track.presetId)

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isSelected) palette.panelAlt else palette.panel)
                            .border(
                                width = if (isSelected) 1.25.dp else 0.75.dp,
                                color = if (isSelected) trackColor else palette.border,
                                shape = RoundedCornerShape(6.dp)
                            )
                            .padding(vertical = 4.dp)
                    ) {
                        // Track control header
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .width(if (isWideLayout) 196.dp else 150.dp)
                                .clickable { onSelectTrack(track.id) }
                                .padding(start = 6.dp, end = 4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .height(42.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(trackColor)
                            )
                            Spacer(Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = track.name,
                                    style = MaterialTheme.typography.titleSmall.copy(fontSize = 12.sp),
                                    color = if (track.muted) palette.textMuted else palette.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${preset.engineTag} • CH%02d".format(track.mixerChannel),
                                    style = StudioMonoStyle.copy(fontSize = 9.sp),
                                    color = palette.textMuted,
                                    maxLines = 1
                                )
                            }

                            // Mini Mute toggle (48dp touch area safe)
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(if (!track.muted) palette.ledGreen.copy(alpha = 0.22f) else palette.recessed)
                                    .border(1.dp, if (!track.muted) palette.ledGreen else palette.border, CircleShape)
                                    .clickable { onTrackMixChange(track.id, null, null, !track.muted, null) }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(if (!track.muted) palette.ledGreen else palette.textMuted.copy(alpha = 0.35f))
                                )
                            }

                            IconButton(
                                onClick = {
                                    onSelectTrack(track.id)
                                    onOpenPianoRoll(track.id)
                                },
                                modifier = Modifier.testTag("open_piano_${track.id}")
                            ) {
                                Icon(
                                    Icons.Filled.Piano,
                                    contentDescription = "Open Piano Roll",
                                    tint = if (track.notes.isNotEmpty()) trackColor else palette.textMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }

                        // Step Sequencer Pads (FL Studio style alternating 4-beat blocks)
                        Row(
                            modifier = Modifier
                                .horizontalScroll(horizontalScroll)
                                .padding(end = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            for (s in 0 until project.stepCount) {
                                val cell = track.steps.getOrNull(s)
                                val active = cell?.active == true
                                val isOddGroup = (s / 4) % 2 == 1
                                val isPlayhead = isPlaying && s == currentStep

                                val padBg = when {
                                    active && isPlayhead -> Brush.verticalGradient(listOf(Color.White, trackColor))
                                    active -> Brush.verticalGradient(listOf(trackColor.copy(alpha = 0.95f), trackColor.copy(alpha = 0.65f)))
                                    isOddGroup -> Brush.verticalGradient(listOf(palette.stepOdd, palette.recessed))
                                    else -> Brush.verticalGradient(listOf(palette.stepEven, palette.recessed))
                                }

                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .width(34.dp)
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(padBg)
                                        .border(
                                            width = if (isPlayhead) 1.5.dp else 0.75.dp,
                                            color = when {
                                                isPlayhead -> palette.accentBright
                                                active -> Color.White.copy(alpha = 0.4f)
                                                else -> palette.border
                                            },
                                            shape = RoundedCornerShape(4.dp)
                                        )
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onToggleStep(track.id, s)
                                        }
                                        .testTag("step_${track.id}_$s")
                                ) {
                                    // Hardware recessed LED notch
                                    Box(
                                        modifier = Modifier
                                            .width(12.dp)
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(
                                                if (active) Color.White.copy(alpha = 0.85f)
                                                else palette.borderLight.copy(alpha = 0.35f)
                                            )
                                    )
                                }
                            }
                        }
                    }
                }
            }
            }
        }

        // Wide / Landscape Synth Inspector Panel (FL Studio Plugin Quick Panel)
        if (isWideLayout && selectedTrack != null) {
            QuickSynthInspectorPanel(
                track = selectedTrack,
                swing = project.swing,
                onSwingChange = onSetSwing,
                onTrackMixChange = { vol, pan -> onTrackMixChange(selectedTrack.id, vol, pan, null, null) },
                onSynthChange = { onUpdateSynthParams(selectedTrack.id, it) },
                modifier = Modifier
                    .width(230.dp)
                    .fillMaxHeight()
            )
        }
    }
}

@Composable
private fun QuickSynthInspectorPanel(
    track: StudioTrack,
    swing: Float,
    onSwingChange: (Float) -> Unit,
    onTrackMixChange: (Float?, Float?) -> Unit,
    onSynthChange: (SynthParams) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalStudioPalette.current
    val params = track.effectiveParams()
    val preset = InstrumentCatalog.findById(track.presetId)
    val trackColor = TrackColors[track.colorIndex % TrackColors.size]

    Column(
        modifier = modifier
            .background(palette.panel)
            .border(0.75.dp, palette.border)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Filled.Tune, contentDescription = null, tint = trackColor, modifier = Modifier.size(16.dp))
            Text("SYNTH INSPECTOR", style = StudioModuleHeaderStyle, color = trackColor)
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(5.dp))
                .background(palette.recessed)
                .border(1.dp, palette.border, RoundedCornerShape(5.dp))
                .padding(8.dp)
        ) {
            Text(preset.nameAr, style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
            Text("${preset.nameEn} • ${params.waveform.name}", style = StudioMonoStyle.copy(fontSize = 10.sp), color = palette.textMuted)
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            RotaryKnob(
                value = track.volume / 1.2f,
                onValueChange = { onTrackMixChange(it * 1.2f, null) },
                label = "VOL",
                accentColor = trackColor
            )
            RotaryKnob(
                value = (track.pan + 1f) * 0.5f,
                onValueChange = { onTrackMixChange(null, it * 2f - 1f) },
                label = "PAN",
                bipolar = true,
                accentColor = palette.ledBlue
            )
            RotaryKnob(
                value = swing / 0.45f,
                onValueChange = { onSwingChange(it * 0.45f) },
                label = "SWING",
                accentColor = palette.ledAmber
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            RotaryKnob(
                value = ((params.filterCutoffHz - 150f) / 10000f).coerceIn(0f, 1f),
                onValueChange = { onSynthChange(params.copy(filterCutoffHz = 150f + it * 10000f)) },
                label = "CUTOFF",
                accentColor = palette.accent
            )
            RotaryKnob(
                value = params.filterResonance,
                onValueChange = { onSynthChange(params.copy(filterResonance = it)) },
                label = "RESO",
                accentColor = palette.accent
            )
            RotaryKnob(
                value = params.drive,
                onValueChange = { onSynthChange(params.copy(drive = it)) },
                label = "DRIVE",
                accentColor = palette.ledRed
            )
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            RotaryKnob(
                value = (params.attackSec / 0.8f).coerceIn(0f, 1f),
                onValueChange = { onSynthChange(params.copy(attackSec = 0.002f + it * 0.8f)) },
                label = "ATK",
                accentColor = palette.ledGreen
            )
            RotaryKnob(
                value = (params.decaySec / 1.2f).coerceIn(0f, 1f),
                onValueChange = { onSynthChange(params.copy(decaySec = 0.03f + it * 1.2f)) },
                label = "DEC",
                accentColor = palette.ledGreen
            )
            RotaryKnob(
                value = (params.releaseSec / 1.2f).coerceIn(0f, 1f),
                onValueChange = { onSynthChange(params.copy(releaseSec = 0.03f + it * 1.2f)) },
                label = "REL",
                accentColor = palette.ledGreen
            )
        }
    }
}
