package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AudioRecordingClip
import com.example.model.FxCategory
import com.example.model.FxPresetCatalog
import com.example.model.InstrumentCatalog
import com.example.model.InstrumentCategory
import com.example.model.LoopLibrary
import com.example.model.LoopTemplate
import com.example.model.SynthParams
import com.example.ui.components.HardwarePillToggle
import com.example.ui.theme.LocalStudioPalette
import com.example.ui.theme.StudioModuleHeaderStyle
import com.example.ui.theme.StudioMonoStyle

@Composable
fun BrowserAndLoopsScreen(
    selectedMixerChannel: Int,
    isRecording: Boolean,
    micInputLevel: Float,
    recordingElapsedMs: Long,
    audioClips: List<AudioRecordingClip>,
    onAuditionPreset: (SynthParams) -> Unit,
    onLoadPresetToTrack: (String) -> Unit,
    onAddTrackWithPreset: (String) -> Unit,
    onApplyFxPreset: (Int, String) -> Unit,
    onApplyLoop: (LoopTemplate) -> Unit,
    onPlayAudioClip: (AudioRecordingClip) -> Unit,
    onRequestMicAndStart: () -> Unit,
    onStopMic: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalStudioPalette.current
    var subTab by remember { mutableIntStateOf(0) } // 0 = 1000 Plugins, 1 = 600 FX, 2 = Loops, 3 = Mic Recorder
    var pluginQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<InstrumentCategory?>(null) }

    var fxQuery by remember { mutableStateOf("") }
    var selectedFxCategory by remember { mutableStateOf<FxCategory?>(null) }

    val filteredPresets = remember(pluginQuery, selectedCategory) {
        InstrumentCatalog.search(pluginQuery, selectedCategory)
    }

    val filteredFx = remember(fxQuery, selectedFxCategory) {
        FxPresetCatalog.search(fxQuery, selectedFxCategory)
    }

    Column(modifier = modifier.fillMaxSize().background(palette.bg)) {
        // Sub-navigation strip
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
            Text("LIBRARY", style = StudioModuleHeaderStyle, color = palette.accent)
            HardwarePillToggle(
                label = "الآلات (${InstrumentCatalog.allPresets.size})",
                active = subTab == 0,
                onClick = { subTab = 0 },
                modifier = Modifier.testTag("subtab_plugins")
            )
            HardwarePillToggle(
                label = "مؤثرات FX (${FxPresetCatalog.allPresets.size})",
                active = subTab == 1,
                activeColor = palette.ledCyan,
                onClick = { subTab = 1 },
                modifier = Modifier.testTag("subtab_fx_library")
            )
            HardwarePillToggle(
                label = "Loops (${LoopLibrary.templates.size})",
                active = subTab == 2,
                activeColor = palette.ledBlue,
                onClick = { subTab = 2 },
                modifier = Modifier.testTag("subtab_loops")
            )
            HardwarePillToggle(
                label = "التسجيل الحي",
                active = subTab == 3,
                activeColor = palette.ledRed,
                onClick = { subTab = 3 },
                modifier = Modifier.testTag("subtab_recorder")
            )
        }

        when (subTab) {
            0 -> {
                OutlinedTextField(
                    value = pluginQuery,
                    onValueChange = { pluginQuery = it },
                    placeholder = { Text("ابحث بين 1,000 آلة وبلقن (عود، 808، Guitar، Lead، Synth)...") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = palette.textMuted) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.accent,
                        unfocusedBorderColor = palette.border,
                        focusedContainerColor = palette.recessed,
                        unfocusedContainerColor = palette.recessed
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("plugin_search_input")
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 2.dp)
                ) {
                    HardwarePillToggle(
                        label = "الكل (${InstrumentCatalog.allPresets.size})",
                        active = selectedCategory == null,
                        onClick = { selectedCategory = null }
                    )
                    InstrumentCategory.entries.forEach { cat ->
                        HardwarePillToggle(
                            label = cat.titleAr,
                            active = selectedCategory == cat,
                            activeColor = Color(cat.colorHex),
                            onClick = { selectedCategory = if (selectedCategory == cat) null else cat }
                        )
                    }
                }

                Text(
                    text = "النتائج: ${filteredPresets.size} بلقن جاهز للعزف المباشر",
                    style = StudioMonoStyle.copy(fontSize = 10.sp),
                    color = palette.textMuted,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.dp)
                )

                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    items(filteredPresets, key = { it.id }) { preset ->
                        val catColor = Color(preset.category.colorHex)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(palette.panel)
                                .border(0.75.dp, palette.border, RoundedCornerShape(6.dp))
                                .clickable { onAuditionPreset(preset.params) }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(4.dp)
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(catColor)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = preset.nameAr,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = palette.textPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${preset.nameEn} • ${preset.engineTag}",
                                    style = StudioMonoStyle.copy(fontSize = 10.sp),
                                    color = palette.textMuted,
                                    maxLines = 1
                                )
                            }
                            IconButton(onClick = { onAuditionPreset(preset.params) }) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = "Preview sound", tint = catColor)
                            }
                            IconButton(onClick = { onLoadPresetToTrack(preset.id) }) {
                                Icon(Icons.Filled.SwapHoriz, contentDescription = "Replace selected channel", tint = palette.textSecondary)
                            }
                            IconButton(
                                onClick = { onAddTrackWithPreset(preset.id) },
                                modifier = Modifier.testTag("add_preset_${preset.id}")
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = "Add channel", tint = palette.accent)
                            }
                        }
                    }
                }
            }

            1 -> {
                val targetChLabel = if (selectedMixerChannel == 0) "MASTER" else "CH %02d".format(selectedMixerChannel)
                OutlinedTextField(
                    value = fxQuery,
                    onValueChange = { fxQuery = it },
                    placeholder = { Text("ابحث بين 600 مؤثر FX (Reverb، Delay، Vocal، Master، Lo-Fi)...") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = palette.textMuted) },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.ledCyan,
                        unfocusedBorderColor = palette.border,
                        focusedContainerColor = palette.recessed,
                        unfocusedContainerColor = palette.recessed
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("fx_search_input")
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 2.dp)
                ) {
                    HardwarePillToggle(
                        label = "الكل (${FxPresetCatalog.allPresets.size})",
                        active = selectedFxCategory == null,
                        activeColor = palette.ledCyan,
                        onClick = { selectedFxCategory = null }
                    )
                    FxCategory.entries.forEach { cat ->
                        HardwarePillToggle(
                            label = cat.titleAr,
                            active = selectedFxCategory == cat,
                            activeColor = Color(cat.colorHex),
                            onClick = { selectedFxCategory = if (selectedFxCategory == cat) null else cat }
                        )
                    }
                }

                Text(
                    text = "النتائج: ${filteredFx.size} مؤثر • التطبيق المباشر على القناة: $targetChLabel",
                    style = StudioMonoStyle.copy(fontSize = 10.sp),
                    color = palette.ledCyan,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.dp)
                )

                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    items(filteredFx, key = { it.id }) { fx ->
                        val catColor = Color(fx.category.colorHex)
                        val activeSlots = fx.slots.count { it.enabled }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(palette.panel)
                                .border(0.75.dp, palette.border, RoundedCornerShape(6.dp))
                                .clickable { onApplyFxPreset(selectedMixerChannel, fx.id) }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                                .testTag("fx_preset_${fx.id}")
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Box(
                                    modifier = Modifier
                                        .width(4.dp)
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(catColor)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(fx.nameAr, style = MaterialTheme.typography.titleSmall, color = palette.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        "${fx.nameEn} • $activeSlots DSP FX • ${fx.category.titleEn}",
                                        style = StudioMonoStyle.copy(fontSize = 10.sp),
                                        color = palette.textMuted,
                                        maxLines = 1
                                    )
                                }
                            }
                            Button(
                                onClick = { onApplyFxPreset(selectedMixerChannel, fx.id) },
                                colors = ButtonDefaults.buttonColors(containerColor = catColor.copy(alpha = 0.22f), contentColor = catColor)
                            ) {
                                Icon(Icons.Filled.AutoFixHigh, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("تطبيق", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }

            2 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(LoopLibrary.templates, key = { it.id }) { loop ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.panel)
                                .border(0.75.dp, palette.border, RoundedCornerShape(8.dp))
                                .padding(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(palette.recessed)
                                        .border(1.dp, palette.ledBlue, RoundedCornerShape(6.dp))
                                ) {
                                    Icon(Icons.Filled.Loop, contentDescription = null, tint = palette.ledBlue)
                                }
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(loop.titleAr, style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
                                    Text(
                                        "${loop.titleEn} • ${loop.genre} • ${loop.bpm} BPM",
                                        style = StudioMonoStyle.copy(fontSize = 10.sp),
                                        color = palette.textMuted
                                    )
                                }
                            }
                            Button(
                                onClick = { onApplyLoop(loop) },
                                colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
                                modifier = Modifier.testTag("apply_loop_${loop.id}")
                            ) {
                                Text("تحميل", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
            }

            3 -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.panel)
                            .border(
                                1.25.dp,
                                if (isRecording) palette.ledRed else palette.border,
                                RoundedCornerShape(10.dp)
                            )
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(if (isRecording) palette.ledRed else palette.textMuted)
                            )
                            Text(
                                text = if (isRecording) "جارٍ التسجيل المباشر..." else "غرفة التسجيل الحي (AudioRecord 44.1kHz)",
                                style = MaterialTheme.typography.titleMedium,
                                color = palette.textPrimary
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Mic, contentDescription = null, tint = if (isRecording) palette.ledRed else palette.textSecondary)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(20.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(palette.recessed)
                                    .border(0.75.dp, palette.border, RoundedCornerShape(4.dp))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(micInputLevel.coerceIn(0f, 1f))
                                        .height(20.dp)
                                        .background(if (micInputLevel > 0.8f) palette.ledRed else palette.ledGreen)
                                )
                            }
                            Text(
                                text = "%02d:%02d".format((recordingElapsedMs / 60000), (recordingElapsedMs / 1000) % 60),
                                style = StudioMonoStyle,
                                color = if (isRecording) palette.ledRed else palette.accentBright
                            )
                        }

                        Button(
                            onClick = { if (isRecording) onStopMic() else onRequestMicAndStart() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isRecording) palette.ledRed else palette.accent,
                                contentColor = Color.White
                            ),
                            modifier = Modifier.testTag("booth_record_button")
                        ) {
                            Icon(
                                if (isRecording) Icons.Filled.Stop else Icons.Filled.FiberManualRecord,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(if (isRecording) "إيقاف وحفظ التسجيل WAV" else "بدء تسجيل الميكروفون")
                        }
                    }

                    Text("التسجيلات المحفوظة (${audioClips.size})", style = MaterialTheme.typography.titleSmall, color = palette.textSecondary)

                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(audioClips, key = { it.id }) { clip ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(palette.panel)
                                    .border(0.75.dp, palette.border, RoundedCornerShape(8.dp))
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(clip.name, style = MaterialTheme.typography.titleSmall, color = palette.textPrimary)
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text("%.1f s".format(clip.durationMs / 1000f), style = StudioMonoStyle, color = palette.accentBright)
                                        IconButton(onClick = { onPlayAudioClip(clip) }) {
                                            Icon(Icons.Filled.PlayArrow, contentDescription = "Play recorded clip", tint = palette.ledGreen)
                                        }
                                    }
                                }
                                Canvas(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(palette.recessed)
                                        .padding(4.dp)
                                ) {
                                    val barW = (size.width / clip.waveformPeaks.size.coerceAtLeast(1)) * 0.7f
                                    val step = size.width / clip.waveformPeaks.size.coerceAtLeast(1)
                                    clip.waveformPeaks.forEachIndexed { idx, p ->
                                        val h = (p.coerceIn(0.08f, 1f) * size.height)
                                        drawRoundRect(
                                            color = palette.accent,
                                            topLeft = Offset(idx * step, (size.height - h) / 2f),
                                            size = Size(barW, h),
                                            cornerRadius = CornerRadius(2f, 2f)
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
}
