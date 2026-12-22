package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.audio.AudioTelemetry
import com.example.R
import com.example.ui.theme.LocalStudioPalette
import com.example.ui.theme.PrismSpectralBrush
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.StudioModuleHeaderStyle

@Composable
fun StudioTransportBar(
    projectTitle: String,
    bpm: Int,
    swing: Float,
    currentStep: Int,
    isPlaying: Boolean,
    isRecording: Boolean,
    metronomeEnabled: Boolean,
    waveform: FloatArray,
    telemetry: AudioTelemetry = AudioTelemetry(),
    desktopZoom: Float = 1.0f,
    onDesktopZoomChange: (Float) -> Unit = {},
    onPlayPause: () -> Unit,
    onStop: () -> Unit,
    onRecordToggle: () -> Unit,
    onBpmChange: (Int) -> Unit,
    onTapTempo: () -> Unit,
    onToggleMetronome: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onExportClick: () -> Unit,
    onShortcutsClick: () -> Unit,
    onThemeClick: () -> Unit,
    onCloudClick: () -> Unit,
    compact: Boolean = true,
    modifier: Modifier = Modifier
) {
    val palette = LocalStudioPalette.current
    val bar = (currentStep / 16) + 1
    val beat = ((currentStep % 16) / 4) + 1
    val step = (currentStep % 4) + 1

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(listOf(palette.panelAlt, palette.panel))
            )
            .border(0.75.dp, palette.border)
    ) {
        // Signature prismatic hairline matching the new B emblem
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(PrismSpectralBrush)
        )
        // Primary transport row
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp)
        ) {
            // Left: Brand badge + quick transport buttons
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TransportCapButton(
                    icon = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDesc = "Play or Pause",
                    active = isPlaying,
                    activeColor = palette.ledGreen,
                    onClick = onPlayPause,
                    modifier = Modifier.testTag("transport_play_button")
                )
                TransportCapButton(
                    icon = Icons.Filled.Stop,
                    contentDesc = "Stop",
                    active = false,
                    activeColor = palette.accent,
                    onClick = onStop,
                    modifier = Modifier.testTag("transport_stop_button")
                )
                TransportCapButton(
                    icon = Icons.Filled.FiberManualRecord,
                    contentDesc = "Record Microphone",
                    active = isRecording,
                    activeColor = palette.ledRed,
                    onClick = onRecordToggle,
                    modifier = Modifier.testTag("transport_record_button")
                )

                // LCD Clock & BPM
                LcdReadout(
                    label = "BAR:BEAT",
                    value = "%02d:%d:%d".format(bar, beat, step),
                    valueColor = if (isPlaying) palette.ledGreen else palette.accentBright
                )
            }

            // Right: Waveform preview (wide) + utility actions
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (!compact) {
                    LiveOscilloscope(
                        samples = waveform,
                        accentColor = if (isPlaying) palette.accent else palette.textMuted,
                        modifier = Modifier
                            .width(96.dp)
                            .height(32.dp)
                            .padding(end = 6.dp)
                    )
                }
                IconButton(
                    onClick = onExportClick,
                    modifier = Modifier.testTag("transport_export_button")
                ) {
                    Icon(Icons.Filled.FileDownload, contentDescription = "Export project", tint = palette.accent)
                }
                IconButton(
                    onClick = onCloudClick,
                    modifier = Modifier.testTag("transport_cloud_button")
                ) {
                    Icon(Icons.Filled.Cloud, contentDescription = "Cloud and Gemini", tint = palette.ledBlue)
                }
                IconButton(
                    onClick = onShortcutsClick,
                    modifier = Modifier.testTag("transport_shortcuts_button")
                ) {
                    Icon(Icons.Filled.Keyboard, contentDescription = "Keyboard shortcuts", tint = palette.textSecondary)
                }
                IconButton(
                    onClick = onThemeClick,
                    modifier = Modifier.testTag("transport_theme_button")
                ) {
                    Icon(Icons.Filled.Palette, contentDescription = "Studio theme", tint = palette.textSecondary)
                }
            }
        }

        // Secondary tempo & tools strip
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.recessed.copy(alpha = 0.55f))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 3.dp)
        ) {
            Image(
                painter = painterResource(R.drawable.img_blossom_b_logo_1797968832090),
                contentDescription = "Blossom Studio",
                modifier = Modifier
                    .size(22.dp)
                    .clip(RoundedCornerShape(5.dp))
            )
            Text(
                text = "BLOSSOM",
                style = StudioModuleHeaderStyle.copy(fontSize = 11.sp),
                color = palette.textPrimary
            )
            Text(
                text = "• $projectTitle",
                style = MaterialTheme.typography.labelMedium,
                color = palette.textSecondary,
                maxLines = 1
            )

            // BPM stepper
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(palette.panelAlt)
                    .border(1.dp, palette.border, RoundedCornerShape(4.dp))
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(width = 30.dp, height = 30.dp)
                        .clickable { onBpmChange(bpm - 1) }
                ) {
                    Text("-", style = StudioMonoStyle, color = palette.textPrimary)
                }
                Text(
                    text = "$bpm BPM",
                    style = StudioMonoStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                    color = palette.accentBright,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(width = 30.dp, height = 30.dp)
                        .clickable { onBpmChange(bpm + 1) }
                ) {
                    Text("+", style = StudioMonoStyle, color = palette.textPrimary)
                }
            }

            HardwarePillToggle(
                label = "TAP",
                active = false,
                onClick = onTapTempo,
                modifier = Modifier.testTag("tap_tempo_button")
            )
            HardwarePillToggle(
                label = "MET",
                active = metronomeEnabled,
                onClick = onToggleMetronome,
                activeColor = palette.ledAmber,
                modifier = Modifier.testTag("metronome_button")
            )
            Text(
                text = "SWING ${(swing * 100).toInt()}%",
                style = StudioMonoStyle.copy(fontSize = 10.sp),
                color = palette.textMuted
            )

            // Live Audio Engine telemetry (throttled ~30 fps, zero render-thread impact)
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(palette.panelAlt)
                    .border(0.75.dp, palette.border, RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "${telemetry.sampleRateHz / 1000}kHz • ${"%.0f".format(telemetry.latencyMs)}ms • CPU ${telemetry.dspCpuPercent}% • V:${telemetry.activeVoices}",
                    style = StudioMonoStyle.copy(fontSize = 9.sp),
                    color = if (telemetry.dspCpuPercent > 75) palette.ledRed else palette.ledCyan
                )
            }

            // Desktop viewport scale toggle for compact Android screens
            HardwarePillToggle(
                label = "${(desktopZoom * 100).toInt()}%",
                active = desktopZoom != 1.0f,
                activeColor = palette.ledBlue,
                onClick = {
                    val next = when {
                        desktopZoom < 0.8f -> 0.85f
                        desktopZoom < 0.95f -> 1.0f
                        desktopZoom < 1.1f -> 1.15f
                        else -> 0.75f
                    }
                    onDesktopZoomChange(next)
                },
                modifier = Modifier.testTag("desktop_zoom_toggle")
            )

            IconButton(onClick = onUndo) {
                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo", tint = palette.textSecondary, modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onRedo) {
                Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo", tint = palette.textSecondary, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun TransportCapButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDesc: String,
    active: Boolean,
    activeColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalStudioPalette.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .size(44.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(
                if (active) activeColor.copy(alpha = 0.24f) else palette.panelAlt
            )
            .border(
                width = 1.dp,
                color = if (active) activeColor else palette.borderLight,
                shape = RoundedCornerShape(6.dp)
            )
            .clickable(onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDesc,
            tint = if (active) activeColor else palette.textPrimary,
            modifier = Modifier.size(20.dp)
        )
    }
}
