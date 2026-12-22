package com.example.model

import androidx.compose.runtime.Immutable

enum class StudioTab(val titleAr: String, val titleEn: String) {
    CHANNEL_RACK("الإيقاع", "RACK"),
    PIANO_ROLL("البيانو", "PIANO"),
    MIXER("الميكسر", "MIXER"),
    PLAYLIST("الترتيب", "SONG"),
    BROWSER("الآلات", "PLUGINS"),
    PROJECTS("المشاريع", "PROJECT"),
    COLLAB_AI("سحابة/AI", "CLOUD/AI")
}

enum class ScaleType(val labelAr: String, val labelEn: String, val intervals: List<Int>) {
    CHROMATIC("كروماتيك", "Chromatic", (0..11).toList()),
    MINOR("ماينور طبيعي", "Minor", listOf(0, 2, 3, 5, 7, 8, 10)),
    MAJOR("مايجور", "Major", listOf(0, 2, 4, 5, 7, 9, 11)),
    HIJAZ("مقام حجاز", "Maqam Hijaz", listOf(0, 1, 4, 5, 7, 8, 11)),
    BAYATI("مقام بياتي", "Maqam Bayati", listOf(0, 2, 3, 5, 7, 8, 10)),
    RAST("مقام راست", "Maqam Rast", listOf(0, 2, 4, 5, 7, 9, 10)),
    KURD("مقام كرد", "Maqam Kurd", listOf(0, 1, 3, 5, 7, 8, 10)),
    NAHAWAND("مقام نهاوند", "Maqam Nahawand", listOf(0, 2, 3, 5, 7, 8, 11)),
    PENTATONIC_MINOR("خماسي ماينور", "Pentatonic", listOf(0, 3, 5, 7, 10)),
    HARMONIC_MINOR("ماينور توافقي", "Harm. Minor", listOf(0, 2, 3, 5, 7, 8, 11)),
    DORIAN("دوريان", "Dorian", listOf(0, 2, 3, 5, 7, 9, 10)),
    PHRYGIAN("فريجيان", "Phrygian", listOf(0, 1, 3, 5, 7, 8, 10))
}

enum class FxType(val labelAr: String, val labelEn: String) {
    EQ_3BAND("معادل EQ", "Parametric EQ"),
    COMPRESSOR("ضاغط", "Compressor"),
    DISTORTION("تشويه دافئ", "Saturation"),
    REVERB("صدى صالة", "Hall Reverb"),
    DELAY("تأخير", "Stereo Delay"),
    CHORUS("كوروس", "Chorus"),
    BITCRUSHER("بت كراشر", "Bitcrusher"),
    FILTER("فلتر", "Res. Filter")
}

@Immutable
data class FxSlot(
    val id: String,
    val type: FxType,
    val enabled: Boolean = false,
    val wetMix: Float = 0.35f,
    val paramA: Float = 0.5f,
    val paramB: Float = 0.5f
)

@Immutable
data class MixerChannel(
    val index: Int, // 0 = Master, 1..16 = Track Inserts
    val label: String,
    val volume: Float = 0.8f, // 0..1.25 (~+2dB)
    val pan: Float = 0f, // -1..1
    val muted: Boolean = false,
    val solo: Boolean = false,
    val eqLow: Float = 0f, // -1..1
    val eqMid: Float = 0f,
    val eqHigh: Float = 0f,
    val fxSlots: List<FxSlot> = defaultFxRack()
)

fun defaultFxRack(): List<FxSlot> = FxType.entries.mapIndexed { idx, type ->
    FxSlot(
        id = "fx_$idx",
        type = type,
        enabled = type == FxType.REVERB && false,
        wetMix = when (type) {
            FxType.REVERB -> 0.25f
            FxType.DELAY -> 0.22f
            FxType.COMPRESSOR -> 0.45f
            else -> 0.30f
        },
        paramA = 0.5f,
        paramB = 0.45f
    )
}

@Immutable
data class StepCell(
    val active: Boolean = false,
    val velocity: Float = 0.85f,
    val probability: Float = 1.0f
)

@Immutable
data class PianoNote(
    val id: String,
    val midiNote: Int,
    val startStep: Int,
    val lengthSteps: Int = 2,
    val velocity: Float = 0.85f
)

@Immutable
data class StudioTrack(
    val id: String,
    val name: String,
    val presetId: String,
    val colorIndex: Int,
    val mixerChannel: Int,
    val volume: Float = 0.85f,
    val pan: Float = 0f,
    val muted: Boolean = false,
    val solo: Boolean = false,
    val steps: List<StepCell> = List(32) { StepCell() },
    val notes: List<PianoNote> = emptyList(),
    val synthOverrides: SynthParams? = null
) {
    fun effectiveParams(): SynthParams =
        synthOverrides ?: InstrumentCatalog.findById(presetId).params
}

@Immutable
data class PatternData(
    val id: Int,
    val name: String,
    val colorIndex: Int,
    val lengthSteps: Int = 16
)

@Immutable
data class PlaylistClip(
    val id: String,
    val trackRow: Int,
    val startBar: Int,
    val lengthBars: Int,
    val patternId: Int,
    val label: String,
    val colorIndex: Int,
    val audioClipPath: String? = null
)

@Immutable
data class AudioRecordingClip(
    val id: String,
    val name: String,
    val filePath: String,
    val durationMs: Long,
    val waveformPeaks: List<Float>,
    val createdAtMs: Long
)

@Immutable
data class LoopTemplate(
    val id: String,
    val titleAr: String,
    val titleEn: String,
    val genre: String,
    val bpm: Int,
    val stepsByPreset: List<Pair<String, List<Int>>>
)

enum class TaskStage(val labelAr: String) {
    COMPOSITION("التلحين"),
    SOUND_DESIGN("تصميم الصوت"),
    RECORDING("التسجيل"),
    MIXING("الميكساج"),
    MASTERING("الماسترينغ"),
    RELEASE("النشر")
}

@Immutable
data class ProjectTask(
    val id: String,
    val title: String,
    val stage: TaskStage,
    val completed: Boolean = false,
    val priorityHigh: Boolean = false,
    val dueAtMs: Long? = null
)

@Immutable
data class TimeLogEntry(
    val id: String,
    val durationSeconds: Long,
    val note: String,
    val timestampMs: Long
)

@Immutable
data class BackupSnapshot(
    val id: String,
    val projectId: String,
    val projectTitle: String,
    val createdAtMs: Long,
    val label: String
)

enum class ShortcutAction(val labelAr: String, val labelEn: String) {
    PLAY_PAUSE("تشغيل / إيقاف مؤقت", "Play / Pause"),
    STOP("إيقاف وإعادة للبداية", "Stop"),
    RECORD("تسجيل صوتي", "Record"),
    METRONOME("المترونوم", "Metronome"),
    UNDO("تراجع", "Undo"),
    REDO("إعادة", "Redo"),
    SAVE_BACKUP("حفظ ونسخ احتياطي", "Save Backup"),
    TAB_RACK("فتح Channel Rack", "Open Rack"),
    TAB_PIANO("فتح Piano Roll", "Open Piano"),
    TAB_MIXER("فتح Mixer", "Open Mixer"),
    TAB_PLAYLIST("فتح Playlist", "Open Playlist"),
    EXPORT("تصدير المشروع", "Export")
}

@Immutable
data class StudioProject(
    val id: String,
    val title: String,
    val genre: String = "Trap / Oriental",
    val bpm: Int = 124,
    val swing: Float = 0.08f,
    val scaleRoot: Int = 0, // C
    val scaleType: ScaleType = ScaleType.HIJAZ,
    val stepCount: Int = 16,
    val activePatternId: Int = 1,
    val deadlineAtMs: Long? = null,
    val totalTrackedSeconds: Long = 0L,
    val updatedAtMs: Long = System.currentTimeMillis(),
    val tracks: List<StudioTrack> = emptyList(),
    val mixerChannels: List<MixerChannel> = defaultMixerChannels(),
    val patterns: List<PatternData> = defaultPatterns(),
    val playlistClips: List<PlaylistClip> = emptyList(),
    val audioClips: List<AudioRecordingClip> = emptyList(),
    val tasks: List<ProjectTask> = emptyList(),
    val timeLogs: List<TimeLogEntry> = emptyList()
)

fun defaultMixerChannels(): List<MixerChannel> = List(17) { idx ->
    if (idx == 0) {
        MixerChannel(
            index = 0,
            label = "MASTER",
            volume = 0.85f,
            fxSlots = defaultFxRack().map { slot ->
                if (slot.type == FxType.COMPRESSOR) slot.copy(enabled = true, wetMix = 0.45f) else slot
            }
        )
    } else {
        MixerChannel(
            index = idx,
            label = "CH %02d".format(idx),
            volume = 0.8f
        )
    }
}

fun defaultPatterns(): List<PatternData> = listOf(
    PatternData(1, "Pattern 1 • إيقاع", 0, 16),
    PatternData(2, "Pattern 2 • لحن", 1, 16),
    PatternData(3, "Pattern 3 • باص", 2, 16),
    PatternData(4, "Pattern 4 • بريك", 3, 16)
)

object LoopLibrary {
    val templates: List<LoopTemplate> = listOf(
        LoopTemplate(
            id = "loop_trap_808",
            titleAr = "إيقاع تراب 808",
            titleEn = "Trap 808 Bounce",
            genre = "Trap",
            bpm = 140,
            stepsByPreset = listOf(
                "drum_2" to listOf(0, 7, 10),
                "drum_5" to listOf(0, 6, 10, 14),
                "drum_10" to listOf(4, 12),
                "drum_14" to listOf(0, 2, 4, 6, 7, 8, 10, 12, 14, 15)
            )
        ),
        LoopTemplate(
            id = "loop_oriental_maqsoum",
            titleAr = "إيقاع مقسوم شرقي",
            titleEn = "Oriental Maqsoum",
            genre = "Arabic",
            bpm = 112,
            stepsByPreset = listOf(
                "arab_4" to listOf(0, 2, 8),
                "arab_5" to listOf(4, 12),
                "arab_6" to listOf(0, 2, 4, 6, 8, 10, 12, 14),
                "drum_18" to listOf(3, 7, 11, 15)
            )
        ),
        LoopTemplate(
            id = "loop_house_4x4",
            titleAr = "هاوس كلاسيك 4×4",
            titleEn = "House Groove 909",
            genre = "House",
            bpm = 124,
            stepsByPreset = listOf(
                "drum_3" to listOf(0, 4, 8, 12),
                "drum_12" to listOf(4, 12),
                "drum_15" to listOf(2, 6, 10, 14),
                "drum_14" to listOf(0, 3, 4, 7, 8, 11, 12, 15)
            )
        ),
        LoopTemplate(
            id = "loop_boombap",
            titleAr = "بوم باب هيب هوب",
            titleEn = "Boom Bap Classic",
            genre = "Hip-Hop",
            bpm = 92,
            stepsByPreset = listOf(
                "drum_4" to listOf(0, 3, 8, 10),
                "drum_11" to listOf(4, 12),
                "drum_14" to listOf(0, 2, 4, 6, 8, 10, 12, 14)
            )
        ),
        LoopTemplate(
            id = "loop_afrobeat",
            titleAr = "أفروبيت حيوي",
            titleEn = "Afrobeat Bounce",
            genre = "Afro",
            bpm = 108,
            stepsByPreset = listOf(
                "drum_1" to listOf(0, 6, 10, 14),
                "drum_17" to listOf(3, 6, 11, 14),
                "drum_18" to listOf(0, 2, 4, 5, 8, 10, 12, 13),
                "drum_16" to listOf(7, 15)
            )
        ),
        LoopTemplate(
            id = "loop_drill_uk",
            titleAr = "دريل بريطاني",
            titleEn = "UK Drill Slide",
            genre = "Drill",
            bpm = 144,
            stepsByPreset = listOf(
                "drum_2" to listOf(0, 10, 13),
                "drum_9" to listOf(4, 14),
                "drum_14" to listOf(0, 3, 6, 8, 11, 14),
                "drum_6" to listOf(0, 6, 10, 15)
            )
        ),
        LoopTemplate(
            id = "loop_lofi_chill",
            titleAr = "لو-فاي هادئ",
            titleEn = "Lo-Fi Dust",
            genre = "Lo-Fi",
            bpm = 82,
            stepsByPreset = listOf(
                "drum_4" to listOf(0, 7, 10),
                "drum_11" to listOf(4, 12),
                "drum_18" to listOf(0, 2, 4, 6, 8, 10, 12, 14),
                "drum_17" to listOf(15)
            )
        ),
        LoopTemplate(
            id = "loop_khaliji_samri",
            titleAr = "إيقاع خليجي معاصر",
            titleEn = "Khaliji Modern",
            genre = "Arabic",
            bpm = 104,
            stepsByPreset = listOf(
                "arab_13" to listOf(0, 6, 12),
                "arab_5" to listOf(4, 10, 14),
                "arab_6" to listOf(0, 2, 4, 6, 8, 10, 12, 14),
                "drum_12" to listOf(4, 12)
            )
        )
    )
}

object DefaultProjectFactory {
    fun createStarterProject(id: String = "proj_starter_1", title: String = "مشروع ليلي — حجاز"): StudioProject {
        fun steps(vararg on: Int): List<StepCell> = List(32) { idx ->
            StepCell(active = idx in on, velocity = if (idx % 4 == 0) 0.95f else 0.78f)
        }

        val tracks = listOf(
            StudioTrack(
                id = "t_kick",
                name = "Kick • كيك تراب",
                presetId = "drum_2",
                colorIndex = 0,
                mixerChannel = 1,
                volume = 0.92f,
                steps = steps(0, 7, 10, 16, 23, 26)
            ),
            StudioTrack(
                id = "t_808",
                name = "808 • ساب عميق",
                presetId = "drum_5",
                colorIndex = 1,
                mixerChannel = 2,
                volume = 0.85f,
                steps = steps(0, 10, 16, 24, 28),
                notes = listOf(
                    PianoNote("n1", 36, 0, 6, 0.9f),
                    PianoNote("n2", 37, 10, 4, 0.85f),
                    PianoNote("n3", 40, 14, 2, 0.8f)
                )
            ),
            StudioTrack(
                id = "t_snare",
                name = "Snare • سنير حاد",
                presetId = "drum_10",
                colorIndex = 2,
                mixerChannel = 3,
                volume = 0.82f,
                steps = steps(4, 12, 20, 28)
            ),
            StudioTrack(
                id = "t_hat",
                name = "HiHat • هاي هات",
                presetId = "drum_14",
                colorIndex = 3,
                mixerChannel = 4,
                volume = 0.68f,
                steps = steps(0, 2, 4, 6, 7, 8, 10, 12, 14, 15, 16, 18, 20, 22, 24, 26, 28, 30)
            ),
            StudioTrack(
                id = "t_oud",
                name = "Oud • عود شرقي",
                presetId = "arab_1",
                colorIndex = 4,
                mixerChannel = 5,
                volume = 0.78f,
                steps = steps(0, 3, 6, 10, 12),
                notes = listOf(
                    PianoNote("o1", 60, 0, 3, 0.88f),
                    PianoNote("o2", 61, 3, 3, 0.80f),
                    PianoNote("o3", 64, 6, 2, 0.92f),
                    PianoNote("o4", 65, 8, 2, 0.85f),
                    PianoNote("o5", 64, 10, 2, 0.88f),
                    PianoNote("o6", 61, 12, 2, 0.76f),
                    PianoNote("o7", 60, 14, 2, 0.90f)
                )
            ),
            StudioTrack(
                id = "t_darbuka",
                name = "Darbuka • دربكة",
                presetId = "arab_4",
                colorIndex = 5,
                mixerChannel = 6,
                volume = 0.74f,
                steps = steps(0, 2, 8, 16, 18, 24)
            )
        )

        val clips = listOf(
            PlaylistClip("c1", 0, 0, 4, 1, "Intro Beat", 0),
            PlaylistClip("c2", 0, 4, 4, 1, "Drop Beat", 0),
            PlaylistClip("c3", 1, 2, 6, 2, "Oud Hijaz", 4),
            PlaylistClip("c4", 2, 4, 4, 3, "808 Sub Line", 1)
        )

        val tasks = listOf(
            ProjectTask("task_1", "ضبط إيقاع الكيك والـ 808", TaskStage.COMPOSITION, completed = true),
            ProjectTask("task_2", "تسجيل لازمة العود على مقام حجاز", TaskStage.RECORDING, completed = false, priorityHigh = true),
            ProjectTask("task_3", "موازنة مستويات الميكسر وإضافة Reverb", TaskStage.MIXING, completed = false),
            ProjectTask("task_4", "تصدير Stems بصيغة WAV للمراجعة", TaskStage.MASTERING, completed = false)
        )

        val mixer = defaultMixerChannels().map { ch ->
            when (ch.index) {
                5 -> ch.copy(
                    fxSlots = ch.fxSlots.map { fx ->
                        if (fx.type == FxType.REVERB) fx.copy(enabled = true, wetMix = 0.34f)
                        else if (fx.type == FxType.DELAY) fx.copy(enabled = true, wetMix = 0.20f)
                        else fx
                    }
                )
                2 -> ch.copy(
                    fxSlots = ch.fxSlots.map { fx ->
                        if (fx.type == FxType.DISTORTION) fx.copy(enabled = true, wetMix = 0.28f) else fx
                    }
                )
                else -> ch
            }
        }

        return StudioProject(
            id = id,
            title = title,
            genre = "Oriental Trap",
            bpm = 128,
            swing = 0.12f,
            scaleRoot = 0,
            scaleType = ScaleType.HIJAZ,
            stepCount = 16,
            activePatternId = 1,
            deadlineAtMs = System.currentTimeMillis() + 3L * 24 * 60 * 60 * 1000,
            totalTrackedSeconds = 2460L,
            tracks = tracks,
            mixerChannels = mixer,
            playlistClips = clips,
            tasks = tasks,
            timeLogs = listOf(
                TimeLogEntry("tl_1", 1500L, "بناء الإيقاع الأساسي", System.currentTimeMillis() - 86_400_000L),
                TimeLogEntry("tl_2", 960L, "تعديل ألحان العود", System.currentTimeMillis() - 3_600_000L)
            )
        )
    }
}

val NOTE_NAMES = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

fun midiNoteToLabel(midi: Int): String {
    val name = NOTE_NAMES[midi.coerceIn(0, 127) % 12]
    val octave = (midi / 12) - 1
    return "$name$octave"
}

fun midiToFreq(midi: Float): Double = 440.0 * Math.pow(2.0, (midi - 69.0) / 12.0)

fun gainToDbLabel(gain: Float): String {
    if (gain <= 0.001f) return "-∞ dB"
    val db = 20.0 * kotlin.math.log10(gain.toDouble())
    return if (db >= 0) "+%.1f dB".format(db) else "%.1f dB".format(db)
}
