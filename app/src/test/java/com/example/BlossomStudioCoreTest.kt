package com.example

import com.example.audio.AudioEngine
import com.example.audio.ChannelFxProcessor
import com.example.audio.SampleImporter
import com.example.audio.Sf2SoundFont
import com.example.audio.SynthVoice
import com.example.firebase.StudioAiAction
import com.example.firebase.StudioAiPlanParser
import com.example.model.DefaultProjectFactory
import com.example.model.FxCategory
import com.example.model.FxPresetCatalog
import com.example.model.FxSlot
import com.example.model.FxType
import com.example.model.GlobalGenreCatalog
import com.example.model.InstrumentCatalog
import com.example.model.InstrumentCategory
import com.example.model.LoopLibrary
import com.example.model.MainMusicGenre
import com.example.model.MixerChannel
import com.example.model.ScaleType
import com.example.model.SoundFontProgramMapper
import com.example.model.StepCell
import com.example.model.StudioTrack
import com.example.model.SynthModel
import com.example.model.TaskStage
import com.example.model.WorldContinent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BlossomStudioCoreTest {

    @Test
    fun `default starter project is completely blank neutral C Major with 64 FPC pads`() {
        val proj = DefaultProjectFactory.createStarterProject()
        assertTrue("Starter project must start empty", proj.tracks.isEmpty())
        assertEquals(0, proj.scaleRoot) // C
        assertEquals(ScaleType.MAJOR, proj.scaleType)
        assertEquals(120, proj.bpm)
        assertEquals(64, proj.mpcPads.size)
        for (bank in 0..3) {
            assertEquals(16, proj.mpcPads.count { it.bank == bank })
        }
        assertTrue("Closed/Open Hi-Hats must share choke group 1", proj.mpcPads.any { it.presetId == "drum_14" && it.chokeGroup == 1 })
        assertTrue(proj.mpcPads.any { it.presetId == "drum_15" && it.chokeGroup == 1 })
        val validIds = InstrumentCatalog.allPresets.map { it.id }.toSet()
        proj.mpcPads.forEach { pad ->
            assertTrue("Pad bank ${pad.bank} idx ${pad.index} invalid presetId '${pad.presetId}'", pad.presetId in validIds)
        }
    }

    @Test
    fun `all 1000 plugins synthesize clean finite audio at both 44100 and 48000 Hz`() {
        val all = InstrumentCatalog.allPresets
        assertEquals(1000, all.size)
        assertEquals(1000, all.map { it.id }.toSet().size)
        assertEquals(20, InstrumentCategory.entries.size)

        for (sr in listOf(44100, 48000)) {
            val voice = SynthVoice(sr)
            val bad = mutableListOf<String>()
            val silent = mutableListOf<String>()
            for (preset in all) {
                voice.triggerSynth(
                    params = preset.params,
                    midiNote = preset.params.baseMidiNote.toFloat(),
                    velocity = 0.9f,
                    mixerChannel = 1,
                    trackGain = 0.85f,
                    trackPan = 0f,
                    holdSamples = 1200,
                    age = 1L
                )
                var peak = 0f
                var ok = true
                repeat(1200) {
                    voice.renderSample()
                    val l = voice.outL
                    val r = voice.outR
                    if (!l.isFinite() || !r.isFinite()) ok = false
                    else peak = maxOf(peak, abs(l), abs(r))
                }
                if (!ok) bad.add(preset.id)
                if (peak <= 0.0004f) silent.add(preset.id)
            }
            assertTrue("Non-finite audio at ${sr}Hz: $bad", bad.isEmpty())
            assertTrue("Silent presets at ${sr}Hz: $silent", silent.isEmpty())
        }
    }

    @Test
    fun `all 600 fx presets process finite stereo audio at 44100 and 48000 Hz`() {
        val all = FxPresetCatalog.allPresets
        assertEquals(600, all.size)
        assertEquals(12, FxCategory.entries.size)

        for (sr in listOf(44100, 48000)) {
            val fx = ChannelFxProcessor(sr)
            val broken = mutableListOf<String>()
            for (preset in all) {
                fx.reset()
                val channel = MixerChannel(
                    index = 1, label = "TEST", volume = 0.85f, pan = 0f,
                    eqLow = preset.eqLow, eqMid = preset.eqMid, eqHigh = preset.eqHigh,
                    fxSlots = preset.slots
                )
                var peak = 0f
                var ok = true
                for (i in 0 until 256) {
                    val sig = sin(i * 0.08).toFloat() * 0.55f
                    fx.process(sig, -sig * 0.8f, channel, isMaster = true)
                    if (!fx.outL.isFinite() || !fx.outR.isFinite()) { ok = false; break }
                    peak = maxOf(peak, abs(fx.outL), abs(fx.outR))
                }
                if (!ok || peak <= 0.001f) broken.add(preset.id)
            }
            assertTrue("Broken FX presets at ${sr}Hz: $broken", broken.isEmpty())
        }
    }

    @Test
    fun `choke group smoothly fades voice to inactive without snapping`() {
        val sr = 48000
        val voice = SynthVoice(sr)
        val openHat = InstrumentCatalog.findById("drum_15").params
        voice.triggerSynth(openHat, 46f, 0.95f, 1, 0.9f, 0f, sr, age = 1L, chokeGroup = 1)
        repeat(100) { voice.renderSample() }
        assertTrue(voice.active)

        voice.startChoke()
        // 4 ms fade @ 48 kHz = ~192 samples; after 250 samples voice must be cleanly inactive
        repeat(250) { voice.renderSample() }
        assertFalse("Choked open hat must deactivate smoothly", voice.active)
    }

    @Test
    fun `global genre catalog covers rap subgenres, rock, funk, and all continents with valid presets`() {
        val validPresets = InstrumentCatalog.allPresets.map { it.id }.toSet()
        val validFx = FxPresetCatalog.allPresets.map { it.id }.toSet()

        assertTrue(GlobalGenreCatalog.kits.size >= 25)
        assertTrue(GlobalGenreCatalog.subGenresFor(MainMusicGenre.HIP_HOP_RAP).size >= 5)
        assertTrue(GlobalGenreCatalog.filter(mainGenre = MainMusicGenre.ROCK_METAL).isNotEmpty())
        assertTrue(GlobalGenreCatalog.filter(mainGenre = MainMusicGenre.FUNK_SOUL).isNotEmpty())

        for (cont in WorldContinent.entries) {
            if (cont == WorldContinent.ALL) continue
            assertTrue("Continent $cont must have at least 1 kit", GlobalGenreCatalog.filter(continent = cont).isNotEmpty())
        }

        for (kit in GlobalGenreCatalog.kits) {
            kit.stepsByPreset.forEach { (pid, steps) ->
                assertTrue("Kit ${kit.id} invalid preset $pid", pid in validPresets)
                assertTrue("Kit ${kit.id} invalid step range", steps.all { it in 0..31 })
            }
            kit.recommendedFxId?.let { fxId ->
                assertTrue("Kit ${kit.id} invalid FX $fxId", fxId in validFx)
            }
        }
    }

    @Test
    fun `wav decoder and linear resampler work cleanly from 44100 to 48000 Hz`() {
        val srcRate = 44100
        val frames = 1024
        val bb = ByteBuffer.allocate(44 + frames * 2).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray(Charsets.US_ASCII))
        bb.putInt(36 + frames * 2)
        bb.put("WAVE".toByteArray(Charsets.US_ASCII))
        bb.put("fmt ".toByteArray(Charsets.US_ASCII))
        bb.putInt(16)
        bb.putShort(1) // PCM
        bb.putShort(1) // Mono
        bb.putInt(srcRate)
        bb.putInt(srcRate * 2)
        bb.putShort(2)
        bb.putShort(16)
        bb.put("data".toByteArray(Charsets.US_ASCII))
        bb.putInt(frames * 2)
        for (i in 0 until frames) {
            bb.putShort((sin(2.0 * Math.PI * 440.0 * i / srcRate) * 20000).toInt().toShort())
        }

        val decoded = SampleImporter.decodeWavBytes(bb.array())
        assertNotNull(decoded)
        val (pcm, sr) = decoded!!
        assertEquals(srcRate, sr)
        assertEquals(frames, pcm.size)

        val resampled = SampleImporter.resampleLinear(pcm, 44100, 48000)
        assertTrue("Resampled length should scale upward", resampled.size > frames)
        assertTrue(resampled.all { it.isFinite() })
    }

    @Test
    fun `offline audio engine renders non-silent stereo pcm from genre kit`() {
        val kit = GlobalGenreCatalog.kits.first()
        val tracks = kit.stepsByPreset.mapIndexed { idx, (pid, steps) ->
            StudioTrack(
                id = "tr_$idx", name = pid, presetId = pid,
                colorIndex = idx, mixerChannel = idx + 1, volume = 0.85f,
                steps = List(32) { s -> StepCell(active = s in steps, velocity = 0.9f) }
            )
        }
        val proj = DefaultProjectFactory.createStarterProject().copy(bpm = kit.bpm, tracks = tracks)
        val engine = AudioEngine()
        val pcm = engine.renderOfflinePcm(proj, bars = 2)
        assertTrue(pcm.isNotEmpty())
        val rms = AudioEngine.computeRms(pcm)
        assertTrue("Rendered RMS should be audible, got $rms", rms > 0.02f)
    }

    @Test
    fun `studio ai plan parser parses all 12 actions cleanly`() {
        val json = """
            ```json
            {
              "title": "خطة استوديو كاملة",
              "summary": "اختبار",
              "actions": [
                { "type": "SET_BPM", "bpm": 128 },
                { "type": "SET_SWING", "swing": 0.14 },
                { "type": "SET_SCALE", "root": 0, "scale": "MAJOR" },
                { "type": "RENAME_PROJECT", "name": "Track One" },
                { "type": "ADD_TRACK", "presetId": "drum_2", "name": "Kick", "steps": [0, 4, 8, 12] },
                { "type": "SET_STEPS", "trackQuery": "Kick", "steps": [0, 6, 10] },
                { "type": "REPLACE_MELODY", "trackQuery": "Lead", "notes": [{ "midiNote": 60, "startStep": 0, "lengthSteps": 2, "velocity": 0.9 }] },
                { "type": "APPLY_FX_PRESET", "channelIndex": 0, "fxPresetId": "fxmst_1" },
                { "type": "UPDATE_MIXER", "channelIndex": 1, "volume": 0.9, "pan": 0.0 },
                { "type": "ADD_TASK", "name": "Export WAV", "stage": "MASTERING" },
                { "type": "SET_PLAYBACK", "enabled": true },
                { "type": "SET_SONG_MODE", "enabled": false }
              ]
            }
            ```
        """.trimIndent()
        val plan = StudioAiPlanParser.parse(json)
        assertEquals(12, plan.actions.size)
        assertEquals(StudioAiAction.SetBpm(128), plan.actions[0])
        assertEquals(StudioAiAction.SetScale(0, ScaleType.MAJOR), plan.actions[2])
        assertEquals(StudioAiAction.AddTask("Export WAV", TaskStage.MASTERING), plan.actions[9])
    }

    @Test
    fun `loop library references only valid instrument catalog ids`() {
        val valid = InstrumentCatalog.allPresets.map { it.id }.toSet()
        for (loop in LoopLibrary.templates) {
            loop.stepsByPreset.forEach { (pid, _) ->
                assertTrue("Loop ${loop.id} invalid preset $pid", pid in valid)
            }
        }
    }

    @Test
    fun `distinct synth models generate unmistakably different waveforms`() {
        val sr = 44100
        val voice = SynthVoice(sr)
        val targets = listOf(
            SynthModel.KICK_DRUM,
            SynthModel.METALLIC_HAT,
            SynthModel.GRAND_PIANO,
            SynthModel.CHOIR_FORMANT,
            SynthModel.PLUCKED_STRING
        )
        val fingerprints = mutableMapOf<SynthModel, Pair<Double, Double>>() // (zcr, crest)

        for (model in targets) {
            val preset = InstrumentCatalog.allPresets.first { it.params.synthModel == model }
            voice.triggerSynth(preset.params, 60f, 0.9f, 1, 0.9f, 0f, sr / 2, age = 1L)
            var zc = 0
            var prev = 0f
            var peak = 0f
            var sq = 0.0
            val n = 4000
            for (i in 0 until n) {
                voice.renderSample()
                val s = voice.outL
                if (i > 0 && ((prev < 0f && s >= 0f) || (prev >= 0f && s < 0f))) zc++
                prev = s
                val a = abs(s)
                if (a > peak) peak = a
                sq += s * s
            }
            val rms = kotlin.math.sqrt(sq / n)
            assertTrue("Model $model must be audible (rms=$rms)", rms > 0.005)
            fingerprints[model] = (zc.toDouble() / n) to (peak / rms)
        }

        val hatZcr = fingerprints[SynthModel.METALLIC_HAT]!!.first
        val kickZcr = fingerprints[SynthModel.KICK_DRUM]!!.first
        assertTrue("Metallic Hat ZCR ($hatZcr) must be much higher than Kick ZCR ($kickZcr)", hatZcr > kickZcr * 3.0)
        val distinctZcrCount = fingerprints.values.map { (it.first * 100).toInt() }.toSet().size
        assertTrue("Expected distinct spectral signatures across models, got $fingerprints", distinctZcrCount >= 4)
    }

    @Test
    fun `every stereo fx processor measurably transforms audio signal`() {
        val sr = 44100
        val dry = FloatArray(1024) { i ->
            (sin(2.0 * Math.PI * 220.0 * i / sr) * 0.45 + sin(2.0 * Math.PI * 3300.0 * i / sr) * 0.25).toFloat()
        }
        val baseChannel = MixerChannel(index = 1, label = "DRY", volume = 0.85f, eqLow = 0.5f, eqMid = 0.5f, eqHigh = 0.5f, fxSlots = emptyList())
        val baseFx = ChannelFxProcessor(sr)
        val dryOut = FloatArray(dry.size)
        for (i in dry.indices) {
            baseFx.process(dry[i], dry[i], baseChannel, isMaster = false)
            dryOut[i] = baseFx.outL
        }

        for (type in FxType.entries) {
            val ch = baseChannel.copy(
                eqLow = if (type == FxType.EQ_3BAND) 0.95f else 0.5f,
                eqHigh = if (type == FxType.EQ_3BAND) 0.08f else 0.5f,
                fxSlots = listOf(FxSlot(id = "fx_test_${type.name}", type = type, enabled = true, wetMix = 0.85f, paramA = 0.8f, paramB = 0.7f))
            )
            val fx = ChannelFxProcessor(sr)
            var diffSum = 0.0
            for (i in dry.indices) {
                fx.process(dry[i], dry[i] * 0.9f, ch, isMaster = false)
                assertTrue("$type produced non-finite sample", fx.outL.isFinite() && fx.outR.isFinite())
                diffSum += abs(fx.outL - dryOut[i]) + abs(fx.outR - dryOut[i])
            }
            assertTrue("FX $type must measurably alter audio (diff=$diffSum)", diffSum > 1.0)
        }
    }

    @Test
    fun `soundfont program mapper maps all 1000 presets to valid GM ranges`() {
        InstrumentCatalog.allPresets.forEach { preset ->
            val target = SoundFontProgramMapper.mapPreset(preset)
            assertTrue("Invalid GM program for ${preset.id}: ${target.program}", target.program in 0..127)
            if (target.isDrum) {
                assertTrue("Invalid GM drum note for ${preset.id}: ${target.drumNote}", target.drumNote in 35..81)
            }
        }
    }

    @Test
    fun `sf2 parser reads valid riff sfbk bank and plays looped zone`() {
        val sampleFrames = 256
        val smplBytes = ByteBuffer.allocate(sampleFrames * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until sampleFrames) {
            smplBytes.putShort((sin(2.0 * Math.PI * i / 32.0) * 20000).toInt().toShort())
        }

        fun pad20(s: String): ByteArray = ByteArray(20).also { arr ->
            val src = s.toByteArray(Charsets.ISO_8859_1)
            System.arraycopy(src, 0, arr, 0, minOf(src.size, 19))
        }
        fun chunk(id: String, data: ByteArray): ByteArray {
            val pad = data.size and 1
            return ByteBuffer.allocate(8 + data.size + pad).order(ByteOrder.LITTLE_ENDIAN).apply {
                put(id.toByteArray(Charsets.US_ASCII))
                putInt(data.size)
                put(data)
                if (pad == 1) put(0)
            }.array()
        }
        fun listChunk(type: String, vararg children: ByteArray): ByteArray {
            val inner = ByteBuffer.allocate(4 + children.sumOf { it.size }).order(ByteOrder.LITTLE_ENDIAN).apply {
                put(type.toByteArray(Charsets.US_ASCII))
                children.forEach { put(it) }
            }.array()
            return chunk("LIST", inner)
        }

        val inam = chunk("INAM", "TestBank\u0000\u0000".toByteArray(Charsets.ISO_8859_1))
        val info = listChunk("INFO", inam)
        val sdta = listChunk("sdta", chunk("smpl", smplBytes.array()))

        val phdr = ByteBuffer.allocate(38 * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(pad20("Test Piano")); putShort(0); putShort(0); putShort(0); putInt(0); putInt(0); putInt(0)
            put(pad20("EOP")); putShort(0); putShort(0); putShort(1); putInt(0); putInt(0); putInt(0)
        }.array()
        val pbag = ByteBuffer.allocate(4 * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0); putShort(0)
            putShort(1); putShort(0)
        }.array()
        val pgen = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(41); putShort(0) // instrument = 0
        }.array()
        val inst = ByteBuffer.allocate(22 * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(pad20("Piano Inst")); putShort(0)
            put(pad20("EOI")); putShort(1)
        }.array()
        val ibag = ByteBuffer.allocate(4 * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(0); putShort(0)
            putShort(2); putShort(0)
        }.array()
        val igen = ByteBuffer.allocate(4 * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            putShort(54); putShort(1) // sampleModes = loop
            putShort(53); putShort(0) // sampleID = 0
        }.array()
        val shdr = ByteBuffer.allocate(46 * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            put(pad20("Sine440"))
            putInt(0); putInt(sampleFrames); putInt(32); putInt(192)
            putInt(44100); put(60); put(0); putShort(0); putShort(1)
            put(pad20("EOS"))
            putInt(0); putInt(0); putInt(0); putInt(0)
            putInt(0); put(0); put(0); putShort(0); putShort(0)
        }.array()

        val pdta = listChunk(
            "pdta",
            chunk("phdr", phdr), chunk("pbag", pbag), chunk("pgen", pgen),
            chunk("inst", inst), chunk("ibag", ibag), chunk("igen", igen),
            chunk("shdr", shdr)
        )

        val bodyLen = 4 + info.size + sdta.size + pdta.size
        val sf2Bytes = ByteBuffer.allocate(8 + bodyLen).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(bodyLen)
            put("sfbk".toByteArray(Charsets.US_ASCII))
            put(info); put(sdta); put(pdta)
        }.array()

        val sf2 = Sf2SoundFont.fromBytes(sf2Bytes).getOrThrow()
        assertEquals("TestBank", sf2.name)
        assertEquals(1, sf2.presetCount)
        assertEquals(1, sf2.sampleCount)

        val zone = sf2.resolveAndCacheZone(bank = 0, program = 0, midiNote = 64, velocity = 100, targetSampleRate = 44100)
        assertNotNull(zone)
        assertEquals(4f, zone!!.pitchSemitones, 0.01f)
        assertEquals(32, zone.loopStart)
        assertEquals(192, zone.loopEnd)

        // Cached lookup is lock-free and matches
        assertNotNull(sf2.lookupCachedZone(0, 0, 64, 100))

        // Verify looped voice plays past sample length smoothly
        val voice = SynthVoice(44100)
        voice.triggerSample(zone.pcm, zone.pitchSemitones, 0.9f, 1, 0.9f, 0f, 1L, loopStart = zone.loopStart, loopEnd = zone.loopEnd, holdSamples = 1000, releaseSec = 0.05f)
        var peak = 0f
        repeat(600) {
            voice.renderSample()
            assertTrue(voice.outL.isFinite())
            peak = maxOf(peak, abs(voice.outL))
        }
        assertTrue("Looped SF2 voice must remain active during hold", voice.active)
        assertTrue("Looped SF2 voice must output audio (peak=$peak)", peak > 0.1f)
        sf2.close()
    }
}
