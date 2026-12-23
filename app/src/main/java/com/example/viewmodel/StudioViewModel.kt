package com.example.viewmodel

import android.app.Application
import android.content.Intent
import android.media.MediaPlayer
import android.net.Uri
import android.view.KeyEvent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.AudioEngine
import com.example.audio.ExportFormat
import com.example.audio.ExportResult
import com.example.audio.LiveAudioRecorder
import com.example.audio.ProjectExporter
import com.example.audio.SampleImportResult
import com.example.audio.SampleImporter
import com.example.audio.Sf2SoundFont
import com.example.audio.SoundPackDescriptor
import com.example.audio.SoundPackManager
import com.example.data.DEFAULT_SHORTCUTS
import com.example.data.DeadlineNotifier
import com.example.data.LocalPreferences
import com.example.data.ProjectStore
import com.example.firebase.StudioAiAction
import com.example.firebase.StudioAiPlan
import com.example.model.AudioRecordingClip
import com.example.model.BackupSnapshot
import com.example.model.DefaultProjectFactory
import com.example.model.FxPresetCatalog
import com.example.model.FxType
import com.example.model.GenreKitPreset
import com.example.model.InstrumentCatalog
import com.example.model.LoopTemplate
import com.example.model.MpcPad
import com.example.model.PianoNote
import com.example.model.PlaylistClip
import com.example.model.ProjectTask
import com.example.model.ScaleType
import com.example.model.ShortcutAction
import com.example.model.StepCell
import com.example.model.StudioProject
import com.example.model.StudioTab
import com.example.model.StudioTrack
import com.example.model.SynthParams
import com.example.model.TaskStage
import com.example.model.TimeLogEntry
import com.example.ui.theme.StudioThemeVariant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

sealed interface ExportUiState {
    data object Idle : ExportUiState
    data class Exporting(val format: ExportFormat) : ExportUiState
    data class Ready(val result: ExportResult) : ExportUiState
    data class Error(val message: String) : ExportUiState
}

class StudioViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = LocalPreferences(application)
    private val store = ProjectStore(application)
    val audioEngine = AudioEngine()
    val recorder = LiveAudioRecorder(application)
    val soundPackManager = SoundPackManager(application)
    private val exporter = ProjectExporter(application, audioEngine)

    private val _activeSoundFontName = MutableStateFlow<String?>(null)
    val activeSoundFontName: StateFlow<String?> = _activeSoundFontName.asStateFlow()

    private val _sf2Importing = MutableStateFlow(false)
    val sf2Importing: StateFlow<Boolean> = _sf2Importing.asStateFlow()

    val themeVariant: StateFlow<StudioThemeVariant> = prefs.themeVariant
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StudioThemeVariant.OBSIDIAN_PRISM)

    val guestMode: StateFlow<Boolean> = prefs.guestMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    val shortcuts: StateFlow<Map<ShortcutAction, Int>> = prefs.shortcuts
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DEFAULT_SHORTCUTS)

    private val _projects = MutableStateFlow<List<StudioProject>>(emptyList())
    val projects: StateFlow<List<StudioProject>> = _projects.asStateFlow()

    private val _activeProject = MutableStateFlow(DefaultProjectFactory.createStarterProject())
    val activeProject: StateFlow<StudioProject> = _activeProject.asStateFlow()

    private val _selectedTrackId = MutableStateFlow("t_oud")
    val selectedTrackId: StateFlow<String> = _selectedTrackId.asStateFlow()

    private val _selectedMixerChannel = MutableStateFlow(5)
    val selectedMixerChannel: StateFlow<Int> = _selectedMixerChannel.asStateFlow()

    private val _activeTab = MutableStateFlow(StudioTab.CHANNEL_RACK)
    val activeTab: StateFlow<StudioTab> = _activeTab.asStateFlow()

    private val _metronomeEnabled = MutableStateFlow(false)
    val metronomeEnabled: StateFlow<Boolean> = _metronomeEnabled.asStateFlow()

    private val _songMode = MutableStateFlow(false)
    val songMode: StateFlow<Boolean> = _songMode.asStateFlow()

    private val _backups = MutableStateFlow<List<BackupSnapshot>>(emptyList())
    val backups: StateFlow<List<BackupSnapshot>> = _backups.asStateFlow()

    private val _exportState = MutableStateFlow<ExportUiState>(ExportUiState.Idle)
    val exportState: StateFlow<ExportUiState> = _exportState.asStateFlow()

    private val _statusToast = MutableStateFlow<String?>(null)
    val statusToast: StateFlow<String?> = _statusToast.asStateFlow()

    private val _showExportSheet = MutableStateFlow(false)
    val showExportSheet: StateFlow<Boolean> = _showExportSheet.asStateFlow()

    private val _showShortcutsDialog = MutableStateFlow(false)
    val showShortcutsDialog: StateFlow<Boolean> = _showShortcutsDialog.asStateFlow()

    private val _showSettingsDialog = MutableStateFlow(false)
    val showSettingsDialog: StateFlow<Boolean> = _showSettingsDialog.asStateFlow()

    private val _timerRunning = MutableStateFlow(true)
    val timerRunning: StateFlow<Boolean> = _timerRunning.asStateFlow()

    private val _sessionSeconds = MutableStateFlow(0L)
    val sessionSeconds: StateFlow<Long> = _sessionSeconds.asStateFlow()

    private val _selectedMpcBank = MutableStateFlow(0)
    val selectedMpcBank: StateFlow<Int> = _selectedMpcBank.asStateFlow()

    private val _mpcLiveRecord = MutableStateFlow(false)
    val mpcLiveRecord: StateFlow<Boolean> = _mpcLiveRecord.asStateFlow()

    private val _mpcQuantize = MutableStateFlow(true)
    val mpcQuantize: StateFlow<Boolean> = _mpcQuantize.asStateFlow()

    private val _mpcNoteRepeatDiv = MutableStateFlow(0) // 0=Off, 4=1/4, 8=1/8, 16=1/16, 32=1/32
    val mpcNoteRepeatDiv: StateFlow<Int> = _mpcNoteRepeatDiv.asStateFlow()

    private val _desktopZoom = MutableStateFlow(1.0f)
    val desktopZoom: StateFlow<Float> = _desktopZoom.asStateFlow()

    private val _sampleImporting = MutableStateFlow(false)
    val sampleImporting: StateFlow<Boolean> = _sampleImporting.asStateFlow()

    private var clipPlayer: MediaPlayer? = null
    private val undoStack = ArrayDeque<StudioProject>()
    private val redoStack = ArrayDeque<StudioProject>()
    private var tapTimestamps = mutableListOf<Long>()

    init {
        // Query native hardware sample rate & low-latency frames-per-buffer BEFORE starting engine
        audioEngine.configureNativeAudio(application)

        viewModelScope.launch {
            val loaded = withContext(Dispatchers.IO) { store.loadAllProjects() }
            _projects.value = loaded
            val initial = loaded.first()
            _activeProject.value = initial
            _selectedTrackId.value = initial.tracks.firstOrNull { !it.effectiveParams().isPercussive }?.id
                ?: initial.tracks.firstOrNull()?.id.orEmpty()
            audioEngine.updateProject(initial)
            // Preload any imported WAV/MP3 pad or track samples & active SF2 bank on background I/O thread
            withContext(Dispatchers.IO) {
                val paths = (initial.mpcPads.mapNotNull { it.samplePath } + initial.tracks.mapNotNull { it.samplePath }).distinct()
                paths.forEach { path ->
                    SampleImporter.loadCachedFile(path, audioEngine.sampleRateHz)?.let { pcm ->
                        audioEngine.registerSample(path, pcm)
                    }
                }
                soundPackManager.getActiveFile()?.let { sf2File ->
                    Sf2SoundFont.open(sf2File).getOrNull()?.let { sf2 ->
                        audioEngine.setActiveSoundFont(sf2)
                        _activeSoundFontName.value = sf2.name
                        prewarmProjectSf2(initial)
                    }
                }
            }
            _backups.value = withContext(Dispatchers.IO) { store.listBackups() }
        }

        // Accurate live session time tracking
        viewModelScope.launch {
            while (true) {
                delay(1000L)
                if (_timerRunning.value) {
                    _sessionSeconds.value += 1L
                    _activeProject.value = _activeProject.value.copy(
                        totalTrackedSeconds = _activeProject.value.totalTrackedSeconds + 1L
                    )
                }
            }
        }

        // Periodic automatic backup every 90 seconds
        viewModelScope.launch {
            while (true) {
                delay(90_000L)
                persistAndBackup("حفظ تلقائي دوري")
            }
        }
    }

    fun selectTab(tab: StudioTab) {
        _activeTab.value = tab
    }

    fun setShowExportSheet(show: Boolean) {
        _showExportSheet.value = show
        if (!show && _exportState.value !is ExportUiState.Exporting) {
            _exportState.value = ExportUiState.Idle
        }
    }

    fun setShowShortcutsDialog(show: Boolean) { _showShortcutsDialog.value = show }
    fun setShowSettingsDialog(show: Boolean) { _showSettingsDialog.value = show }
    fun setGuestMode(enabled: Boolean) { viewModelScope.launch { prefs.setGuestMode(enabled) } }
    fun clearToast() { _statusToast.value = null }
    fun postToast(msg: String) { _statusToast.value = msg }

    fun togglePlayPause() {
        if (audioEngine.isPlaying.value) {
            audioEngine.pause()
        } else {
            val proj = _activeProject.value
            audioEngine.updateProject(proj)
            if (_activeSoundFontName.value != null) {
                viewModelScope.launch(Dispatchers.IO) { prewarmProjectSf2(proj) }
            }
            audioEngine.start()
        }
    }

    fun stopPlayback() {
        audioEngine.stop()
    }

    fun toggleMetronome() {
        val next = !_metronomeEnabled.value
        _metronomeEnabled.value = next
        audioEngine.setMetronome(next)
    }

    fun toggleSongMode() {
        val next = !_songMode.value
        _songMode.value = next
        audioEngine.setSongMode(next)
    }

    fun setBpm(bpm: Int) {
        updateProject(recordUndo = false) { it.copy(bpm = bpm.coerceIn(45, 220)) }
    }

    fun tapTempo() {
        val now = System.currentTimeMillis()
        tapTimestamps.removeAll { now - it > 2500L }
        tapTimestamps.add(now)
        if (tapTimestamps.size >= 2) {
            val intervals = tapTimestamps.zipWithNext { a, b -> b - a }
            val avg = intervals.average()
            if (avg > 150) {
                setBpm((60_000.0 / avg).toInt().coerceIn(50, 220))
            }
        }
    }

    fun setSwing(swing: Float) {
        updateProject(recordUndo = false) { it.copy(swing = swing.coerceIn(0f, 0.45f)) }
    }

    fun setStepCount(steps: Int) {
        updateProject { it.copy(stepCount = steps) }
    }

    fun setScale(root: Int, type: ScaleType) {
        updateProject { it.copy(scaleRoot = root % 12, scaleType = type) }
    }

    fun selectTrack(trackId: String) {
        _selectedTrackId.value = trackId
        _activeProject.value.tracks.firstOrNull { it.id == trackId }?.let {
            _selectedMixerChannel.value = it.mixerChannel
        }
    }

    fun selectMixerChannel(channelIndex: Int) {
        _selectedMixerChannel.value = channelIndex.coerceIn(0, 16)
    }

    fun toggleStep(trackId: String, stepIndex: Int) {
        var previewTrack: StudioTrack? = null
        updateProject { proj ->
            proj.copy(
                tracks = proj.tracks.map { track ->
                    if (track.id != trackId) track
                    else {
                        val updatedSteps = track.steps.toMutableList()
                        val current = updatedSteps[stepIndex]
                        val nextActive = !current.active
                        updatedSteps[stepIndex] = current.copy(active = nextActive)
                        if (nextActive) previewTrack = track
                        track.copy(steps = updatedSteps)
                    }
                }
            )
        }
        previewTrack?.let {
            audioEngine.auditionPreset(it.effectiveParams(), it.effectiveParams().baseMidiNote, 0.85f, it.mixerChannel)
        }
    }

    fun updateTrackMix(trackId: String, volume: Float? = null, pan: Float? = null, muted: Boolean? = null, solo: Boolean? = null) {
        updateProject(recordUndo = false) { proj ->
            proj.copy(
                tracks = proj.tracks.map { t ->
                    if (t.id != trackId) t
                    else t.copy(
                        volume = volume ?: t.volume,
                        pan = pan ?: t.pan,
                        muted = muted ?: t.muted,
                        solo = solo ?: t.solo
                    )
                }
            )
        }
    }

    fun updateTrackSynthParams(trackId: String, params: SynthParams) {
        updateProject(recordUndo = false) { proj ->
            proj.copy(
                tracks = proj.tracks.map { t ->
                    if (t.id == trackId) t.copy(synthOverrides = params) else t
                }
            )
        }
    }

    fun auditionInstrumentPreset(presetId: String) {
        audioEngine.auditionPresetById(presetId)
    }

    fun auditionFxPreset(fxPresetId: String) {
        audioEngine.auditionFxPreset(fxPresetId)
        val fx = FxPresetCatalog.findById(fxPresetId)
        postToast("معاينة FX: ${fx.nameAr}")
    }

    fun downloadSoundPack(pack: SoundPackDescriptor) {
        viewModelScope.launch {
            val res = soundPackManager.downloadPack(pack)
            res.onSuccess { file ->
                activateSoundFontFile(file.name, announce = true)
            }.onFailure { e ->
                postToast(e.localizedMessage ?: "تعذر تحميل مكتبة الأصوات.")
            }
        }
    }

    fun cancelSoundPackDownload() {
        soundPackManager.cancelDownload()
        postToast("تم إلغاء تحميل المكتبة")
    }

    fun activateSoundFontFile(fileName: String, announce: Boolean = true) {
        viewModelScope.launch(Dispatchers.IO) {
            val pack = soundPackManager.installedPacks.value.firstOrNull { it.fileName == fileName }
                ?: run {
                    postToast("الملف غير موجود.")
                    return@launch
                }
            Sf2SoundFont.open(java.io.File(pack.filePath)).onSuccess { sf2 ->
                audioEngine.setActiveSoundFont(sf2)
                soundPackManager.markActiveFile(fileName)
                _activeSoundFontName.value = sf2.name
                prewarmProjectSf2(_activeProject.value)
                if (announce) {
                    postToast("تم تفعيل مكتبة SF2: ${sf2.name} (${sf2.presetCount} آلة)")
                }
            }.onFailure { e ->
                postToast("تعذر فتح ملف SF2: ${e.localizedMessage ?: "تنسيق غير مدعوم"}")
            }
        }
    }

    fun deactivateSoundFont() {
        audioEngine.setActiveSoundFont(null)
        soundPackManager.markActiveFile(null)
        _activeSoundFontName.value = null
        postToast("تم الرجوع إلى محرك التوليف الداخلي (18 محركاً)")
    }

    fun deleteSoundPack(fileName: String) {
        val wasActive = soundPackManager.activePackFile.value == fileName
        if (soundPackManager.deletePack(fileName)) {
            if (wasActive) {
                audioEngine.setActiveSoundFont(null)
                _activeSoundFontName.value = null
            }
            postToast("تم حذف المكتبة لتحرير المساحة")
        }
    }

    fun importSf2FromUri(uri: Uri) {
        _sf2Importing.value = true
        viewModelScope.launch {
            soundPackManager.importLocalSf2(uri).onSuccess { pack ->
                activateSoundFontFile(pack.fileName, announce = true)
            }.onFailure { e ->
                postToast(e.localizedMessage ?: "تعذر استيراد ملف .sf2")
            }
            _sf2Importing.value = false
        }
    }

    private fun prewarmProjectSf2(project: StudioProject) {
        if (_activeSoundFontName.value == null && audioEngine.getActiveSoundFontName() == null) return
        project.tracks.forEach { track ->
            val baseNote = track.effectiveParams().baseMidiNote
            val notes = (track.notes.map { it.midiNote } + baseNote).distinct()
            audioEngine.prewarmPresetZones(track.presetId, notes)
        }
    }

    fun assignPresetToSelectedTrack(presetId: String) {
        val preset = InstrumentCatalog.findById(presetId)
        val tid = _selectedTrackId.value
        updateProject { proj ->
            proj.copy(
                tracks = proj.tracks.map { t ->
                    if (t.id == tid) t.copy(presetId = presetId, name = preset.nameAr, synthOverrides = null) else t
                }
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            audioEngine.prewarmPresetZones(presetId, listOf(preset.params.baseMidiNote))
        }
        audioEngine.auditionPresetById(presetId)
        postToast("تم تحميل: ${preset.nameEn}")
    }

    fun addTrackWithPreset(presetId: String) {
        val preset = InstrumentCatalog.findById(presetId)
        val proj = _activeProject.value
        val nextCh = ((proj.tracks.size) % 16) + 1
        val newTrack = StudioTrack(
            id = "t_${UUID.randomUUID().toString().take(8)}",
            name = preset.nameAr,
            presetId = presetId,
            colorIndex = proj.tracks.size % 12,
            mixerChannel = nextCh,
            volume = 0.82f
        )
        updateProject { it.copy(tracks = it.tracks + newTrack) }
        _selectedTrackId.value = newTrack.id
        viewModelScope.launch(Dispatchers.IO) {
            audioEngine.prewarmPresetZones(presetId, listOf(preset.params.baseMidiNote))
        }
        audioEngine.auditionPresetById(presetId, mixerChannel = nextCh)
        postToast("تمت إضافة قناة: ${preset.nameEn}")
    }

    fun duplicateTrack(trackId: String) {
        val proj = _activeProject.value
        val src = proj.tracks.firstOrNull { it.id == trackId } ?: return
        val copy = src.copy(
            id = "t_${UUID.randomUUID().toString().take(8)}",
            name = "${src.name} (نسخة)",
            mixerChannel = (proj.tracks.size % 16) + 1,
            colorIndex = (src.colorIndex + 1) % 12
        )
        updateProject { it.copy(tracks = it.tracks + copy) }
        _selectedTrackId.value = copy.id
        postToast("تم نسخ القناة: ${src.name}")
    }

    fun deleteTrack(trackId: String) {
        updateProject { it.copy(tracks = it.tracks.filterNot { t -> t.id == trackId }) }
        if (_selectedTrackId.value == trackId) {
            _selectedTrackId.value = _activeProject.value.tracks.firstOrNull()?.id.orEmpty()
        }
        postToast("تم حذف القناة")
    }

    fun clearTrackSteps(trackId: String) {
        updateProject { proj ->
            proj.copy(
                tracks = proj.tracks.map { t ->
                    if (t.id == trackId) t.copy(steps = List(32) { StepCell() }) else t
                }
            )
        }
        postToast("تم مسح خطوات القناة")
    }

    fun randomizeTrackSteps(trackId: String) {
        val track = _activeProject.value.tracks.firstOrNull { it.id == trackId } ?: return
        val rng = kotlin.random.Random(System.currentTimeMillis())
        val preset = InstrumentCatalog.findById(track.presetId)
        val density = when {
            preset.nameEn.contains("HiHat", true) || preset.nameEn.contains("Shaker", true) -> 0.58f
            preset.nameEn.contains("Kick", true) || preset.nameEn.contains("808", true) -> 0.30f
            preset.nameEn.contains("Snare", true) || preset.nameEn.contains("Clap", true) -> 0.22f
            else -> 0.28f
        }
        updateProject { proj ->
            proj.copy(
                tracks = proj.tracks.map { t ->
                    if (t.id != trackId) t
                    else t.copy(
                        steps = List(32) { s ->
                            val isBackbeat = (s % 8 == 4) && (preset.nameEn.contains("Snare", true) || preset.nameEn.contains("Clap", true))
                            val isDownbeat = (s % 16 == 0) && preset.nameEn.contains("Kick", true)
                            val active = isDownbeat || isBackbeat || rng.nextFloat() < density
                            StepCell(active = active, velocity = if (s % 4 == 0) 0.94f else 0.65f + rng.nextFloat() * 0.25f)
                        }
                    )
                }
            )
        }
        postToast("تم توليد إيقاع ذكي للقناة")
    }

    fun applyLoopTemplate(loop: LoopTemplate) {
        updateProject { proj ->
            val newTracks = loop.stepsByPreset.mapIndexed { idx, (presetId, stepsOn) ->
                val preset = InstrumentCatalog.findById(presetId)
                StudioTrack(
                    id = "t_loop_${loop.id}_$idx",
                    name = preset.nameAr,
                    presetId = presetId,
                    colorIndex = idx % 12,
                    mixerChannel = (idx % 16) + 1,
                    volume = 0.82f,
                    steps = List(32) { s ->
                        StepCell(active = s in stepsOn || (s >= 16 && (s - 16) in stepsOn), velocity = if (s % 4 == 0) 0.94f else 0.78f)
                    }
                )
            }
            val melodic = proj.tracks.filter { !it.effectiveParams().isPercussive }.take(2)
            proj.copy(bpm = loop.bpm, tracks = newTracks + melodic)
        }
        postToast("تم تحميل Loop: ${loop.titleAr} (${loop.bpm} BPM)")
    }

    fun applyGenreKit(kit: GenreKitPreset, replaceExisting: Boolean = false) {
        updateProject { proj ->
            val baseOffset = if (replaceExisting) 0 else proj.tracks.size
            val kitTracks = kit.stepsByPreset.mapIndexed { idx, (presetId, stepsOn) ->
                val preset = InstrumentCatalog.findById(presetId)
                StudioTrack(
                    id = "t_g_${kit.id}_${UUID.randomUUID().toString().take(5)}",
                    name = preset.nameEn,
                    presetId = presetId,
                    colorIndex = (baseOffset + idx) % 12,
                    mixerChannel = ((baseOffset + idx) % 16) + 1,
                    volume = 0.84f,
                    steps = List(32) { s ->
                        StepCell(active = s in stepsOn || (s >= 16 && (s - 16) in stepsOn), velocity = if (s % 4 == 0) 0.94f else 0.80f)
                    }
                )
            }
            val updatedTracks = if (replaceExisting) kitTracks else proj.tracks + kitTracks
            val updatedMixer = if (kit.recommendedFxId != null) {
                val fx = FxPresetCatalog.findById(kit.recommendedFxId)
                proj.mixerChannels.map { ch ->
                    if (ch.index == 0) ch.copy(eqLow = fx.eqLow, eqMid = fx.eqMid, eqHigh = fx.eqHigh, fxSlots = fx.slots) else ch
                }
            } else proj.mixerChannels
            proj.copy(
                genre = "${kit.mainGenre.titleEn} / ${kit.subGenre}",
                bpm = kit.bpm,
                swing = kit.swing,
                scaleRoot = kit.scaleRoot,
                scaleType = kit.scaleType,
                tracks = updatedTracks,
                mixerChannels = updatedMixer
            )
        }
        _selectedTrackId.value = _activeProject.value.tracks.lastOrNull()?.id.orEmpty()
        postToast("تم تحميل ${kit.titleAr} (${kit.bpm} BPM) في Channel Rack")
    }

    fun selectMpcBank(bank: Int) {
        _selectedMpcBank.value = bank.coerceIn(0, 3)
    }

    fun toggleMpcLiveRecord() {
        _mpcLiveRecord.value = !_mpcLiveRecord.value
    }

    fun toggleMpcQuantize() {
        _mpcQuantize.value = !_mpcQuantize.value
    }

    fun setMpcNoteRepeat(division: Int) {
        _mpcNoteRepeatDiv.value = division
    }

    fun setDesktopZoom(scale: Float) {
        _desktopZoom.value = scale.coerceIn(0.70f, 1.35f)
    }

    fun triggerMpcPad(pad: MpcPad, velocity: Float = 0.92f) {
        val vel = velocity.coerceIn(0.15f, 1f)
        val cached = pad.samplePath?.let { audioEngine.getCachedSample(it) }
        val proj = _activeProject.value
        val ch = proj.mixerChannels.getOrNull(pad.mixerChannel)
        val anyChSolo = proj.mixerChannels.drop(1).any { it.solo }
        val audible = if (ch == null) true else if (anyChSolo) ch.solo else !ch.muted

        if (audible) {
            if (cached != null) {
                audioEngine.triggerPadSample(
                    pcm = cached,
                    pitchSemitones = pad.pitchSemitones,
                    velocity = vel,
                    mixerChannel = pad.mixerChannel,
                    gain = pad.gain,
                    pan = pad.pan,
                    chokeGroup = pad.chokeGroup,
                    padIndex = pad.index
                )
            } else {
                val baseParams = InstrumentCatalog.findById(pad.presetId).params
                audioEngine.auditionPreset(
                    params = baseParams,
                    midiNote = (pad.midiNote + pad.pitchSemitones.toInt()).coerceIn(24, 96),
                    velocity = vel,
                    mixerChannel = pad.mixerChannel,
                    chokeGroup = pad.chokeGroup,
                    padIndex = pad.index
                )
            }
        }

        // Live-record into active Pattern / Channel Rack (auto-creates synced track if missing!)
        if (_mpcLiveRecord.value && audioEngine.isPlaying.value) {
            val step = audioEngine.currentStep.value.coerceIn(0, proj.stepCount - 1)
            val quantizedStep = if (_mpcQuantize.value) step else step
            updateProject(recordUndo = true) { p ->
                val existing = p.tracks.firstOrNull {
                    (pad.samplePath != null && it.samplePath == pad.samplePath) ||
                        (pad.samplePath == null && it.presetId == pad.presetId && it.name == pad.name)
                }
                if (existing != null) {
                    p.copy(
                        tracks = p.tracks.map { tr ->
                            if (tr.id != existing.id) tr
                            else tr.copy(
                                steps = tr.steps.mapIndexed { idx, cell ->
                                    if (idx == quantizedStep) cell.copy(active = true, velocity = vel) else cell
                                }
                            )
                        }
                    )
                } else {
                    val newSteps = List(32) { idx ->
                        StepCell(active = idx == quantizedStep, velocity = vel)
                    }
                    val newTrack = StudioTrack(
                        id = "mpc_${pad.bank}_${pad.index}_${UUID.randomUUID().toString().take(4)}",
                        name = pad.name,
                        presetId = pad.presetId,
                        colorIndex = pad.colorIndex,
                        mixerChannel = pad.mixerChannel,
                        volume = pad.gain.coerceIn(0f, 1.25f),
                        pan = pad.pan,
                        steps = newSteps,
                        samplePath = pad.samplePath
                    )
                    p.copy(tracks = p.tracks + newTrack)
                }
            }
        }
    }

    fun updateMpcPad(updated: MpcPad) {
        updateProject { proj ->
            proj.copy(
                mpcPads = proj.mpcPads.map { if (it.bank == updated.bank && it.index == updated.index) updated else it }
            )
        }
    }

    fun importSampleToPad(bank: Int, padIndex: Int, uri: Uri) {
        _sampleImporting.value = true
        viewModelScope.launch {
            when (val res = SampleImporter.importFromUri(getApplication(), uri, audioEngine.sampleRateHz)) {
                is SampleImportResult.Success -> {
                    val s = res.sample
                    audioEngine.registerSample(s.filePath, s.pcm)
                    updateProject { proj ->
                        proj.copy(
                            mpcPads = proj.mpcPads.map { p ->
                                if (p.bank == bank && p.index == padIndex) {
                                    p.copy(name = s.name, samplePath = s.filePath, sampleName = s.name)
                                } else p
                            }
                        )
                    }
                    postToast("تم استيراد الصوت: ${s.name} على Pad ${padIndex + 1}")
                }
                is SampleImportResult.Error -> postToast(res.messageAr)
            }
            _sampleImporting.value = false
        }
    }

    fun togglePianoNote(trackId: String, midiNote: Int, startStep: Int, lengthSteps: Int = 2) {
        var added = false
        updateProject { proj ->
            proj.copy(
                tracks = proj.tracks.map { track ->
                    if (track.id != trackId) track
                    else {
                        val existing = track.notes.firstOrNull { it.midiNote == midiNote && it.startStep == startStep }
                        val nextNotes = if (existing != null) {
                            track.notes.filterNot { it.id == existing.id }
                        } else {
                            added = true
                            track.notes + PianoNote("n_${UUID.randomUUID().toString().take(8)}", midiNote, startStep, lengthSteps, 0.86f)
                        }
                        track.copy(notes = nextNotes)
                    }
                }
            )
        }
        if (added) {
            _activeProject.value.tracks.firstOrNull { it.id == trackId }?.let {
                audioEngine.auditionPreset(it.effectiveParams(), midiNote, 0.88f, it.mixerChannel)
            }
        }
    }

    fun stampChord(trackId: String, rootMidi: Int, startStep: Int, minor: Boolean) {
        val intervals = if (minor) listOf(0, 3, 7) else listOf(0, 4, 7)
        updateProject { proj ->
            proj.copy(
                tracks = proj.tracks.map { track ->
                    if (track.id != trackId) track
                    else {
                        val additions = intervals.map { iv ->
                            PianoNote("ch_${UUID.randomUUID().toString().take(8)}", rootMidi + iv, startStep, 4, 0.82f)
                        }
                        track.copy(notes = track.notes + additions)
                    }
                }
            )
        }
        _activeProject.value.tracks.firstOrNull { it.id == trackId }?.let { tr ->
            intervals.forEach { iv -> audioEngine.auditionPreset(tr.effectiveParams(), rootMidi + iv, 0.72f, tr.mixerChannel) }
        }
    }

    fun updateNoteVelocity(trackId: String, noteId: String, velocity: Float) {
        updateProject(recordUndo = false) { proj ->
            proj.copy(
                tracks = proj.tracks.map { t ->
                    if (t.id != trackId) t
                    else t.copy(notes = t.notes.map { n -> if (n.id == noteId) n.copy(velocity = velocity.coerceIn(0.15f, 1f)) else n })
                }
            )
        }
    }

    fun clearTrackNotes(trackId: String) {
        updateProject { proj ->
            proj.copy(tracks = proj.tracks.map { if (it.id == trackId) it.copy(notes = emptyList()) else it })
        }
    }

    fun insertAiMelody(notes: List<PianoNote>) {
        if (notes.isEmpty()) return
        val proj = _activeProject.value
        val targetTrack = proj.tracks.firstOrNull { it.id == _selectedTrackId.value && !it.effectiveParams().isPercussive }
            ?: proj.tracks.firstOrNull { !it.effectiveParams().isPercussive }
            ?: proj.tracks.firstOrNull()
            ?: return
        updateProject { p ->
            p.copy(
                tracks = p.tracks.map { t ->
                    if (t.id == targetTrack.id) t.copy(notes = notes) else t
                }
            )
        }
        _selectedTrackId.value = targetTrack.id
        _activeTab.value = StudioTab.PIANO_ROLL
        notes.firstOrNull()?.let { first ->
            audioEngine.auditionPreset(targetTrack.effectiveParams(), first.midiNote, first.velocity, targetTrack.mixerChannel)
        }
        postToast("تم إدراج ${notes.size} نوتة في ${targetTrack.name}")
    }

    fun auditionNote(midiNote: Int) {
        val track = _activeProject.value.tracks.firstOrNull { it.id == _selectedTrackId.value }
            ?: _activeProject.value.tracks.firstOrNull() ?: return
        audioEngine.auditionPreset(track.effectiveParams(), midiNote, 0.88f, track.mixerChannel)
    }

    fun updateMixerChannel(
        channelIndex: Int,
        volume: Float? = null,
        pan: Float? = null,
        muted: Boolean? = null,
        solo: Boolean? = null,
        eqLow: Float? = null,
        eqMid: Float? = null,
        eqHigh: Float? = null
    ) {
        updateProject(recordUndo = false) { proj ->
            proj.copy(
                mixerChannels = proj.mixerChannels.map { ch ->
                    if (ch.index != channelIndex) ch
                    else ch.copy(
                        volume = volume ?: ch.volume,
                        pan = pan ?: ch.pan,
                        muted = muted ?: ch.muted,
                        solo = solo ?: ch.solo,
                        eqLow = eqLow ?: ch.eqLow,
                        eqMid = eqMid ?: ch.eqMid,
                        eqHigh = eqHigh ?: ch.eqHigh
                    )
                }
            )
        }
    }

    fun toggleFxSlot(channelIndex: Int, fxType: FxType) {
        updateProject(recordUndo = false) { proj ->
            proj.copy(
                mixerChannels = proj.mixerChannels.map { ch ->
                    if (ch.index != channelIndex) ch
                    else ch.copy(
                        fxSlots = ch.fxSlots.map { fx ->
                            if (fx.type == fxType) fx.copy(enabled = !fx.enabled) else fx
                        }
                    )
                }
            )
        }
    }

    fun updateFxSlot(channelIndex: Int, fxType: FxType, wet: Float? = null, paramA: Float? = null, paramB: Float? = null) {
        updateProject(recordUndo = false) { proj ->
            proj.copy(
                mixerChannels = proj.mixerChannels.map { ch ->
                    if (ch.index != channelIndex) ch
                    else ch.copy(
                        fxSlots = ch.fxSlots.map { fx ->
                            if (fx.type != fxType) fx
                            else fx.copy(wetMix = wet ?: fx.wetMix, paramA = paramA ?: fx.paramA, paramB = paramB ?: fx.paramB)
                        }
                    )
                }
            )
        }
    }

    fun applyFxPreset(channelIndex: Int, fxPresetId: String) {
        val fxPreset = FxPresetCatalog.findById(fxPresetId)
        updateProject { proj ->
            proj.copy(
                mixerChannels = proj.mixerChannels.map { ch ->
                    if (ch.index != channelIndex) ch
                    else ch.copy(
                        eqLow = fxPreset.eqLow,
                        eqMid = fxPreset.eqMid,
                        eqHigh = fxPreset.eqHigh,
                        fxSlots = fxPreset.slots
                    )
                }
            )
        }
        postToast("تم تطبيق FX: ${fxPreset.nameAr} على ${if (channelIndex == 0) "MASTER" else "CH %02d".format(channelIndex)}")
    }

    fun applyAiPlan(plan: StudioAiPlan) {
        if (plan.actions.isEmpty()) return
        var shouldPlay: Boolean? = null
        var songModeUpdate: Boolean? = null

        updateProject { initial ->
            var proj = initial
            for (action in plan.actions) {
                proj = when (action) {
                    is StudioAiAction.SetBpm -> proj.copy(bpm = action.bpm.coerceIn(45, 220))
                    is StudioAiAction.SetSwing -> proj.copy(swing = action.swing.coerceIn(0f, 0.45f))
                    is StudioAiAction.SetScale -> proj.copy(scaleRoot = action.root % 12, scaleType = action.scaleType)
                    is StudioAiAction.RenameProject -> proj.copy(title = action.title)
                    is StudioAiAction.AddTrack -> {
                        val preset = InstrumentCatalog.findById(action.presetId)
                        val nextCh = (proj.tracks.size % 16) + 1
                        val newTrack = StudioTrack(
                            id = "ai_${UUID.randomUUID().toString().take(8)}",
                            name = action.name.ifBlank { preset.nameAr },
                            presetId = preset.id,
                            colorIndex = proj.tracks.size % 12,
                            mixerChannel = nextCh,
                            volume = 0.84f,
                            steps = List(32) { idx ->
                                StepCell(active = idx in action.steps || (idx >= 16 && (idx - 16) in action.steps), velocity = if (idx % 4 == 0) 0.94f else 0.78f)
                            },
                            notes = action.notes
                        )
                        _selectedTrackId.value = newTrack.id
                        proj.copy(tracks = proj.tracks + newTrack)
                    }
                    is StudioAiAction.SetTrackSteps -> {
                        val q = action.trackQuery.lowercase()
                        proj.copy(
                            tracks = proj.tracks.map { t ->
                                val matched = q.isEmpty() || t.id.lowercase().contains(q) || t.name.lowercase().contains(q) || t.presetId.lowercase().contains(q)
                                if (!matched) t
                                else t.copy(
                                    steps = List(32) { idx ->
                                        StepCell(active = idx in action.steps || (idx >= 16 && (idx - 16) in action.steps), velocity = if (idx % 4 == 0) 0.95f else 0.78f)
                                    }
                                )
                            }
                        )
                    }
                    is StudioAiAction.ReplaceMelody -> {
                        val q = action.trackQuery.lowercase()
                        val targetId = proj.tracks.firstOrNull {
                            q.isNotEmpty() && (it.id.lowercase().contains(q) || it.name.lowercase().contains(q))
                        }?.id ?: proj.tracks.firstOrNull { !it.effectiveParams().isPercussive }?.id
                            ?: proj.tracks.firstOrNull()?.id
                        proj.copy(
                            tracks = proj.tracks.map { t ->
                                if (t.id == targetId) t.copy(notes = action.notes) else t
                            }
                        )
                    }
                    is StudioAiAction.ApplyFxPreset -> {
                        val fxPreset = FxPresetCatalog.findById(action.fxPresetId)
                        proj.copy(
                            mixerChannels = proj.mixerChannels.map { ch ->
                                if (ch.index != action.channelIndex) ch
                                else ch.copy(eqLow = fxPreset.eqLow, eqMid = fxPreset.eqMid, eqHigh = fxPreset.eqHigh, fxSlots = fxPreset.slots)
                            }
                        )
                    }
                    is StudioAiAction.UpdateMixer -> {
                        proj.copy(
                            mixerChannels = proj.mixerChannels.map { ch ->
                                if (ch.index != action.channelIndex) ch
                                else ch.copy(
                                    volume = action.volume ?: ch.volume,
                                    pan = action.pan ?: ch.pan,
                                    eqLow = action.eqLow ?: ch.eqLow,
                                    eqMid = action.eqMid ?: ch.eqMid,
                                    eqHigh = action.eqHigh ?: ch.eqHigh
                                )
                            }
                        )
                    }
                    is StudioAiAction.AddTask -> {
                        val newTask = ProjectTask(
                            id = "task_${UUID.randomUUID().toString().take(8)}",
                            title = action.title,
                            stage = action.stage
                        )
                        proj.copy(tasks = listOf(newTask) + proj.tasks)
                    }
                    is StudioAiAction.SetPlayback -> {
                        shouldPlay = action.play
                        proj
                    }
                    is StudioAiAction.SetSongMode -> {
                        songModeUpdate = action.enabled
                        proj
                    }
                }
            }
            proj
        }

        songModeUpdate?.let {
            _songMode.value = it
            audioEngine.setSongMode(it)
        }
        when (shouldPlay) {
            true -> if (!audioEngine.isPlaying.value) togglePlayPause()
            false -> stopPlayback()
            null -> {}
        }
        postToast("تم تنفيذ ${plan.actions.size} تعديلات عبر Gemini!")
    }

    fun seekToBar(barIndex: Int) {
        audioEngine.seekToBar(barIndex)
    }

    fun playAudioClip(clip: AudioRecordingClip) {
        try {
            clipPlayer?.release()
            clipPlayer = MediaPlayer().apply {
                setDataSource(clip.filePath)
                prepare()
                start()
                setOnCompletionListener {
                    it.release()
                    if (clipPlayer === it) clipPlayer = null
                }
            }
            postToast("جارٍ تشغيل: ${clip.name}")
        } catch (e: Exception) {
            postToast("تعذر تشغيل التسجيل: ${e.localizedMessage ?: "ملف غير متاح"}")
        }
    }

    fun addPlaylistClip(row: Int, startBar: Int, patternId: Int) {
        val pattern = _activeProject.value.patterns.firstOrNull { it.id == patternId } ?: return
        val existing = _activeProject.value.playlistClips.firstOrNull { it.trackRow == row && it.startBar == startBar }
        updateProject { proj ->
            val next = if (existing != null) {
                proj.playlistClips.filterNot { it.id == existing.id }
            } else {
                proj.playlistClips + PlaylistClip(
                    id = "pl_${UUID.randomUUID().toString().take(8)}",
                    trackRow = row,
                    startBar = startBar,
                    lengthBars = 2,
                    patternId = patternId,
                    label = pattern.name.substringBefore(" •"),
                    colorIndex = pattern.colorIndex
                )
            }
            proj.copy(playlistClips = next)
        }
    }

    fun startMicRecording() {
        val ok = recorder.startRecording { err -> postToast(err) }
        if (ok) postToast("بدأ تسجيل الميكروفون الحي...")
    }

    fun stopMicRecording() {
        viewModelScope.launch {
            val count = _activeProject.value.audioClips.size + 1
            val clip = withContext(Dispatchers.IO) {
                recorder.stopRecordingAndSave("تسجيل صوتي #$count")
            }
            if (clip != null) {
                updateProject { proj ->
                    proj.copy(
                        audioClips = listOf(clip) + proj.audioClips,
                        playlistClips = proj.playlistClips + PlaylistClip(
                            id = "ac_${clip.id}",
                            trackRow = 3,
                            startBar = 0,
                            lengthBars = 2,
                            patternId = 4,
                            label = clip.name,
                            colorIndex = 7,
                            audioClipPath = clip.filePath
                        )
                    )
                }
                postToast("تم حفظ التسجيل وإدراجه في الـ Playlist")
            }
        }
    }

    fun exportProject(format: ExportFormat, bars: Int = 4) {
        _exportState.value = ExportUiState.Exporting(format)
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    exporter.exportProject(_activeProject.value, format, bars)
                }
                _exportState.value = ExportUiState.Ready(result)
            } catch (e: Exception) {
                _exportState.value = ExportUiState.Error(e.localizedMessage ?: "فشل التصدير.")
            }
        }
    }

    fun shareExport(result: ExportResult): Intent = exporter.buildShareIntent(result)

    fun undo() {
        val prev = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(_activeProject.value)
        _activeProject.value = prev
        audioEngine.updateProject(prev)
        persistQuietly(prev)
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(_activeProject.value)
        _activeProject.value = next
        audioEngine.updateProject(next)
        persistQuietly(next)
    }

    fun createNewProject(title: String, genre: String, bpm: Int) {
        val newProj = DefaultProjectFactory.createStarterProject(
            id = "proj_${UUID.randomUUID().toString().take(8)}",
            title = title.ifBlank { "مشروع جديد" }
        ).copy(genre = genre.ifBlank { "Electronic" }, bpm = bpm.coerceIn(50, 220), totalTrackedSeconds = 0L)
        updateProject { newProj }
        viewModelScope.launch(Dispatchers.IO) {
            store.saveProject(newProj)
            _projects.value = store.loadAllProjects()
        }
        postToast("تم إنشاء مشروع: ${newProj.title}")
    }

    fun openProject(project: StudioProject) {
        audioEngine.stop()
        _activeProject.value = project
        _selectedTrackId.value = project.tracks.firstOrNull()?.id.orEmpty()
        audioEngine.updateProject(project)
        _sessionSeconds.value = 0L
        postToast("تم فتح: ${project.title}")
    }

    fun addTask(title: String, stage: TaskStage, priorityHigh: Boolean) {
        if (title.isBlank()) return
        val task = ProjectTask(
            id = "task_${UUID.randomUUID().toString().take(8)}",
            title = title.trim(),
            stage = stage,
            priorityHigh = priorityHigh
        )
        updateProject { it.copy(tasks = listOf(task) + it.tasks) }
    }

    fun toggleTask(taskId: String) {
        updateProject { proj ->
            proj.copy(tasks = proj.tasks.map { if (it.id == taskId) it.copy(completed = !it.completed) else it })
        }
    }

    fun deleteTask(taskId: String) {
        updateProject { proj -> proj.copy(tasks = proj.tasks.filterNot { it.id == taskId }) }
    }

    fun toggleTimer() {
        val wasRunning = _timerRunning.value
        _timerRunning.value = !wasRunning
        if (wasRunning && _sessionSeconds.value >= 10L) {
            val dur = _sessionSeconds.value
            val entry = TimeLogEntry("tl_${System.currentTimeMillis()}", dur, "جلسة عمل تلقائية", System.currentTimeMillis())
            updateProject { it.copy(timeLogs = listOf(entry) + it.timeLogs) }
            _sessionSeconds.value = 0L
            postToast("تم تسجيل جلسة العمل ($dur ث)")
        }
    }

    fun scheduleProjectDeadline(hoursFromNow: Int) {
        val targetMs = System.currentTimeMillis() + hoursFromNow * 3_600_000L
        val proj = _activeProject.value
        updateProject { it.copy(deadlineAtMs = targetMs) }
        DeadlineNotifier.scheduleReminder(getApplication(), proj.id, proj.title, targetMs)
        DeadlineNotifier.showImmediateConfirmation(getApplication(), proj.title)
        postToast("تم جدولة تذكير الموعد النهائي بعد $hoursFromNow ساعة")
    }

    fun saveManualBackup() {
        viewModelScope.launch {
            persistAndBackup("نسخة احتياطية يدوية")
            postToast("تم حفظ نسخة احتياطية للمشروع بنجاح")
        }
    }

    fun restoreBackup(backupId: String) {
        viewModelScope.launch {
            val restored = withContext(Dispatchers.IO) { store.restoreBackup(backupId) }
            if (restored != null) {
                _activeProject.value = restored
                audioEngine.updateProject(restored)
                _projects.value = withContext(Dispatchers.IO) { store.loadAllProjects() }
                postToast("تمت استعادة النسخة الاحتياطية: ${restored.title}")
            }
        }
    }

    fun setThemeVariant(variant: StudioThemeVariant) {
        viewModelScope.launch { prefs.setThemeVariant(variant) }
    }

    fun bindShortcut(action: ShortcutAction, keyCode: Int) {
        viewModelScope.launch { prefs.setShortcut(action, keyCode, shortcuts.value) }
    }

    fun resetShortcuts() {
        viewModelScope.launch { prefs.resetShortcuts() }
    }

    fun handleHardwareKey(keyCode: Int): Boolean {
        val action = shortcuts.value.entries.firstOrNull { it.value == keyCode }?.key ?: return false
        when (action) {
            ShortcutAction.PLAY_PAUSE -> togglePlayPause()
            ShortcutAction.STOP -> stopPlayback()
            ShortcutAction.RECORD -> if (recorder.isRecording.value) stopMicRecording() else startMicRecording()
            ShortcutAction.METRONOME -> toggleMetronome()
            ShortcutAction.UNDO -> undo()
            ShortcutAction.REDO -> redo()
            ShortcutAction.SAVE_BACKUP -> saveManualBackup()
            ShortcutAction.TAB_RACK -> selectTab(StudioTab.CHANNEL_RACK)
            ShortcutAction.TAB_PIANO -> selectTab(StudioTab.PIANO_ROLL)
            ShortcutAction.TAB_MIXER -> selectTab(StudioTab.MIXER)
            ShortcutAction.TAB_PLAYLIST -> selectTab(StudioTab.PLAYLIST)
            ShortcutAction.EXPORT -> setShowExportSheet(true)
        }
        return true
    }

    private fun updateProject(recordUndo: Boolean = true, transform: (StudioProject) -> StudioProject) {
        val current = _activeProject.value
        if (recordUndo) {
            if (undoStack.size > 30) undoStack.removeFirst()
            undoStack.addLast(current)
            redoStack.clear()
        }
        val next = transform(current).copy(updatedAtMs = System.currentTimeMillis())
        _activeProject.value = next
        audioEngine.updateProject(next)
        persistQuietly(next)
    }

    private fun persistQuietly(project: StudioProject) {
        viewModelScope.launch(Dispatchers.IO) {
            store.saveProject(project)
            _projects.value = store.loadAllProjects()
        }
    }

    private suspend fun persistAndBackup(label: String) {
        withContext(Dispatchers.IO) {
            val proj = _activeProject.value
            store.saveProject(proj)
            store.createBackup(proj, label)
            _backups.value = store.listBackups()
            _projects.value = store.loadAllProjects()
        }
    }

    override fun onCleared() {
        super.onCleared()
        clipPlayer?.release()
        clipPlayer = null
        audioEngine.releaseEngine()
    }
}
