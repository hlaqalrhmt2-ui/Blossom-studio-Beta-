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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.StudioProject
import com.example.ui.components.HardwarePillToggle
import com.example.ui.theme.LocalStudioPalette
import com.example.ui.theme.StudioModuleHeaderStyle
import com.example.ui.theme.StudioMonoStyle
import com.example.ui.theme.TrackColors

@Composable
fun PlaylistScreen(
    project: StudioProject,
    songMode: Boolean,
    currentStep: Int,
    currentBar: Int = 0,
    onToggleSongMode: () -> Unit,
    onToggleClip: (Int, Int, Int) -> Unit,
    onSeekBar: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = LocalStudioPalette.current
    var activePatternId by remember { mutableIntStateOf(project.activePatternId) }
    val hScroll = rememberScrollState()
    val totalBars = 12
    val rowCount = 6

    Column(modifier = modifier.fillMaxSize().background(palette.bg)) {
        // Header toolbar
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
            Text("PLAYLIST", style = StudioModuleHeaderStyle, color = palette.accent)
            HardwarePillToggle(
                label = if (songMode) "SONG" else "PATTERN",
                active = songMode,
                activeColor = palette.ledGreen,
                onClick = onToggleSongMode
            )
            project.patterns.forEach { pat ->
                val pColor = TrackColors[pat.colorIndex % TrackColors.size]
                HardwarePillToggle(
                    label = pat.name.substringBefore(" •"),
                    active = activePatternId == pat.id,
                    activeColor = pColor,
                    onClick = { activePatternId = pat.id }
                )
            }
        }

        // Bar ruler
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.recessed)
                .padding(vertical = 4.dp)
        ) {
            Box(modifier = Modifier.width(88.dp).padding(horizontal = 8.dp)) {
                Text("TRACK", style = StudioMonoStyle.copy(fontSize = 10.sp), color = palette.textMuted)
            }
            Row(modifier = Modifier.horizontalScroll(hScroll)) {
                for (b in 0 until totalBars) {
                    val isCurrent = if (songMode) b == currentBar else b == (currentStep / 16)
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier
                            .width(64.dp)
                            .height(24.dp)
                            .background(if (isCurrent) palette.accent.copy(alpha = 0.25f) else Color.Transparent)
                            .border(0.5.dp, palette.border)
                            .clickable { onSeekBar(b) }
                            .padding(horizontal = 4.dp)
                    ) {
                        Text(
                            text = "BAR ${b + 1}",
                            style = StudioMonoStyle.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                            color = if (isCurrent) palette.accentBright else palette.textMuted
                        )
                    }
                }
            }
        }

        // Arrangement rows
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(rowCount) { rowIdx ->
                val rowLabels = listOf("Drums Bus", "Melody", "808 / Bass", "Audio Vox", "FX / Risers", "Master Loop")
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().height(56.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier
                            .width(88.dp)
                            .fillMaxHeight()
                            .background(palette.panel)
                            .border(0.75.dp, palette.border)
                            .padding(horizontal = 8.dp)
                    ) {
                        Column {
                            Text(
                                text = "T%02d".format(rowIdx + 1),
                                style = StudioMonoStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                                color = palette.accent
                            )
                            Text(
                                text = rowLabels.getOrElse(rowIdx) { "Track" },
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textSecondary,
                                maxLines = 1
                            )
                        }
                    }

                    Row(modifier = Modifier.horizontalScroll(hScroll)) {
                        for (b in 0 until totalBars) {
                            val clip = project.playlistClips.firstOrNull {
                                it.trackRow == rowIdx && b >= it.startBar && b < it.startBar + it.lengthBars
                            }
                            val clipStart = clip?.startBar == b
                            val clipColor = clip?.let { TrackColors[it.colorIndex % TrackColors.size] }

                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier
                                    .width(64.dp)
                                    .fillMaxHeight()
                                    .background(
                                        if (clip != null && clipColor != null) clipColor.copy(alpha = 0.34f)
                                        else if (b % 4 == 0) palette.panelAlt.copy(alpha = 0.45f)
                                        else palette.bg
                                    )
                                    .border(
                                        width = if (clip != null) 1.dp else 0.5.dp,
                                        color = clipColor ?: palette.border
                                    )
                                    .clickable { onToggleClip(rowIdx, b, activePatternId) }
                                    .padding(horizontal = 4.dp)
                            ) {
                                if (clipStart && clip != null) {
                                    Text(
                                        text = clip.label,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = palette.textPrimary,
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
}
