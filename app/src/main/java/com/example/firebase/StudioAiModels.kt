package com.example.firebase

import com.example.model.PianoNote
import com.example.model.ScaleType
import com.example.model.TaskStage
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import java.util.UUID

sealed interface StudioAiAction {
    data class SetBpm(val bpm: Int) : StudioAiAction
    data class SetSwing(val swing: Float) : StudioAiAction
    data class SetScale(val root: Int, val scaleType: ScaleType) : StudioAiAction
    data class RenameProject(val title: String) : StudioAiAction
    data class AddTrack(val presetId: String, val name: String, val steps: List<Int>, val notes: List<PianoNote> = emptyList()) : StudioAiAction
    data class SetTrackSteps(val trackQuery: String, val steps: List<Int>) : StudioAiAction
    data class ReplaceMelody(val trackQuery: String, val notes: List<PianoNote>) : StudioAiAction
    data class ApplyFxPreset(val channelIndex: Int, val fxPresetId: String) : StudioAiAction
    data class UpdateMixer(
        val channelIndex: Int,
        val volume: Float? = null,
        val pan: Float? = null,
        val eqLow: Float? = null,
        val eqMid: Float? = null,
        val eqHigh: Float? = null
    ) : StudioAiAction
    data class AddTask(val title: String, val stage: TaskStage) : StudioAiAction
    data class SetPlayback(val play: Boolean) : StudioAiAction
    data class SetSongMode(val enabled: Boolean) : StudioAiAction
}

data class StudioAiPlan(
    val title: String,
    val summary: String,
    val actions: List<StudioAiAction>
)

@JsonClass(generateAdapter = true)
internal data class RawAiPlanJson(
    val title: String? = null,
    val summary: String? = null,
    val actions: List<RawAiActionJson>? = null
)

@JsonClass(generateAdapter = true)
internal data class RawAiActionJson(
    val type: String? = null,
    val bpm: Double? = null,
    val swing: Double? = null,
    val root: Double? = null,
    val scale: String? = null,
    val name: String? = null,
    val presetId: String? = null,
    val steps: List<Double>? = null,
    val notes: List<RawAiNoteJson>? = null,
    val trackQuery: String? = null,
    val channelIndex: Double? = null,
    val fxPresetId: String? = null,
    val volume: Double? = null,
    val pan: Double? = null,
    val eqLow: Double? = null,
    val eqMid: Double? = null,
    val eqHigh: Double? = null,
    val stage: String? = null,
    val enabled: Boolean? = null
)

@JsonClass(generateAdapter = true)
internal data class RawAiNoteJson(
    val midiNote: Double? = null,
    val startStep: Double? = null,
    val lengthSteps: Double? = null,
    val velocity: Double? = null
)

/**
 * Pure-JVM parser converting Gemini's structured JSON Studio Control response into executable DAW commands.
 */
object StudioAiPlanParser {
    private val adapter = Moshi.Builder().build().adapter(RawAiPlanJson::class.java)

    fun parse(rawJson: String): StudioAiPlan {
        val cleaned = rawJson.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val parsed = adapter.fromJson(cleaned) ?: RawAiPlanJson()
        val title = parsed.title?.takeIf { it.isNotBlank() } ?: "أمر Gemini للاستوديو"
        val summary = parsed.summary.orEmpty()
        val actions = buildList {
            for (obj in parsed.actions.orEmpty()) {
                when (obj.type.orEmpty().uppercase()) {
                    "SET_BPM" -> add(StudioAiAction.SetBpm((obj.bpm?.toInt() ?: 124).coerceIn(45, 220)))
                    "SET_SWING" -> add(StudioAiAction.SetSwing((obj.swing ?: 0.0).toFloat().coerceIn(0f, 0.45f)))
                    "SET_SCALE" -> {
                        val root = (obj.root?.toInt() ?: 0).coerceIn(0, 11)
                        val rawScale = (obj.scale ?: "MINOR").uppercase()
                        val st = ScaleType.entries.firstOrNull { it.name == rawScale || it.labelEn.uppercase().contains(rawScale) }
                            ?: ScaleType.MINOR
                        add(StudioAiAction.SetScale(root, st))
                    }
                    "RENAME_PROJECT" -> {
                        val newTitle = obj.name.orEmpty().trim()
                        if (newTitle.isNotEmpty()) add(StudioAiAction.RenameProject(newTitle))
                    }
                    "ADD_TRACK" -> {
                        val presetId = (obj.presetId ?: "drum_1").trim()
                        val name = obj.name.orEmpty().trim()
                        val steps = parseIntList(obj.steps, 0, 31)
                        val notes = parseNotes(obj.notes)
                        add(StudioAiAction.AddTrack(presetId, name, steps, notes))
                    }
                    "SET_STEPS" -> {
                        val trackQuery = obj.trackQuery.orEmpty().trim()
                        val steps = parseIntList(obj.steps, 0, 31)
                        add(StudioAiAction.SetTrackSteps(trackQuery, steps))
                    }
                    "REPLACE_MELODY" -> {
                        val trackQuery = obj.trackQuery.orEmpty().trim()
                        val notes = parseNotes(obj.notes)
                        if (notes.isNotEmpty()) add(StudioAiAction.ReplaceMelody(trackQuery, notes))
                    }
                    "APPLY_FX_PRESET" -> {
                        val ch = (obj.channelIndex?.toInt() ?: 0).coerceIn(0, 16)
                        val fxId = (obj.fxPresetId ?: "fxrev_1").trim()
                        add(StudioAiAction.ApplyFxPreset(ch, fxId))
                    }
                    "UPDATE_MIXER" -> {
                        val ch = (obj.channelIndex?.toInt() ?: 0).coerceIn(0, 16)
                        add(
                            StudioAiAction.UpdateMixer(
                                channelIndex = ch,
                                volume = obj.volume?.toFloat()?.coerceIn(0f, 1.25f),
                                pan = obj.pan?.toFloat()?.coerceIn(-1f, 1f),
                                eqLow = obj.eqLow?.toFloat()?.coerceIn(-1f, 1f),
                                eqMid = obj.eqMid?.toFloat()?.coerceIn(-1f, 1f),
                                eqHigh = obj.eqHigh?.toFloat()?.coerceIn(-1f, 1f)
                            )
                        )
                    }
                    "ADD_TASK" -> {
                        val taskTitle = obj.name.orEmpty().trim()
                        val rawStage = (obj.stage ?: "COMPOSITION").uppercase()
                        val stage = TaskStage.entries.firstOrNull { it.name == rawStage } ?: TaskStage.COMPOSITION
                        if (taskTitle.isNotEmpty()) add(StudioAiAction.AddTask(taskTitle, stage))
                    }
                    "SET_PLAYBACK" -> add(StudioAiAction.SetPlayback(obj.enabled ?: true))
                    "SET_SONG_MODE" -> add(StudioAiAction.SetSongMode(obj.enabled ?: true))
                }
            }
        }
        return StudioAiPlan(title = title, summary = summary, actions = actions)
    }

    private fun parseIntList(arr: List<Double>?, minVal: Int, maxVal: Int): List<Int> {
        if (arr == null) return emptyList()
        return buildList {
            for (d in arr) {
                val v = d.toInt()
                if (v in minVal..maxVal) add(v)
            }
        }
    }

    private fun parseNotes(arr: List<RawAiNoteJson>?): List<PianoNote> {
        if (arr == null) return emptyList()
        return buildList {
            for (n in arr) {
                add(
                    PianoNote(
                        id = "ai_${UUID.randomUUID().toString().take(8)}",
                        midiNote = (n.midiNote?.toInt() ?: 60).coerceIn(32, 84),
                        startStep = (n.startStep?.toInt() ?: 0).coerceIn(0, 31),
                        lengthSteps = (n.lengthSteps?.toInt() ?: 2).coerceIn(1, 8),
                        velocity = (n.velocity ?: 0.85).toFloat().coerceIn(0.25f, 1f)
                    )
                )
            }
        }
    }
}
