package com.example

import com.example.audio.AudioEngine
import com.example.audio.ChannelFxProcessor
import com.example.audio.SampleImporter
import com.example.audio.SynthVoice
import com.example.firebase.StudioAiAction
import com.example.firebase.StudioAiPlanParser
import com.example.model.DefaultProjectFactory
import com.example.model.FxCategory
import com.example.model.FxPresetCatalog
import com.example.model.GlobalGenreCatalog
import com.example.model.InstrumentCatalog
import com.example.model.InstrumentCategory
import com.example.model.LoopLibrary
import com.example.model.MainMusicGenre
import com.example.model.MixerChannel
import com.example.model.ScaleType
import com.example.model.StepCell
import com.example.model.StudioTrack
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
}
