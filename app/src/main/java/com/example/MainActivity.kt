package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.ViewTimeline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.firebase.configureAppCheck
import com.example.firebase.signOutUser
import com.example.model.StudioTab
import com.example.ui.components.HardwarePillToggle
import com.example.ui.components.StudioTransportBar
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BrowserAndLoopsScreen
import com.example.ui.screens.ChannelRackScreen
import com.example.ui.screens.CollabAndAiScreen
import com.example.ui.screens.ExportProjectDialog
import com.example.ui.screens.KeyboardShortcutsDialog
import com.example.ui.screens.MixerAndFxScreen
import com.example.ui.screens.MpcPadsScreen
import com.example.ui.screens.PianoRollScreen
import com.example.ui.screens.PlaylistScreen
import com.example.ui.screens.ProjectsAndProductivityScreen
import com.example.ui.screens.ThemeSelectorDialog
import com.example.ui.theme.BlossomStudioTheme
import com.example.ui.theme.LocalStudioPalette
import com.example.viewmodel.CollabAndAiViewModel
import com.example.viewmodel.StudioViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {
    private val studioViewModel: StudioViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Initialize Firebase App Check first before any Compose UI, ViewModels, or AI calls
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        setContent {
            val themeVariant by studioViewModel.themeVariant.collectAsStateWithLifecycle()
            val guestMode by studioViewModel.guestMode.collectAsStateWithLifecycle()

            BlossomStudioTheme(variant = themeVariant) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    val isFirebaseReady = remember { com.example.firebase.isFirebaseInitialized(this@MainActivity) }
                    var currentUser by remember {
                        mutableStateOf(if (isFirebaseReady) runCatching { Firebase.auth.currentUser }.getOrNull() else null)
                    }
                    DisposableEffect(isFirebaseReady) {
                        if (!isFirebaseReady) {
                            onDispose { }
                        } else {
                            val listener = FirebaseAuth.AuthStateListener { auth ->
                                currentUser = auth.currentUser
                            }
                            Firebase.auth.addAuthStateListener(listener)
                            onDispose { Firebase.auth.removeAuthStateListener(listener) }
                        }
                    }

                    val user = currentUser
                    if (user == null && !guestMode) {
                        AuthScreen(
                            onAuthSuccess = {
                                studioViewModel.setGuestMode(false)
                                currentUser = if (isFirebaseReady) runCatching { Firebase.auth.currentUser }.getOrNull() else null
                            },
                            onSkipSignIn = {
                                studioViewModel.setGuestMode(true)
                            }
                        )
                    } else {
                        val sessionKey = user?.uid ?: "guest_local"
                        val isSignedIn = user != null
                        key(sessionKey) {
                            val context = LocalContext.current
                            val collabVm: CollabAndAiViewModel = viewModel(
                                key = sessionKey,
                                factory = CollabAndAiViewModel.factory(context, isSignedIn = isSignedIn)
                            )
                            BlossomStudioApp(
                                viewModel = studioViewModel,
                                collabVm = collabVm,
                                isSignedIn = isSignedIn,
                                userLabel = user?.displayName?.takeIf { it.isNotBlank() } ?: user?.email ?: "وضع الضيف (بدون حساب)",
                                onRequestSignIn = { studioViewModel.setGuestMode(false) }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (event?.repeatCount == 0 && studioViewModel.handleHardwareKey(keyCode)) {
            return true
        }
        return super.onKeyDown(keyCode, event)
    }
}

private val COMPACT_NAV_TABS = listOf(
    StudioTab.CHANNEL_RACK,
    StudioTab.MPC_PADS,
    StudioTab.MIXER,
    StudioTab.BROWSER,
    StudioTab.COLLAB_AI
)

private fun StudioTab.icon(): ImageVector = when (this) {
    StudioTab.CHANNEL_RACK -> Icons.Filled.GridView
    StudioTab.MPC_PADS -> Icons.Filled.Apps
    StudioTab.PIANO_ROLL -> Icons.Filled.Piano
    StudioTab.MIXER -> Icons.Filled.Tune
    StudioTab.PLAYLIST -> Icons.Filled.ViewTimeline
    StudioTab.BROWSER -> Icons.Filled.LibraryMusic
    StudioTab.PROJECTS -> Icons.Filled.Folder
    StudioTab.COLLAB_AI -> Icons.Filled.CloudQueue
}

@Composable
fun BlossomStudioApp(
    viewModel: StudioViewModel,
    collabVm: CollabAndAiViewModel,
    isSignedIn: Boolean,
    userLabel: String? = null,
    onRequestSignIn: () -> Unit = {}
) {
    val context = LocalContext.current
    val palette = LocalStudioPalette.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }

    val project by viewModel.activeProject.collectAsStateWithLifecycle()
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val selectedTrackId by viewModel.selectedTrackId.collectAsStateWithLifecycle()
    val selectedMixerChannel by viewModel.selectedMixerChannel.collectAsStateWithLifecycle()
    val activeTab by viewModel.activeTab.collectAsStateWithLifecycle()
    val isPlaying by viewModel.audioEngine.isPlaying.collectAsStateWithLifecycle()
    val currentStep by viewModel.audioEngine.currentStep.collectAsStateWithLifecycle()
    val currentBar by viewModel.audioEngine.currentBar.collectAsStateWithLifecycle()
    val channelMeters by viewModel.audioEngine.channelMeters.collectAsStateWithLifecycle()
    val waveform by viewModel.audioEngine.waveformBuffer.collectAsStateWithLifecycle()
    val padHitPulses by viewModel.audioEngine.padHitPulses.collectAsStateWithLifecycle()
    val audioTelemetry by viewModel.audioEngine.telemetry.collectAsStateWithLifecycle()
    val selectedMpcBank by viewModel.selectedMpcBank.collectAsStateWithLifecycle()
    val mpcLiveRecord by viewModel.mpcLiveRecord.collectAsStateWithLifecycle()
    val mpcQuantize by viewModel.mpcQuantize.collectAsStateWithLifecycle()
    val mpcNoteRepeatDiv by viewModel.mpcNoteRepeatDiv.collectAsStateWithLifecycle()
    val sampleImporting by viewModel.sampleImporting.collectAsStateWithLifecycle()
    val desktopZoom by viewModel.desktopZoom.collectAsStateWithLifecycle()
    val activeSoundFontName by viewModel.activeSoundFontName.collectAsStateWithLifecycle()
    val sf2Importing by viewModel.sf2Importing.collectAsStateWithLifecycle()
    val activePackFile by viewModel.soundPackManager.activePackFile.collectAsStateWithLifecycle()
    val installedPacks by viewModel.soundPackManager.installedPacks.collectAsStateWithLifecycle()
    val packDownloadState by viewModel.soundPackManager.downloadState.collectAsStateWithLifecycle()
    val usedStorageMb by viewModel.soundPackManager.usedStorageMb.collectAsStateWithLifecycle()
    val isRecording by viewModel.recorder.isRecording.collectAsStateWithLifecycle()
    val micLevel by viewModel.recorder.inputLevel.collectAsStateWithLifecycle()
    val recordingElapsedMs by viewModel.recorder.elapsedMs.collectAsStateWithLifecycle()
    val metronomeEnabled by viewModel.metronomeEnabled.collectAsStateWithLifecycle()
    val songMode by viewModel.songMode.collectAsStateWithLifecycle()
    val backups by viewModel.backups.collectAsStateWithLifecycle()
    val exportState by viewModel.exportState.collectAsStateWithLifecycle()
    val showExportSheet by viewModel.showExportSheet.collectAsStateWithLifecycle()
    val showShortcutsDialog by viewModel.showShortcutsDialog.collectAsStateWithLifecycle()
    val showSettingsDialog by viewModel.showSettingsDialog.collectAsStateWithLifecycle()
    val shortcuts by viewModel.shortcuts.collectAsStateWithLifecycle()
    val themeVariant by viewModel.themeVariant.collectAsStateWithLifecycle()
    val statusToast by viewModel.statusToast.collectAsStateWithLifecycle()
    val collabFeedback by collabVm.feedback.collectAsStateWithLifecycle()
    val timerRunning by viewModel.timerRunning.collectAsStateWithLifecycle()
    val sessionSeconds by viewModel.sessionSeconds.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(statusToast) {
        statusToast?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearToast()
        }
    }

    LaunchedEffect(collabFeedback) {
        collabFeedback?.let {
            snackbarHostState.showSnackbar(it)
            collabVm.clearFeedback()
        }
    }

    BackHandler(enabled = activeTab != StudioTab.CHANNEL_RACK) {
        viewModel.selectTab(StudioTab.CHANNEL_RACK)
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.startMicRecording()
        else viewModel.postToast("يرجى السماح بإذن الميكروفون للتسجيل الحي")
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) viewModel.scheduleProjectDeadline(24)
        else viewModel.postToast("تم حفظ الموعد، فعّل الإشعارات لاستلام التنبيه")
    }

    val requestStartRecording = {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (granted) viewModel.startMicRecording()
        else micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    val requestScheduleDeadline: (Int) -> Unit = { hours ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            if (granted) viewModel.scheduleProjectDeadline(hours)
            else notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.scheduleProjectDeadline(hours)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize().background(palette.bg)) {
        val isWide = maxWidth >= 600.dp

        Scaffold(
            containerColor = palette.bg,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!isWide) {
                    NavigationBar(
                        containerColor = palette.panel,
                        windowInsets = WindowInsets.navigationBars,
                        tonalElevation = 0.dp,
                        modifier = Modifier.border(0.75.dp, palette.border)
                    ) {
                        COMPACT_NAV_TABS.forEach { tab ->
                            val selected = activeTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        tab.icon(),
                                        contentDescription = tab.titleAr,
                                        modifier = Modifier.size(20.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        tab.titleAr,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = palette.accent,
                                    selectedTextColor = palette.accentBright,
                                    indicatorColor = palette.accentDim,
                                    unselectedIconColor = palette.textMuted,
                                    unselectedTextColor = palette.textMuted
                                ),
                                modifier = Modifier.testTag("nav_tab_${tab.name}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    StudioTransportBar(
                        projectTitle = project.title,
                        bpm = project.bpm,
                        swing = project.swing,
                        currentStep = currentStep,
                        isPlaying = isPlaying,
                        isRecording = isRecording,
                        metronomeEnabled = metronomeEnabled,
                        waveform = waveform,
                        telemetry = audioTelemetry,
                        desktopZoom = desktopZoom,
                        onDesktopZoomChange = viewModel::setDesktopZoom,
                        compact = !isWide,
                        onPlayPause = viewModel::togglePlayPause,
                        onStop = viewModel::stopPlayback,
                        onRecordToggle = { if (isRecording) viewModel.stopMicRecording() else requestStartRecording() },
                        onBpmChange = viewModel::setBpm,
                        onTapTempo = viewModel::tapTempo,
                        onToggleMetronome = viewModel::toggleMetronome,
                        onUndo = viewModel::undo,
                        onRedo = viewModel::redo,
                        onExportClick = { viewModel.setShowExportSheet(true) },
                        onShortcutsClick = { viewModel.setShowShortcutsDialog(true) },
                        onThemeClick = { viewModel.setShowSettingsDialog(true) },
                        onCloudClick = { viewModel.selectTab(StudioTab.COLLAB_AI) }
                    )
                }

                if (!isWide) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(palette.recessed)
                            .border(0.5.dp, palette.border)
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        HardwarePillToggle(
                            label = "البيانو • PIANO",
                            active = activeTab == StudioTab.PIANO_ROLL,
                            activeColor = palette.ledGreen,
                            onClick = { viewModel.selectTab(StudioTab.PIANO_ROLL) },
                            modifier = Modifier.testTag("quick_tab_PIANO_ROLL")
                        )
                        HardwarePillToggle(
                            label = "الترتيب • SONG",
                            active = activeTab == StudioTab.PLAYLIST,
                            activeColor = palette.accent,
                            onClick = { viewModel.selectTab(StudioTab.PLAYLIST) },
                            modifier = Modifier.testTag("quick_tab_PLAYLIST")
                        )
                        HardwarePillToggle(
                            label = "المشاريع والمهام",
                            active = activeTab == StudioTab.PROJECTS,
                            activeColor = palette.accent,
                            onClick = { viewModel.selectTab(StudioTab.PROJECTS) },
                            modifier = Modifier.testTag("quick_tab_PROJECTS")
                        )
                        HardwarePillToggle(
                            label = "Gemini Controller",
                            active = activeTab == StudioTab.COLLAB_AI,
                            activeColor = palette.ledCyan,
                            onClick = { viewModel.selectTab(StudioTab.COLLAB_AI) },
                            modifier = Modifier.testTag("quick_tab_COLLAB_AI")
                        )
                    }
                }

                Row(modifier = Modifier.weight(1f).fillMaxSize()) {
                    if (isWide) {
                        NavigationRail(
                            containerColor = palette.panel,
                            modifier = Modifier
                                .fillMaxHeight()
                                .border(0.75.dp, palette.border)
                                .verticalScroll(rememberScrollState())
                                .windowInsetsPadding(WindowInsets.navigationBars)
                        ) {
                            StudioTab.entries.forEach { tab ->
                                val selected = activeTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { viewModel.selectTab(tab) },
                                    icon = { Icon(tab.icon(), contentDescription = tab.titleAr) },
                                    label = {
                                        Text(
                                            tab.titleAr,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = palette.accent,
                                        selectedTextColor = palette.accentBright,
                                        indicatorColor = palette.accentDim,
                                        unselectedIconColor = palette.textMuted,
                                        unselectedTextColor = palette.textMuted
                                    ),
                                    modifier = Modifier.testTag("rail_tab_${tab.name}")
                                )
                            }
                        }
                    }

                    val baseDensity = LocalDensity.current
                    val scaledDensity = remember(baseDensity, desktopZoom) {
                        Density(baseDensity.density * desktopZoom, baseDensity.fontScale)
                    }
                    CompositionLocalProvider(LocalDensity provides scaledDensity) {
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        when (activeTab) {
                            StudioTab.CHANNEL_RACK -> {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    ChannelRackScreen(
                                        project = project,
                                        selectedTrackId = selectedTrackId,
                                        currentStep = currentStep,
                                        isPlaying = isPlaying,
                                        isWideLayout = isWide,
                                        onSelectTrack = viewModel::selectTrack,
                                        onToggleStep = viewModel::toggleStep,
                                        onTrackMixChange = viewModel::updateTrackMix,
                                        onOpenPianoRoll = {
                                            viewModel.selectTrack(it)
                                            viewModel.selectTab(StudioTab.PIANO_ROLL)
                                        },
                                        onOpenBrowser = { viewModel.selectTab(StudioTab.BROWSER) },
                                        onOpenFpcPads = { viewModel.selectTab(StudioTab.MPC_PADS) },
                                        onSetStepCount = viewModel::setStepCount,
                                        onSetSwing = viewModel::setSwing,
                                        onUpdateSynthParams = viewModel::updateTrackSynthParams,
                                        onRandomizeTrack = viewModel::randomizeTrackSteps,
                                        onClearTrackSteps = viewModel::clearTrackSteps,
                                        onDuplicateTrack = viewModel::duplicateTrack,
                                        onDeleteTrack = viewModel::deleteTrack
                                    )
                                }
                            }
                            StudioTab.MPC_PADS -> {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    MpcPadsScreen(
                                        project = project,
                                        selectedBank = selectedMpcBank,
                                        liveRecord = mpcLiveRecord,
                                        quantize = mpcQuantize,
                                        noteRepeatDiv = mpcNoteRepeatDiv,
                                        padHitPulses = padHitPulses,
                                        sampleImporting = sampleImporting,
                                        onSelectBank = viewModel::selectMpcBank,
                                        onToggleLiveRecord = viewModel::toggleMpcLiveRecord,
                                        onToggleQuantize = viewModel::toggleMpcQuantize,
                                        onSetNoteRepeat = viewModel::setMpcNoteRepeat,
                                        onTriggerPad = viewModel::triggerMpcPad,
                                        onUpdatePad = viewModel::updateMpcPad,
                                        onImportSample = viewModel::importSampleToPad
                                    )
                                }
                            }
                            StudioTab.PIANO_ROLL -> {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    PianoRollScreen(
                                        project = project,
                                        selectedTrackId = selectedTrackId,
                                        currentStep = currentStep,
                                        isPlaying = isPlaying,
                                        onSelectTrack = viewModel::selectTrack,
                                        onToggleNote = viewModel::togglePianoNote,
                                        onStampChord = viewModel::stampChord,
                                        onClearNotes = viewModel::clearTrackNotes,
                                        onSetScale = viewModel::setScale,
                                        onAuditionNote = viewModel::auditionNote
                                    )
                                }
                            }
                            StudioTab.MIXER -> {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    MixerAndFxScreen(
                                        project = project,
                                        selectedChannel = selectedMixerChannel,
                                        channelMeters = channelMeters,
                                        isWideLayout = isWide,
                                        onSelectChannel = viewModel::selectMixerChannel,
                                        onUpdateChannel = viewModel::updateMixerChannel,
                                        onToggleFx = viewModel::toggleFxSlot,
                                        onUpdateFx = viewModel::updateFxSlot,
                                        onApplyFxPreset = viewModel::applyFxPreset
                                    )
                                }
                            }
                            StudioTab.PLAYLIST -> {
                                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                    PlaylistScreen(
                                        project = project,
                                        songMode = songMode,
                                        currentStep = currentStep,
                                        currentBar = currentBar,
                                        onToggleSongMode = viewModel::toggleSongMode,
                                        onToggleClip = viewModel::addPlaylistClip,
                                        onSeekBar = viewModel::seekToBar
                                    )
                                }
                            }
                            StudioTab.BROWSER -> {
                                BrowserAndLoopsScreen(
                                    selectedMixerChannel = selectedMixerChannel,
                                    isRecording = isRecording,
                                    micInputLevel = micLevel,
                                    recordingElapsedMs = recordingElapsedMs,
                                    audioClips = project.audioClips,
                                    onAuditionPreset = { viewModel.audioEngine.auditionPreset(it) },
                                    onAuditionPresetId = viewModel::auditionInstrumentPreset,
                                    onLoadPresetToTrack = viewModel::assignPresetToSelectedTrack,
                                    onAddTrackWithPreset = viewModel::addTrackWithPreset,
                                    onApplyFxPreset = viewModel::applyFxPreset,
                                    onPreviewFxPreset = viewModel::auditionFxPreset,
                                    onApplyLoop = viewModel::applyLoopTemplate,
                                    onApplyGenreKit = viewModel::applyGenreKit,
                                    onPlayAudioClip = viewModel::playAudioClip,
                                    onRequestMicAndStart = requestStartRecording,
                                    onStopMic = viewModel::stopMicRecording,
                                    activeSoundFontName = activeSoundFontName,
                                    activePackFile = activePackFile,
                                    installedPacks = installedPacks,
                                    downloadState = packDownloadState,
                                    usedStorageMb = usedStorageMb,
                                    sf2Importing = sf2Importing,
                                    onDownloadSoundPack = viewModel::downloadSoundPack,
                                    onCancelSoundPackDownload = viewModel::cancelSoundPackDownload,
                                    onActivateSoundPack = viewModel::activateSoundFontFile,
                                    onDeactivateSoundFont = viewModel::deactivateSoundFont,
                                    onDeleteSoundPack = viewModel::deleteSoundPack,
                                    onImportLocalSf2 = viewModel::importSf2FromUri
                                )
                            }
                            StudioTab.PROJECTS -> {
                                ProjectsAndProductivityScreen(
                                    activeProject = project,
                                    projects = projects,
                                    backups = backups,
                                    timerRunning = timerRunning,
                                    sessionSeconds = sessionSeconds,
                                    onCreateProject = viewModel::createNewProject,
                                    onOpenProject = viewModel::openProject,
                                    onAddTask = viewModel::addTask,
                                    onToggleTask = viewModel::toggleTask,
                                    onDeleteTask = viewModel::deleteTask,
                                    onToggleTimer = viewModel::toggleTimer,
                                    onScheduleDeadline = requestScheduleDeadline,
                                    onSaveBackup = viewModel::saveManualBackup,
                                    onRestoreBackup = viewModel::restoreBackup
                                )
                            }
                            StudioTab.COLLAB_AI -> {
                                CollabAndAiScreen(
                                    activeProject = project,
                                    collabVm = collabVm,
                                    isSignedIn = isSignedIn,
                                    onRequestSignIn = onRequestSignIn,
                                    onInsertAiMelody = viewModel::insertAiMelody,
                                    onApplyAiPlan = viewModel::applyAiPlan,
                                    onNotify = viewModel::postToast
                                )
                            }
                        }
                    }
                    }
                }
            }
        }

        if (showExportSheet) {
            ExportProjectDialog(
                exportState = exportState,
                onExport = { fmt -> viewModel.exportProject(fmt, bars = 4) },
                onShare = { res ->
                    context.startActivity(Intent.createChooser(viewModel.shareExport(res), "مشاركة التصدير"))
                },
                onDismiss = { viewModel.setShowExportSheet(false) }
            )
        }

        if (showShortcutsDialog) {
            KeyboardShortcutsDialog(
                shortcuts = shortcuts,
                onBindShortcut = viewModel::bindShortcut,
                onReset = viewModel::resetShortcuts,
                onDismiss = { viewModel.setShowShortcutsDialog(false) }
            )
        }

        if (showSettingsDialog) {
            ThemeSelectorDialog(
                current = themeVariant,
                userLabel = userLabel,
                isSignedIn = isSignedIn,
                onSelect = viewModel::setThemeVariant,
                onSignOut = {
                    if (isSignedIn) {
                        signOutUser(credentialManager = credentialManager, scope = scope) {
                            viewModel.setGuestMode(false)
                        }
                    } else {
                        onRequestSignIn()
                    }
                },
                onDismiss = { viewModel.setShowSettingsDialog(false) }
            )
        }
    }
}
