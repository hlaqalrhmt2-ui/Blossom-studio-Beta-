package com.example.firebase

import com.example.model.PianoNote
import com.example.model.ScaleType
import com.example.model.TaskStage
import org.json.JSONArray
import org.json.JSONObject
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

/**
 * Pure parser converting Gemini's structured JSON Studio Control response into executable DAW commands.
 */
object StudioAiPlanParser {
    fun parse(rawJson: String): StudioAiPlan {
        val cleaned = rawJson.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val json = JSONObject(cleaned)
        val title = json.optString("title", "أمر Gemini للاستوديو")
        val summary = json.optString("summary", "")
        val arr = json.optJSONArray("actions") ?: JSONArray()
        val actions = buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                when (obj.optString("type").uppercase()) {
                    "SET_BPM" -> add(StudioAiAction.SetBpm(obj.optInt("bpm", 124).coerceIn(45, 220)))
                    "SET_SWING" -> add(StudioAiAction.SetSwing(obj.optDouble("swing", 0.0).toFloat().coerceIn(0f, 0.45f)))
                    "SET_SCALE" -> {
                        val root = obj.optInt("root", 0).coerceIn(0, 11)
                        val rawScale = obj.optString("scale", "MINOR").uppercase()
                        val st = ScaleType.entries.firstOrNull { it.name == rawScale || it.labelEn.uppercase().contains(rawScale) }
                            ?: ScaleType.MINOR
                        add(StudioAiAction.SetScale(root, st))
                    }
                    "RENAME_PROJECT" -> {
                        val newTitle = obj.optString("name", "").trim()
                        if (newTitle.isNotEmpty()) add(StudioAiAction.RenameProject(newTitle))
                    }
                    "ADD_TRACK" -> {
                        val presetId = obj.optString("presetId", "drum_1").trim()
                        val name = obj.optString("name", "").trim()
                        val steps = parseIntList(obj.optJSONArray("steps"), 0, 31)
                        val notes = parseNotes(obj.optJSONArray("notes"))
                        add(StudioAiAction.AddTrack(presetId, name, steps, notes))
                    }
                    "SET_STEPS" -> {
                        val trackQuery = obj.optString("trackQuery", "").trim()
                        val steps = parseIntList(obj.optJSONArray("steps"), 0, 31)
                        add(StudioAiAction.SetTrackSteps(trackQuery, steps))
                    }
                    "REPLACE_MELODY" -> {
                        val trackQuery = obj.optString("trackQuery", "").trim()
                        val notes = parseNotes(obj.optJSONArray("notes"))
                        if (notes.isNotEmpty()) add(StudioAiAction.ReplaceMelody(trackQuery, notes))
                    }
                    "APPLY_FX_PRESET" -> {
                        val ch = obj.optInt("channelIndex", 0).coerceIn(0, 16)
                        val fxId = obj.optString("fxPresetId", "fxrev_1").trim()
                        add(StudioAiAction.ApplyFxPreset(ch, fxId))
                    }
                    "UPDATE_MIXER" -> {
                        val ch = obj.optInt("channelIndex", 0).coerceIn(0, 16)
                        add(
                            StudioAiAction.UpdateMixer(
                                channelIndex = ch,
                                volume = if (obj.has("volume")) obj.optDouble("volume").toFloat().coerceIn(0f, 1.25f) else null,
                                pan = if (obj.has("pan")) obj.optDouble("pan").toFloat().coerceIn(-1f, 1f) else null,
                                eqLow = if (obj.has("eqLow")) obj.optDouble("eqLow").toFloat().coerceIn(-1f, 1f) else null,
                                eqMid = if (obj.has("eqMid")) obj.optDouble("eqMid").toFloat().coerceIn(-1f, 1f) else null,
                                eqHigh = if (obj.has("eqHigh")) obj.optDouble("eqHigh").toFloat().coerceIn(-1f, 1f) else null
                            )
                        )
                    }
                    "ADD_TASK" -> {
                        val taskTitle = obj.optString("name", "").trim()
                        val rawStage = obj.optString("stage", "COMPOSITION").uppercase()
                        val stage = TaskStage.entries.firstOrNull { it.name == rawStage } ?: TaskStage.COMPOSITION
                        if (taskTitle.isNotEmpty()) add(StudioAiAction.AddTask(taskTitle, stage))
                    }
                    "SET_PLAYBACK" -> add(StudioAiAction.SetPlayback(obj.optBoolean("enabled", true)))
                    "SET_SONG_MODE" -> add(StudioAiAction.SetSongMode(obj.optBoolean("enabled", true)))
                }
            }
        }
        return StudioAiPlan(title = title, summary = summary, actions = actions)
    }

    private fun parseIntList(arr: JSONArray?, minVal: Int, maxVal: Int): List<Int> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val v = arr.optInt(i, -1)
                if (v in minVal..maxVal) add(v)
            }
        }
    }

    private fun parseNotes(arr: JSONArray?): List<PianoNote> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val n = arr.optJSONObject(i) ?: continue
                add(
                    PianoNote(
                        id = "ai_${UUID.randomUUID().toString().take(8)}",
                        midiNote = n.optInt("midiNote", 60).coerceIn(32, 84),
                        startStep = n.optInt("startStep", 0).coerceIn(0, 31),
                        lengthSteps = n.optInt("lengthSteps", 2).coerceIn(1, 8),
                        velocity = n.optDouble("velocity", 0.85).toFloat().coerceIn(0.25f, 1f)
                    )
                )
            }
        }
    }
}
