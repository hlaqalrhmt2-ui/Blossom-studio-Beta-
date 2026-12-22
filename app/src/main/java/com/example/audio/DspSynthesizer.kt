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
import kotlin.random.Random

const val STUDIO_SAMPLE_RATE = 44100

/**
 * Real-time polyphonic voice executing dual-oscillator / FM / formant / plucked DSP synthesis
 * with ADSR envelope, pitch sweep, resonant filter, drive, and bitcrushing.
 */
class SynthVoice(
    private val params: SynthParams,
    private val midiNote: Float,
    private val velocity: Float,
    val mixerChannel: Int,
    private val trackGain: Float,
    private val trackPan: Float,
    private val holdSamples: Int,
    private val sampleRate: Int = STUDIO_SAMPLE_RATE
) {
    private var samplePos = 0
    private var phase1 = 0.0
    private var phase2 = 0.0
    private var phase3 = 0.33
    private var phaseMod = 0.0
    private var filterLp = 0.0
    private var filterBp = 0.0
    private var lastPluck = 0.0
    private var rng = Random(sampleRate + midiNote.toInt() * 31)
    private val pluckBuf: DoubleArray? = if (params.waveform == WaveformType.PLUCK_KS) {
        val len = max(16, (sampleRate / midiToFreq(midiNote)).roundToInt())
        DoubleArray(len) { (rng.nextDouble() * 2.0 - 1.0) * 0.9 }
    } else null
    private var pluckIdx = 0

    private val attackSamples = max(1, (params.attackSec * sampleRate).roundToInt())
    private val decaySamples = max(1, (params.decaySec * sampleRate).roundToInt())
    private val releaseSamples = max(16, (params.releaseSec * sampleRate).roundToInt())
    private val noteOffSample = if (params.isPercussive) attackSamples + decaySamples else max(attackSamples + 1, holdSamples)
    private val totalSamples = noteOffSample + releaseSamples
    private val sweepSamples = max(1, (params.pitchSweepSec * sampleRate).roundToInt())

    val isDone: Boolean
        get() = samplePos >= totalSamples

    fun nextSample(): Pair<Float, Float> {
        if (samplePos >= totalSamples) return 0f to 0f

        val env = computeEnvelope()
        val pitchOffset = if (params.pitchSweepSemitones != 0f && samplePos < sweepSamples) {
            val t = samplePos.toDouble() / sweepSamples.toDouble()
            params.pitchSweepSemitones * (1.0 - t) * (1.0 - t)
        } else 0.0

        val baseFreq = midiToFreq(midiNote + pitchOffset.toFloat())
        val detuneRatio = Math.pow(2.0, params.detuneCents / 1200.0)
        val inc1 = baseFreq / sampleRate
        val inc2 = (baseFreq * detuneRatio) / sampleRate
        val inc3 = (baseFreq / detuneRatio) / sampleRate

        var sig = when (params.waveform) {
            WaveformType.PLUCK_KS -> nextPluckSample()
            WaveformType.SUPERSAW -> {
                val s = (oscSample(WaveformType.SAW, phase1) +
                    oscSample(WaveformType.SAW, phase2) * 0.8 +
                    oscSample(WaveformType.SAW, phase3) * 0.8) / 2.6
                s
            }
            WaveformType.FM_BELL -> {
                val mod = sin(phaseMod * 2.0 * PI) * params.fmDepth * (1.0 - (samplePos.toDouble() / totalSamples))
                sin(phase1 * 2.0 * PI + mod)
            }
            WaveformType.FORMANT -> {
                val f1 = sin(phase1 * 2.0 * PI)
                val f2 = sin(phase1 * 4.0 * PI) * 0.55
                val f3 = sin(phase2 * 6.0 * PI) * 0.28
                (f1 + f2 + f3) * 0.6
            }
            else -> oscSample(params.waveform, phase1)
        }

        if (params.oscMix > 0.01f && params.waveform != WaveformType.PLUCK_KS) {
            val s2 = oscSample(params.secondWaveform, phase2)
            sig = sig * (1.0 - params.oscMix) + s2 * params.oscMix
        }

        if (params.noiseMix > 0.01f) {
            val n = rng.nextDouble() * 2.0 - 1.0
            sig = sig * (1.0 - params.noiseMix * 0.65) + n * params.noiseMix * 0.65
        }

        // Advance oscillator phases
        phase1 = (phase1 + inc1) % 1.0
        phase2 = (phase2 + inc2) % 1.0
        phase3 = (phase3 + inc3) % 1.0
        phaseMod = (phaseMod + (baseFreq * params.fmRatio) / sampleRate) % 1.0

        // State-variable filter
        sig = applyFilter(sig, params.filterCutoffHz, params.filterResonance, params.filterMode)

        // Analog drive saturation
        if (params.drive > 0.01f) {
            val k = 1.0 + params.drive * 5.0
            sig = tanh(sig * k) / tanh(k)
        }

        // Optional bitcrusher
        if (params.bitcrush > 0.05f) {
            val steps = (32.0 - params.bitcrush * 24.0).coerceAtLeast(4.0)
            sig = (sig * steps).roundToInt() / steps
        }

        val out = (sig * env * velocity * trackGain * 0.42).toFloat()
        val panAngle = ((trackPan.coerceIn(-1f, 1f) + 1f) * 0.25f * PI).toFloat()
        val left = out * cos(panAngle)
        val right = out * sin(panAngle)

        samplePos++
        return left to right
    }

    private fun nextPluckSample(): Double {
        val buf = pluckBuf ?: return 0.0
        val current = buf[pluckIdx]
        val next = buf[(pluckIdx + 1) % buf.size]
        val damped = (current + next) * 0.4965
        buf[pluckIdx] = damped
        pluckIdx = (pluckIdx + 1) % buf.size
        lastPluck = damped
        return lastPluck
    }

    private fun oscSample(type: WaveformType, phase: Double): Double = when (type) {
        WaveformType.SINE -> sin(phase * 2.0 * PI)
        WaveformType.TRIANGLE -> 2.0 * abs(2.0 * phase - 1.0) - 1.0
        WaveformType.SAW, WaveformType.SUPERSAW -> 2.0 * phase - 1.0
        WaveformType.SQUARE -> if (phase < 0.5) 1.0 else -1.0
        WaveformType.NOISE -> rng.nextDouble() * 2.0 - 1.0
        WaveformType.FM_BELL -> sin(phase * 2.0 * PI)
        WaveformType.FORMANT -> sin(phase * 2.0 * PI) * 0.7 + sin(phase * 4.0 * PI) * 0.3
        WaveformType.PLUCK_KS -> sin(phase * 2.0 * PI)
    }

    private fun computeEnvelope(): Double {
        if (samplePos < attackSamples) {
            return samplePos.toDouble() / attackSamples
        }
        val afterAttack = samplePos - attackSamples
        if (samplePos < noteOffSample) {
            if (afterAttack < decaySamples) {
                val t = afterAttack.toDouble() / decaySamples
                return 1.0 - t * (1.0 - params.sustainLevel)
            }
            return params.sustainLevel.toDouble()
        }
        val relPos = samplePos - noteOffSample
        val t = (relPos.toDouble() / releaseSamples).coerceIn(0.0, 1.0)
        val baseLevel = if (params.isPercussive) 0.08 else params.sustainLevel.toDouble()
        return baseLevel * exp(-4.5 * t)
    }

    private fun applyFilter(input: Double, cutoffHz: Float, resonance: Float, mode: FilterMode): Double {
        val safeIn = if (input.isFinite()) input.coerceIn(-4.0, 4.0) else 0.0
        val f = (2.0 * sin(PI * (cutoffHz.coerceIn(60f, sampleRate * 0.40f)) / sampleRate)).coerceIn(0.01, 0.85)
        val q = (1.0 - resonance.coerceIn(0f, 0.88f)).coerceIn(0.12, 1.0)
        val hp = safeIn - filterLp - q * filterBp
        filterBp = (filterBp + f * hp).coerceIn(-4.0, 4.0)
        filterLp = (filterLp + f * filterBp).coerceIn(-4.0, 4.0)
        if (!filterLp.isFinite() || !filterBp.isFinite()) {
            filterLp = 0.0
            filterBp = 0.0
        }
        return when (mode) {
            FilterMode.LOW_PASS -> filterLp
            FilterMode.HIGH_PASS -> hp.coerceIn(-4.0, 4.0)
            FilterMode.BAND_PASS -> filterBp
        }
    }
}

/**
 * Per-channel stereo DSP FX chain (3-Band EQ, Compressor, Distortion, Chorus, Delay, Reverb, Bitcrusher, Filter).
 */
class ChannelFxProcessor(sampleRate: Int = STUDIO_SAMPLE_RATE) {
    private val delayBufL = FloatArray(sampleRate / 2)
    private val delayBufR = FloatArray(sampleRate / 2)
    private var delayIdx = 0

    private val revBuf1 = FloatArray((sampleRate * 0.0297f).toInt().coerceAtLeast(64))
    private val revBuf2 = FloatArray((sampleRate * 0.0371f).toInt().coerceAtLeast(64))
    private val revBuf3 = FloatArray((sampleRate * 0.0437f).toInt().coerceAtLeast(64))
    private var r1 = 0
    private var r2 = 0
    private var r3 = 0

    private var lowStateL = 0f
    private var lowStateR = 0f
    private var highPrevL = 0f
    private var highPrevR = 0f
    private var compEnv = 0f
    private var chorusPhase = 0f

    fun process(inL: Float, inR: Float, channel: MixerChannel): Pair<Float, Float> {
        var l = inL
        var r = inR

        // 3-Band EQ (always available from mixer channel knobs)
        if (abs(channel.eqLow) > 0.01f || abs(channel.eqMid) > 0.01f || abs(channel.eqHigh) > 0.01f) {
            lowStateL += 0.04f * (l - lowStateL)
            lowStateR += 0.04f * (r - lowStateR)
            val highL = l - highPrevL
            val highR = r - highPrevR
            highPrevL = l
            highPrevR = r
            val midL = l - lowStateL - highL * 0.4f
            val midR = r - lowStateR - highR * 0.4f
            l = lowStateL * (1f + channel.eqLow * 0.8f) + midL * (1f + channel.eqMid * 0.65f) + highL * (1f + channel.eqHigh * 0.7f)
            r = lowStateR * (1f + channel.eqLow * 0.8f) + midR * (1f + channel.eqMid * 0.65f) + highR * (1f + channel.eqHigh * 0.7f)
        }

        for (slot in channel.fxSlots) {
            if (!slot.enabled) continue
            val pair = applySlot(l, r, slot)
            l = pair.first
            r = pair.second
        }

        // Channel volume & pan with finite safety guard
        val gain = channel.volume.coerceIn(0f, 1.35f)
        val panAngle = ((channel.pan.coerceIn(-1f, 1f) + 1f) * 0.25f * PI).toFloat()
        val safeL = if (l.isFinite()) l else 0f
        val safeR = if (r.isFinite()) r else 0f
        return (safeL * gain * cos(panAngle) * 1.414f) to (safeR * gain * sin(panAngle) * 1.414f)
    }

    private fun applySlot(inL: Float, inR: Float, slot: FxSlot): Pair<Float, Float> {
        val wet = slot.wetMix.coerceIn(0f, 1f)
        return when (slot.type) {
            FxType.EQ_3BAND -> {
                val boost = 1f + (slot.paramA - 0.5f) * 0.9f
                (inL * boost) to (inR * boost)
            }
            FxType.COMPRESSOR -> {
                val level = max(abs(inL), abs(inR))
                compEnv = compEnv * 0.995f + level * 0.005f
                val threshold = 0.25f + (1f - slot.paramA) * 0.5f
                val ratio = 1f + slot.paramB * 4f
                val gr = if (compEnv > threshold) threshold + (compEnv - threshold) / ratio else compEnv
                val scale = if (compEnv > 0.0001f) (gr / compEnv) else 1f
                val makeup = 1f + wet * 0.35f
                val l = inL * (1f - wet + wet * scale) * makeup
                val r = inR * (1f - wet + wet * scale) * makeup
                l to r
            }
            FxType.DISTORTION -> {
                val drive = 1f + slot.paramA * 7f
                val dl = tanh(inL * drive)
                val dr = tanh(inR * drive)
                (inL * (1f - wet) + dl * wet) to (inR * (1f - wet) + dr * wet)
            }
            FxType.BITCRUSHER -> {
                val levels = (28f - slot.paramA * 22f).coerceAtLeast(3f)
                val cl = (inL * levels).roundToInt() / levels
                val cr = (inR * levels).roundToInt() / levels
                (inL * (1f - wet) + cl * wet) to (inR * (1f - wet) + cr * wet)
            }
            FxType.FILTER -> {
                val alpha = (0.04f + slot.paramA * 0.75f).coerceIn(0.03f, 0.95f)
                lowStateL += alpha * (inL - lowStateL)
                lowStateR += alpha * (inR - lowStateR)
                (inL * (1f - wet) + lowStateL * wet) to (inR * (1f - wet) + lowStateR * wet)
            }
            FxType.CHORUS -> {
                chorusPhase = (chorusPhase + 0.00012f) % 1f
                val mod = sin(chorusPhase * 2f * PI.toFloat())
                val l = inL * (1f - wet * 0.3f) + inR * wet * 0.35f * (0.6f + 0.4f * mod)
                val r = inR * (1f - wet * 0.3f) + inL * wet * 0.35f * (0.6f - 0.4f * mod)
                l to r
            }
            FxType.DELAY -> {
                val len = ((delayBufL.size * (0.2f + slot.paramA * 0.75f)).toInt()).coerceIn(64, delayBufL.size - 1)
                val readIdx = (delayIdx - len + delayBufL.size) % delayBufL.size
                val dl = delayBufL[readIdx]
                val dr = delayBufR[readIdx]
                val fb = (0.2f + slot.paramB * 0.55f).coerceIn(0f, 0.78f)
                delayBufL[delayIdx] = inL + dr * fb
                delayBufR[delayIdx] = inR + dl * fb
                delayIdx = (delayIdx + 1) % delayBufL.size
                (inL + dl * wet) to (inR + dr * wet)
            }
            FxType.REVERB -> {
                val mono = ((inL + inR) * 0.5f).coerceIn(-1.5f, 1.5f)
                val o1 = revBuf1[r1]
                val o2 = revBuf2[r2]
                val o3 = revBuf3[r3]
                val decay = (0.38f + slot.paramA * 0.36f).coerceIn(0.18f, 0.78f)
                revBuf1[r1] = tanh((mono + o1 * decay) * 0.92f)
                revBuf2[r2] = tanh((mono + o2 * (decay * 0.94f)) * 0.92f)
                revBuf3[r3] = tanh((mono + o3 * (decay * 0.89f)) * 0.92f)
                r1 = (r1 + 1) % revBuf1.size
                r2 = (r2 + 1) % revBuf2.size
                r3 = (r3 + 1) % revBuf3.size
                val revL = (o1 + o3) * 0.45f
                val revR = (o2 + o3) * 0.45f
                (inL + revL * wet) to (inR + revR * wet)
            }
        }
    }

    fun reset() {
        delayBufL.fill(0f)
        delayBufR.fill(0f)
        revBuf1.fill(0f)
        revBuf2.fill(0f)
        revBuf3.fill(0f)
        lowStateL = 0f
        lowStateR = 0f
        highPrevL = 0f
        highPrevR = 0f
        compEnv = 0f
    }
}

fun softClip(x: Float): Float = tanh(x).coerceIn(-1f, 1f)
