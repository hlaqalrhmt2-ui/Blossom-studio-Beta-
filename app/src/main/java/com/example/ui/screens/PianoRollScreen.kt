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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.sp
import com.example.model.NOTE_NAMES
import com.example.model.ScaleType
import com.example.model.StudioProject
import com.example.model.midiNoteToLabel
import com.example.ui.components.HardwarePillToggle
import com.example.ui.theme.LocalStudioPalette
import com.example.ui.theme.StudioModuleHeaderStyle
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.TrackColors

@Composable
fun PianoRollScreen(
    project: StudioProject,
    selectedTrackId: String,
    currentStep: Int,
    isPlaying: Boolean,
    onSelectTrack: (String) -> Unit,
    onToggleNote: (String, Int, Int, Int) -> Unit,
    onStampChord: (String, Int, Int, Boolean) -> Unit,
    onClearNotes: (String) -> Unit,
    onSetScale: (Int, ScaleType) -> Unit,
    onAuditionNote: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalStudioPalette.current
    val track = project.tracks.firstOrNull { it.id == selectedTrackId } ?: project.tracks.firstOrNull()
    val trackColor = track?.let { TrackColors[it.colorIndex % TrackColors.size] } ?: palette.accent
    val hScroll = rememberScrollState()
    var showScaleMenu by remember { mutableStateOf(false) }
    var showTrackMenu by remember { mutableStateOf(false) }
    var chordMode by remember { mutableStateOf<Boolean?>(null) } // null = single note, false = Major, true = Minor

    val pitches = remember { (76 downTo 48).toList() } // E5 down to C3
    val blackSemitones = setOf(1, 3, 6, 8, 10)
    val scaleSet = remember(project.scaleRoot, project.scaleType) {
        project.scaleType.intervals.map { (project.scaleRoot + it) % 12 }.toSet()
    }

    Column(modifier = modifier.fillMaxSize().background(palette.bg)) {
        // Toolbar: Track selector, Scale / Arabic Maqam Lock, Chord Stamp, Clear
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
            Text("PIANO ROLL", style = StudioModuleHeaderStyle, color = palette.accent)

            Box {
                HardwarePillToggle(
                    label = track?.name ?: "اختر قناة",
                    active = true,
                    activeColor = trackColor,
                    onClick = { showTrackMenu = true }
                )
                DropdownMenu(expanded = showTrackMenu, onDismissRequest = { showTrackMenu = false }) {
                    project.tracks.forEach { t ->
                        DropdownMenuItem(
                            text = { Text(t.name) },
                            onClick = {
                                onSelectTrack(t.id)
                                showTrackMenu = false
                            }
                        )
                    }
                }
            }

            Box {
                HardwarePillToggle(
                    label = "${NOTE_NAMES[project.scaleRoot]} ${project.scaleType.labelAr}",
                    active = project.scaleType != ScaleType.CHROMATIC,
                    activeColor = palette.ledAmber,
                    onClick = { showScaleMenu = true }
                )
                DropdownMenu(expanded = showScaleMenu, onDismissRequest = { showScaleMenu = false }) {
                    ScaleType.entries.forEach { st ->
                        DropdownMenuItem(
                            text = { Text("${st.labelAr} (${st.labelEn})") },
                            onClick = {
                                onSetScale(project.scaleRoot, st)
                                showScaleMenu = false
                            }
                        )
                    }
                }
            }

            HardwarePillToggle(
                label = "Maj",
                active = chordMode == false,
                activeColor = palette.ledBlue,
                onClick = { chordMode = if (chordMode == false) null else false }
            )
            HardwarePillToggle(
                label = "Min",
                active = chordMode == true,
                activeColor = palette.ledPurple,
                onClick = { chordMode = if (chordMode == true) null else true }
            )

            IconButton(
                onClick = { track?.let { onClearNotes(it.id) } },
                modifier = Modifier.testTag("clear_piano_notes")
            ) {
                Icon(Icons.Filled.DeleteSweep, contentDescription = "Clear notes", tint = palette.textSecondary)
            }
        }

        // Piano Roll Grid
        if (track != null) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    // Header ruler
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(palette.recessed)
                                .padding(vertical = 3.dp)
                        ) {
                            Box(modifier = Modifier.width(56.dp))
                            Row(modifier = Modifier.horizontalScroll(hScroll)) {
                                for (s in 0 until project.stepCount) {
                                    val isHead = isPlaying && s == currentStep
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .width(42.dp)
                                            .height(18.dp)
                                            .background(if (isHead) palette.accent else Color.Transparent)
                                    ) {
                                        Text(
                                            text = if (s % 4 == 0) "${(s / 4) + 1}" else "·",
                                            style = StudioMonoStyle.copy(fontSize = 10.sp),
                                            color = if (isHead) palette.onAccent else palette.textMuted
                                        )
                                    }
                                }
                            }
                        }
                    }

                    items(pitches, key = { it }) { midi ->
                        val isBlack = (midi % 12) in blackSemitones
                        val inScale = (midi % 12) in scaleSet
                        val isRoot = (midi % 12) == project.scaleRoot

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(30.dp)
                        ) {
                            // Vertical Piano Key
                            Box(
                                contentAlignment = Alignment.CenterEnd,
                                modifier = Modifier
                                    .width(56.dp)
                                    .fillMaxHeight()
                                    .background(
                                        when {
                                            isRoot -> palette.accentDim
                                            isBlack -> Color(0xFF1E2026)
                                            else -> Color(0xFFDDE1E8)
                                        }
                                    )
                                    .border(0.5.dp, palette.border)
                                    .clickable { onAuditionNote(midi) }
                                    .padding(end = 6.dp)
                            ) {
                                Text(
                                    text = midiNoteToLabel(midi),
                                    style = StudioMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                    color = when {
                                        isRoot -> palette.accentBright
                                        isBlack -> palette.textSecondary
                                        else -> Color(0xFF1B1D21)
                                    }
                                )
                            }

                            // Note cells
                            Row(modifier = Modifier.horizontalScroll(hScroll)) {
                                for (s in 0 until project.stepCount) {
                                    val note = track.notes.firstOrNull {
                                        it.midiNote == midi && s >= it.startStep && s < it.startStep + it.lengthSteps
                                    }
                                    val isNoteStart = note?.startStep == s
                                    val isPlayhead = isPlaying && s == currentStep
                                    val beatLine = s % 4 == 0

                                    val cellBg = when {
                                        note != null -> trackColor.copy(alpha = if (isNoteStart) 0.96f else 0.72f)
                                        isPlayhead -> palette.accent.copy(alpha = 0.22f)
                                        !inScale -> palette.recessed.copy(alpha = 0.92f)
                                        isBlack -> palette.bg
                                        else -> palette.panel.copy(alpha = 0.65f)
                                    }

                                    Box(
                                        contentAlignment = Alignment.CenterStart,
                                        modifier = Modifier
                                            .width(42.dp)
                                            .fillMaxHeight()
                                            .background(cellBg)
                                            .border(
                                                width = if (beatLine) 1.dp else 0.4.dp,
                                                color = if (note != null) Color.White.copy(alpha = 0.35f)
                                                else if (beatLine) palette.borderLight.copy(alpha = 0.55f)
                                                else palette.border.copy(alpha = 0.35f)
                                            )
                                            .clickable {
                                                val cm = chordMode
                                                if (cm != null && note == null) {
                                                    onStampChord(track.id, midi, s, cm)
                                                } else {
                                                    onToggleNote(track.id, midi, s, 2)
                                                }
                                            }
                                            .padding(horizontal = 3.dp)
                                    ) {
                                        if (isNoteStart) {
                                            Text(
                                                text = midiNoteToLabel(midi),
                                                style = StudioMonoStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                                color = palette.onAccent,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Velocity strip
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .background(palette.recessed)
                    .border(0.75.dp, palette.border)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = "VEL",
                    style = StudioMonoStyle.copy(fontSize = 9.sp),
                    color = palette.textMuted,
                    modifier = Modifier.padding(end = 6.dp, bottom = 10.dp)
                )
                for (s in 0 until project.stepCount) {
                    val v = track.notes.firstOrNull { it.startStep == s }?.velocity ?: 0f
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(2.dp))
                            .background(palette.panelAlt.copy(alpha = 0.3f)),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        if (v > 0f) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .fillMaxHeight(v.coerceIn(0.15f, 1f))
                                    .background(trackColor)
                            )
                        }
                    }
                }
            }

            // Playable bottom touch keyboard
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .background(palette.panel)
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                for (midi in 48..72) {
                    val isBlack = (midi % 12) in blackSemitones
                    val inScale = (midi % 12) in scaleSet
                    Box(
                        contentAlignment = Alignment.BottomCenter,
                        modifier = Modifier
                            .width(if (isBlack) 34.dp else 44.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(4.dp))
                            .background(
                                when {
                                    isBlack -> Color(0xFF1A1C21)
                                    inScale -> Color(0xFFE7EAF0)
                                    else -> Color(0xFFBDC3CE)
                                }
                            )
                            .border(
                                width = if ((midi % 12) == project.scaleRoot) 1.5.dp else 0.75.dp,
                                color = if ((midi % 12) == project.scaleRoot) palette.accent else palette.border,
                                shape = RoundedCornerShape(4.dp)
                            )
                            .clickable { onAuditionNote(midi) }
                            .padding(bottom = 4.dp)
                    ) {
                        if (!isBlack || (midi % 12) == project.scaleRoot) {
                            Text(
                                text = midiNoteToLabel(midi),
                                style = StudioMonoStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                                color = if (isBlack) palette.accentBright else Color(0xFF1B1D21)
                            )
                        }
                    }
                }
            }
        }
    }
}
