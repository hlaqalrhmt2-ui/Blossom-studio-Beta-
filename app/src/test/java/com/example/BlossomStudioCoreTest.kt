package com.example

import com.example.audio.AudioEngine
import com.example.audio.ChannelFxProcessor
import com.example.audio.SynthVoice
import com.example.firebase.StudioAiAction
import com.example.firebase.StudioAiPlanParser
import com.example.model.DefaultProjectFactory
import com.example.model.FxCategory
import com.example.model.FxPresetCatalog
import com.example.model.InstrumentCatalog
import com.example.model.InstrumentCategory
import com.example.model.LoopLibrary
import com.example.model.MixerChannel
import com.example.model.ScaleType
import com.example.model.TaskStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BlossomStudioCoreTest {

    @Test
    fun `instrument catalog has exactly 1000 unique presets across 20 categories`() {
        val all = InstrumentCatalog.allPresets
        assertEquals(1000, all.size)

        val uniqueIds = all.map { it.id }.toSet()
        assertEquals("All 1000 plugin IDs must be unique", 1000, uniqueIds.size)

        assertEquals(20, InstrumentCategory.entries.size)
        for (cat in InstrumentCategory.entries) {
            val count = InstrumentCatalog.byCategory(cat).size
            assertEquals("Category ${cat.name} must have 50 presets", 50, count)
        }

        val starterIds = listOf("drum_1", "drum_2", "drum_5", "drum_10", "drum_14", "arab_1", "arab_4", "bass_1")
        for (id in starterIds) {
            assertTrue("Missing starter preset $id", uniqueIds.contains(id))
            assertEquals(id, InstrumentCatalog.findById(id).id)
        }
    }

    @Test
    fun `all 1000 plugins synthesize finite non-zero audio energy`() {
        val silentPresets = mutableListOf<String>()
        val badPresets = mutableListOf<String>()

        for (preset in InstrumentCatalog.allPresets) {
            val voice = SynthVoice(
                params = preset.params,
                midiNote = preset.params.baseMidiNote.toFloat(),
                velocity = 0.9f,
                mixerChannel = 1,
                trackGain = 0.85f,
                trackPan = 0f,
                holdSamples = 1200,
                sampleRate = 44100
            )
            var peak = 0f
            var finiteOk = true
            repeat(1500) {
                val (l, r) = voice.nextSample()
                if (!l.isFinite() || !r.isFinite()) {
                    finiteOk = false
                } else {
                    val p = maxOf(abs(l), abs(r))
                    if (p > peak) peak = p
                }
            }
            if (!finiteOk) badPresets.add(preset.id)
            if (peak <= 0.0005f) silentPresets.add(preset.id)
        }

        assertTrue("Non-finite audio from presets: $badPresets", badPresets.isEmpty())
        assertTrue("Silent presets detected: $silentPresets", silentPresets.isEmpty())
    }

    @Test
    fun `fx catalog has exactly 600 unique presets across 12 categories`() {
        val all = FxPresetCatalog.allPresets
        assertEquals(600, all.size)

        val uniqueIds = all.map { it.id }.toSet()
        assertEquals("All 600 FX IDs must be unique", 600, uniqueIds.size)

        assertEquals(12, FxCategory.entries.size)
        for (cat in FxCategory.entries) {
            val count = FxPresetCatalog.byCategory(cat).size
            assertEquals("FX category ${cat.name} must have 50 presets", 50, count)
        }
    }

    @Test
    fun `all 600 fx presets process stereo audio with finite output`() {
        val fx = ChannelFxProcessor(sampleRate = 44100)
        val broken = mutableListOf<String>()

        for (preset in FxPresetCatalog.allPresets) {
            fx.reset()
            val channel = MixerChannel(
                index = 1,
                label = "TEST",
                volume = 0.85f,
                pan = 0f,
                eqLow = preset.eqLow,
                eqMid = preset.eqMid,
                eqHigh = preset.eqHigh,
                fxSlots = preset.slots
            )
            var peak = 0f
            var finiteOk = true
            for (i in 0 until 256) {
                val signal = kotlin.math.sin(i * 0.08).toFloat() * 0.6f
                val (l, r) = fx.process(signal, -signal * 0.8f, channel)
                if (!l.isFinite() || !r.isFinite()) {
                    finiteOk = false
                    break
                }
                peak = maxOf(peak, abs(l), abs(r))
            }
            if (!finiteOk || peak <= 0.001f) {
                broken.add(preset.id)
            }
        }

        assertTrue("Broken or silent FX presets: $broken", broken.isEmpty())
    }

    @Test
    fun `offline audio engine renders non-silent stereo pcm in pattern and song mode`() {
        val project = DefaultProjectFactory.createStarterProject()
        val engine = AudioEngine()

        engine.setSongMode(false)
        val patternPcm = engine.renderOfflinePcm(project, bars = 2)
        assertTrue(patternPcm.isNotEmpty())
        val patternRms = AudioEngine.computeRms(patternPcm)
        assertTrue("Pattern RMS should be clearly audible, got $patternRms", patternRms > 0.02f)

        engine.setSongMode(true)
        val songPcm = engine.renderOfflinePcm(project, bars = 2)
        assertEquals(patternPcm.size, songPcm.size)
        val songRms = AudioEngine.computeRms(songPcm)
        assertTrue("Song mode RMS should be clearly audible, got $songRms", songRms > 0.02f)
    }

    @Test
    fun `loop library references only valid instrument catalog ids`() {
        val validIds = InstrumentCatalog.allPresets.map { it.id }.toSet()
        for (loop in LoopLibrary.templates) {
            assertTrue("Loop ${loop.id} must have steps", loop.stepsByPreset.isNotEmpty())
            for ((presetId, steps) in loop.stepsByPreset) {
                assertTrue("Loop ${loop.id} references invalid presetId '$presetId'", presetId in validIds)
                assertTrue("Loop ${loop.id} preset $presetId has empty steps", steps.isNotEmpty())
                assertTrue("Loop ${loop.id} has out-of-bounds step", steps.all { it in 0..31 })
            }
        }
    }

    @Test
    fun `studio ai plan parser parses all 12 action types including fenced json`() {
        val fencedJson = """
            ```json
            {
              "title": "خطة تراب شرقي كاملة",
              "summary": "تغيير السرعة وإضافة عود مع صدى",
              "actions": [
                { "type": "SET_BPM", "bpm": 136 },
                { "type": "SET_SWING", "swing": 0.18 },
                { "type": "SET_SCALE", "root": 2, "scale": "HIJAZ" },
                { "type": "RENAME_PROJECT", "name": "ليالي الشرق" },
                { "type": "ADD_TRACK", "presetId": "arab_1", "name": "Oud Lead", "steps": [0, 4, 8], "notes": [{ "midiNote": 62, "startStep": 0, "lengthSteps": 2, "velocity": 0.9 }] },
                { "type": "SET_STEPS", "trackQuery": "Kick", "steps": [0, 6, 10, 14] },
                { "type": "REPLACE_MELODY", "trackQuery": "Oud", "notes": [{ "midiNote": 64, "startStep": 4, "lengthSteps": 3, "velocity": 0.88 }] },
                { "type": "APPLY_FX_PRESET", "channelIndex": 5, "fxPresetId": "fxarab_1" },
                { "type": "UPDATE_MIXER", "channelIndex": 1, "volume": 0.95, "pan": -0.2, "eqLow": 0.3, "eqMid": 0.0, "eqHigh": 0.1 },
                { "type": "ADD_TASK", "name": "ماسترينغ نهائي", "stage": "MASTERING" },
                { "type": "SET_PLAYBACK", "enabled": true },
                { "type": "SET_SONG_MODE", "enabled": false }
              ]
            }
            ```
        """.trimIndent()

        val plan = StudioAiPlanParser.parse(fencedJson)
        assertEquals("خطة تراب شرقي كاملة", plan.title)
        assertEquals(12, plan.actions.size)

        assertTrue(plan.actions[0] == StudioAiAction.SetBpm(136))
        assertTrue(plan.actions[1] is StudioAiAction.SetSwing)
        assertEquals(StudioAiAction.SetScale(2, ScaleType.HIJAZ), plan.actions[2])
        assertEquals(StudioAiAction.RenameProject("ليالي الشرق"), plan.actions[3])

        val addTrack = plan.actions[4] as StudioAiAction.AddTrack
        assertEquals("arab_1", addTrack.presetId)
        assertEquals(1, addTrack.notes.size)

        val setSteps = plan.actions[5] as StudioAiAction.SetTrackSteps
        assertEquals("Kick", setSteps.trackQuery)
        assertEquals(listOf(0, 6, 10, 14), setSteps.steps)

        val replaceMelody = plan.actions[6] as StudioAiAction.ReplaceMelody
        assertEquals("Oud", replaceMelody.trackQuery)
        assertEquals(64, replaceMelody.notes.first().midiNote)

        assertEquals(StudioAiAction.ApplyFxPreset(5, "fxarab_1"), plan.actions[7])

        val updateMixer = plan.actions[8] as StudioAiAction.UpdateMixer
        assertEquals(1, updateMixer.channelIndex)
        assertEquals(0.95f, updateMixer.volume)
        assertEquals(-0.2f, updateMixer.pan)

        assertEquals(StudioAiAction.AddTask("ماسترينغ نهائي", TaskStage.MASTERING), plan.actions[9])
        assertEquals(StudioAiAction.SetPlayback(true), plan.actions[10])
        assertEquals(StudioAiAction.SetSongMode(false), plan.actions[11])
        assertFalse((plan.actions[11] as StudioAiAction.SetSongMode).enabled)
    }
}
