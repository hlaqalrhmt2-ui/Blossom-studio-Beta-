package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import com.example.model.StudioProject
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
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Real-time stereo AudioTrack engine driving the step sequencer, Piano Roll playback,
 * live touch audition, metronome click, 16-channel + master mixer FX, and VU metering.
 */
class AudioEngine {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var renderJob: Job? = null

    @Volatile
    private var currentProject: StudioProject? = null
    @Volatile
    private var playing = false
    @Volatile
    private var metronomeEnabled = false
    @Volatile
    private var songMode = false
    @Volatile
    private var sampleCounter = 0L
    @Volatile
    private var lastTriggeredStep = -1

    private val activeVoices = CopyOnWriteArrayList<SynthVoice>()
    private val fxProcessors = Array(17) { ChannelFxProcessor(STUDIO_SAMPLE_RATE) }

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

    fun updateProject(project: StudioProject) {
        currentProject = project
    }

    fun setMetronome(enabled: Boolean) {
        metronomeEnabled = enabled
    }

    fun setSongMode(enabled: Boolean) {
        songMode = enabled
    }

    fun start() {
        if (playing) return
        playing = true
        _isPlaying.value = true
        if (renderJob == null || renderJob?.isActive == false) {
            startAudioLoop()
        }
    }

    fun pause() {
        playing = false
        _isPlaying.value = false
    }

    fun stop() {
        playing = false
        _isPlaying.value = false
        sampleCounter = 0L
        lastTriggeredStep = -1
        _currentStep.value = 0
        _currentBar.value = 0
        activeVoices.clear()
        fxProcessors.forEach { it.reset() }
    }

    fun seekToBar(barIndex: Int) {
        val proj = currentProject ?: return
        val bpm = proj.bpm.coerceIn(40, 240)
        val samplesPerStep = (STUDIO_SAMPLE_RATE * 60.0 / (bpm * 4.0)).toLong().coerceAtLeast(512L)
        val safeBar = barIndex.coerceAtLeast(0)
        sampleCounter = safeBar * 16L * samplesPerStep
        lastTriggeredStep = -1
        _currentBar.value = safeBar
        _currentStep.value = 0
    }

    fun auditionPreset(params: SynthParams, midiNote: Int = params.baseMidiNote, velocity: Float = 0.85f, mixerChannel: Int = 1) {
        ensureLoopRunning()
        val hold = if (params.isPercussive) {
            (STUDIO_SAMPLE_RATE * 0.25f).toInt()
        } else {
            (STUDIO_SAMPLE_RATE * 0.42f).toInt()
        }
        if (activeVoices.size > 48) {
            activeVoices.removeAt(0)
        }
        activeVoices.add(
            SynthVoice(
                params = params,
                midiNote = midiNote.toFloat(),
                velocity = velocity,
                mixerChannel = mixerChannel.coerceIn(1, 16),
                trackGain = 0.85f,
                trackPan = 0f,
                holdSamples = hold
            )
        )
    }

    fun releaseEngine() {
        playing = false
        renderJob?.cancel()
        renderJob = null
        activeVoices.clear()
    }

    private fun ensureLoopRunning() {
        if (renderJob == null || renderJob?.isActive == false) {
            startAudioLoop()
        }
    }

    private fun startAudioLoop() {
        renderJob = scope.launch {
            val framesPerBlock = 512
            val minBuf = AudioTrack.getMinBufferSize(
                STUDIO_SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(framesPerBlock * 4)

            val audioTrack = try {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(STUDIO_SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
                    .also { it.play() }
            } catch (e: Exception) {
                Log.w("AudioEngine", "AudioTrack unavailable (e.g. headless test env): ${e.message}")
                null
            }

            val pcm = ShortArray(framesPerBlock * 2)
            val chL = FloatArray(17)
            val chR = FloatArray(17)
            val chPeak = FloatArray(17)
            val meterSmooth = FloatArray(17)
            val waveSnap = FloatArray(64)
            var uiTick = 0

            try {
                while (isActive) {
                    val proj = currentProject
                    chPeak.fill(0f)

                    if (proj != null && playing) {
                        val bpm = proj.bpm.coerceIn(40, 240)
                        val samplesPerStep = (STUDIO_SAMPLE_RATE * 60.0 / (bpm * 4.0)).toLong().coerceAtLeast(512L)
                        val stepCount = proj.stepCount.coerceIn(8, 32)
                        val songTotalBars = if (songMode && proj.playlistClips.isNotEmpty()) {
                            proj.playlistClips.maxOf { it.startBar + it.lengthBars }.coerceIn(4, 32)
                        } else 1
                        val totalLoopSteps = if (songMode) songTotalBars * 16 else stepCount
                        val swingSamples = (samplesPerStep * (proj.swing.coerceIn(0f, 0.45f) * 0.6f)).toLong()
                        val absStepIdx = ((sampleCounter / samplesPerStep) % totalLoopSteps).toInt()
                        val currentBarIdx = absStepIdx / 16
                        val currentStepIdx = absStepIdx % stepCount
                        val offsetInStep = sampleCounter % samplesPerStep
                        val isSwingStep = absStepIdx % 2 == 1
                        val triggerPoint = if (isSwingStep) swingSamples else 0L

                        if (absStepIdx != lastTriggeredStep && offsetInStep >= triggerPoint) {
                            lastTriggeredStep = absStepIdx
                            triggerStep(proj, currentStepIdx, currentBarIdx, samplesPerStep.toInt())
                            _currentStep.value = currentStepIdx
                            _currentBar.value = currentBarIdx
                        }
                        sampleCounter += framesPerBlock
                    }

                    var masterL = 0f
                    var masterR = 0f
                    var maxMasterL = 0f
                    var maxMasterR = 0f

                    val channels = proj?.mixerChannels
                    val anySolo = channels?.drop(1)?.any { it.solo } == true

                    for (i in 0 until framesPerBlock) {
                        chL.fill(0f)
                        chR.fill(0f)

                        val iter = activeVoices.iterator()
                        while (iter.hasNext()) {
                            val voice = iter.next()
                            val sample = voice.nextSample()
                            val ch = voice.mixerChannel.coerceIn(1, 16)
                            chL[ch] += sample.first
                            chR[ch] += sample.second
                            if (voice.isDone) {
                                activeVoices.remove(voice)
                            }
                        }

                        var sumL = 0f
                        var sumR = 0f

                        for (ch in 1..16) {
                            val rawL = chL[ch]
                            val rawR = chR[ch]
                            val mCh = channels?.getOrNull(ch)
                            val audible = if (mCh == null) true else if (anySolo) mCh.solo else !mCh.muted
                            if (!audible) continue

                            val processed = if (mCh != null) {
                                fxProcessors[ch].process(rawL, rawR, mCh)
                            } else rawL to rawR

                            val p = max(abs(processed.first), abs(processed.second))
                            if (p > chPeak[ch]) chPeak[ch] = p
                            sumL += processed.first
                            sumR += processed.second
                        }

                        val masterCh = channels?.getOrNull(0)
                        val masterOut = if (masterCh != null) {
                            fxProcessors[0].process(sumL, sumR, masterCh)
                        } else sumL to sumR

                        masterL = softClip(masterOut.first)
                        masterR = softClip(masterOut.second)

                        if (abs(masterL) > maxMasterL) maxMasterL = abs(masterL)
                        if (abs(masterR) > maxMasterR) maxMasterR = abs(masterR)
                        if (i % 8 == 0 && (i / 8) < waveSnap.size) {
                            waveSnap[i / 8] = (masterL + masterR) * 0.5f
                        }

                        pcm[i * 2] = (masterL * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
                        pcm[i * 2 + 1] = (masterR * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
                    }

                    chPeak[0] = max(maxMasterL, maxMasterR)
                    for (ch in 0..16) {
                        meterSmooth[ch] = max(chPeak[ch], meterSmooth[ch] * 0.82f)
                    }

                    uiTick++
                    if (uiTick % 2 == 0) {
                        _channelMeters.value = meterSmooth.copyOf()
                        _masterStereo.value = maxMasterL to maxMasterR
                        _waveformBuffer.value = waveSnap.copyOf()
                    }

                    if (audioTrack != null) {
                        audioTrack.write(pcm, 0, pcm.size)
                    } else {
                        kotlinx.coroutines.delay(11L)
                    }
                }
            } finally {
                audioTrack?.stop()
                audioTrack?.release()
            }
        }
    }

    private fun isTrackActiveInSongBar(project: StudioProject, trackIndex: Int, barIndex: Int): Boolean {
        if (!songMode || project.playlistClips.isEmpty()) return true
        val activeAtBar = project.playlistClips.filter { barIndex >= it.startBar && barIndex < it.startBar + it.lengthBars }
        if (activeAtBar.isEmpty()) return false
        val patternIds = activeAtBar.map { it.patternId }.toSet()
        // Pattern 1 = full groove, 2 = melodic tracks, 3 = bass/low, 4 = break/drums
        val track = project.tracks.getOrNull(trackIndex) ?: return false
        val isPerc = track.effectiveParams().isPercussive
        val isBass = track.presetId.startsWith("sub_") || track.presetId.startsWith("bass_") || track.presetId == "drum_5"
        return when {
            1 in patternIds -> true
            2 in patternIds && !isPerc && !isBass -> true
            3 in patternIds && isBass -> true
            4 in patternIds && isPerc -> true
            else -> activeAtBar.any { it.trackRow == (trackIndex % 6) }
        }
    }

    private fun triggerStep(project: StudioProject, stepIndex: Int, barIndex: Int, samplesPerStep: Int) {
        val anyTrackSolo = project.tracks.any { it.solo }

        if (metronomeEnabled && stepIndex % 4 == 0) {
            val isAccent = stepIndex % 16 == 0
            val clickParams = SynthParams(
                waveform = WaveformType.SINE,
                attackSec = 0.001f,
                decaySec = 0.045f,
                sustainLevel = 0f,
                releaseSec = 0.02f,
                filterCutoffHz = if (isAccent) 4200f else 2800f,
                isPercussive = true
            )
            activeVoices.add(
                SynthVoice(
                    params = clickParams,
                    midiNote = if (isAccent) 88f else 76f,
                    velocity = 0.45f,
                    mixerChannel = 16,
                    trackGain = 0.45f,
                    trackPan = 0f,
                    holdSamples = 1200
                )
            )
        }

        for ((trackIdx, track) in project.tracks.withIndex()) {
            val audible = if (anyTrackSolo) track.solo else !track.muted
            if (!audible) continue
            if (!isTrackActiveInSongBar(project, trackIdx, barIndex)) continue
            val params = track.effectiveParams()

            // Trigger step sequencer cell honoring probability
            val cell = track.steps.getOrNull(stepIndex)
            if (cell?.active == true && (cell.probability >= 0.99f || Random.nextFloat() <= cell.probability)) {
                if (activeVoices.size > 56) activeVoices.removeAt(0)
                activeVoices.add(
                    SynthVoice(
                        params = params,
                        midiNote = params.baseMidiNote.toFloat(),
                        velocity = cell.velocity,
                        mixerChannel = track.mixerChannel,
                        trackGain = track.volume,
                        trackPan = track.pan,
                        holdSamples = samplesPerStep * 2
                    )
                )
            }

            // Trigger Piano Roll notes starting on this step
            for (note in track.notes) {
                if (note.startStep == stepIndex) {
                    if (activeVoices.size > 56) activeVoices.removeAt(0)
                    activeVoices.add(
                        SynthVoice(
                            params = params,
                            midiNote = note.midiNote.toFloat(),
                            velocity = note.velocity,
                            mixerChannel = track.mixerChannel,
                            trackGain = track.volume,
                            trackPan = track.pan,
                            holdSamples = max(samplesPerStep, note.lengthSteps * samplesPerStep)
                        )
                    )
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
        val bpm = project.bpm.coerceIn(40, 240)
        val totalSteps = bars * 16
        val samplesPerStep = (STUDIO_SAMPLE_RATE * 60.0 / (bpm * 4.0)).toInt().coerceAtLeast(512)
        val tailSamples = STUDIO_SAMPLE_RATE // 1s reverb/release tail
        val totalFrames = totalSteps * samplesPerStep + tailSamples
        val pcm = ShortArray(totalFrames * 2)

        val offlineVoices = mutableListOf<SynthVoice>()
        val offlineFx = Array(17) { ChannelFxProcessor(STUDIO_SAMPLE_RATE) }
        val stepCount = project.stepCount.coerceIn(8, 32)
        val anyTrackSolo = project.tracks.any { it.solo }
        val anyChSolo = project.mixerChannels.drop(1).any { it.solo }

        val chL = FloatArray(17)
        val chR = FloatArray(17)

        for (frame in 0 until totalFrames) {
            if (frame < totalSteps * samplesPerStep && frame % samplesPerStep == 0) {
                val absStep = frame / samplesPerStep
                val barIndex = absStep / 16
                val patternStep = absStep % stepCount
                for ((trackIdx, track) in project.tracks.withIndex()) {
                    if (onlyTrackId != null && track.id != onlyTrackId) continue
                    val audible = if (onlyTrackId != null) true else if (anyTrackSolo) track.solo else !track.muted
                    if (!audible) continue
                    if (onlyTrackId == null && !isTrackActiveInSongBar(project, trackIdx, barIndex)) continue
                    val params = track.effectiveParams()
                    val cell = track.steps.getOrNull(patternStep)
                    if (cell?.active == true) {
                        offlineVoices.add(
                            SynthVoice(
                                params = params,
                                midiNote = params.baseMidiNote.toFloat(),
                                velocity = cell.velocity,
                                mixerChannel = track.mixerChannel,
                                trackGain = track.volume,
                                trackPan = track.pan,
                                holdSamples = samplesPerStep * 2
                            )
                        )
                    }
                    for (note in track.notes) {
                        if (note.startStep == patternStep) {
                            offlineVoices.add(
                                SynthVoice(
                                    params = params,
                                    midiNote = note.midiNote.toFloat(),
                                    velocity = note.velocity,
                                    mixerChannel = track.mixerChannel,
                                    trackGain = track.volume,
                                    trackPan = track.pan,
                                    holdSamples = max(samplesPerStep, note.lengthSteps * samplesPerStep)
                                )
                            )
                        }
                    }
                }
            }

            chL.fill(0f)
            chR.fill(0f)
            val iter = offlineVoices.iterator()
            while (iter.hasNext()) {
                val v = iter.next()
                val s = v.nextSample()
                val ch = v.mixerChannel.coerceIn(1, 16)
                chL[ch] += s.first
                chR[ch] += s.second
                if (v.isDone) iter.remove()
            }

            var sumL = 0f
            var sumR = 0f
            for (ch in 1..16) {
                val mCh = project.mixerChannels[ch]
                val audible = if (onlyTrackId != null) true else if (anyChSolo) mCh.solo else !mCh.muted
                if (!audible) continue
                val p = offlineFx[ch].process(chL[ch], chR[ch], mCh)
                sumL += p.first
                sumR += p.second
            }

            val master = offlineFx[0].process(sumL, sumR, project.mixerChannels[0])
            pcm[frame * 2] = (softClip(master.first) * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
            pcm[frame * 2 + 1] = (softClip(master.second) * 32767f).roundToInt().coerceIn(-32768, 32767).toShort()
        }

        // Compute RMS sanity? Not needed; just return real rendered stereo PCM
        return pcm
    }

    companion object {
        fun computeRms(pcm: ShortArray): Float {
            if (pcm.isEmpty()) return 0f
            var sum = 0.0
            for (s in pcm) {
                val n = s / 32768.0
                sum += n * n
            }
            return sqrt(sum / pcm.size).toFloat()
        }
    }
}
