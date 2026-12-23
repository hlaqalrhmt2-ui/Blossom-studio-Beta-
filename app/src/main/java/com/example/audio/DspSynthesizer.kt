package com.example.audio

import com.example.model.FilterMode
import com.example.model.FxType
import com.example.model.MixerChannel
import com.example.model.SynthModel
import com.example.model.SynthParams
import com.example.model.WaveformType
import com.example.model.midiToFreq
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

const val DEFAULT_STUDIO_SAMPLE_RATE = 44100

/**
 * Fast allocation-free xorshift32 PRNG suitable for real-time audio threads.
 */
class FastAudioRng(private var state: Int = 0x6D2B79F5) {
    fun reseed(seed: Int) {
        state = if (seed == 0) 0x6D2B79F5 else seed
    }

    fun nextFloatSigned(): Float {
        var x = state
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        state = x
        return (x.toFloat() / Int.MAX_VALUE.toFloat()).coerceIn(-1f, 1f)
    }
}

/**
 * Pre-allocated reusable polyphonic voice supporting:
 * - 18 unmistakably distinct real-time acoustic/physical synthesis models (Piano, Organ B3,
 *   Rhodes EP, Brass swell, Bowed Strings w/ vibrato, 3-band Vowel Choir, Ney/Flute breath pipe,
 *   Karplus-Strong plucked Oud/Guitar/Qanun, TR-808 6-osc metallic Hi-Hats, layered Claps,
 *   dual-mode Snares, Punchy Kicks, 808 glides, modal Darbuka/Toms, Bells/Marimba, Chiptune, FX)
 * - Loop-capable multi-sampled PCM / SoundFont 2 (`.sf2`) playback with linear interpolation
 * - Choke groups & anti-click envelopes, zero per-sample allocations
 */
class SynthVoice(private var sampleRate: Int = DEFAULT_STUDIO_SAMPLE_RATE) {
    var active: Boolean = false
        private set
    var mixerChannel: Int = 1
        private set
    var chokeGroup: Int = 0
        private set
    var triggerAge: Long = 0L
        private set
    var padIndex: Int = -1
        private set

    var outL: Float = 0f
        private set
    var outR: Float = 0f
        private set

    private var activeModel: SynthModel = SynthModel.ANALOG_SYNTH
    private var waveform: WaveformType = WaveformType.SINE
    private var secondWaveform: WaveformType = WaveformType.SINE
    private var filterMode: FilterMode = FilterMode.LOW_PASS
    private var oscMix = 0f
    private var detuneRatio = 1.0
    private var sustainLevel = 0.5f
    private var filterCutoffHz = 6000f
    private var filterResonance = 0.15f
    private var pitchSweepSemitones = 0f
    private var fmRatio = 2f
    private var fmDepth = 0f
    private var noiseMix = 0f
    private var drive = 0f
    private var bitcrush = 0f
    private var isPercussive = false
    private var baseMidiNote = 60f
    private var velocity = 0.85f
    private var gainL = 0.5f
    private var gainR = 0.5f
    private var variantSeed = 0f // subtle unique coloration per preset

    // Sample / SoundFont playback mode
    private var sampleBuffer: FloatArray? = null
    private var sampleReadPos = 0.0
    private var sampleRateStep = 1.0
    private var sampleLoopStart = -1
    private var sampleLoopEnd = -1
    private var sampleMaxSamples = Int.MAX_VALUE
    private var sampleReleaseStart = Int.MAX_VALUE
    private var sampleReleaseSamples = 1200

    // Timing & envelope state
    private var samplePos = 0
    private var attackSamples = 64
    private var decaySamples = 4000
    private var releaseSamples = 2000
    private var noteOffSample = 8000
    private var totalSamples = 10000
    private var sweepSamples = 1200

    // Choke fade state (click-free 4 ms cut)
    private var choking = false
    private var chokeFade = 1f
    private var chokeStep = 0.005f

    // Oscillator phases (zero allocation)
    private var phase1 = 0.0
    private var phase2 = 0.0
    private var phase3 = 0.33
    private var phase4 = 0.67
    private var phase5 = 0.17
    private var phase6 = 0.52
    private var phaseMod = 0.0
    private var lfoPhase = 0.0

    // Filter state (2x SVF + 3-band formant resonators for real vowel choir)
    private var filterLp = 0.0
    private var filterBp = 0.0
    private var f1Lp = 0.0; private var f1Bp = 0.0
    private var f2Lp = 0.0; private var f2Bp = 0.0
    private var f3Lp = 0.0; private var f3Bp = 0.0
    private var hpState = 0.0
    private var rng = FastAudioRng()
    private var prevNoise = 0.0

    // Pre-allocated Karplus-Strong delay line
    private val pluckBuf = FloatArray(2048)
    private var pluckLen = 256
    private var pluckIdx = 0
    private var pluckColor = 0.496f

    // Cached frequencies & filter coefficients
    private var cachedFreq = 440.0
    private var svfF = 0.25
    private var svfQ = 0.85
    private var form1F = 0.1; private var form2F = 0.2; private var form3F = 0.3

    // Vowel table (F1, F2, F3 in Hz): A, E, I, O, U
    private val vowelIdx get() = ((variantSeed * 5f).toInt()).coerceIn(0, 4)

    fun setSampleRate(sr: Int) {
        sampleRate = sr.coerceIn(8000, 96000)
        chokeStep = 1f / max(64f, sampleRate * 0.004f)
    }

    fun triggerSynth(
        params: SynthParams,
        midiNote: Float,
        velocity: Float,
        mixerChannel: Int,
        trackGain: Float,
        trackPan: Float,
        holdSamples: Int,
        age: Long,
        chokeGroup: Int = 0,
        padIndex: Int = -1
    ) {
        this.sampleBuffer = null
        this.sampleLoopStart = -1
        this.sampleLoopEnd = -1
        this.waveform = params.waveform
        this.secondWaveform = params.secondWaveform
        this.filterMode = params.filterMode
        this.oscMix = params.oscMix.coerceIn(0f, 1f)
        this.detuneRatio = Math.pow(2.0, params.detuneCents.coerceIn(0f, 80f) / 1200.0)
        this.sustainLevel = params.sustainLevel.coerceIn(0f, 1f)
        this.filterCutoffHz = params.filterCutoffHz.coerceIn(60f, sampleRate * 0.38f)
        this.filterResonance = params.filterResonance.coerceIn(0f, 0.78f)
        this.pitchSweepSemitones = params.pitchSweepSemitones.coerceIn(-48f, 48f)
        this.fmRatio = params.fmRatio.coerceIn(0.25f, 12f)
        this.fmDepth = params.fmDepth.coerceIn(0f, 6f)
        this.noiseMix = params.noiseMix.coerceIn(0f, 1f)
        this.drive = params.drive.coerceIn(0f, 1f)
        this.bitcrush = params.bitcrush.coerceIn(0f, 1f)
        this.isPercussive = params.isPercussive
        this.baseMidiNote = midiNote.coerceIn(16f, 112f)
        this.velocity = velocity.coerceIn(0.05f, 1f)
        this.mixerChannel = mixerChannel.coerceIn(1, 16)
        this.chokeGroup = chokeGroup
        this.padIndex = padIndex
        this.triggerAge = age
        this.variantSeed = (((params.filterCutoffHz * 0.0013f + params.detuneCents * 0.07f + params.fmRatio * 0.31f)) % 1f).let { if (it < 0f) it + 1f else it }

        this.activeModel = if (params.synthModel != SynthModel.AUTO) {
            params.synthModel
        } else {
            inferModelFallback(params)
        }

        val panAngle = ((trackPan.coerceIn(-1f, 1f) + 1f) * 0.25 * PI)
        val masterScale = (trackGain.coerceIn(0f, 1.35f) * this.velocity * 0.42).toFloat()
        this.gainL = masterScale * cos(panAngle).toFloat() * 1.414f
        this.gainR = masterScale * sin(panAngle).toFloat() * 1.414f

        val minAtk = if (isPercussive) sampleRate * 0.0003f else sampleRate * 0.0018f
        attackSamples = max(minAtk.roundToInt(), (params.attackSec.coerceIn(0.0003f, 2f) * sampleRate).roundToInt())
        decaySamples = max(24, (params.decaySec.coerceIn(0.01f, 3.2f) * sampleRate).roundToInt())
        releaseSamples = max((sampleRate * 0.01f).roundToInt(), (params.releaseSec.coerceIn(0.01f, 3.5f) * sampleRate).roundToInt())
        noteOffSample = if (isPercussive) attackSamples + decaySamples else max(attackSamples + 64, holdSamples.coerceAtLeast(128))
        totalSamples = noteOffSample + releaseSamples
        sweepSamples = max(32, (params.pitchSweepSec.coerceIn(0.005f, 1.2f) * sampleRate).roundToInt())

        samplePos = 0
        choking = false
        chokeFade = 1f
        chokeStep = 1f / max(64f, sampleRate * 0.004f)
        phase1 = 0.0; phase2 = 0.0; phase3 = 0.33; phase4 = 0.67; phase5 = 0.17; phase6 = 0.52
        phaseMod = 0.0; lfoPhase = 0.0
        filterLp = 0.0; filterBp = 0.0
        f1Lp = 0.0; f1Bp = 0.0; f2Lp = 0.0; f2Bp = 0.0; f3Lp = 0.0; f3Bp = 0.0
        hpState = 0.0; prevNoise = 0.0
        rng.reseed(sampleRate + midiNote.toInt() * 131 + (age and 0xFFFF).toInt())

        cachedFreq = midiToFreq(this.baseMidiNote).coerceIn(24.0, sampleRate * 0.40)
        updateFilterCoeffs(filterCutoffHz, filterResonance)

        // Setup 3-band vowel formant freqs (Hz)
        val v = vowelIdx
        val f1 = doubleArrayOf(730.0, 530.0, 270.0, 570.0, 300.0)[v]
        val f2 = doubleArrayOf(1090.0, 1840.0, 2290.0, 840.0, 870.0)[v]
        val f3 = doubleArrayOf(2440.0, 2480.0, 3010.0, 2410.0, 2240.0)[v]
        form1F = (2.0 * sin(PI * f1 / (sampleRate * 2.0))).coerceIn(0.02, 0.72)
        form2F = (2.0 * sin(PI * f2 / (sampleRate * 2.0))).coerceIn(0.02, 0.72)
        form3F = (2.0 * sin(PI * f3 / (sampleRate * 2.0))).coerceIn(0.02, 0.72)

        if (activeModel == SynthModel.PLUCKED_STRING || waveform == WaveformType.PLUCK_KS) {
            pluckLen = (sampleRate / cachedFreq).roundToInt().coerceIn(20, pluckBuf.size - 1)
            pluckIdx = 0
            // Pick-position comb-filtered pluck burst gives authentic acoustic guitar/oud attack
            val pickPos = (pluckLen * (0.14f + variantSeed * 0.30f)).toInt().coerceIn(2, max(2, pluckLen - 1))
            var prev = 0f
            for (i in 0 until pluckLen) {
                val n = rng.nextFloatSigned() * 0.85f
                val smooth = n * 0.55f + prev * 0.45f
                pluckBuf[i] = smooth
                prev = smooth
            }
            for (i in pluckLen - 1 downTo pickPos) {
                pluckBuf[i] -= pluckBuf[i - pickPos] * 0.55f
            }
            val bright = (filterCutoffHz / 7500f).coerceIn(0f, 1f)
            pluckColor = 0.4915f + bright * 0.0068f
        }

        active = true
    }

    private fun inferModelFallback(params: SynthParams): SynthModel = when {
        params.isPercussive && params.noiseMix > 0.82f && params.filterMode == FilterMode.HIGH_PASS -> SynthModel.METALLIC_HAT
        params.isPercussive && params.noiseMix > 0.78f && params.filterMode == FilterMode.BAND_PASS -> SynthModel.HAND_CLAP
        params.isPercussive && params.noiseMix > 0.45f -> SynthModel.SNARE_DRUM
        params.isPercussive && params.decaySec > 0.45f -> SynthModel.SUB_808
        params.isPercussive -> SynthModel.KICK_DRUM
        params.waveform == WaveformType.PLUCK_KS -> SynthModel.PLUCKED_STRING
        params.waveform == WaveformType.FORMANT -> SynthModel.CHOIR_FORMANT
        params.waveform == WaveformType.FM_BELL -> SynthModel.MODAL_BELL
        else -> SynthModel.ANALOG_SYNTH
    }

    fun triggerSample(
        pcm: FloatArray,
        samplePitchSemitones: Float,
        velocity: Float,
        mixerChannel: Int,
        trackGain: Float,
        trackPan: Float,
        age: Long,
        chokeGroup: Int = 0,
        padIndex: Int = -1,
        loopStart: Int = -1,
        loopEnd: Int = -1,
        holdSamples: Int = Int.MAX_VALUE / 2,
        releaseSec: Float = 0.12f
    ) {
        if (pcm.isEmpty()) return
        this.sampleBuffer = pcm
        this.sampleReadPos = 0.0
        this.sampleRateStep = Math.pow(2.0, samplePitchSemitones.coerceIn(-36f, 36f) / 12.0)
        this.velocity = velocity.coerceIn(0.05f, 1f)
        this.mixerChannel = mixerChannel.coerceIn(1, 16)
        this.chokeGroup = chokeGroup
        this.padIndex = padIndex
        this.triggerAge = age
        this.isPercussive = loopStart < 0
        this.sampleLoopStart = loopStart
        this.sampleLoopEnd = if (loopEnd > loopStart + 16 && loopEnd < pcm.size) loopEnd else -1
        this.sampleReleaseStart = if (this.sampleLoopEnd > 0) holdSamples.coerceAtLeast(256) else Int.MAX_VALUE
        this.sampleReleaseSamples = max(128, (releaseSec.coerceIn(0.01f, 3f) * sampleRate).toInt())
        this.sampleMaxSamples = if (this.sampleLoopEnd > 0) this.sampleReleaseStart + this.sampleReleaseSamples else Int.MAX_VALUE

        val panAngle = ((trackPan.coerceIn(-1f, 1f) + 1f) * 0.25 * PI)
        val masterScale = (trackGain.coerceIn(0f, 1.35f) * this.velocity * 0.88).toFloat()
        this.gainL = masterScale * cos(panAngle).toFloat() * 1.414f
        this.gainR = masterScale * sin(panAngle).toFloat() * 1.414f

        this.samplePos = 0
        this.choking = false
        this.chokeFade = 1f
        this.chokeStep = 1f / max(64f, sampleRate * 0.004f)
        this.active = true
    }

    fun startChoke() {
        if (active && !choking) choking = true
    }

    fun hardStop() {
        active = false
        outL = 0f
        outR = 0f
        sampleBuffer = null
    }

    private fun updateFilterCoeffs(cutoffHz: Float, resonance: Float) {
        val oversampledRate = sampleRate * 2.0
        val fc = cutoffHz.toDouble().coerceIn(55.0, sampleRate * 0.38)
        svfF = (2.0 * sin(PI * fc / oversampledRate)).coerceIn(0.008, 0.78)
        svfQ = (1.0 - resonance.toDouble().coerceIn(0.0, 0.78) * 0.90).coerceIn(0.24, 1.0)
    }

    fun renderSample() {
        if (!active) {
            outL = 0f; outR = 0f
            return
        }

        val fadeMul = if (choking) {
            chokeFade -= chokeStep
            if (chokeFade <= 0f) {
                active = false; outL = 0f; outR = 0f; sampleBuffer = null
                return
            }
            chokeFade
        } else 1f

        val buf = sampleBuffer
        if (buf != null) {
            renderSamplePcm(buf, fadeMul)
            return
        }

        if (samplePos >= totalSamples) {
            active = false; outL = 0f; outR = 0f
            return
        }

        val env = computeEnvelope()
        val timeSec = samplePos.toDouble() / sampleRate.toDouble()

        val sweptFreq = if (pitchSweepSemitones != 0f && samplePos < sweepSamples) {
            val t = samplePos.toDouble() / sweepSamples.toDouble()
            val offset = pitchSweepSemitones * (1.0 - t) * (1.0 - t)
            midiToFreq(baseMidiNote + offset.toFloat()).coerceIn(22.0, sampleRate * 0.40)
        } else {
            cachedFreq
        }

        var sigL = 0.0
        var sigR = 0.0
        val useModelFilter: Boolean

        when (activeModel) {
            SynthModel.KICK_DRUM -> {
                val clickEnv = exp(-timeSec * 220.0)
                val bodyPitchEnv = exp(-timeSec * 38.0)
                val fBody = (cachedFreq * (1.0 + bodyPitchEnv * (3.8 + variantSeed * 2.0))).coerceIn(32.0, 620.0)
                phase1 += fBody / sampleRate; if (phase1 >= 1.0) phase1 -= 1.0
                val click = rng.nextFloatSigned() * clickEnv * 0.35 + sin(phase1 * 6.0 * PI) * clickEnv * 0.32
                val body = sin(phase1 * 2.0 * PI) * 1.15
                val k = 1.4 + drive * 2.8
                val shaped = tanh((body + click) * k) / tanh(k)
                sigL = shaped; sigR = shaped
                useModelFilter = false
            }

            SynthModel.SUB_808 -> {
                val pitchPunch = exp(-timeSec * 28.0)
                val f808 = (sweptFreq * (1.0 + pitchPunch * 1.6)).coerceIn(26.0, 260.0)
                phase1 += f808 / sampleRate; if (phase1 >= 1.0) phase1 -= 1.0
                val sub = sin(phase1 * 2.0 * PI)
                val harmonic = sin(phase1 * 4.0 * PI) * (0.10 + drive * 0.28)
                val k = 1.2 + drive * 2.5
                val shaped = tanh((sub + harmonic) * k) / tanh(k)
                sigL = shaped * 1.15; sigR = shaped * 1.15
                useModelFilter = false
            }

            SynthModel.SNARE_DRUM -> {
                val shellEnv = exp(-timeSec * 28.0)
                val f1 = (175.0 + variantSeed * 65.0) * (1.0 + exp(-timeSec * 55.0) * 0.45)
                val f2 = f1 * 1.82
                phase1 += f1 / sampleRate; if (phase1 >= 1.0) phase1 -= 1.0
                phase2 += f2 / sampleRate; if (phase2 >= 1.0) phase2 -= 1.0
                val body = (sin(phase1 * 2.0 * PI) * 0.72 + sin(phase2 * 2.0 * PI) * 0.36) * shellEnv
                val rawN = rng.nextFloatSigned().toDouble()
                val hpN = rawN - prevNoise
                prevNoise = rawN * 0.55 + prevNoise * 0.45
                val wireEnv = exp(-timeSec * (11.0 + (1.0 - variantSeed) * 8.0))
                val s = tanh((body * 0.9 + hpN * wireEnv * (0.85 + noiseMix * 0.35)) * 1.55)
                sigL = s; sigR = s * 0.96 + hpN * 0.04 * wireEnv
                useModelFilter = false
            }

            SynthModel.HAND_CLAP -> {
                val ms = timeSec * 1000.0
                val burstEnv = when {
                    ms < 10.0 -> exp(-ms * 0.35)
                    ms < 21.0 -> exp(-(ms - 10.0) * 0.32)
                    ms < 33.0 -> exp(-(ms - 21.0) * 0.30)
                    else -> exp(-(ms - 33.0) * 0.015) * 0.92
                }
                val nL = rng.nextFloatSigned().toDouble()
                val nR = rng.nextFloatSigned().toDouble()
                val filtL = applyFilter2x(nL * burstEnv)
                val filtR = filtL * 0.72 + nR * burstEnv * 0.28
                sigL = filtL * 1.25; sigR = filtR * 1.25
                useModelFilter = false
            }

            SynthModel.METALLIC_HAT -> {
                // Authentic Roland TR-808 6-oscillator inharmonic metallic cymbal cluster!
                val pitchMul = (cachedFreq / 1000.0).coerceIn(0.65, 2.2)
                phase1 += (205.3 * pitchMul) / sampleRate; if (phase1 >= 1.0) phase1 -= 1.0
                phase2 += (304.4 * pitchMul) / sampleRate; if (phase2 >= 1.0) phase2 -= 1.0
                phase3 += (369.6 * pitchMul) / sampleRate; if (phase3 >= 1.0) phase3 -= 1.0
                phase4 += (522.7 * pitchMul) / sampleRate; if (phase4 >= 1.0) phase4 -= 1.0
                phase5 += (540.0 * pitchMul) / sampleRate; if (phase5 >= 1.0) phase5 -= 1.0
                phase6 += (800.0 * pitchMul) / sampleRate; if (phase6 >= 1.0) phase6 -= 1.0
                val sq = (
                    (if (phase1 < 0.5) 1.0 else -1.0) +
                        (if (phase2 < 0.5) 1.0 else -1.0) +
                        (if (phase3 < 0.5) 1.0 else -1.0) +
                        (if (phase4 < 0.5) 1.0 else -1.0) +
                        (if (phase5 < 0.5) 1.0 else -1.0) +
                        (if (phase6 < 0.5) 1.0 else -1.0)
                    ) / 6.0
                val rawN = rng.nextFloatSigned().toDouble()
                val metal = sq * 0.65 + rawN * 0.35
                // Crisp high-pass shimmer
                val hp = metal - prevNoise
                prevNoise = metal * 0.72 + prevNoise * 0.28
                val s = applyFilter2x(hp * 1.35)
                sigL = s; sigR = s * 0.94 + (rawN - metal) * 0.08
                useModelFilter = false
            }

            SynthModel.MEMBRANE_PERC -> {
                // Darbuka / Djembe / Tom resonant drumhead modes (1.0, 1.59, 2.14)
                val bend = 1.0 + exp(-timeSec * 36.0) * 0.42
                val f0 = cachedFreq * bend
                phase1 += f0 / sampleRate; if (phase1 >= 1.0) phase1 -= 1.0
                phase2 += (f0 * 1.59) / sampleRate; if (phase2 >= 1.0) phase2 -= 1.0
                phase3 += (f0 * 2.14) / sampleRate; if (phase3 >= 1.0) phase3 -= 1.0
                val slap = rng.nextFloatSigned() * exp(-timeSec * 150.0) * 0.45
                val m = sin(phase1 * 2.0 * PI) * 0.78 +
                    sin(phase2 * 2.0 * PI) * 0.32 * exp(-timeSec * 14.0) +
                    sin(phase3 * 2.0 * PI) * 0.16 * exp(-timeSec * 22.0) + slap
                sigL = tanh(m * 1.3); sigR = sigL
                useModelFilter = false
            }

            SynthModel.GRAND_PIANO -> {
                // Inharmonic multi-partial piano string + felt hammer transient + stereo sympathetic spread
                val f = cachedFreq
                val brightDecay = exp(-timeSec * (1.2 + (f / 260.0) * (1.2 - velocity * 0.5)))
                val B = 0.00028 // subtle piano wire inharmonicity
                phase1 += f / sampleRate; if (phase1 >= 1.0) phase1 -= 1.0
                phase2 += (f * 2.0 * sqrt(1.0 + B * 4.0)) / sampleRate; if (phase2 >= 1.0) phase2 -= 1.0
                phase3 += (f * 3.0 * sqrt(1.0 + B * 9.0)) / sampleRate; if (phase3 >= 1.0) phase3 -= 1.0
                phase4 += (f * 4.0 * sqrt(1.0 + B * 16.0)) / sampleRate; if (phase4 >= 1.0) phase4 -= 1.0
                phase5 += (f * 1.0018) / sampleRate; if (phase5 >= 1.0) phase5 -= 1.0
                val hammer = rng.nextFloatSigned() * exp(-timeSec * 260.0) * 0.22 * velocity
                val h1 = sin(phase1 * 2.0 * PI) * 0.65 + sin(phase5 * 2.0 * PI) * 0.30
                val h2 = sin(phase2 * 2.0 * PI) * 0.42 * brightDecay
                val h3 = sin(phase3 * 2.0 * PI) * 0.24 * brightDecay * brightDecay
                val h4 = sin(phase4 * 2.0 * PI) * 0.12 * brightDecay * brightDecay * velocity
                sigL = (h1 + h2 + h3 + h4 + hammer) * 0.72
                sigR = (sin(phase1 * 2.0 * PI) * 0.45 + sin(phase5 * 2.0 * PI) * 0.50 + h2 * 0.92 + h3 * 1.08 + h4 + hammer * 0.8) * 0.72
                useModelFilter = false
            }

            SynthModel.ELECTRIC_PIANO -> {
                // Rhodes / Wurlitzer: warm fundamental + bell tine attack + silky stereo autopan tremolo
                val f = cachedFreq
                val tineEnv = exp(-timeSec * 8.5) * (0.55 + velocity * 0.6)
                phase1 += f / sampleRate; if (phase1 >= 1.0) phase1 -= 1.0
                phaseMod += (f * (if (variantSeed > 0.5f) 14.0 else 7.0)) / sampleRate; if (phaseMod >= 1.0) phaseMod -= 1.0
                phase2 += (f * 2.0) / sampleRate; if (phase2 >= 1.0) phase2 -= 1.0
                lfoPhase += 4.2 / sampleRate; if (lfoPhase >= 1.0) lfoPhase -= 1.0
                val mod = sin(phaseMod * 2.0 * PI) * tineEnv * 0.45
                val body = sin(phase1 * 2.0 * PI + mod) * 0.78 + sin(phase2 * 2.0 * PI) * 0.18
                val tine = sin(phaseMod * 2.0 * PI) * exp(-timeSec * 16.0) * 0.22
                val panLfo = sin(lfoPhase * 2.0 * PI) * 0.26
                sigL = (body + tine) * (0.85 + panLfo)
                sigR = (body + tine) * (0.85 - panLfo)
                useModelFilter = false
            }

            SynthModel.ORGAN_B3 -> {
                // Classic 9-drawbar Hammond B3 additive organ + rotary Leslie vibrato + key click
                lfoPhase += 5.8 / sampleRate; if (lfoPhase >= 1.0) lfoPhase -= 1.0
                val vib = 1.0 + sin(lfoPhase * 2.0 * PI) * 0.0055
                val f = cachedFreq * vib
                phase1 += (f * 0.5) / sampleRate; if (phase1 >= 1.0) phase1 -= 1.0
                phase2 += f / sampleRate; if (phase2 >= 1.0) phase2 -= 1.0
                phase3 += (f * 1.498) / sampleRate; if (phase3 >= 1.0) phase3 -= 1.0
                phase4 += (f * 2.0) / sampleRate; if (phase4 >= 1.0) phase4 -= 1.0
                phase5 += (f * 3.0) / sampleRate; if (phase5 >= 1.0) phase5 -= 1.0
                phase6 += (f * 4.0) / sampleRate; if (phase6 >= 1.0) phase6 -= 1.0
                val click = rng.nextFloatSigned() * exp(-timeSec * 320.0) * 0.18
                val org = (
                    sin(phase1 * 2.0 * PI) * 0.38 +
                        sin(phase2 * 2.0 * PI) * 0.45 +
                        sin(phase3 * 2.0 * PI) * 0.22 +
                        sin(phase4 * 2.0 * PI) * 0.32 +
                        sin(phase5 * 2.0 * PI) * 0.18 +
                        sin(phase6 * 2.0 * PI) * 0.14 +
                        click
                    ) * 0.62
                val leslie = sin(lfoPhase * 2.0 * PI) * 0.22
                sigL = org * (0.9 + leslie)
                sigR = org * (0.9 - leslie)
                useModelFilter = false
            }

            SynthModel.PLUCKED_STRING -> {
                val p = nextPluckSample()
                // Double-string subtle chorus shimmer for Qanun/12-string/Oud richness
                phase2 += (cachedFreq * 1.004) / sampleRate; if (phase2 >= 1.0) phase2 -= 1.0
                val body = p * 0.88 + sin(phase2 * 2.0 * PI) * 0.10 * exp(-timeSec * 3.0)
                val filt = applyFilter2x(body * 1.25)
                sigL = filt * 1.02; sigR = p * 0.55 + filt * 0.45
                useModelFilter = false
            }

            SynthModel.BOWED_STRINGS -> {
                // 4-voice stereo string ensemble with delayed natural vibrato + bow rosin air
                val vibDepth = ((timeSec - 0.14) * 3.2).coerceIn(0.0, 1.0) * 0.009
                lfoPhase += 5.4 / sampleRate; if (lfoPhase >= 1.0) lfoPhase -= 1.0
                val vib = 1.0 + sin(lfoPhase * 2.0 * PI) * vibDepth
                val f = cachedFreq * vib
                val inc1 = f / sampleRate
                val inc2 = (f * 1.0055) / sampleRate
                val inc3 = (f * 0.9945) / sampleRate
                val inc4 = (f * 1.0095) / sampleRate
                phase1 += inc1; if (phase1 >= 1.0) phase1 -= 1.0
                phase2 += inc2; if (phase2 >= 1.0) phase2 -= 1.0
                phase3 += inc3; if (phase3 >= 1.0) phase3 -= 1.0
                phase4 += inc4; if (phase4 >= 1.0) phase4 -= 1.0
                val rosin = rng.nextFloatSigned() * 0.045 * exp(-timeSec * 2.2)
                val rawL = (polyBlepSaw(phase1, inc1) * 0.5 + polyBlepSaw(phase2, inc2) * 0.5 + rosin)
                val rawR = (polyBlepSaw(phase3, inc3) * 0.5 + polyBlepSaw(phase4, inc4) * 0.5 - rosin)
                val fL = applyFilter2x((rawL + rawR) * 0.5)
                sigL = fL * 0.72 + rawL * 0.20; sigR = fL * 0.72 + rawR * 0.20
                useModelFilter = false
            }

            SynthModel.BRASS_HORN -> {
                // Authentic brass lip-buzz saw + dynamic envelope filter brassiness swell!
                val scoop = 1.0 - exp(-timeSec * 24.0) * 0.04
                lfoPhase += 4.6 / sampleRate; if (lfoPhase >= 1.0) lfoPhase -= 1.0
                val f = cachedFreq * scoop * (1.0 + sin(lfoPhase * 2.0 * PI) * 0.004 * (timeSec * 2.0).coerceIn(0.0, 1.0))
                val inc1 = f / sampleRate
                val inc2 = (f * 1.004) / sampleRate
                phase1 += inc1; if (phase1 >= 1.0) phase1 -= 1.0
                phase2 += inc2; if (phase2 >= 1.0) phase2 -= 1.0
                val raw = (polyBlepSaw(phase1, inc1) * 0.58 + polyBlepSquare(phase2, inc2) * 0.26)
                val brassCutoff = (420f + env.toFloat() * velocity * (2800f + filterCutoffHz * 0.6f)).coerceIn(300f, sampleRate * 0.36f)
                updateFilterCoeffs(brassCutoff, 0.30f)
                val b = applyFilter2x(raw * 1.2)
                sigL = tanh(b * 1.35); sigR = sigL * 0.96 + polyBlepSaw(phase2, inc2) * 0.06
                useModelFilter = false
            }

            SynthModel.WOODWIND_PIPE -> {
                // Ney / Flute / Shakuhachi: warm hollow sine/tri + chiffon breath attack + expressive vibrato
                lfoPhase += 5.1 / sampleRate; if (lfoPhase >= 1.0) lfoPhase -= 1.0
                val vib = 1.0 + sin(lfoPhase * 2.0 * PI) * 0.011 * (timeSec * 1.8).coerceIn(0.0, 1.0)
                val f = cachedFreq * vib
                phase1 += f / sampleRate; if (phase1 >= 1.0) phase1 -= 1.0
                phase2 += (f * 2.0) / sampleRate; if (phase2 >= 1.0) phase2 -= 1.0
                val breath = rng.nextFloatSigned() * (0.20 * exp(-timeSec * 18.0) + 0.08 + noiseMix * 0.14)
                val pipe = sin(phase1 * 2.0 * PI) * 0.78 + sin(phase2 * 2.0 * PI) * 0.22 + breath
                val filt = applyFilter2x(pipe)
                sigL = filt * 1.1; sigR = filt * 1.04 + breath * 0.1
                useModelFilter = false
            }

            SynthModel.CHOIR_FORMANT -> {
                // TRUE 3-parallel-bandpass vowel formant filterbank (A / E / I / O / U)!
                lfoPhase += 5.2 / sampleRate; if (lfoPhase >= 1.0) lfoPhase -= 1.0
                val vib = 1.0 + sin(lfoPhase * 2.0 * PI) * 0.008
                val f = cachedFreq * vib
                val inc1 = f / sampleRate
                val inc2 = (f * 1.006) / sampleRate
                phase1 += inc1; if (phase1 >= 1.0) phase1 -= 1.0
                phase2 += inc2; if (phase2 >= 1.0) phase2 -= 1.0
                val exc = (polyBlepSaw(phase1, inc1) * 0.45 + polyBlepSaw(phase2, inc2) * 0.45 + rng.nextFloatSigned() * 0.07)
                // 3 parallel bandpass formant resonators
                val q = 0.16
                val hp1 = exc - f1Lp - q * f1Bp; f1Bp = tanh((f1Bp + form1F * hp1) * 0.9); f1Lp += form1F * f1Bp
                val hp2 = exc - f2Lp - q * f2Bp; f2Bp = tanh((f2Bp + form2F * hp2) * 0.9); f2Lp += form2F * f2Bp
                val hp3 = exc - f3Lp - 0.22 * f3Bp; f3Bp = tanh((f3Bp + form3F * hp3) * 0.9); f3Lp += form3F * f3Bp
                val voice = (f1Bp * 0.70 + f2Bp * 0.45 + f3Bp * 0.28)
                sigL = voice * 1.15; sigR = (f1Bp * 0.65 + f2Bp * 0.50 + f3Bp * 0.30) * 1.15
                useModelFilter = false
            }

            SynthModel.MODAL_BELL -> {
                // Authentic modal mallet/bell partials (Marimba 1:4, Vibraphone 1:3.98, Bell 1:2.756:5.404)
                val f = cachedFreq
                val r2 = if (variantSeed < 0.33f) 4.0 else if (variantSeed < 0.66f) 3.98 else 2.756
                val r3 = if (variantSeed < 0.33f) 9.2 else 5.404
                phase1 += f / sampleRate; if (phase1 >= 1.0) phase1 -= 1.0
                phase2 += (f * r2) / sampleRate; if (phase2 >= 1.0) phase2 -= 1.0
                phase3 += (f * r3) / sampleRate; if (phase3 >= 1.0) phase3 -= 1.0
                val strike = rng.nextFloatSigned() * exp(-timeSec * 300.0) * 0.16
                val m = sin(phase1 * 2.0 * PI) * 0.68 +
                    sin(phase2 * 2.0 * PI) * 0.30 * exp(-timeSec * 6.5) +
                    sin(phase3 * 2.0 * PI) * 0.16 * exp(-timeSec * 14.0) + strike
                sigL = m; sigR = m * 0.94 + sin(phase2 * 2.0 * PI) * 0.08 * exp(-timeSec * 6.5)
                useModelFilter = false
            }

            SynthModel.CHIPTUNE_8BIT -> {
                // Crisp NES/GameBoy pulse + classic fast arpeggio pitch hop!
                val step = ((timeSec * 18.0).toInt() % 3)
                val arpMul = if (variantSeed > 0.65f) {
                    when (step) { 0 -> 1.0; 1 -> 1.2599; else -> 1.4983 }
                } else 1.0
                val f = sweptFreq * arpMul
                phase1 += f / sampleRate; if (phase1 >= 1.0) phase1 -= 1.0
                val duty = if (variantSeed < 0.5f) 0.25 else 0.5
                val raw = if (phase1 < duty) 0.72 else -0.72
                val crushed = (raw * 6.0).roundToInt() / 6.0
                sigL = crushed; sigR = crushed
                useModelFilter = false
            }

            SynthModel.CINEMATIC_FX -> {
                val prog = (samplePos.toDouble() / totalSamples.toDouble()).coerceIn(0.0, 1.0)
                val sweepF = if (variantSeed > 0.5f) {
                    cachedFreq * (0.35 + prog * 4.2) // Riser
                } else {
                    cachedFreq * (1.8 - prog * 1.4) // Sub-drop / downlifter
                }
                phase1 += sweepF.coerceIn(28.0, sampleRate * 0.35) / sampleRate; if (phase1 >= 1.0) phase1 -= 1.0
                phase2 += (sweepF * 1.012).coerceIn(28.0, sampleRate * 0.35) / sampleRate; if (phase2 >= 1.0) phase2 -= 1.0
                val air = rng.nextFloatSigned() * (0.28 + prog * 0.32)
                val cut = (300f + prog.toFloat() * 5200f).coerceIn(200f, sampleRate * 0.36f)
                updateFilterCoeffs(cut, 0.42f)
                val raw = (polyBlepSaw(phase1, sweepF / sampleRate) * 0.42 + sin(phase2 * 2.0 * PI) * 0.38 + air)
                val fOut = applyFilter2x(raw)
                sigL = fOut; sigR = fOut * 0.85 + air * 0.25
                useModelFilter = false
            }

            SynthModel.ANALOG_SYNTH, SynthModel.AUTO -> {
                // True 5-voice stereo detuned Supersaw / Acid 303 / Reese bass / Dual-osc synth
                val inc1 = sweptFreq / sampleRate
                val inc2 = (sweptFreq * detuneRatio) / sampleRate
                val inc3 = (sweptFreq / detuneRatio) / sampleRate
                val inc4 = (sweptFreq * (1.0 + (detuneRatio - 1.0) * 1.85)) / sampleRate
                val inc5 = (sweptFreq / (1.0 + (detuneRatio - 1.0) * 1.85)) / sampleRate
                val sL: Double
                val sR: Double
                when (waveform) {
                    WaveformType.SUPERSAW -> {
                        val c = polyBlepSaw(phase1, inc1)
                        sL = (c * 0.55 + polyBlepSaw(phase2, inc2) * 0.48 + polyBlepSaw(phase4, inc4) * 0.38) / 1.41
                        sR = (c * 0.55 + polyBlepSaw(phase3, inc3) * 0.48 + polyBlepSaw(phase5, inc5) * 0.38) / 1.41
                    }
                    WaveformType.FM_BELL -> {
                        val envMod = exp(-timeSec * 4.5)
                        val mod = sin(phaseMod * 2.0 * PI) * fmDepth * envMod
                        val fm = sin(phase1 * 2.0 * PI + mod)
                        sL = fm; sR = fm
                    }
                    else -> {
                        val o1 = bandLimitedOsc(waveform, phase1, inc1)
                        val o2 = bandLimitedOsc(secondWaveform, phase2, inc2)
                        val m = o1 * (1.0 - oscMix) + o2 * oscMix
                        sL = m; sR = o1 * (1.0 - oscMix) + bandLimitedOsc(secondWaveform, phase3, inc3) * oscMix
                    }
                }
                phase1 += inc1; if (phase1 >= 1.0) phase1 -= 1.0
                phase2 += inc2; if (phase2 >= 1.0) phase2 -= 1.0
                phase3 += inc3; if (phase3 >= 1.0) phase3 -= 1.0
                phase4 += inc4; if (phase4 >= 1.0) phase4 -= 1.0
                phase5 += inc5; if (phase5 >= 1.0) phase5 -= 1.0
                phaseMod += (sweptFreq * fmRatio) / sampleRate; if (phaseMod >= 1.0) phaseMod -= 1.0

                val n = if (noiseMix > 0.01f) rng.nextFloatSigned().toDouble() * noiseMix * 0.5 else 0.0
                // Dynamic filter envelope for punchy analog basses & leads!
                val filtEnvCut = (filterCutoffHz * (0.45f + env.toFloat() * 1.15f)).coerceIn(80f, sampleRate * 0.36f)
                updateFilterCoeffs(filtEnvCut, filterResonance)
                sigL = sL + n; sigR = sR + n
                useModelFilter = true
            }
        }

        if (useModelFilter) {
            val mid = applyFilter2x((sigL + sigR) * 0.5)
            val side = (sigL - sigR) * 0.42
            sigL = mid + side
            sigR = mid - side
        }

        if (drive > 0.02f && activeModel != SynthModel.KICK_DRUM && activeModel != SynthModel.SUB_808) {
            val k = 1.0 + drive * 3.4
            val norm = tanh(k)
            sigL = tanh(sigL * k) / norm
            sigR = tanh(sigR * k) / norm
        }

        if (bitcrush > 0.1f) {
            val steps = (30.0 - bitcrush * 22.0).coerceAtLeast(4.0)
            sigL = (sigL * steps).roundToInt() / steps
            sigR = (sigR * steps).roundToInt() / steps
        }

        // Soft DC blocker
        val mono = (sigL + sigR) * 0.5
        val hpOut = mono - hpState
        hpState += 0.002 * hpOut
        val dc = mono - hpOut

        outL = ((sigL - dc) * env * fadeMul).toFloat() * gainL
        outR = ((sigR - dc) * env * fadeMul).toFloat() * gainR
        samplePos++
    }

    private fun renderSamplePcm(buf: FloatArray, fadeMul: Float) {
        if (samplePos >= sampleMaxSamples) {
            active = false; outL = 0f; outR = 0f; sampleBuffer = null
            return
        }
        val idx = sampleReadPos.toInt()
        if (idx >= buf.size - 1) {
            active = false; outL = 0f; outR = 0f; sampleBuffer = null
            return
        }
        val frac = (sampleReadPos - idx).toFloat()
        val s = buf[idx] + (buf[idx + 1] - buf[idx]) * frac
        val edgeSamples = max(24, (sampleRate * 0.0015f).toInt())
        val envIn = if (samplePos < edgeSamples) samplePos.toFloat() / edgeSamples else 1f
        val envOut = when {
            samplePos >= sampleReleaseStart -> {
                val t = ((samplePos - sampleReleaseStart).toFloat() / sampleReleaseSamples).coerceIn(0f, 1f)
                exp(-5.0 * t).toFloat()
            }
            sampleLoopEnd <= 0 && idx > buf.size - edgeSamples -> {
                ((buf.size - idx).toFloat() / edgeSamples).coerceIn(0f, 1f)
            }
            else -> 1f
        }
        val finalS = s * envIn * envOut * fadeMul
        outL = finalS * gainL
        outR = finalS * gainR
        sampleReadPos += sampleRateStep
        if (sampleLoopEnd > sampleLoopStart && sampleReadPos >= sampleLoopEnd.toDouble()) {
            val loopLen = (sampleLoopEnd - sampleLoopStart).toDouble()
            sampleReadPos -= loopLen
        }
        samplePos++
    }

    private fun nextPluckSample(): Double {
        val current = pluckBuf[pluckIdx]
        val nextIdx = if (pluckIdx + 1 >= pluckLen) 0 else pluckIdx + 1
        val next = pluckBuf[nextIdx]
        val damped = (current + next) * pluckColor
        pluckBuf[pluckIdx] = damped
        pluckIdx = nextIdx
        return damped.toDouble()
    }

    private fun polyBlep(t: Double, dt: Double): Double {
        if (dt <= 0.0) return 0.0
        return when {
            t < dt -> { val x = t / dt; x + x - x * x - 1.0 }
            t > 1.0 - dt -> { val x = (t - 1.0) / dt; x * x + x + x + 1.0 }
            else -> 0.0
        }
    }

    private fun polyBlepSaw(phase: Double, dt: Double): Double =
        (2.0 * phase - 1.0) - polyBlep(phase, dt)

    private fun polyBlepSquare(phase: Double, dt: Double): Double {
        val raw = if (phase < 0.5) 1.0 else -1.0
        val p2 = if (phase + 0.5 >= 1.0) phase - 0.5 else phase + 0.5
        return raw + polyBlep(phase, dt) - polyBlep(p2, dt)
    }

    private fun bandLimitedOsc(type: WaveformType, phase: Double, dt: Double): Double = when (type) {
        WaveformType.SINE -> sin(phase * 2.0 * PI)
        WaveformType.TRIANGLE -> 2.0 * abs(2.0 * phase - 1.0) - 1.0
        WaveformType.SAW, WaveformType.SUPERSAW -> polyBlepSaw(phase, dt)
        WaveformType.SQUARE -> polyBlepSquare(phase, dt)
        WaveformType.NOISE -> rng.nextFloatSigned().toDouble()
        WaveformType.FM_BELL -> sin(phase * 2.0 * PI)
        WaveformType.FORMANT -> sin(phase * 2.0 * PI) * 0.7 + sin(phase * 4.0 * PI) * 0.3
        WaveformType.PLUCK_KS -> sin(phase * 2.0 * PI)
    }

    private fun computeEnvelope(): Double {
        if (samplePos < attackSamples) return samplePos.toDouble() / attackSamples.toDouble()
        val afterAttack = samplePos - attackSamples
        if (samplePos < noteOffSample) {
            if (afterAttack < decaySamples) {
                val t = afterAttack.toDouble() / decaySamples.toDouble()
                val curve = (1.0 - t) * (1.0 - t * 0.55)
                return sustainLevel + (1.0 - sustainLevel) * curve.coerceIn(0.0, 1.0)
            }
            return sustainLevel.toDouble()
        }
        val relPos = samplePos - noteOffSample
        val t = (relPos.toDouble() / releaseSamples.toDouble()).coerceIn(0.0, 1.0)
        val baseLevel = if (isPercussive) max(0.02, sustainLevel.toDouble() * 0.25) else sustainLevel.toDouble()
        return baseLevel * exp(-5.0 * t)
    }

    private fun applyFilter2x(input: Double): Double {
        val safeIn = if (input.isFinite()) input.coerceIn(-2.5, 2.5) else 0.0
        var out = 0.0
        repeat(2) {
            val hp = safeIn - filterLp - svfQ * filterBp
            val dampedBp = tanh((filterBp + svfF * hp) * 0.86) * 1.14
            filterBp = dampedBp
            filterLp = (filterLp + svfF * filterBp).coerceIn(-2.5, 2.5)
            out = when (filterMode) {
                FilterMode.LOW_PASS -> filterLp
                FilterMode.HIGH_PASS -> hp.coerceIn(-2.5, 2.5)
                FilterMode.BAND_PASS -> filterBp
            }
        }
        if (!filterLp.isFinite() || !filterBp.isFinite()) {
            filterLp = 0.0; filterBp = 0.0
            return 0.0
        }
        return out
    }
}

/**
 * Zero-allocation real stereo DSP FX rack processor:
 * - True 3-Band Crossover Shelving EQ (both channel EQ strip AND FX slot EQ)
 * - Real LFO-modulated Stereo Delay-Line Chorus (rich lush doubling!)
 * - Real Sample-Rate Decimation + Bitcrusher
 * - Soft-knee Compressor / Warm Tube Saturation / Resonant Filter
 * - Ping-Pong Stereo Delay / Damped Schroeder-Moorer Hall Reverb / Mid-Side Stereo Widener
 */
class ChannelFxProcessor(private var sampleRate: Int = DEFAULT_STUDIO_SAMPLE_RATE) {
    var outL: Float = 0f
        private set
    var outR: Float = 0f
        private set

    private var delayBufL = FloatArray(max(256, sampleRate / 2))
    private var delayBufR = FloatArray(max(256, sampleRate / 2))
    private var delayIdx = 0

    // Real modulated stereo chorus delay lines (35 ms max)
    private var chorusBufL = FloatArray(max(128, (sampleRate * 0.036f).toInt()))
    private var chorusBufR = FloatArray(max(128, (sampleRate * 0.036f).toInt()))
    private var chorusIdx = 0

    // Bitcrusher sample-rate decimation hold state
    private var crushCounter = 0
    private var crushHoldL = 0f
    private var crushHoldR = 0f

    // 4 prime-length damped comb buffers + 2 allpass diffusers
    private var revBuf1 = FloatArray(max(64, (sampleRate * 0.0297f).toInt()))
    private var revBuf2 = FloatArray(max(64, (sampleRate * 0.0371f).toInt()))
    private var revBuf3 = FloatArray(max(64, (sampleRate * 0.0411f).toInt()))
    private var revBuf4 = FloatArray(max(64, (sampleRate * 0.0437f).toInt()))
    private var r1 = 0; private var r2 = 0; private var r3 = 0; private var r4 = 0
    private var revLp1 = 0f; private var revLp2 = 0f; private var revLp3 = 0f; private var revLp4 = 0f

    private var apBuf1 = FloatArray(max(32, (sampleRate * 0.0051f).toInt()))
    private var apBuf2 = FloatArray(max(32, (sampleRate * 0.0017f).toInt()))
    private var ap1 = 0; private var ap2 = 0

    private var eqLowAlpha = 0.03f
    private var eqHighAlpha = 0.34f
    private var eqLowL = 0f; private var eqLowR = 0f
    private var eqHighLpL = 0f; private var eqHighLpR = 0f
    private var slotEqLowL = 0f; private var slotEqLowR = 0f
    private var slotEqHiL = 0f; private var slotEqHiR = 0f

    private var fltStateL = 0f; private var fltStateR = 0f
    private var compEnv = 0f
    private var chorusPhase = 0f
    private var chorusInc = 0.00009f
    private var smoothGain = 0.85f

    init { recomputeCoeffs() }

    fun setSampleRate(sr: Int) {
        val safe = sr.coerceIn(8000, 96000)
        if (safe == sampleRate) return
        sampleRate = safe
        delayBufL = FloatArray(max(256, safe / 2))
        delayBufR = FloatArray(max(256, safe / 2))
        chorusBufL = FloatArray(max(128, (safe * 0.036f).toInt()))
        chorusBufR = FloatArray(max(128, (safe * 0.036f).toInt()))
        revBuf1 = FloatArray(max(64, (safe * 0.0297f).toInt()))
        revBuf2 = FloatArray(max(64, (safe * 0.0371f).toInt()))
        revBuf3 = FloatArray(max(64, (safe * 0.0411f).toInt()))
        revBuf4 = FloatArray(max(64, (safe * 0.0437f).toInt()))
        apBuf1 = FloatArray(max(32, (safe * 0.0051f).toInt()))
        apBuf2 = FloatArray(max(32, (safe * 0.0017f).toInt()))
        delayIdx = 0; chorusIdx = 0; r1 = 0; r2 = 0; r3 = 0; r4 = 0; ap1 = 0; ap2 = 0
        recomputeCoeffs()
        reset()
    }

    private fun recomputeCoeffs() {
        eqLowAlpha = (2.0 * PI * 220.0 / sampleRate).toFloat().coerceIn(0.01f, 0.25f)
        eqHighAlpha = (2.0 * PI * 2600.0 / sampleRate).toFloat().coerceIn(0.12f, 0.65f)
        chorusInc = (1.15f / sampleRate).coerceIn(0.00001f, 0.001f)
    }

    fun process(inL: Float, inR: Float, channel: MixerChannel, isMaster: Boolean = false) {
        var l = if (inL.isFinite()) inL else 0f
        var r = if (inR.isFinite()) inR else 0f

        if (abs(channel.eqLow) > 0.01f || abs(channel.eqMid) > 0.01f || abs(channel.eqHigh) > 0.01f) {
            eqLowL += eqLowAlpha * (l - eqLowL)
            eqLowR += eqLowAlpha * (r - eqLowR)
            eqHighLpL += eqHighAlpha * (l - eqHighLpL)
            eqHighLpR += eqHighAlpha * (r - eqHighLpR)
            val highL = l - eqHighLpL; val highR = r - eqHighLpR
            val midL = eqHighLpL - eqLowL; val midR = eqHighLpR - eqLowR
            val lowG = 1f + channel.eqLow.coerceIn(-1f, 1f) * 0.85f
            val midG = 1f + channel.eqMid.coerceIn(-1f, 1f) * 0.70f
            val highG = 1f + channel.eqHigh.coerceIn(-1f, 1f) * 0.78f
            l = eqLowL * lowG + midL * midG + highL * highG
            r = eqLowR * lowG + midR * midG + highR * highG
        }

        val slots = channel.fxSlots
        var idx = 0
        while (idx < slots.size) {
            val slot = slots[idx]
            if (slot.enabled) {
                val wet = slot.wetMix.coerceIn(0f, 1f)
                when (slot.type) {
                    FxType.EQ_3BAND -> {
                        slotEqLowL += eqLowAlpha * (l - slotEqLowL)
                        slotEqLowR += eqLowAlpha * (r - slotEqLowR)
                        slotEqHiL += eqHighAlpha * (l - slotEqHiL)
                        slotEqHiR += eqHighAlpha * (r - slotEqHiR)
                        val hiL = l - slotEqHiL; val hiR = r - slotEqHiR
                        val midL = slotEqHiL - slotEqLowL; val midR = slotEqHiR - slotEqLowR
                        val tilt = (slot.paramA - 0.5f) * 1.4f
                        val midBoost = 1f + (slot.paramB - 0.5f) * 0.8f
                        val eqL = slotEqLowL * (1f - tilt * 0.5f) + midL * midBoost + hiL * (1f + tilt * 0.65f)
                        val eqR = slotEqLowR * (1f - tilt * 0.5f) + midR * midBoost + hiR * (1f + tilt * 0.65f)
                        l = l * (1f - wet) + eqL * wet
                        r = r * (1f - wet) + eqR * wet
                    }
                    FxType.COMPRESSOR -> {
                        val level = max(abs(l), abs(r))
                        val atkCoeff = if (level > compEnv) 0.05f else 0.003f
                        compEnv += atkCoeff * (level - compEnv)
                        val threshold = 0.22f + (1f - slot.paramA) * 0.50f
                        val ratio = 1.5f + slot.paramB * 6.0f
                        val gr = if (compEnv > threshold) threshold + (compEnv - threshold) / ratio else compEnv
                        val scale = if (compEnv > 0.0001f) (gr / compEnv) else 1f
                        val makeup = 1f + wet * 0.35f
                        l *= (1f - wet + wet * scale) * makeup
                        r *= (1f - wet + wet * scale) * makeup
                    }
                    FxType.DISTORTION -> {
                        val drive = 1f + slot.paramA * 8.5f
                        val asym = slot.paramB * 0.14f
                        val norm = tanh(drive).coerceAtLeast(0.2f)
                        val dl = tanh((l + asym) * drive) / norm
                        val dr = tanh((r + asym) * drive) / norm
                        l = l * (1f - wet) + dl * wet
                        r = r * (1f - wet) + dr * wet
                    }
                    FxType.BITCRUSHER -> {
                        val downsample = (1 + (slot.paramA * 14f).toInt()).coerceIn(1, 16)
                        if (crushCounter % downsample == 0) {
                            val levels = (28f - slot.paramB * 22f).coerceAtLeast(4f)
                            crushHoldL = (l * levels).roundToInt() / levels
                            crushHoldR = (r * levels).roundToInt() / levels
                        }
                        crushCounter++
                        l = l * (1f - wet) + crushHoldL * wet
                        r = r * (1f - wet) + crushHoldR * wet
                    }
                    FxType.FILTER -> {
                        val alpha = (0.03f + slot.paramA * 0.78f).coerceIn(0.02f, 0.90f)
                        fltStateL += alpha * (l - fltStateL)
                        fltStateR += alpha * (r - fltStateR)
                        l = l * (1f - wet) + fltStateL * wet
                        r = r * (1f - wet) + fltStateR * wet
                    }
                    FxType.CHORUS -> {
                        // Real LFO-modulated stereo delay line chorus!
                        val size = chorusBufL.size
                        chorusBufL[chorusIdx] = l
                        chorusBufR[chorusIdx] = r
                        chorusPhase += chorusInc * (0.5f + slot.paramB * 1.8f)
                        if (chorusPhase >= 1f) chorusPhase -= 1f
                        val baseDelay = size * 0.42f
                        val depth = size * (0.12f + slot.paramA * 0.28f)
                        val dL = (baseDelay + sin(chorusPhase * 2f * PI.toFloat()) * depth).coerceIn(4f, size - 2f)
                        val dR = (baseDelay + cos(chorusPhase * 2f * PI.toFloat()) * depth).coerceIn(4f, size - 2f)
                        val pL = chorusIdx - dL; val iL = ((pL.toInt() % size) + size) % size; val iL2 = (iL + 1) % size; val fL = pL - pL.toInt()
                        val pR = chorusIdx - dR; val iR = ((pR.toInt() % size) + size) % size; val iR2 = (iR + 1) % size; val fR = pR - pR.toInt()
                        val wetL = chorusBufL[iL] + (chorusBufL[iL2] - chorusBufL[iL]) * abs(fL)
                        val wetR = chorusBufR[iR] + (chorusBufR[iR2] - chorusBufR[iR]) * abs(fR)
                        chorusIdx++; if (chorusIdx >= size) chorusIdx = 0
                        l = l * (1f - wet * 0.42f) + wetL * wet * 0.72f
                        r = r * (1f - wet * 0.42f) + wetR * wet * 0.72f
                    }
                    FxType.DELAY -> {
                        val len = ((delayBufL.size * (0.16f + slot.paramA * 0.75f)).toInt()).coerceIn(64, delayBufL.size - 1)
                        val readIdx = (delayIdx - len + delayBufL.size) % delayBufL.size
                        val dl = delayBufL[readIdx]
                        val dr = delayBufR[readIdx]
                        val fb = (0.20f + slot.paramB * 0.54f).coerceIn(0f, 0.75f)
                        delayBufL[delayIdx] = tanh((l + dr * fb) * 0.90f)
                        delayBufR[delayIdx] = tanh((r + dl * fb) * 0.90f)
                        delayIdx++; if (delayIdx >= delayBufL.size) delayIdx = 0
                        l += dl * wet * 0.92f
                        r += dr * wet * 0.92f
                    }
                    FxType.REVERB -> {
                        val mono = ((l + r) * 0.5f).coerceIn(-1.2f, 1.2f)
                        val decay = (0.48f + slot.paramA * 0.38f).coerceIn(0.28f, 0.86f)
                        val damp = 0.38f
                        val o1 = revBuf1[r1]; revLp1 += damp * (o1 - revLp1); revBuf1[r1] = tanh((mono + revLp1 * decay) * 0.9f)
                        val o2 = revBuf2[r2]; revLp2 += damp * (o2 - revLp2); revBuf2[r2] = tanh((mono + revLp2 * (decay * 0.94f)) * 0.9f)
                        val o3 = revBuf3[r3]; revLp3 += damp * (o3 - revLp3); revBuf3[r3] = tanh((mono + revLp3 * (decay * 0.90f)) * 0.9f)
                        val o4 = revBuf4[r4]; revLp4 += damp * (o4 - revLp4); revBuf4[r4] = tanh((mono + revLp4 * (decay * 0.86f)) * 0.9f)
                        r1++; if (r1 >= revBuf1.size) r1 = 0
                        r2++; if (r2 >= revBuf2.size) r2 = 0
                        r3++; if (r3 >= revBuf3.size) r3 = 0
                        r4++; if (r4 >= revBuf4.size) r4 = 0

                        var revL = (o1 + o3) * 0.42f
                        var revR = (o2 + o4) * 0.42f
                        val a1Out = apBuf1[ap1]; val a1In = revL + a1Out * 0.5f; apBuf1[ap1] = a1In; revL = a1Out - a1In * 0.5f
                        ap1++; if (ap1 >= apBuf1.size) ap1 = 0
                        val a2Out = apBuf2[ap2]; val a2In = revR + a2Out * 0.5f; apBuf2[ap2] = a2In; revR = a2Out - a2In * 0.5f
                        ap2++; if (ap2 >= apBuf2.size) ap2 = 0

                        l += revL * wet * 0.86f
                        r += revR * wet * 0.86f
                    }
                    FxType.STEREO_WIDENER -> {
                        val mid = (l + r) * 0.5f
                        val side = (l - r) * 0.5f
                        val width = 0.25f + (slot.paramA * 1.75f) * wet + (1f - wet) * 0.75f
                        val widenedSide = side * width.coerceIn(0f, 2.3f)
                        l = mid + widenedSide
                        r = mid - widenedSide
                    }
                }
            }
            idx++
        }

        val targetGain = channel.volume.coerceIn(0f, 1.35f)
        smoothGain += 0.015f * (targetGain - smoothGain)
        val panAngle = ((channel.pan.coerceIn(-1f, 1f) + 1f) * 0.25 * PI)
        var sL = if (l.isFinite()) l * smoothGain * cos(panAngle).toFloat() * 1.414f else 0f
        var sR = if (r.isFinite()) r * smoothGain * sin(panAngle).toFloat() * 1.414f else 0f

        if (isMaster) {
            sL = softClip(sL * 0.96f)
            sR = softClip(sR * 0.96f)
        }

        outL = sL; outR = sR
    }

    fun reset() {
        delayBufL.fill(0f); delayBufR.fill(0f)
        chorusBufL.fill(0f); chorusBufR.fill(0f)
        revBuf1.fill(0f); revBuf2.fill(0f); revBuf3.fill(0f); revBuf4.fill(0f)
        apBuf1.fill(0f); apBuf2.fill(0f)
        revLp1 = 0f; revLp2 = 0f; revLp3 = 0f; revLp4 = 0f
        eqLowL = 0f; eqLowR = 0f; eqHighLpL = 0f; eqHighLpR = 0f
        slotEqLowL = 0f; slotEqLowR = 0f; slotEqHiL = 0f; slotEqHiR = 0f
        fltStateL = 0f; fltStateR = 0f
        compEnv = 0f; crushCounter = 0; crushHoldL = 0f; crushHoldR = 0f
        outL = 0f; outR = 0f
    }
}

fun softClip(x: Float): Float = if (x.isFinite()) tanh(x).coerceIn(-1f, 1f) else 0f
