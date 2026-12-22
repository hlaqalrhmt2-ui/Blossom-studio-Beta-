package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.MpcPad
import com.example.model.StudioProject
import com.example.ui.components.HardwarePillToggle
import com.example.ui.theme.LocalStudioPalette
import com.example.ui.theme.StudioModuleHeaderStyle
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.TrackColors
import kotlinx.coroutines.delay

/**
 * FL Studio FPC / MPC-style 4x4 (16-pad) multi-touch finger-drumming workstation:
 * - Zero dropped simultaneous multi-touch hits (tracks every pointer ID independently)
 * - 4 Banks (A/B/C/D = 64 pads)
 * - Note Repeat / Roll rate selector (Off, 1/4, 1/8, 1/16, 1/32)
 * - Live Record + Quantize synced to Channel Rack & Mixer Mute/Solo states
 * - Zero-permission WAV/MP3 one-shot sample import via OpenDocument
 */
@Composable
fun MpcPadsScreen(
    project: StudioProject,
    selectedBank: Int,
    liveRecord: Boolean,
    quantize: Boolean,
    noteRepeatDiv: Int,
    padHitPulses: FloatArray,
    sampleImporting: Boolean,
    compactDocked: Boolean = false,
    onSelectBank: (Int) -> Unit,
    onToggleLiveRecord: () -> Unit,
    onToggleQuantize: () -> Unit,
    onSetNoteRepeat: (Int) -> Unit,
    onTriggerPad: (MpcPad, Float) -> Unit,
    onUpdatePad: (MpcPad) -> Unit,
    onImportSample: (Int, Int, Uri) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalStudioPalette.current
    val haptic = LocalHapticFeedback.current
    val bankLabels = listOf("A", "B", "C", "D")

    val bankPads = remember(project.mpcPads, selectedBank) {
        project.mpcPads.filter { it.bank == selectedBank }.sortedBy { it.index }.let { list ->
            if (list.size == 16) list else project.mpcPads.take(16)
        }
    }

    var selectedPadIdx by remember(selectedBank) { mutableIntStateOf(0) }
    val selectedPad = bankPads.getOrNull(selectedPadIdx) ?: bankPads.firstOrNull()
    val heldPadIndices = remember { mutableStateMapOf<Int, Float>() } // padIdx -> velocity
    var gridSize by remember { mutableStateOf(IntSize.Zero) }

    // Zero-permission system audio document picker (.wav / .mp3 / .m4a / .ogg)
    val samplePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && selectedPad != null) {
            onImportSample(selectedPad.bank, selectedPad.index, uri)
        }
    }

    // Sample-paced Note Repeat / Roll loop
    LaunchedEffect(noteRepeatDiv, project.bpm, heldPadIndices.size) {
        if (noteRepeatDiv > 0 && heldPadIndices.isNotEmpty()) {
            val beatMs = 60_000.0 / project.bpm.coerceIn(45, 220)
            val intervalMs = (beatMs * (4.0 / noteRepeatDiv)).toLong().coerceAtLeast(35L)
            while (true) {
                delay(intervalMs)
                if (heldPadIndices.isEmpty()) break
                heldPadIndices.entries.toList().forEach { (idx, vel) ->
                    bankPads.getOrNull(idx)?.let { pad ->
                        onTriggerPad(pad, vel)
                    }
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(palette.bg)
    ) {
        // Header strip: Title, Bank Switcher A/B/C/D, Live Rec, Quantize, Note Repeat
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.panel)
                .border(0.75.dp, palette.border)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Text(
                text = if (compactDocked) "FPC PADS" else "FPC / MPC WORKSTATION",
                style = StudioModuleHeaderStyle,
                color = palette.accent
            )

            bankLabels.forEachIndexed { bIdx, label ->
                HardwarePillToggle(
                    label = "Bank $label",
                    active = selectedBank == bIdx,
                    activeColor = palette.ledCyan,
                    onClick = { onSelectBank(bIdx) },
                    modifier = Modifier.testTag("mpc_bank_$label")
                )
            }

            HardwarePillToggle(
                label = if (liveRecord) "REC ON" else "REC",
                active = liveRecord,
                activeColor = palette.ledRed,
                onClick = onToggleLiveRecord,
                modifier = Modifier.testTag("mpc_rec_toggle")
            )

            HardwarePillToggle(
                label = "Q",
                active = quantize,
                activeColor = palette.ledGreen,
                onClick = onToggleQuantize,
                modifier = Modifier.testTag("mpc_quantize_toggle")
            )

            Text("ROLL:", style = StudioMonoStyle.copy(fontSize = 9.sp), color = palette.textMuted)
            listOf(0 to "OFF", 4 to "1/4", 8 to "1/8", 16 to "1/16", 32 to "1/32").forEach { (div, lbl) ->
                HardwarePillToggle(
                    label = lbl,
                    active = noteRepeatDiv == div,
                    activeColor = palette.ledAmber,
                    onClick = { onSetNoteRepeat(div) },
                    modifier = Modifier.testTag("mpc_roll_$div")
                )
            }
        }

        // Main 4x4 Multi-Touch Pad Matrix
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(if (compactDocked) 6.dp else 10.dp)
                .onSizeChanged { gridSize = it }
                .pointerInput(selectedBank, bankPads) {
                    awaitPointerEventScope {
                        val pointerToPad = mutableMapOf<Long, Int>()
                        while (true) {
                            val event = awaitPointerEvent()
                            val w = gridSize.width.coerceAtLeast(1)
                            val h = gridSize.height.coerceAtLeast(1)

                            for (change in event.changes) {
                                val id = change.id.value
                                val col = ((change.position.x / w) * 4f).toInt().coerceIn(0, 3)
                                val row = ((change.position.y / h) * 4f).toInt().coerceIn(0, 3)
                                // Classic MPC layout: row 0 at bottom = Pads 1..4
                                val padIdx = (3 - row) * 4 + col

                                val wasDown = pointerToPad.containsKey(id)
                                if (change.pressed && !wasDown) {
                                    // Velocity scales smoothly by vertical hit position within the pad cell
                                    val cellTopY = row * (h / 4f)
                                    val localY = ((change.position.y - cellTopY) / (h / 4f)).coerceIn(0f, 1f)
                                    val vel = (0.45f + (1f - localY) * 0.55f).coerceIn(0.35f, 1f)
                                    pointerToPad[id] = padIdx
                                    heldPadIndices[padIdx] = vel
                                    selectedPadIdx = padIdx
                                    bankPads.getOrNull(padIdx)?.let { pad ->
                                        onTriggerPad(pad, vel)
                                    }
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    change.consume()
                                } else if (!change.pressed && wasDown) {
                                    val oldPad = pointerToPad.remove(id)
                                    if (oldPad != null && !pointerToPad.values.contains(oldPad)) {
                                        heldPadIndices.remove(oldPad)
                                    }
                                }
                            }
                        }
                    }
                }
                .testTag("mpc_pad_grid")
        ) {
            val anyChSolo = project.mixerChannels.drop(1).any { it.solo }
            Column(
                verticalArrangement = Arrangement.spacedBy(if (compactDocked) 5.dp else 8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                for (displayRow in 0..3) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(if (compactDocked) 5.dp else 8.dp),
                        modifier = Modifier.weight(1f).fillMaxWidth()
                    ) {
                        for (col in 0..3) {
                            val padIdx = (3 - displayRow) * 4 + col
                            val pad = bankPads.getOrNull(padIdx) ?: continue
                            val baseColor = TrackColors[pad.colorIndex % TrackColors.size]
                            val pulse = padHitPulses.getOrNull(padIdx) ?: 0f
                            val isHeld = heldPadIndices.containsKey(padIdx)
                            val isSelected = padIdx == selectedPadIdx
                            val ch = project.mixerChannels.getOrNull(pad.mixerChannel)
                            val isMuted = if (ch == null) false else if (anyChSolo) !ch.solo else ch.muted
                            val intensity = if (isHeld) 1f else pulse

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                if (intensity > 0.05f) baseColor.copy(alpha = 0.25f + intensity * 0.55f) else palette.panelAlt,
                                                if (intensity > 0.05f) baseColor.copy(alpha = 0.14f + intensity * 0.30f) else palette.recessed
                                            )
                                        )
                                    )
                                    .border(
                                        width = if (isSelected || intensity > 0.1f) 1.8.dp else 1.dp,
                                        color = when {
                                            intensity > 0.1f -> baseColor
                                            isSelected -> palette.textPrimary.copy(alpha = 0.75f)
                                            else -> baseColor.copy(alpha = 0.45f)
                                        },
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .padding(horizontal = 6.dp, vertical = 5.dp)
                                    .testTag("mpc_pad_${pad.bank}_$padIdx")
                            ) {
                                // Top color accent bar & LED
                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter)
                                ) {
                                    Text(
                                        text = "P${padIdx + 1}",
                                        style = StudioMonoStyle.copy(fontSize = 8.sp, fontWeight = FontWeight.Bold),
                                        color = if (intensity > 0.1f) Color.White else palette.textMuted
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                                        if (pad.chokeGroup > 0) {
                                            Text("CHK", style = StudioMonoStyle.copy(fontSize = 7.sp), color = palette.ledAmber)
                                        }
                                        if (pad.samplePath != null) {
                                            Icon(Icons.Filled.AudioFile, contentDescription = "Sample loaded", tint = palette.ledCyan, modifier = Modifier.size(11.dp))
                                        }
                                        if (isMuted) {
                                            Icon(Icons.Filled.VolumeOff, contentDescription = "Muted", tint = palette.ledRed, modifier = Modifier.size(11.dp))
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(if (intensity > 0.1f) baseColor else palette.border)
                                        )
                                    }
                                }

                                // Pad center title
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.align(Alignment.Center)
                                ) {
                                    Text(
                                        text = pad.name,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontSize = if (compactDocked) 9.sp else 11.sp,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = if (isMuted) palette.textMuted else palette.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (!compactDocked) {
                                        Text(
                                            text = if (pad.sampleName != null) "WAV/MP3" else "CH %02d".format(pad.mixerChannel),
                                            style = StudioMonoStyle.copy(fontSize = 8.sp),
                                            color = palette.textMuted
                                        )
                                    }
                                }

                                // Bottom velocity strip
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(3.dp)
                                        .align(Alignment.BottomCenter)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(if (intensity > 0.05f) baseColor else baseColor.copy(alpha = 0.28f))
                                )
                            }
                        }
                    }
                }
            }
        }

        // Selected Pad Inspector + WAV/MP3 Sample Importer
        if (selectedPad != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.panel)
                    .border(0.75.dp, palette.border)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Icon(Icons.Filled.GraphicEq, contentDescription = null, tint = TrackColors[selectedPad.colorIndex % TrackColors.size], modifier = Modifier.size(16.dp))
                Text(
                    text = "PAD ${selectedPad.index + 1}: ${selectedPad.name}",
                    style = StudioMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                    color = palette.textPrimary
                )

                // Import WAV / MP3 button (zero-permission system picker)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(palette.accentDim)
                        .border(1.dp, palette.accent, RoundedCornerShape(6.dp))
                        .clickable(enabled = !sampleImporting) {
                            samplePicker.launch(arrayOf("audio/*"))
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("mpc_import_sample_button")
                ) {
                    if (sampleImporting) {
                        CircularProgressIndicator(color = palette.accent, strokeWidth = 1.8.dp, modifier = Modifier.size(14.dp))
                    } else {
                        Icon(Icons.Filled.AudioFile, contentDescription = "Import WAV or MP3", tint = palette.accentBright, modifier = Modifier.size(14.dp))
                    }
                    Text(
                        text = "استيراد WAV / MP3",
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.accentBright
                    )
                }

                // Choke group toggle (Closed Hat cuts Open Hat)
                HardwarePillToggle(
                    label = if (selectedPad.chokeGroup == 0) "Choke: OFF" else "Choke: GRP 1",
                    active = selectedPad.chokeGroup > 0,
                    activeColor = palette.ledAmber,
                    onClick = {
                        onUpdatePad(selectedPad.copy(chokeGroup = if (selectedPad.chokeGroup == 0) 1 else 0))
                    }
                )

                // Pitch control
                Text("PITCH ${if (selectedPad.pitchSemitones >= 0) "+" else ""}${selectedPad.pitchSemitones.toInt()}st", style = StudioMonoStyle.copy(fontSize = 9.sp), color = palette.textMuted)
                Slider(
                    value = selectedPad.pitchSemitones,
                    onValueChange = { onUpdatePad(selectedPad.copy(pitchSemitones = it)) },
                    valueRange = -12f..12f,
                    colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.accent),
                    modifier = Modifier.width(88.dp)
                )

                if (liveRecord) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Icon(Icons.Filled.FiberManualRecord, contentDescription = null, tint = palette.ledRed, modifier = Modifier.size(12.dp))
                        Text("يسجل في Channel Rack", style = MaterialTheme.typography.labelSmall, color = palette.ledRed)
                    }
                }
            }
        }
    }
}
