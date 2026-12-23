package com.example.ui.screens

import android.net.Uri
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
import com.example.audio.InstalledSoundPack
import com.example.audio.PackDownloadState
import com.example.audio.SoundPackDescriptor
import com.example.model.AudioRecordingClip
import com.example.model.FxCategory
import com.example.model.FxPresetCatalog
import com.example.model.GenreKitPreset
import com.example.model.GlobalGenreCatalog
import com.example.model.InstrumentCatalog
import com.example.model.InstrumentCategory
import com.example.model.LoopLibrary
import com.example.model.LoopTemplate
import com.example.model.MainMusicGenre
import com.example.model.SynthParams
import com.example.model.WorldContinent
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
    onAuditionPresetId: (String) -> Unit = { onAuditionPreset(InstrumentCatalog.findById(it).params) },
    onLoadPresetToTrack: (String) -> Unit,
    onAddTrackWithPreset: (String) -> Unit,
    onApplyFxPreset: (Int, String) -> Unit,
    onPreviewFxPreset: (String) -> Unit = {},
    onApplyLoop: (LoopTemplate) -> Unit,
    onApplyGenreKit: (GenreKitPreset, Boolean) -> Unit = { _, _ -> },
    onPlayAudioClip: (AudioRecordingClip) -> Unit,
    onRequestMicAndStart: () -> Unit,
    onStopMic: () -> Unit,
    activeSoundFontName: String? = null,
    activePackFile: String? = null,
    installedPacks: List<InstalledSoundPack> = emptyList(),
    downloadState: PackDownloadState = PackDownloadState.Idle,
    usedStorageMb: Float = 0f,
    sf2Importing: Boolean = false,
    onDownloadSoundPack: (SoundPackDescriptor) -> Unit = {},
    onCancelSoundPackDownload: () -> Unit = {},
    onActivateSoundPack: (String) -> Unit = {},
    onDeactivateSoundFont: () -> Unit = {},
    onDeleteSoundPack: (String) -> Unit = {},
    onImportLocalSf2: (Uri) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = LocalStudioPalette.current
    var subTab by remember { mutableIntStateOf(0) } // 0 = Global Genres, 1 = 1000 Plugins, 2 = 600 FX, 3 = Loops, 4 = Mic Recorder, 5 = SF2 Library
    var pluginQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<InstrumentCategory?>(null) }

    var fxQuery by remember { mutableStateOf("") }
    var selectedFxCategory by remember { mutableStateOf<FxCategory?>(null) }

    var genreQuery by remember { mutableStateOf("") }
    var selectedMainGenre by remember { mutableStateOf<MainMusicGenre?>(null) }
    var selectedSubGenre by remember { mutableStateOf<String?>(null) }
    var selectedContinent by remember { mutableStateOf(WorldContinent.ALL) }

    val availableSubGenres = remember(selectedMainGenre) {
        GlobalGenreCatalog.subGenresFor(selectedMainGenre)
    }

    val filteredGenreKits = remember(selectedMainGenre, selectedSubGenre, selectedContinent, genreQuery) {
        GlobalGenreCatalog.filter(selectedMainGenre, selectedSubGenre, selectedContinent, genreQuery)
    }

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
                label = "الأنواع العالمية (${GlobalGenreCatalog.kits.size})",
                active = subTab == 0,
                activeColor = palette.accent,
                onClick = { subTab = 0 },
                modifier = Modifier.testTag("subtab_genres")
            )
            HardwarePillToggle(
                label = "الآلات (${InstrumentCatalog.allPresets.size})",
                active = subTab == 1,
                onClick = { subTab = 1 },
                modifier = Modifier.testTag("subtab_plugins")
            )
            HardwarePillToggle(
                label = "مؤثرات FX (${FxPresetCatalog.allPresets.size})",
                active = subTab == 2,
                activeColor = palette.ledCyan,
                onClick = { subTab = 2 },
                modifier = Modifier.testTag("subtab_fx_library")
            )
            HardwarePillToggle(
                label = "Loops (${LoopLibrary.templates.size})",
                active = subTab == 3,
                activeColor = palette.ledBlue,
                onClick = { subTab = 3 },
                modifier = Modifier.testTag("subtab_loops")
            )
            HardwarePillToggle(
                label = "التسجيل الحي",
                active = subTab == 4,
                activeColor = palette.ledRed,
                onClick = { subTab = 4 },
                modifier = Modifier.testTag("subtab_recorder")
            )
            HardwarePillToggle(
                label = if (activeSoundFontName != null) "مكتبة SF2 ●" else "تحميل SF2",
                active = subTab == 5,
                activeColor = palette.ledGreen,
                onClick = { subTab = 5 },
                modifier = Modifier.testTag("subtab_sf2_library")
            )
        }

        when (subTab) {
            0 -> {
                // Hierarchical Global Genre Browser: Genre -> Subgenre -> World Continent -> Search
                OutlinedTextField(
                    value = genreQuery,
                    onValueChange = { genreQuery = it },
                    placeholder = { Text("ابحث عن أي نوع موسيقي (Trap, Drill, Funk, Rock, Afrobeats, K-Pop)...") },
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
                        .testTag("genre_search_input")
                )

                // Tier 1: Main Genre
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 2.dp)
                ) {
                    HardwarePillToggle(
                        label = "كل الأنواع",
                        active = selectedMainGenre == null,
                        onClick = {
                            selectedMainGenre = null
                            selectedSubGenre = null
                        }
                    )
                    MainMusicGenre.entries.forEach { g ->
                        HardwarePillToggle(
                            label = g.titleAr,
                            active = selectedMainGenre == g,
                            activeColor = Color(g.colorHex),
                            onClick = {
                                selectedMainGenre = g
                                selectedSubGenre = null
                            }
                        )
                    }
                }

                // Tier 2: Subgenre cascade (e.g. Trap, Drill, Boom Bap, West Coast, Phonk...)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 2.dp)
                ) {
                    HardwarePillToggle(
                        label = "كل الفروع",
                        active = selectedSubGenre == null,
                        activeColor = palette.ledCyan,
                        onClick = { selectedSubGenre = null }
                    )
                    availableSubGenres.forEach { sub ->
                        HardwarePillToggle(
                            label = sub,
                            active = selectedSubGenre == sub,
                            activeColor = palette.ledCyan,
                            onClick = { selectedSubGenre = sub }
                        )
                    }
                }

                // Tier 3: World Continents
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 10.dp, vertical = 2.dp)
                ) {
                    WorldContinent.entries.forEach { c ->
                        HardwarePillToggle(
                            label = c.titleAr,
                            active = selectedContinent == c,
                            activeColor = palette.ledGreen,
                            onClick = { selectedContinent = c }
                        )
                    }
                }

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    items(filteredGenreKits, key = { it.id }) { kit ->
                        val col = Color(kit.mainGenre.colorHex)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.panel)
                                .border(0.75.dp, palette.border, RoundedCornerShape(8.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(col))
                                    Text(
                                        text = "${kit.titleAr} • ${kit.titleEn}",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = palette.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = "${kit.mainGenre.titleAr} › ${kit.subGenre} • ${kit.continent.titleAr} • ${kit.bpm} BPM • ${kit.stepsByPreset.size} قنوات",
                                    style = StudioMonoStyle.copy(fontSize = 9.sp),
                                    color = palette.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                HardwarePillToggle(
                                    label = "إضافة للـ Rack",
                                    active = true,
                                    activeColor = col,
                                    onClick = { onApplyGenreKit(kit, false) },
                                    modifier = Modifier.testTag("add_genre_${kit.id}")
                                )
                                HardwarePillToggle(
                                    label = "استبدال",
                                    active = false,
                                    activeColor = palette.ledAmber,
                                    onClick = { onApplyGenreKit(kit, true) }
                                )
                            }
                        }
                    }
                }
            }
            1 -> {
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
                                .clickable { onAuditionPresetId(preset.id) }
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
                            IconButton(onClick = { onAuditionPresetId(preset.id) }) {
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

            2 -> {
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                IconButton(
                                    onClick = { onPreviewFxPreset(fx.id) },
                                    modifier = Modifier.testTag("preview_fx_${fx.id}")
                                ) {
                                    Icon(Icons.Filled.PlayArrow, contentDescription = "معاينة المؤثر", tint = catColor)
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
            }

            3 -> {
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

            4 -> {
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

            5 -> {
                SoundFontLibraryPanel(
                    activeSoundFontName = activeSoundFontName,
                    activePackFile = activePackFile,
                    installedPacks = installedPacks,
                    downloadState = downloadState,
                    usedStorageMb = usedStorageMb,
                    sf2Importing = sf2Importing,
                    onDownloadPack = onDownloadSoundPack,
                    onCancelDownload = onCancelSoundPackDownload,
                    onActivatePack = onActivateSoundPack,
                    onDeactivateSoundFont = onDeactivateSoundFont,
                    onDeletePack = onDeleteSoundPack,
                    onImportLocalSf2 = onImportLocalSf2
                )
            }
        }
    }
}
