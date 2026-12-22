package com.example.firebase

import android.util.Log
import com.example.model.PianoNote
import com.example.model.StudioProject
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.UUID

private const val TAG = "GeminiProducer"
private const val PRIMARY_TIMEOUT_MS = 28_000L
private const val FALLBACK_TIMEOUT_MS = 38_000L
private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

enum class ProducerAiMode(val labelAr: String, val labelEn: String) {
    CONTROL("تحكم كامل بالاستوديو", "DAW Controller"),
    MELODY("توليد لحن MIDI", "Melody JSON"),
    LYRICS("كتابة كلمات", "Lyrics"),
    MIX("نصائح ميكساج", "Mix Tips"),
    CHAT("مساعد الاستوديو", "Producer Chat")
}

data class GeneratedMelodyResult(
    val title: String,
    val description: String,
    val notes: List<PianoNote>
)

/**
 * Gemini AI Studio Controller powered exclusively by Firebase AI Logic (`Firebase.ai`) with App Check.
 * Works both for signed-in users and guest users (no API key or user login required).
 * Primary: gemini-4-hydrogen (ThinkingLevel.LOW); Failover: gemini-3.5-flash-lite (ThinkingLevel.MINIMAL).
 */
class GeminiProducerService {
    private val systemPrompt = content {
        text(
            "أنت منتج وموزع موسيقي محترف ومهندس صوت داخل تطبيق Blossom Studio (DAW احترافي شبيه بـ FL Studio). " +
                "التطبيق يحتوي على 1000 آلة وبلقن (drums, sub, bass, lead, edm, pad, amb, keys, ep, pluck, gtr, brass, str, bell, arab, world, vox, chip, cine, fx) " +
                "و600 مؤثر FX جاهز (fxrev_, fxdly_, fxmst_, fxvox_, fxdr_, fxbs_, fxsat_, fxlofi_, fxmod_, fxflt_, fxglt_, fxarab_). " +
                "أجب باللغة العربية الواضحة مع مصطلحات الصوت الإنجليزية القياسية (BPM, EQ, Reverb, Scale, Maqam)."
        )
    }

    private fun createChatModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            },
            systemInstruction = systemPrompt
        )

    private val primaryChatModel by lazy { createChatModel("gemini-4-hydrogen", ThinkingLevel.LOW) }
    private val fallbackChatModel by lazy { createChatModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL) }

    private val noteSchema = Schema.obj(
        properties = mapOf(
            "midiNote" to Schema.integer(description = "MIDI pitch 36..80"),
            "startStep" to Schema.integer(description = "Step 0..15"),
            "lengthSteps" to Schema.integer(description = "Duration in steps 1..4"),
            "velocity" to Schema.double(description = "Velocity 0.4..1.0")
        )
    )

    private val melodySchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Short Arabic or English title for the melody"),
            "description" to Schema.string(description = "Short explanation of the groove and Maqam/scale used"),
            "notes" to Schema.array(
                items = noteSchema,
                description = "List of 6 to 16 musical notes for a 16-step pattern"
            )
        )
    )

    private val controlPlanSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Arabic title of the studio plan"),
            "summary" to Schema.string(description = "Clear concise Arabic summary of what will be changed in Blossom Studio"),
            "actions" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "type" to Schema.string(
                            description = "One of: SET_BPM, SET_SWING, SET_SCALE, RENAME_PROJECT, ADD_TRACK, SET_STEPS, REPLACE_MELODY, APPLY_FX_PRESET, UPDATE_MIXER, ADD_TASK, SET_PLAYBACK, SET_SONG_MODE"
                        ),
                        "bpm" to Schema.integer(description = "Optional BPM 45..220 for SET_BPM"),
                        "swing" to Schema.double(description = "Optional swing 0.0..0.45 for SET_SWING"),
                        "root" to Schema.integer(description = "Optional scale root 0..11 (0=C, 2=D, 4=E, 5=F, 7=G, 9=A)"),
                        "scale" to Schema.string(description = "Optional scale enum: CHROMATIC, MINOR, MAJOR, HIJAZ, BAYATI, RAST, KURD, NAHAWAND, PENTATONIC_MINOR, DORIAN, PHRYGIAN"),
                        "name" to Schema.string(description = "Track name, new project title, or task title"),
                        "presetId" to Schema.string(description = "Plugin ID from 1000 catalog: drum_1..50, sub_1..50, bass_1..50, lead_1..50, edm_1..50, pad_1..50, amb_1..50, keys_1..50, ep_1..50, pluck_1..50, gtr_1..50, brass_1..50, str_1..50, bell_1..50, arab_1..50 (arab_1=Oud, arab_2=Qanun, arab_3=Ney, arab_4=Darbuka), world_1..50, vox_1..50, chip_1..50, cine_1..50, fx_1..50"),
                        "trackQuery" to Schema.string(description = "Existing track name/id/keyword e.g. kick, 808, snare, hat, oud"),
                        "steps" to Schema.array(items = Schema.integer(), description = "Active step indices 0..15"),
                        "notes" to Schema.array(items = noteSchema, description = "Optional MIDI notes for ADD_TRACK or REPLACE_MELODY"),
                        "channelIndex" to Schema.integer(description = "Mixer channel 0 (Master) or 1..16"),
                        "fxPresetId" to Schema.string(description = "FX preset ID from 600 catalog: fxrev_1..50, fxdly_1..50, fxmst_1..50, fxvox_1..50, fxdr_1..50, fxbs_1..50, fxsat_1..50, fxlofi_1..50, fxmod_1..50, fxflt_1..50, fxglt_1..50, fxarab_1..50"),
                        "volume" to Schema.double(description = "Mixer gain 0.0..1.25"),
                        "pan" to Schema.double(description = "Mixer pan -1.0..1.0"),
                        "eqLow" to Schema.double(description = "EQ Low -1.0..1.0"),
                        "eqMid" to Schema.double(description = "EQ Mid -1.0..1.0"),
                        "eqHigh" to Schema.double(description = "EQ High -1.0..1.0"),
                        "stage" to Schema.string(description = "TaskStage: COMPOSITION, SOUND_DESIGN, RECORDING, MIXING, MASTERING, RELEASE"),
                        "enabled" to Schema.boolean(description = "Boolean for SET_PLAYBACK or SET_SONG_MODE")
                    )
                ),
                description = "Executable DAW actions applied directly to the live project"
            )
        )
    )

    private fun createJsonModel(modelName: String, level: ThinkingLevel, schema: Schema): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = schema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig { thinkingLevel = level }
            }
        )

    private val primaryMelodyModel by lazy { createJsonModel("gemini-4-hydrogen", ThinkingLevel.LOW, melodySchema) }
    private val fallbackMelodyModel by lazy { createJsonModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, melodySchema) }

    private val primaryControlModel by lazy { createJsonModel("gemini-4-hydrogen", ThinkingLevel.LOW, controlPlanSchema) }
    private val fallbackControlModel by lazy { createJsonModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, controlPlanSchema) }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out; failing over to flash-lite", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary model transient error; failing over to flash-lite", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun generateStudioControlPlan(
        prompt: String,
        project: StudioProject
    ): StudioAiPlan {
        val tracksCtx = project.tracks.joinToString(", ") { "${it.name} (id=${it.id}, preset=${it.presetId}, ch=${it.mixerChannel})" }
        val fullPrompt = buildString {
            appendLine("You are the live AI Controller for Blossom Studio DAW.")
            appendLine("Current project: title='${project.title}', bpm=${project.bpm}, scale=${project.scaleType.name}, root=${project.scaleRoot}, swing=${project.swing}.")
            appendLine("Current tracks: $tracksCtx")
            appendLine("Generate concrete executable actions to fulfill the user's request right inside the app.")
            appendLine("Include real plugin IDs (drum_, sub_, bass_, lead_, edm_, pad_, amb_, keys_, ep_, pluck_, gtr_, brass_, str_, bell_, arab_, world_, vox_, chip_, cine_, fx_ + 1..50) and real FX preset IDs (fxrev_, fxdly_, fxmst_, fxvox_, fxdr_, fxbs_, fxsat_, fxlofi_, fxmod_, fxflt_, fxglt_, fxarab_ + 1..50).")
            appendLine("User request: $prompt")
        }

        val rawJson = runWithFallback(primaryControlModel, fallbackControlModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(fullPrompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }
        return StudioAiPlanParser.parse(rawJson)
    }

    suspend fun streamProducerReply(
        mode: ProducerAiMode,
        prompt: String,
        bpm: Int,
        scaleName: String,
        onChunk: (String) -> Unit
    ): String {
        val enriched = when (mode) {
            ProducerAiMode.LYRICS -> "اكتب كلمات أغنية احترافية موزونة مع أقسام (Verse / Chorus / Bridge) مناسبة لإيقاع $bpm BPM ومقام/سلم $scaleName. الطلب: $prompt"
            ProducerAiMode.MIX -> "قدّم نصائح هندسة صوتية وميكساج دقيقة (EQ, Compression, Reverb, Panning, FX) داخل ميكسر 16 قناة. السياق: $bpm BPM، السلم: $scaleName. السؤال: $prompt"
            else -> "المشروع الحالي: $bpm BPM، السلم: $scaleName. الطلب: $prompt"
        }

        return runWithFallback(primaryChatModel, fallbackChatModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(enriched).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onChunk(buffer.toString())
                }
            }
            buffer.toString()
        }
    }

    suspend fun generateStructuredMelody(
        prompt: String,
        bpm: Int,
        scaleName: String
    ): GeneratedMelodyResult {
        val fullPrompt = "Compose a catchy 16-step melody for a DAW Piano Roll at $bpm BPM in $scaleName. Request: $prompt"
        val rawJson = runWithFallback(primaryMelodyModel, fallbackMelodyModel) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(fullPrompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }
        val json = JSONObject(rawJson)
        val title = json.optString("title", "AI Melody")
        val description = json.optString("description", "")
        val notesArr = json.getJSONArray("notes")
        val notes = buildList {
            for (i in 0 until notesArr.length()) {
                val n = notesArr.getJSONObject(i)
                add(
                    PianoNote(
                        id = "ai_${UUID.randomUUID().toString().take(8)}",
                        midiNote = n.optInt("midiNote", 60).coerceIn(36, 80),
                        startStep = n.optInt("startStep", 0).coerceIn(0, 15),
                        lengthSteps = n.optInt("lengthSteps", 2).coerceIn(1, 4),
                        velocity = n.optDouble("velocity", 0.85).toFloat().coerceIn(0.4f, 1f)
                    )
                )
            }
        }
        return GeneratedMelodyResult(title, description, notes)
    }
}
