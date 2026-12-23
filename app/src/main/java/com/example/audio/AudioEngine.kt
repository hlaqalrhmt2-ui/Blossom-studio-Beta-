package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.util.Log
import com.example.model.FilterMode
import com.example.model.FxPresetCatalog
import com.example.model.GmTarget
import com.example.model.InstrumentCatalog
import com.example.model.MixerChannel
import com.example.model.SoundFontProgramMapper
import com.example.model.StudioProject
import com.example.model.SynthModel
import com.example.model.SynthParams
import com.example.model.WaveformType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

const val STUDIO_SAMPLE_RATE = 44100

data class AudioTelemetry(
    val sampleRateHz: Int = DEFAULT_STUDIO_SAMPLE_RATE,
    val bufferFrames: Int = 256,
    val latencyMs: Float = 11.6f,
    val dspCpuPercent: Int = 0,
    val activeVoices: Int = 0,
    val lowLatencyMode: Boolean = false
)

/**
 * Lock-free fixed-capacity ring buffer carrying real-time trigger commands from UI/ViewModel
 * threads to the audio render thread without locks or heap allocation.
 */
private class AudioCommandRing(capacityPow2: Int = 256) {
    private val mask = capacityPow2 - 1
    private val writeIdx = AtomicInteger(0)
    private val readIdx = AtomicInteger(0)

    class Slot {
        @Volatile var kind: Int = 0 // 1 = synth, 2 = sample, 3 = choke, 4 = stop_all
        @Volatile var params: SynthParams? = null
        @Volatile var samplePcm: FloatArray? = null
        @Volatile var midiNote: Float = 60f
        @Volatile var velocity: Float = 0.85f
        @Volatile var mixerChannel: Int = 1
        @Volatile var gain: Float = 0.85f
        @Volatile var pan: Float = 0f
        @Volatile var holdSamples: Int = 12000
        @Volatile var chokeGroup: Int = 0
        @Volatile var padIndex: Int = -1
        @Volatile var pitchSemis: Float = 0f
        @Volatile var loopStart: Int = -1
        @Volatile var loopEnd: Int = -1
        @Volatile var releaseSec: Float = 0.12f
    }

    private val slots = Array(capacityPow2) { Slot() }

    fun pushSynth(
        params: SynthParams,
        midiNote: Float,
        velocity: Float,
        mixerChannel: Int,
        gain: Float,
        pan: Float,
        holdSamples: Int,
        chokeGroup: Int = 0,
        padIndex: Int = -1
    ): Boolean {
        val w = writeIdx.get()
        val r = readIdx.get()
        if (w - r >= slots.size) return false
        val s = slots[w and mask]
        s.kind = 1
        s.params = params
        s.samplePcm = null
        s.midiNote = midiNote
        s.velocity = velocity
        s.mixerChannel = mixerChannel
        s.gain = gain
        s.pan = pan
        s.holdSamples = holdSamples
        s.chokeGroup = chokeGroup
        s.padIndex = padIndex
        writeIdx.lazySet(w + 1)
        return true
    }

    fun pushSample(
        pcm: FloatArray,
        pitchSemis: Float,
        velocity: Float,
        mixerChannel: Int,
        gain: Float,
        pan: Float,
        chokeGroup: Int = 0,
        padIndex: Int = -1,
        loopStart: Int = -1,
        loopEnd: Int = -1,
        holdSamples: Int = Int.MAX_VALUE / 2,
        releaseSec: Float = 0.12f
    ): Boolean {
        val w = writeIdx.get()
        val r = readIdx.get()
        if (w - r >= slots.size) return false
        val s = slots[w and mask]
        s.kind = 2
        s.params = null
        s.samplePcm = pcm
        s.pitchSemis = pitchSemis
        s.velocity = velocity
        s.mixerChannel = mixerChannel
        s.gain = gain
        s.pan = pan
        s.chokeGroup = chokeGroup
        s.padIndex = padIndex
        s.loopStart = loopStart
        s.loopEnd = loopEnd
        s.holdSamples = holdSamples
        s.releaseSec = releaseSec
        writeIdx.lazySet(w + 1)
        return true
    }

    fun pushChoke(chokeGroup: Int) {
        val w = writeIdx.get()
        val r = readIdx.get()
        if (w - r >= slots.size) return
        val s = slots[w and mask]
        s.kind = 3
        s.chokeGroup = chokeGroup
        writeIdx.lazySet(w + 1)
    }

    fun pushStopAll() {
        val w = writeIdx.get()
        val r = readIdx.get()
        if (w - r >= slots.size) return
        val s = slots[w and mask]
        s.kind = 4
        writeIdx.lazySet(w + 1)
    }

    inline fun drain(handler: (Slot) -> Unit) {
        var r = readIdx.get()
        val w = writeIdx.get()
        while (r < w) {
            handler(slots[r and mask])
            r++
        }
        readIdx.lazySet(r)
    }
}

/**
 * Zero-glitch real-time stereo audio engine:
 * - Native hardware sample-rate & burst detection (44.1 / 48 kHz)
 * - Low-latency AudioTrack (PERFORMANCE_MODE_LOW_LATENCY) with safe automatic fallback
 * - Pre-allocated 64-voice pool with Choke Groups (zero GC allocations per sample!)
 * - Lock-free SPSC command ring buffer & atomic double-buffered project snapshot
 * - Throttled 30–40 fps UI telemetry (peak meters, pad hit flashes, CPU load, voice count)
 */
class AudioEngine {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var renderJob: Job? = null

    @Volatile
    var sampleRateHz: Int = DEFAULT_STUDIO_SAMPLE_RATE
        private set
    @Volatile
    private var nativeFramesPerBuffer: Int = 256

    private val snapshotRef = AtomicReference<StudioProject?>(null)
    private val playingRef = AtomicBoolean(false)
    private val metronomeRef = AtomicBoolean(false)
    private val songModeRef = AtomicBoolean(false)
    private val sampleCounter = AtomicLong(0L)
    private val lastTriggeredStep = AtomicInteger(-1)

    private val cmdRing = AudioCommandRing(256)
    private val voicePool = Array(64) { SynthVoice(sampleRateHz) }
    private val fxProcessors = Array(17) { ChannelFxProcessor(sampleRateHz) }
    private var voiceAgeCounter = 0L

    // Cached decoded PCM one-shots keyed by sample file path
    private val sampleCache = ConcurrentHashMap<String, FloatArray>()

    // Optional active multi-sampled SoundFont 2 (`.sf2`) bank
    @Volatile
    private var activeSoundFont: Sf2SoundFont? = null
    private val gmTargetCache: Map<String, GmTarget> by lazy {
        InstrumentCatalog.allPresets.associate { it.id to SoundFontProgramMapper.mapPreset(it) }
    }

    // Temporary FX preview override routed strictly on channel 16 (never alters user mix!)
    @Volatile
    private var fxPreviewChannel: MixerChannel? = null
    private val fxPreviewFramesLeft = AtomicInteger(0)
    private var fxPreviewJob: Job? = null

    // Throttled UI state flows
    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _currentStep = MutableStateFlow(0)
    val currentStep: StateFlow<Int> = _currentStep.asStateFlow()

    private val _currentBar = MutableStateFlow(0)
    val currentBar: StateFlow<Int> = _currentBar.asStateFlow()

    private val _channelMeters = MutableStateFlow(FloatArray(17))
    val channelMeters: StateFlow<FloatArray> = _channelMeters.asStateFlow()

    private val _masterStereo = MutableStateFlow(0f to 0f)
    val masterStereo: StateFlow<Pair<Float, Float>> = _masterStereo.asStateFlow()

    private val _waveformBuffer = MutableStateFlow(FloatArray(64))
    val waveformBuffer: StateFlow<FloatArray> = _waveformBuffer.asStateFlow()

    private val _padHitPulses = MutableStateFlow(FloatArray(16))
    val padHitPulses: StateFlow<FloatArray> = _padHitPulses.asStateFlow()

    private val _telemetry = MutableStateFlow(AudioTelemetry())
    val telemetry: StateFlow<AudioTelemetry> = _telemetry.asStateFlow()

    private val padPulseRaw = FloatArray(16)
    private val metronomeClickParams = SynthParams(
        waveform = WaveformType.SINE,
        attackSec = 0.001f,
        decaySec = 0.038f,
        sustainLevel = 0f,
        releaseSec = 0.015f,
        filterCutoffHz = 3600f,
        filterMode = FilterMode.LOW_PASS,
        isPercussive = true
    )

    private var rngSeed = 0x12345678

    /**
     * Queries Android hardware native output sample rate and frames-per-buffer burst size.
     */
    fun configureNativeAudio(context: Context) {
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            val srProp = am.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull()
            val fpbProp = am.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)?.toIntOrNull()
            if (srProp != null && srProp in listOf(44100, 48000)) {
                sampleRateHz = srProp
            }
            if (fpbProp != null && fpbProp in 64..2048) {
                nativeFramesPerBuffer = fpbProp
            }
            voicePool.forEach { it.setSampleRate(sampleRateHz) }
            fxProcessors.forEach { it.setSampleRate(sampleRateHz) }
            _telemetry.value = _telemetry.value.copy(
                sampleRateHz = sampleRateHz,
                bufferFrames = nativeFramesPerBuffer,
                latencyMs = (nativeFramesPerBuffer * 2f * 1000f) / sampleRateHz
            )
        } catch (e: Exception) {
            Log.w("AudioEngine", "Using default audio config: ${e.message}")
        }
    }

    fun registerSample(filePath: String, pcm: FloatArray) {
        sampleCache[filePath] = pcm
    }

    fun getCachedSample(filePath: String): FloatArray? = sampleCache[filePath]

    fun setActiveSoundFont(sf2: Sf2SoundFont?) {
        val previous = activeSoundFont
        activeSoundFont = sf2
        if (previous != null && previous !== sf2) {
            runCatching { previous.close() }
        }
    }

    fun getActiveSoundFontName(): String? = activeSoundFont?.name

    /**
     * Pre-warms SoundFont 2 PCM slices off the real-time render thread so playback stays 100%
     * lock-free and zero-I/O.
     */
    fun prewarmPresetZones(presetId: String, midiNotes: Collection<Int>) {
        val sf2 = activeSoundFont ?: return
        val target = gmTargetCache[presetId] ?: return
        val bank = if (target.isDrum) 128 else 0
        if (target.isDrum) {
            sf2.resolveAndCacheZone(bank, target.program, target.drumNote, 108, sampleRateHz)
        } else {
            midiNotes.distinct().forEach { note ->
                sf2.resolveAndCacheZone(bank, target.program, note, 108, sampleRateHz)
            }
        }
    }

    private fun lookupSf2ZoneLockFree(presetId: String, midiNote: Int, velocity: Float): Sf2ResolvedZone? {
        val sf2 = activeSoundFont ?: return null
        val target = gmTargetCache[presetId] ?: return null
        val bank = if (target.isDrum) 128 else 0
        val note = if (target.isDrum) target.drumNote else midiNote
        return sf2.lookupCachedZone(bank, target.program, note, (velocity * 127f).roundToInt())
    }

    fun updateProject(project: StudioProject) {
        snapshotRef.set(project)
    }

    fun setMetronome(enabled: Boolean) {
        metronomeRef.set(enabled)
    }

    fun setSongMode(enabled: Boolean) {
        songModeRef.set(enabled)
    }

    fun start() {
        if (playingRef.getAndSet(true)) return
        _isPlaying.value = true
        ensureLoopRunning()
    }

    fun pause() {
        playingRef.set(false)
        _isPlaying.value = false
    }

    fun stop() {
        playingRef.set(false)
        _isPlaying.value = false
        sampleCounter.set(0L)
        lastTriggeredStep.set(-1)
        _currentStep.value = 0
        _currentBar.value = 0
        cmdRing.pushStopAll()
        fxProcessors.forEach { it.reset() }
    }

    fun seekToBar(barIndex: Int) {
        val proj = snapshotRef.get() ?: return
        val bpm = proj.bpm.coerceIn(40, 240)
        val samplesPerStep = (sampleRateHz * 60.0 / (bpm * 4.0)).toLong().coerceAtLeast(256L)
        val safeBar = barIndex.coerceAtLeast(0)
        sampleCounter.set(safeBar * 16L * samplesPerStep)
        lastTriggeredStep.set(-1)
        _currentBar.value = safeBar
        _currentStep.value = 0
    }

    fun auditionPreset(
        params: SynthParams,
        midiNote: Int = params.baseMidiNote,
        velocity: Float = 0.85f,
        mixerChannel: Int = 1,
        chokeGroup: Int = 0,
        padIndex: Int = -1
    ) {
        ensureLoopRunning()
        val hold = if (params.isPercussive) {
            (sampleRateHz * 0.24f).toInt()
        } else {
            (sampleRateHz * 0.38f).toInt()
        }
        cmdRing.pushSynth(
            params = params,
            midiNote = midiNote.toFloat(),
            velocity = velocity,
            mixerChannel = mixerChannel.coerceIn(1, 16),
            gain = 0.85f,
            pan = 0f,
            holdSamples = hold,
            chokeGroup = chokeGroup,
            padIndex = padIndex
        )
        if (padIndex in 0..15) {
            padPulseRaw[padIndex] = 1f
        }
    }

    /**
     * Auditions a plugin by preset ID: uses the active `.sf2` multi-sample bank when loaded,
     * otherwise uses the upgraded 18 real-time physical synthesis engines. Plays a rich triad
     * chord on sustaining melodic instruments so their true timbre shines immediately.
     */
    fun auditionPresetById(
        presetId: String,
        midiNote: Int? = null,
        velocity: Float = 0.86f,
        mixerChannel: Int = 1,
        playChordIfMelodic: Boolean = true
    ) {
        ensureLoopRunning()
        val preset = InstrumentCatalog.findById(presetId)
        val baseNote = midiNote ?: preset.params.baseMidiNote
        val isChordModel = playChordIfMelodic && !preset.params.isPercussive && preset.params.synthModel in CHORD_PREVIEW_MODELS
        val notes = if (isChordModel) listOf(baseNote, baseNote + 4, baseNote + 7) else listOf(baseNote)
        val sf2 = activeSoundFont

        if (sf2 != null) {
            scope.launch(Dispatchers.IO) {
                val target = gmTargetCache[presetId] ?: SoundFontProgramMapper.mapPreset(preset)
                val bank = if (target.isDrum) 128 else 0
                val hold = if (target.isDrum) (sampleRateHz * 0.45f).toInt() else (sampleRateHz * 0.65f).toInt()
                var anyPlayed = false
                notes.forEachIndexed { idx, n ->
                    val resolvedNote = if (target.isDrum) target.drumNote else n
                    val zone = sf2.resolveAndCacheZone(bank, target.program, resolvedNote, (velocity * 127f).roundToInt(), sampleRateHz)
                    if (zone != null) {
                        anyPlayed = true
                        cmdRing.pushSample(
                            pcm = zone.pcm,
                            pitchSemis = zone.pitchSemitones,
                            velocity = (velocity * if (notes.size > 1) 0.72f else 0.95f),
                            mixerChannel = mixerChannel.coerceIn(1, 16),
                            gain = 0.88f,
                            pan = if (notes.size > 1) (idx - 1) * 0.25f else 0f,
                            loopStart = zone.loopStart,
                            loopEnd = zone.loopEnd,
                            holdSamples = hold,
                            releaseSec = zone.releaseSec
                        )
                    }
                }
                if (!anyPlayed) {
                    val holdSynth = if (preset.params.isPercussive) (sampleRateHz * 0.26f).toInt() else (sampleRateHz * 0.55f).toInt()
                    notes.forEachIndexed { idx, n ->
                        cmdRing.pushSynth(
                            params = preset.params,
                            midiNote = n.toFloat(),
                            velocity = velocity * if (notes.size > 1) 0.72f else 1f,
                            mixerChannel = mixerChannel.coerceIn(1, 16),
                            gain = 0.88f,
                            pan = if (notes.size > 1) (idx - 1) * 0.24f else 0f,
                            holdSamples = holdSynth
                        )
                    }
                }
            }
            return
        }

        val holdSynth = if (preset.params.isPercussive) (sampleRateHz * 0.26f).toInt() else (sampleRateHz * 0.55f).toInt()
        notes.forEachIndexed { idx, n ->
            cmdRing.pushSynth(
                params = preset.params,
                midiNote = n.toFloat(),
                velocity = velocity * if (notes.size > 1) 0.72f else 1f,
                mixerChannel = mixerChannel.coerceIn(1, 16),
                gain = 0.88f,
                pan = if (notes.size > 1) (idx - 1) * 0.24f else 0f,
                holdSamples = holdSynth
            )
        }
    }

    /**
     * Plays a crisp 2-beat drum + piano chord preview routed through channel 16 loaded with
     * the exact EQ and DSP FX slots of [fxPresetId], without mutating the user's mixer settings.
     */
    fun auditionFxPreset(fxPresetId: String) {
        ensureLoopRunning()
        val fxPreset = FxPresetCatalog.findById(fxPresetId)
        fxPreviewChannel = MixerChannel(
            index = 16,
            label = "FX_PREV",
            volume = 0.90f,
            pan = 0f,
            eqLow = fxPreset.eqLow,
            eqMid = fxPreset.eqMid,
            eqHigh = fxPreset.eqHigh,
            fxSlots = fxPreset.slots
        )
        fxPreviewFramesLeft.set((sampleRateHz * 2.4f).toInt())
        fxProcessors[16].reset()

        fxPreviewJob?.cancel()
        fxPreviewJob = scope.launch {
            val kick = InstrumentCatalog.findById("drum_2").params
            val snare = InstrumentCatalog.findById("drum_8").params
            val piano = InstrumentCatalog.findById("key_1").params
            val hold = (sampleRateHz * 0.45f).toInt()

            cmdRing.pushSynth(kick, 36f, 0.92f, 16, 0.92f, 0f, (sampleRateHz * 0.22f).toInt())
            listOf(60f, 64f, 67f).forEachIndexed { i, n ->
                cmdRing.pushSynth(piano, n, 0.72f, 16, 0.78f, (i - 1) * 0.25f, hold)
            }
            kotlinx.coroutines.delay(340L)
            cmdRing.pushSynth(snare, 38f, 0.88f, 16, 0.85f, 0f, (sampleRateHz * 0.20f).toInt())
            kotlinx.coroutines.delay(340L)
            cmdRing.pushSynth(kick, 36f, 0.90f, 16, 0.90f, 0f, (sampleRateHz * 0.22f).toInt())
            listOf(62f, 65f, 69f).forEachIndexed { i, n ->
                cmdRing.pushSynth(piano, n, 0.72f, 16, 0.78f, (i - 1) * 0.25f, hold)
            }
        }
    }

    fun triggerPadSample(
        pcm: FloatArray,
        pitchSemitones: Float = 0f,
        velocity: Float = 0.9f,
        mixerChannel: Int = 1,
        gain: Float = 0.9f,
        pan: Float = 0f,
        chokeGroup: Int = 0,
        padIndex: Int = -1
    ) {
        ensureLoopRunning()
        cmdRing.pushSample(
            pcm = pcm,
            pitchSemis = pitchSemitones,
            velocity = velocity,
            mixerChannel = mixerChannel.coerceIn(1, 16),
            gain = gain,
            pan = pan,
            chokeGroup = chokeGroup,
            padIndex = padIndex
        )
        if (padIndex in 0..15) {
            padPulseRaw[padIndex] = 1f
        }
    }

    fun releaseEngine() {
        playingRef.set(false)
        fxPreviewJob?.cancel()
        fxPreviewJob = null
        renderJob?.cancel()
        renderJob = null
        cmdRing.pushStopAll()
        val sf2 = activeSoundFont
        activeSoundFont = null
        if (sf2 != null) runCatching { sf2.close() }
    }

    private fun ensureLoopRunning() {
        if (renderJob == null || renderJob?.isActive == false) {
            startAudioLoop()
        }
    }

    private fun allocateVoice(chokeGroup: Int): SynthVoice {
        if (chokeGroup > 0) {
            for (v in voicePool) {
                if (v.active && v.chokeGroup == chokeGroup) {
                    v.startChoke()
                }
            }
        }
        var oldestIdx = 0
        var oldestAge = Long.MAX_VALUE
        for (i in voicePool.indices) {
            val v = voicePool[i]
            if (!v.active) return v
            if (v.triggerAge < oldestAge) {
                oldestAge = v.triggerAge
                oldestIdx = i
            }
        }
        return voicePool[oldestIdx]
    }

    private fun startAudioLoop() {
        renderJob = scope.launch {
            val sr = sampleRateHz
            val framesPerBlock = nativeFramesPerBuffer.coerceIn(128, 512)
            val minBuf = AudioTrack.getMinBufferSize(
                sr,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(framesPerBlock * 4 * 2)

            var lowLatencyOk = false
            val audioTrack = try {
                val builder = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sr)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build()
                    )
                    .setBufferSizeInBytes(max(minBuf, framesPerBlock * 8))
                    .setTransferMode(AudioTrack.MODE_STREAM)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                    lowLatencyOk = true
                }
                builder.build().also { it.play() }
            } catch (e: Exception) {
                Log.w("AudioEngine", "AudioTrack unavailable (headless test env): ${e.message}")
                null
            }

            // Pre-allocated scratch buffers (ZERO allocations inside render loop!)
            val pcm = ShortArray(framesPerBlock * 2)
            val chL = FloatArray(17)
            val chR = FloatArray(17)
            val chPeak = FloatArray(17)
            val meterSmooth = FloatArray(17)
            val waveSnap = FloatArray(64)
            val padSnap = FloatArray(16)
            val blockBudgetNs = (framesPerBlock * 1_000_000_000L) / sr
            var uiTick = 0
            var fadeMaster = 1f
            var smoothedCpu = 0f

            _telemetry.value = AudioTelemetry(
                sampleRateHz = sr,
                bufferFrames = framesPerBlock,
                latencyMs = (max(minBuf / 4, framesPerBlock * 2) * 1000f) / sr,
                dspCpuPercent = 0,
                activeVoices = 0,
                lowLatencyMode = lowLatencyOk
            )

            try {
                while (isActive) {
                    val startNs = System.nanoTime()
                    val proj = snapshotRef.get()
                    val isNowPlaying = playingRef.get()

                    // 1. Drain lock-free command queue
                    cmdRing.drain { cmd ->
                        when (cmd.kind) {
                            1 -> {
                                val p = cmd.params
                                if (p != null) {
                                    val v = allocateVoice(cmd.chokeGroup)
                                    v.triggerSynth(
                                        params = p,
                                        midiNote = cmd.midiNote,
                                        velocity = cmd.velocity,
                                        mixerChannel = cmd.mixerChannel,
                                        trackGain = cmd.gain,
                                        trackPan = cmd.pan,
                                        holdSamples = cmd.holdSamples,
                                        age = ++voiceAgeCounter,
                                        chokeGroup = cmd.chokeGroup,
                                        padIndex = cmd.padIndex
                                    )
                                }
                            }
                            2 -> {
                                val buf = cmd.samplePcm
                                if (buf != null) {
                                    val v = allocateVoice(cmd.chokeGroup)
                                    v.triggerSample(
                                        pcm = buf,
                                        samplePitchSemitones = cmd.pitchSemis,
                                        velocity = cmd.velocity,
                                        mixerChannel = cmd.mixerChannel,
                                        trackGain = cmd.gain,
                                        trackPan = cmd.pan,
                                        age = ++voiceAgeCounter,
                                        chokeGroup = cmd.chokeGroup,
                                        padIndex = cmd.padIndex,
                                        loopStart = cmd.loopStart,
                                        loopEnd = cmd.loopEnd,
                                        holdSamples = cmd.holdSamples,
                                        releaseSec = cmd.releaseSec
                                    )
                                }
                            }
                            3 -> {
                                for (v in voicePool) {
                                    if (v.active && v.chokeGroup == cmd.chokeGroup) v.startChoke()
                                }
                            }
                            4 -> {
                                for (v in voicePool) v.startChoke()
                            }
                        }
                    }

                    // 2. Sample-accurate sequencer scheduling
                    if (proj != null && isNowPlaying) {
                        val bpm = proj.bpm.coerceIn(40, 240)
                        val samplesPerStep = (sr * 60.0 / (bpm * 4.0)).toLong().coerceAtLeast(256L)
                        val stepCount = proj.stepCount.coerceIn(8, 32)
                        val inSongMode = songModeRef.get()
                        val songTotalBars = if (inSongMode && proj.playlistClips.isNotEmpty()) {
                            var maxEnd = 4
                            for (i in proj.playlistClips.indices) {
                                val c = proj.playlistClips[i]
                                val end = c.startBar + c.lengthBars
                                if (end > maxEnd) maxEnd = end
                            }
                            maxEnd.coerceIn(4, 32)
                        } else 1
                        val totalLoopSteps = if (inSongMode) songTotalBars * 16 else stepCount
                        val swingSamples = (samplesPerStep * (proj.swing.coerceIn(0f, 0.45f) * 0.58f)).toLong()
                        val counterVal = sampleCounter.get()
                        val absStepIdx = ((counterVal / samplesPerStep) % totalLoopSteps).toInt()
                        val currentBarIdx = absStepIdx / 16
                        val currentStepIdx = absStepIdx % stepCount
                        val offsetInStep = counterVal % samplesPerStep
                        val triggerPoint = if (absStepIdx % 2 == 1) swingSamples else 0L

                        if (absStepIdx != lastTriggeredStep.get() && offsetInStep >= triggerPoint) {
                            lastTriggeredStep.set(absStepIdx)
                            triggerStepZeroAlloc(proj, currentStepIdx, currentBarIdx, samplesPerStep.toInt(), inSongMode)
                            _currentStep.value = currentStepIdx
                            _currentBar.value = currentBarIdx
                        }
                        sampleCounter.set(counterVal + framesPerBlock)
                    }

                    // 3. Render audio block into primitive scratch arrays
                    chPeak.fill(0f)
                    var maxMasterL = 0f
                    var maxMasterR = 0f
                    var activeCount = 0

                    val channels = proj?.mixerChannels
                    var anySolo = false
                    if (channels != null) {
                        for (c in 1 until channels.size) {
                            if (channels[c].solo) { anySolo = true; break }
                        }
                    }

                    val targetFade = if (isNowPlaying || hasActiveVoices()) 1f else 0f
                    val masterCh = channels?.getOrNull(0)

                    var i = 0
                    while (i < framesPerBlock) {
                        chL.fill(0f)
                        chR.fill(0f)

                        var vIdx = 0
                        while (vIdx < voicePool.size) {
                            val voice = voicePool[vIdx]
                            if (voice.active) {
                                voice.renderSample()
                                val ch = voice.mixerChannel
                                chL[ch] += voice.outL
                                chR[ch] += voice.outR
                                if (i == 0) activeCount++
                            }
                            vIdx++
                        }

                        var sumL = 0f
                        var sumR = 0f
                        var ch = 1
                        while (ch <= 16) {
                            val previewOverride = if (ch == 16 && fxPreviewFramesLeft.get() > 0) fxPreviewChannel else null
                            val mCh = previewOverride ?: channels?.getOrNull(ch)
                            val audible = if (previewOverride != null) true else if (mCh == null) true else if (anySolo) mCh.solo else !mCh.muted
                            if (audible) {
                                val proc = fxProcessors[ch]
                                if (mCh != null) {
                                    proc.process(chL[ch], chR[ch], mCh, isMaster = false)
                                } else {
                                    proc.process(chL[ch], chR[ch], FALLBACK_CHANNEL, isMaster = false)
                                }
                                val pL = proc.outL
                                val pR = proc.outR
                                val p = max(abs(pL), abs(pR))
                                if (p > chPeak[ch]) chPeak[ch] = p
                                sumL += pL
                                sumR += pR
                            }
                            ch++
                        }
                        val prevLeft = fxPreviewFramesLeft.get()
                        if (prevLeft > 0) fxPreviewFramesLeft.decrementAndGet()

                        val masterProc = fxProcessors[0]
                        if (masterCh != null) {
                            masterProc.process(sumL, sumR, masterCh, isMaster = true)
                        } else {
                            masterProc.process(sumL, sumR, FALLBACK_MASTER, isMaster = true)
                        }

                        fadeMaster += 0.02f * (targetFade - fadeMaster)
                        val mL = masterProc.outL * fadeMaster
                        val mR = masterProc.outR * fadeMaster

                        if (abs(mL) > maxMasterL) maxMasterL = abs(mL)
                        if (abs(mR) > maxMasterR) maxMasterR = abs(mR)
                        if ((i and 7) == 0 && (i ushr 3) < waveSnap.size) {
                            waveSnap[i ushr 3] = (mL + mR) * 0.5f
                        }

                        pcm[i * 2] = (mL * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
                        pcm[i * 2 + 1] = (mR * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
                        i++
                    }

                    val elapsedNs = System.nanoTime() - startNs
                    val cpuInstant = ((elapsedNs.toFloat() / blockBudgetNs.toFloat()) * 100f).coerceIn(0f, 100f)
                    smoothedCpu += 0.12f * (cpuInstant - smoothedCpu)

                    chPeak[0] = max(maxMasterL, maxMasterR)
                    for (c in 0..16) {
                        meterSmooth[c] = max(chPeak[c], meterSmooth[c] * 0.80f)
                    }
                    for (p in 0..15) {
                        padPulseRaw[p] = (padPulseRaw[p] * 0.78f).let { if (it < 0.02f) 0f else it }
                        padSnap[p] = padPulseRaw[p]
                    }

                    // Throttled UI telemetry (~30–40 fps depending on buffer size)
                    uiTick++
                    if (uiTick % 3 == 0) {
                        _channelMeters.value = meterSmooth.copyOf()
                        _masterStereo.value = maxMasterL to maxMasterR
                        _waveformBuffer.value = waveSnap.copyOf()
                        _padHitPulses.value = padSnap.copyOf()
                        _telemetry.value = _telemetry.value.copy(
                            dspCpuPercent = smoothedCpu.roundToInt(),
                            activeVoices = activeCount
                        )
                    }

                    if (audioTrack != null) {
                        audioTrack.write(pcm, 0, pcm.size)
                    } else {
                        kotlinx.coroutines.delay(10L)
                    }
                }
            } finally {
                runCatching { audioTrack?.stop() }
                runCatching { audioTrack?.release() }
            }
        }
    }

    private fun hasActiveVoices(): Boolean {
        for (v in voicePool) if (v.active) return true
        return false
    }

    private fun fastRandomUnit(): Float {
        var x = rngSeed
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        rngSeed = x
        return ((x and 0x7FFFFFFF).toFloat() / Int.MAX_VALUE.toFloat())
    }

    private fun isTrackActiveInSongBar(project: StudioProject, trackIndex: Int, barIndex: Int, inSongMode: Boolean): Boolean {
        if (!inSongMode || project.playlistClips.isEmpty()) return true
        var anyAtBar = false
        var matchFound = false
        val track = project.tracks.getOrNull(trackIndex) ?: return false
        val isPerc = track.effectiveParams().isPercussive
        val isBass = track.presetId.startsWith("sub_") || track.presetId.startsWith("bass_") || track.presetId == "drum_5"
        for (i in project.playlistClips.indices) {
            val clip = project.playlistClips[i]
            if (barIndex >= clip.startBar && barIndex < clip.startBar + clip.lengthBars) {
                anyAtBar = true
                when (clip.patternId) {
                    1 -> matchFound = true
                    2 -> if (!isPerc && !isBass) matchFound = true
                    3 -> if (isBass) matchFound = true
                    4 -> if (isPerc) matchFound = true
                    else -> if (clip.trackRow == (trackIndex % 6)) matchFound = true
                }
                if (matchFound) break
            }
        }
        return anyAtBar && matchFound
    }

    private fun triggerStepZeroAlloc(
        project: StudioProject,
        stepIndex: Int,
        barIndex: Int,
        samplesPerStep: Int,
        inSongMode: Boolean
    ) {
        if (metronomeRef.get() && stepIndex % 4 == 0) {
            val accent = stepIndex % 16 == 0
            val v = allocateVoice(0)
            v.triggerSynth(
                params = metronomeClickParams,
                midiNote = if (accent) 88f else 76f,
                velocity = 0.42f,
                mixerChannel = 16,
                trackGain = 0.42f,
                trackPan = 0f,
                holdSamples = 900,
                age = ++voiceAgeCounter
            )
        }

        val tracks = project.tracks
        var anySolo = false
        for (tIdx in tracks.indices) {
            if (tracks[tIdx].solo) { anySolo = true; break }
        }

        for (tIdx in tracks.indices) {
            val track = tracks[tIdx]
            val audible = if (anySolo) track.solo else !track.muted
            if (!audible) continue
            if (!isTrackActiveInSongBar(project, tIdx, barIndex, inSongMode)) continue

            val params = track.effectiveParams()
            val chokeGrp = detectChokeGroup(track.presetId)
            val customSample = track.samplePath?.let { sampleCache[it] }

            val cell = track.steps.getOrNull(stepIndex)
            if (cell != null && cell.active && (cell.probability >= 0.99f || fastRandomUnit() <= cell.probability)) {
                val sf2Zone = if (customSample == null) lookupSf2ZoneLockFree(track.presetId, params.baseMidiNote, cell.velocity) else null
                val v = allocateVoice(chokeGrp)
                if (customSample != null) {
                    v.triggerSample(
                        pcm = customSample,
                        samplePitchSemitones = 0f,
                        velocity = cell.velocity,
                        mixerChannel = track.mixerChannel,
                        trackGain = track.volume,
                        trackPan = track.pan,
                        age = ++voiceAgeCounter,
                        chokeGroup = chokeGrp
                    )
                } else if (sf2Zone != null) {
                    v.triggerSample(
                        pcm = sf2Zone.pcm,
                        samplePitchSemitones = sf2Zone.pitchSemitones,
                        velocity = cell.velocity,
                        mixerChannel = track.mixerChannel,
                        trackGain = track.volume,
                        trackPan = track.pan,
                        age = ++voiceAgeCounter,
                        chokeGroup = chokeGrp,
                        loopStart = sf2Zone.loopStart,
                        loopEnd = sf2Zone.loopEnd,
                        holdSamples = samplesPerStep * 2,
                        releaseSec = sf2Zone.releaseSec
                    )
                } else {
                    v.triggerSynth(
                        params = params,
                        midiNote = params.baseMidiNote.toFloat(),
                        velocity = cell.velocity,
                        mixerChannel = track.mixerChannel,
                        trackGain = track.volume,
                        trackPan = track.pan,
                        holdSamples = samplesPerStep * 2,
                        age = ++voiceAgeCounter,
                        chokeGroup = chokeGrp
                    )
                }
            }

            val notes = track.notes
            for (nIdx in notes.indices) {
                val note = notes[nIdx]
                if (note.startStep == stepIndex) {
                    val hold = max(samplesPerStep, note.lengthSteps * samplesPerStep)
                    val sf2Zone = if (customSample == null) lookupSf2ZoneLockFree(track.presetId, note.midiNote, note.velocity) else null
                    val v = allocateVoice(chokeGrp)
                    if (sf2Zone != null) {
                        v.triggerSample(
                            pcm = sf2Zone.pcm,
                            samplePitchSemitones = sf2Zone.pitchSemitones,
                            velocity = note.velocity,
                            mixerChannel = track.mixerChannel,
                            trackGain = track.volume,
                            trackPan = track.pan,
                            age = ++voiceAgeCounter,
                            chokeGroup = chokeGrp,
                            loopStart = sf2Zone.loopStart,
                            loopEnd = sf2Zone.loopEnd,
                            holdSamples = hold,
                            releaseSec = sf2Zone.releaseSec
                        )
                    } else {
                        v.triggerSynth(
                            params = params,
                            midiNote = note.midiNote.toFloat(),
                            velocity = note.velocity,
                            mixerChannel = track.mixerChannel,
                            trackGain = track.volume,
                            trackPan = track.pan,
                            holdSamples = hold,
                            age = ++voiceAgeCounter,
                            chokeGroup = chokeGrp
                        )
                    }
                }
            }
        }
    }

    /**
     * Renders the current project offline into 16-bit stereo interleaved PCM for WAV / M4A export.
     */
    fun renderOfflinePcm(
        project: StudioProject,
        bars: Int = 4,
        onlyTrackId: String? = null
    ): ShortArray {
        val sr = sampleRateHz
        val bpm = project.bpm.coerceIn(40, 240)
        val totalSteps = bars * 16
        val samplesPerStep = (sr * 60.0 / (bpm * 4.0)).toInt().coerceAtLeast(256)
        val tailSamples = sr
        val totalFrames = totalSteps * samplesPerStep + tailSamples
        val pcm = ShortArray(totalFrames * 2)

        val offlinePool = Array(48) { SynthVoice(sr) }
        val offlineFx = Array(17) { ChannelFxProcessor(sr) }
        var offlineAge = 0L
        val stepCount = project.stepCount.coerceIn(8, 32)
        val anyTrackSolo = project.tracks.any { it.solo }
        val anyChSolo = project.mixerChannels.drop(1).any { it.solo }
        val inSongMode = songModeRef.get()

        fun allocOffline(chokeGroup: Int): SynthVoice {
            if (chokeGroup > 0) {
                for (v in offlinePool) if (v.active && v.chokeGroup == chokeGroup) v.startChoke()
            }
            var oldest = 0
            var minAge = Long.MAX_VALUE
            for (i in offlinePool.indices) {
                if (!offlinePool[i].active) return offlinePool[i]
                if (offlinePool[i].triggerAge < minAge) { minAge = offlinePool[i].triggerAge; oldest = i }
            }
            return offlinePool[oldest]
        }

        val chL = FloatArray(17)
        val chR = FloatArray(17)

        for (frame in 0 until totalFrames) {
            if (frame < totalSteps * samplesPerStep && frame % samplesPerStep == 0) {
                val absStep = frame / samplesPerStep
                val barIndex = absStep / 16
                val patternStep = absStep % stepCount
                for (tIdx in project.tracks.indices) {
                    val track = project.tracks[tIdx]
                    if (onlyTrackId != null && track.id != onlyTrackId) continue
                    val audible = if (onlyTrackId != null) true else if (anyTrackSolo) track.solo else !track.muted
                    if (!audible) continue
                    if (onlyTrackId == null && !isTrackActiveInSongBar(project, tIdx, barIndex, inSongMode)) continue
                    val params = track.effectiveParams()
                    val chokeGrp = detectChokeGroup(track.presetId)
                    val customSample = track.samplePath?.let { sampleCache[it] }
                    val cell = track.steps.getOrNull(patternStep)
                    if (cell?.active == true) {
                        val sf2Zone = if (customSample == null) {
                            activeSoundFont?.let { sf2 ->
                                val target = gmTargetCache[track.presetId]
                                if (target != null) {
                                    sf2.resolveAndCacheZone(
                                        bank = if (target.isDrum) 128 else 0,
                                        program = target.program,
                                        midiNote = if (target.isDrum) target.drumNote else params.baseMidiNote,
                                        velocity = (cell.velocity * 127f).roundToInt(),
                                        targetSampleRate = sr
                                    )
                                } else null
                            }
                        } else null
                        val v = allocOffline(chokeGrp)
                        if (customSample != null) {
                            v.triggerSample(customSample, 0f, cell.velocity, track.mixerChannel, track.volume, track.pan, ++offlineAge, chokeGrp)
                        } else if (sf2Zone != null) {
                            v.triggerSample(
                                sf2Zone.pcm, sf2Zone.pitchSemitones, cell.velocity, track.mixerChannel,
                                track.volume, track.pan, ++offlineAge, chokeGrp,
                                loopStart = sf2Zone.loopStart, loopEnd = sf2Zone.loopEnd,
                                holdSamples = samplesPerStep * 2, releaseSec = sf2Zone.releaseSec
                            )
                        } else {
                            v.triggerSynth(params, params.baseMidiNote.toFloat(), cell.velocity, track.mixerChannel, track.volume, track.pan, samplesPerStep * 2, ++offlineAge, chokeGrp)
                        }
                    }
                    for (note in track.notes) {
                        if (note.startStep == patternStep) {
                            val hold = max(samplesPerStep, note.lengthSteps * samplesPerStep)
                            val sf2Zone = if (customSample == null) {
                                activeSoundFont?.let { sf2 ->
                                    val target = gmTargetCache[track.presetId]
                                    if (target != null) {
                                        sf2.resolveAndCacheZone(
                                            bank = if (target.isDrum) 128 else 0,
                                            program = target.program,
                                            midiNote = if (target.isDrum) target.drumNote else note.midiNote,
                                            velocity = (note.velocity * 127f).roundToInt(),
                                            targetSampleRate = sr
                                        )
                                    } else null
                                }
                            } else null
                            val v = allocOffline(chokeGrp)
                            if (sf2Zone != null) {
                                v.triggerSample(
                                    sf2Zone.pcm, sf2Zone.pitchSemitones, note.velocity, track.mixerChannel,
                                    track.volume, track.pan, ++offlineAge, chokeGrp,
                                    loopStart = sf2Zone.loopStart, loopEnd = sf2Zone.loopEnd,
                                    holdSamples = hold, releaseSec = sf2Zone.releaseSec
                                )
                            } else {
                                v.triggerSynth(
                                    params, note.midiNote.toFloat(), note.velocity, track.mixerChannel,
                                    track.volume, track.pan, hold, ++offlineAge, chokeGrp
                                )
                            }
                        }
                    }
                }
            }

            chL.fill(0f)
            chR.fill(0f)
            for (v in offlinePool) {
                if (v.active) {
                    v.renderSample()
                    val ch = v.mixerChannel
                    chL[ch] += v.outL
                    chR[ch] += v.outR
                }
            }

            var sumL = 0f
            var sumR = 0f
            for (ch in 1..16) {
                val mCh = project.mixerChannels[ch]
                val audible = if (onlyTrackId != null) true else if (anyChSolo) mCh.solo else !mCh.muted
                if (!audible) continue
                val p = offlineFx[ch]
                p.process(chL[ch], chR[ch], mCh, isMaster = false)
                sumL += p.outL
                sumR += p.outR
            }

            val m = offlineFx[0]
            m.process(sumL, sumR, project.mixerChannels[0], isMaster = true)
            pcm[frame * 2] = (m.outL * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
            pcm[frame * 2 + 1] = (m.outR * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
        }

        return pcm
    }

    companion object {
        private val FALLBACK_CHANNEL = MixerChannel(index = 1, label = "CH", volume = 0.85f, fxSlots = emptyList())
        private val FALLBACK_MASTER = MixerChannel(index = 0, label = "MASTER", volume = 0.85f, fxSlots = emptyList())
        private val CHORD_PREVIEW_MODELS = setOf(
            SynthModel.GRAND_PIANO,
            SynthModel.ELECTRIC_PIANO,
            SynthModel.ORGAN_B3,
            SynthModel.BOWED_STRINGS,
            SynthModel.BRASS_HORN,
            SynthModel.CHOIR_FORMANT
        )

        /**
         * Assigns hi-hat presets to choke group 1 so Closed Hat cuts Open Hat smoothly.
         */
        fun detectChokeGroup(presetId: String): Int {
            val lower = presetId.lowercase()
            return if (lower == "drum_14" || lower == "drum_15" || lower == "drum_13" || lower.contains("hat")) 1 else 0
        }

        fun computeRms(pcm: ShortArray): Float {
            if (pcm.isEmpty()) return 0f
            var sum = 0.0
            for (s in pcm) {
                val n = s / 32768.0
                sum += n * n
            }
            return sqrt(sum / pcm.size).toFloat()
        }

        fun resolvePresetName(presetId: String): String = InstrumentCatalog.findById(presetId).nameEn
    }
}
