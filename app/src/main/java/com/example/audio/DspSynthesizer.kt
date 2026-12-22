package com.example.audio

import com.example.model.FilterMode
import com.example.model.FxSlot
import com.example.model.FxType
import com.example.model.MixerChannel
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
 * - Zero-allocation dual-oscillator / FM / formant / Karplus-Strong pluck DSP
 * - Procedural drum shaping (Kick punch/tail, Snare body+noise, layered Clap, Hi-Hat shimmer, 808 glide)
 * - Imported one-shot PCM sample playback with linear interpolation
 * - Choke groups (smooth fade-out so Closed Hi-Hat cleanly cuts Open Hi-Hat)
 * - Anti-click fade-in/out envelopes and stabilized 2x-oversampled SVF filter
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

    // Outputs written directly (zero Pair allocations)
    var outL: Float = 0f
        private set
    var outR: Float = 0f
        private set

    // Active synthesis parameters (primitive snapshots)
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
    private var isLayeredClap = false

    // Sample playback mode
    private var sampleBuffer: FloatArray? = null
    private var sampleReadPos = 0.0
    private var sampleRateStep = 1.0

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

    // Oscillator & SVF state
    private var phase1 = 0.0
    private var phase2 = 0.0
    private var phase3 = 0.33
    private var phaseMod = 0.0
    private var filterLp = 0.0
    private var filterBp = 0.0
    private var hpState = 0.0
    private var rng = FastAudioRng()

    // Pre-allocated Karplus-Strong delay line (no heap allocation on trigger!)
    private val pluckBuf = FloatArray(2048)
    private var pluckLen = 256
    private var pluckIdx = 0

    // Pre-computed fast trig / filter coefficients
    private var cachedFreq = 440.0
    private var svfF = 0.25
    private var svfQ = 0.85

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
        this.waveform = params.waveform
        this.secondWaveform = params.secondWaveform
        this.filterMode = params.filterMode
        this.oscMix = params.oscMix.coerceIn(0f, 1f)
        this.detuneRatio = Math.pow(2.0, params.detuneCents.coerceIn(-100f, 100f) / 1200.0)
        this.sustainLevel = params.sustainLevel.coerceIn(0f, 1f)
        // Guard cutoff to prevent harsh aliasing or self-oscillation spikes
        this.filterCutoffHz = params.filterCutoffHz.coerceIn(60f, sampleRate * 0.36f)
        this.filterResonance = params.filterResonance.coerceIn(0f, 0.72f)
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
        this.isLayeredClap = params.isPercussive && params.noiseMix > 0.7f && params.attackSec < 0.01f && params.decaySec in 0.08f..0.28f && params.filterMode == FilterMode.BAND_PASS

        val panAngle = ((trackPan.coerceIn(-1f, 1f) + 1f) * 0.25 * PI)
        val masterScale = (trackGain.coerceIn(0f, 1.35f) * this.velocity * 0.34).toFloat()
        this.gainL = masterScale * cos(panAngle).toFloat() * 1.414f
        this.gainR = masterScale * sin(panAngle).toFloat() * 1.414f

        // Minimum anti-click fade-in (~1.5 ms for melodic, ~0.35 ms for crisp drums)
        val minAtk = if (isPercussive) sampleRate * 0.00035f else sampleRate * 0.002f
        attackSamples = max(minAtk.roundToInt(), (params.attackSec.coerceIn(0.0003f, 2f) * sampleRate).roundToInt())
        decaySamples = max(24, (params.decaySec.coerceIn(0.01f, 3f) * sampleRate).roundToInt())
        releaseSamples = max((sampleRate * 0.008f).roundToInt(), (params.releaseSec.coerceIn(0.008f, 3.5f) * sampleRate).roundToInt())
        noteOffSample = if (isPercussive) attackSamples + decaySamples else max(attackSamples + 64, holdSamples.coerceAtLeast(128))
        totalSamples = noteOffSample + releaseSamples
        sweepSamples = max(32, (params.pitchSweepSec.coerceIn(0.005f, 1.2f) * sampleRate).roundToInt())

        samplePos = 0
        choking = false
        chokeFade = 1f
        chokeStep = 1f / max(64f, sampleRate * 0.004f)
        phase1 = 0.0
        phase2 = 0.0
        phase3 = 0.33
        phaseMod = 0.0
        filterLp = 0.0
        filterBp = 0.0
        hpState = 0.0
        rng.reseed(sampleRate + midiNote.toInt() * 97 + (age and 0xFFFF).toInt())

        cachedFreq = midiToFreq(this.baseMidiNote).coerceIn(24.0, sampleRate * 0.38)
        updateFilterCoeffs(filterCutoffHz, filterResonance)

        if (waveform == WaveformType.PLUCK_KS) {
            pluckLen = (sampleRate / cachedFreq).roundToInt().coerceIn(20, pluckBuf.size - 1)
            pluckIdx = 0
            // Soft filtered burst excitation prevents harsh metallic buzz
            var prev = 0f
            for (i in 0 until pluckLen) {
                val n = rng.nextFloatSigned() * 0.72f
                val smooth = n * 0.5f + prev * 0.5f
                pluckBuf[i] = smooth
                prev = smooth
            }
        }

        active = true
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
        padIndex: Int = -1
    ) {
        if (pcm.isEmpty()) return
        this.sampleBuffer = pcm
        this.sampleReadPos = 0.0
        this.sampleRateStep = Math.pow(2.0, samplePitchSemitones.coerceIn(-24f, 24f) / 12.0)
        this.velocity = velocity.coerceIn(0.05f, 1f)
        this.mixerChannel = mixerChannel.coerceIn(1, 16)
        this.chokeGroup = chokeGroup
        this.padIndex = padIndex
        this.triggerAge = age
        this.isPercussive = true

        val panAngle = ((trackPan.coerceIn(-1f, 1f) + 1f) * 0.25 * PI)
        val masterScale = (trackGain.coerceIn(0f, 1.35f) * this.velocity * 0.85).toFloat()
        this.gainL = masterScale * cos(panAngle).toFloat() * 1.414f
        this.gainR = masterScale * sin(panAngle).toFloat() * 1.414f

        this.samplePos = 0
        this.choking = false
        this.chokeFade = 1f
        this.chokeStep = 1f / max(64f, sampleRate * 0.004f)
        this.active = true
    }

    fun startChoke() {
        if (active && !choking) {
            choking = true
        }
    }

    fun hardStop() {
        active = false
        outL = 0f
        outR = 0f
        sampleBuffer = null
    }

    private fun updateFilterCoeffs(cutoffHz: Float, resonance: Float) {
        // Compute for 2x oversampled SVF (cutoff normalized to 2 * sampleRate for rock-solid stability)
        val oversampledRate = sampleRate * 2.0
        val fc = cutoffHz.toDouble().coerceIn(55.0, sampleRate * 0.36)
        svfF = (2.0 * sin(PI * fc / oversampledRate)).coerceIn(0.008, 0.72)
        // Guarantee damping q >= 0.26 so no plugin ever whistles harshly or diverges
        svfQ = (1.0 - resonance.toDouble().coerceIn(0.0, 0.72) * 0.92).coerceIn(0.28, 1.0)
    }

    fun renderSample() {
        if (!active) {
            outL = 0f
            outR = 0f
            return
        }

        // Handle smooth choke fade-out
        val fadeMul = if (choking) {
            chokeFade -= chokeStep
            if (chokeFade <= 0f) {
                active = false
                outL = 0f
                outR = 0f
                sampleBuffer = null
                return
            }
            chokeFade
        } else 1f

        val buf = sampleBuffer
        if (buf != null) {
            val idx = sampleReadPos.toInt()
            if (idx >= buf.size - 1) {
                active = false
                outL = 0f
                outR = 0f
                sampleBuffer = null
                return
            }
            val frac = (sampleReadPos - idx).toFloat()
            val s = buf[idx] + (buf[idx + 1] - buf[idx]) * frac
            // 1.5 ms anti-click fade in/out on sample edges
            val edgeSamples = max(24, (sampleRate * 0.0015f).toInt())
            val envIn = if (samplePos < edgeSamples) samplePos.toFloat() / edgeSamples else 1f
            val envOut = if (idx > buf.size - edgeSamples) ((buf.size - idx).toFloat() / edgeSamples).coerceIn(0f, 1f) else 1f
            val finalS = s * envIn * envOut * fadeMul
            outL = finalS * gainL
            outR = finalS * gainR
            sampleReadPos += sampleRateStep
            samplePos++
            return
        }

        if (samplePos >= totalSamples) {
            active = false
            outL = 0f
            outR = 0f
            return
        }

        var env = computeEnvelope()
        // Procedural multi-burst clap envelope for authentic layered studio claps
        if (isLayeredClap && samplePos < (sampleRate * 0.036f).toInt()) {
            val ms = samplePos * 1000f / sampleRate
            val burst = when {
                ms < 4f -> 0.95
                ms < 9f -> 0.25
                ms < 14f -> 1.0
                ms < 20f -> 0.28
                ms < 26f -> 0.92
                else -> 0.85
            }
            env *= burst
        }

        val freq = if (pitchSweepSemitones != 0f && samplePos < sweepSamples) {
            val t = samplePos.toDouble() / sweepSamples.toDouble()
            val offset = pitchSweepSemitones * (1.0 - t) * (1.0 - t)
            midiToFreq(baseMidiNote + offset.toFloat()).coerceIn(22.0, sampleRate * 0.38)
        } else {
            cachedFreq
        }

        val inc1 = freq / sampleRate
        val inc2 = (freq * detuneRatio) / sampleRate
        val inc3 = (freq / detuneRatio) / sampleRate

        var sig = when (waveform) {
            WaveformType.PLUCK_KS -> nextPluckSample()
            WaveformType.SUPERSAW -> {
                (polyBlepSaw(phase1, inc1) +
                    polyBlepSaw(phase2, inc2) * 0.72 +
                    polyBlepSaw(phase3, inc3) * 0.72) / 2.44
            }
            WaveformType.FM_BELL -> {
                val envMod = (1.0 - (samplePos.toDouble() / totalSamples)).coerceIn(0.0, 1.0)
                val mod = sin(phaseMod * 2.0 * PI) * fmDepth * envMod * 0.85
                sin(phase1 * 2.0 * PI + mod)
            }
            WaveformType.FORMANT -> {
                val f1 = sin(phase1 * 2.0 * PI)
                val f2 = sin(phase1 * 4.0 * PI) * 0.42
                val f3 = sin(phase2 * 6.0 * PI) * 0.18
                (f1 + f2 + f3) * 0.62
            }
            else -> bandLimitedOsc(waveform, phase1, inc1)
        }

        if (oscMix > 0.01f && waveform != WaveformType.PLUCK_KS) {
            val s2 = bandLimitedOsc(secondWaveform, phase2, inc2)
            sig = sig * (1.0 - oscMix) + s2 * oscMix
        }

        if (noiseMix > 0.01f) {
            val n = rng.nextFloatSigned().toDouble()
            sig = sig * (1.0 - noiseMix * 0.62) + n * noiseMix * 0.62
        }

        // Advance oscillator phases cleanly
        phase1 += inc1
        if (phase1 >= 1.0) phase1 -= 1.0
        phase2 += inc2
        if (phase2 >= 1.0) phase2 -= 1.0
        phase3 += inc3
        if (phase3 >= 1.0) phase3 -= 1.0
        phaseMod += (freq * fmRatio) / sampleRate
        if (phaseMod >= 1.0) phaseMod -= 1.0

        // 2x-oversampled stabilized SVF filter (eliminates metallic ringing & harshness)
        sig = applyFilter2x(sig)

        // Warm soft saturation drive
        if (drive > 0.01f) {
            val k = 1.0 + drive * 3.8
            sig = tanh(sig * k) / tanh(k)
        }

        // Optional bitcrusher (smoothly bounded)
        if (bitcrush > 0.08f) {
            val steps = (32.0 - bitcrush * 22.0).coerceAtLeast(5.0)
            sig = (sig * steps).roundToInt() / steps
        }

        // Soft DC blocker on percussive/asymmetric signals
        val hpOut = sig - hpState
        hpState += 0.002 * hpOut

        val finalS = (hpOut * env * fadeMul).toFloat()
        outL = finalS * gainL
        outR = finalS * gainR
        samplePos++
    }

    private fun nextPluckSample(): Double {
        val current = pluckBuf[pluckIdx]
        val nextIdx = if (pluckIdx + 1 >= pluckLen) 0 else pluckIdx + 1
        val next = pluckBuf[nextIdx]
        val damped = (current + next) * 0.4955f
        pluckBuf[pluckIdx] = damped
        pluckIdx = nextIdx
        return damped.toDouble()
    }

    // PolyBLEP anti-aliased sawtooth to eliminate harsh digital aliasing on bright plugins!
    private fun polyBlep(t: Double, dt: Double): Double {
        if (dt <= 0.0) return 0.0
        return when {
            t < dt -> {
                val x = t / dt
                x + x - x * x - 1.0
            }
            t > 1.0 - dt -> {
                val x = (t - 1.0) / dt
                x * x + x + x + 1.0
            }
            else -> 0.0
        }
    }

    private fun polyBlepSaw(phase: Double, dt: Double): Double {
        return (2.0 * phase - 1.0) - polyBlep(phase, dt)
    }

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
        if (samplePos < attackSamples) {
            return samplePos.toDouble() / attackSamples.toDouble()
        }
        val afterAttack = samplePos - attackSamples
        if (samplePos < noteOffSample) {
            if (afterAttack < decaySamples) {
                val t = afterAttack.toDouble() / decaySamples.toDouble()
                // Smooth exponential-feeling decay curve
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
            val dampedBp = tanh((filterBp + svfF * hp) * 0.85) * 1.15
            filterBp = dampedBp
            filterLp = (filterLp + svfF * filterBp).coerceIn(-2.5, 2.5)
            out = when (filterMode) {
                FilterMode.LOW_PASS -> filterLp
                FilterMode.HIGH_PASS -> hp.coerceIn(-2.5, 2.5)
                FilterMode.BAND_PASS -> filterBp
            }
        }
        if (!filterLp.isFinite() || !filterBp.isFinite()) {
            filterLp = 0.0
            filterBp = 0.0
            return 0.0
        }
        return out
    }
}

/**
 * Zero-allocation stereo per-channel DSP FX chain:
 * - Smooth crossover 3-Band EQ (eliminates raw differentiator screeching!)
 * - Soft-knee Compressor / Master Limiter
 * - Warm Saturation / Drive
 * - Anti-alias Bitcrusher
 * - Smooth 1-pole Resonant Low-Pass Filter
 * - Stereo Chorus
 * - Ping-Pong Stereo Delay
 * - Lush Damped Schroeder/Moorer Reverb (low-pass damped feedback prevents metallic ringing!)
 * - Mid/Side Stereo Widener
 */
class ChannelFxProcessor(private var sampleRate: Int = DEFAULT_STUDIO_SAMPLE_RATE) {
    var outL: Float = 0f
        private set
    var outR: Float = 0f
        private set

    private var delayBufL = FloatArray(max(256, sampleRate / 2))
    private var delayBufR = FloatArray(max(256, sampleRate / 2))
    private var delayIdx = 0

    // 4 prime-length damped comb buffers + 2 allpass diffusers
    private var revBuf1 = FloatArray(max(64, (sampleRate * 0.0297f).toInt()))
    private var revBuf2 = FloatArray(max(64, (sampleRate * 0.0371f).toInt()))
    private var revBuf3 = FloatArray(max(64, (sampleRate * 0.0411f).toInt()))
    private var revBuf4 = FloatArray(max(64, (sampleRate * 0.0437f).toInt()))
    private var r1 = 0
    private var r2 = 0
    private var r3 = 0
    private var r4 = 0
    private var revLp1 = 0f
    private var revLp2 = 0f
    private var revLp3 = 0f
    private var revLp4 = 0f

    private var apBuf1 = FloatArray(max(32, (sampleRate * 0.0051f).toInt()))
    private var apBuf2 = FloatArray(max(32, (sampleRate * 0.0017f).toInt()))
    private var ap1 = 0
    private var ap2 = 0

    // Smooth 3-band EQ crossover state (one-pole splitters)
    private var eqLowAlpha = 0.03f
    private var eqHighAlpha = 0.34f
    private var eqLowL = 0f
    private var eqLowR = 0f
    private var eqHighLpL = 0f
    private var eqHighLpR = 0f

    private var fltStateL = 0f
    private var fltStateR = 0f
    private var compEnv = 0f
    private var chorusPhase = 0f
    private var chorusInc = 0.00009f
    private var smoothGain = 0.85f

    init {
        recomputeCoeffs()
    }

    fun setSampleRate(sr: Int) {
        val safe = sr.coerceIn(8000, 96000)
        if (safe == sampleRate) return
        sampleRate = safe
        delayBufL = FloatArray(max(256, safe / 2))
        delayBufR = FloatArray(max(256, safe / 2))
        revBuf1 = FloatArray(max(64, (safe * 0.0297f).toInt()))
        revBuf2 = FloatArray(max(64, (safe * 0.0371f).toInt()))
        revBuf3 = FloatArray(max(64, (safe * 0.0411f).toInt()))
        revBuf4 = FloatArray(max(64, (safe * 0.0437f).toInt()))
        apBuf1 = FloatArray(max(32, (safe * 0.0051f).toInt()))
        apBuf2 = FloatArray(max(32, (safe * 0.0017f).toInt()))
        delayIdx = 0; r1 = 0; r2 = 0; r3 = 0; r4 = 0; ap1 = 0; ap2 = 0
        recomputeCoeffs()
        reset()
    }

    private fun recomputeCoeffs() {
        eqLowAlpha = (2.0 * PI * 220.0 / sampleRate).toFloat().coerceIn(0.01f, 0.25f)
        eqHighAlpha = (2.0 * PI * 2600.0 / sampleRate).toFloat().coerceIn(0.12f, 0.65f)
        chorusInc = (1.1f / sampleRate).coerceIn(0.00001f, 0.001f)
    }

    fun process(inL: Float, inR: Float, channel: MixerChannel, isMaster: Boolean = false) {
        var l = if (inL.isFinite()) inL else 0f
        var r = if (inR.isFinite()) inR else 0f

        // Smooth crossover 3-Band EQ (clean warm shelving — NO differentiator noise!)
        if (abs(channel.eqLow) > 0.01f || abs(channel.eqMid) > 0.01f || abs(channel.eqHigh) > 0.01f) {
            eqLowL += eqLowAlpha * (l - eqLowL)
            eqLowR += eqLowAlpha * (r - eqLowR)
            eqHighLpL += eqHighAlpha * (l - eqHighLpL)
            eqHighLpR += eqHighAlpha * (r - eqHighLpR)
            val highL = l - eqHighLpL
            val highR = r - eqHighLpR
            val midL = eqHighLpL - eqLowL
            val midR = eqHighLpR - eqLowR
            val lowG = 1f + channel.eqLow.coerceIn(-1f, 1f) * 0.65f
            val midG = 1f + channel.eqMid.coerceIn(-1f, 1f) * 0.55f
            val highG = 1f + channel.eqHigh.coerceIn(-1f, 1f) * 0.55f
            l = eqLowL * lowG + midL * midG + highL * highG
            r = eqLowR * lowG + midR * midG + highR * highG
        }

        // Apply enabled FX slots in order (using indexed loop to avoid iterator allocation)
        val slots = channel.fxSlots
        val count = slots.size
        var idx = 0
        while (idx < count) {
            val slot = slots[idx]
            if (slot.enabled) {
                val wet = slot.wetMix.coerceIn(0f, 1f)
                when (slot.type) {
                    FxType.EQ_3BAND -> {
                        val boost = 1f + (slot.paramA - 0.5f) * 0.6f
                        l *= boost
                        r *= boost
                    }
                    FxType.COMPRESSOR -> {
                        val level = max(abs(l), abs(r))
                        val atkCoeff = if (level > compEnv) 0.04f else 0.0025f
                        compEnv += atkCoeff * (level - compEnv)
                        val threshold = 0.25f + (1f - slot.paramA) * 0.52f
                        val ratio = 1f + slot.paramB * 4.5f
                        val gr = if (compEnv > threshold) threshold + (compEnv - threshold) / ratio else compEnv
                        val scale = if (compEnv > 0.0001f) (gr / compEnv) else 1f
                        val makeup = 1f + wet * 0.22f
                        l *= (1f - wet + wet * scale) * makeup
                        r *= (1f - wet + wet * scale) * makeup
                    }
                    FxType.DISTORTION -> {
                        val drive = 1f + slot.paramA * 5.2f
                        val norm = tanh(drive).coerceAtLeast(0.2f)
                        val dl = tanh(l * drive) / norm
                        val dr = tanh(r * drive) / norm
                        l = l * (1f - wet) + dl * wet
                        r = r * (1f - wet) + dr * wet
                    }
                    FxType.BITCRUSHER -> {
                        val levels = (30f - slot.paramA * 22f).coerceAtLeast(4f)
                        val cl = (l * levels).roundToInt() / levels
                        val cr = (r * levels).roundToInt() / levels
                        l = l * (1f - wet) + cl * wet
                        r = r * (1f - wet) + cr * wet
                    }
                    FxType.FILTER -> {
                        val alpha = (0.04f + slot.paramA * 0.72f).coerceIn(0.03f, 0.90f)
                        fltStateL += alpha * (l - fltStateL)
                        fltStateR += alpha * (r - fltStateR)
                        l = l * (1f - wet) + fltStateL * wet
                        r = r * (1f - wet) + fltStateR * wet
                    }
                    FxType.CHORUS -> {
                        chorusPhase += chorusInc
                        if (chorusPhase >= 1f) chorusPhase -= 1f
                        val mod = sin(chorusPhase * 2f * PI.toFloat())
                        val nextL = l * (1f - wet * 0.28f) + r * wet * 0.30f * (0.6f + 0.4f * mod)
                        val nextR = r * (1f - wet * 0.28f) + l * wet * 0.30f * (0.6f - 0.4f * mod)
                        l = nextL
                        r = nextR
                    }
                    FxType.DELAY -> {
                        val len = ((delayBufL.size * (0.16f + slot.paramA * 0.75f)).toInt()).coerceIn(64, delayBufL.size - 1)
                        val readIdx = (delayIdx - len + delayBufL.size) % delayBufL.size
                        val dl = delayBufL[readIdx]
                        val dr = delayBufR[readIdx]
                        val fb = (0.18f + slot.paramB * 0.50f).coerceIn(0f, 0.72f)
                        delayBufL[delayIdx] = tanh((l + dr * fb) * 0.92f)
                        delayBufR[delayIdx] = tanh((r + dl * fb) * 0.92f)
                        delayIdx++
                        if (delayIdx >= delayBufL.size) delayIdx = 0
                        l += dl * wet * 0.85f
                        r += dr * wet * 0.85f
                    }
                    FxType.REVERB -> {
                        val mono = ((l + r) * 0.5f).coerceIn(-1.2f, 1.2f)
                        val decay = (0.42f + slot.paramA * 0.36f).coerceIn(0.25f, 0.82f)
                        val damp = 0.42f // smooth studio low-pass damping removes metallic ringing!

                        val o1 = revBuf1[r1]; revLp1 += damp * (o1 - revLp1); revBuf1[r1] = tanh((mono + revLp1 * decay) * 0.9f)
                        val o2 = revBuf2[r2]; revLp2 += damp * (o2 - revLp2); revBuf2[r2] = tanh((mono + revLp2 * (decay * 0.94f)) * 0.9f)
                        val o3 = revBuf3[r3]; revLp3 += damp * (o3 - revLp3); revBuf3[r3] = tanh((mono + revLp3 * (decay * 0.90f)) * 0.9f)
                        val o4 = revBuf4[r4]; revLp4 += damp * (o4 - revLp4); revBuf4[r4] = tanh((mono + revLp4 * (decay * 0.86f)) * 0.9f)
                        r1++; if (r1 >= revBuf1.size) r1 = 0
                        r2++; if (r2 >= revBuf2.size) r2 = 0
                        r3++; if (r3 >= revBuf3.size) r3 = 0
                        r4++; if (r4 >= revBuf4.size) r4 = 0

                        var revL = (o1 + o3) * 0.38f
                        var revR = (o2 + o4) * 0.38f

                        // 2-stage all-pass diffusion for silky tail
                        val a1Out = apBuf1[ap1]
                        val a1In = revL + a1Out * 0.5f
                        apBuf1[ap1] = a1In
                        revL = a1Out - a1In * 0.5f
                        ap1++; if (ap1 >= apBuf1.size) ap1 = 0

                        val a2Out = apBuf2[ap2]
                        val a2In = revR + a2Out * 0.5f
                        apBuf2[ap2] = a2In
                        revR = a2Out - a2In * 0.5f
                        ap2++; if (ap2 >= apBuf2.size) ap2 = 0

                        l += revL * wet * 0.72f
                        r += revR * wet * 0.72f
                    }
                    FxType.STEREO_WIDENER -> {
                        val mid = (l + r) * 0.5f
                        val side = (l - r) * 0.5f
                        val width = 0.25f + (slot.paramA * 1.65f) * wet + (1f - wet) * 0.75f
                        val widenedSide = side * width.coerceIn(0f, 2.2f)
                        l = mid + widenedSide
                        r = mid - widenedSide
                    }
                }
            }
            idx++
        }

        // Smooth zipper-free volume & constant-power pan
        val targetGain = channel.volume.coerceIn(0f, 1.35f)
        smoothGain += 0.015f * (targetGain - smoothGain)
        val panAngle = ((channel.pan.coerceIn(-1f, 1f) + 1f) * 0.25 * PI)
        var sL = if (l.isFinite()) l * smoothGain * cos(panAngle).toFloat() * 1.414f else 0f
        var sR = if (r.isFinite()) r * smoothGain * sin(panAngle).toFloat() * 1.414f else 0f

        if (isMaster) {
            // Transparent brickwall soft-limiter preventing digital clipping
            sL = softClip(sL * 0.96f)
            sR = softClip(sR * 0.96f)
        }

        outL = sL
        outR = sR
    }

    fun reset() {
        delayBufL.fill(0f)
        delayBufR.fill(0f)
        revBuf1.fill(0f)
        revBuf2.fill(0f)
        revBuf3.fill(0f)
        revBuf4.fill(0f)
        apBuf1.fill(0f)
        apBuf2.fill(0f)
        revLp1 = 0f; revLp2 = 0f; revLp3 = 0f; revLp4 = 0f
        eqLowL = 0f; eqLowR = 0f
        eqHighLpL = 0f; eqHighLpR = 0f
        fltStateL = 0f; fltStateR = 0f
        compEnv = 0f
        outL = 0f; outR = 0f
    }
}

fun softClip(x: Float): Float = if (x.isFinite()) tanh(x).coerceIn(-1f, 1f) else 0f
