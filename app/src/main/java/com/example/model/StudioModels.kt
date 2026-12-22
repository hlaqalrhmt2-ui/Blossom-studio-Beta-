package com.example.model

import androidx.compose.runtime.Immutable

enum class StudioTab(val titleAr: String, val titleEn: String) {
    CHANNEL_RACK("الإيقاع", "RACK"),
    MPC_PADS("FPC / MPC", "PADS"),
    PIANO_ROLL("البيانو", "PIANO"),
    MIXER("الميكسر", "MIXER"),
    PLAYLIST("الترتيب", "SONG"),
    BROWSER("الأنواع", "GENRES"),
    PROJECTS("المشاريع", "PROJECT"),
    COLLAB_AI("سحابة/AI", "CLOUD/AI")
}

enum class ScaleType(val labelAr: String, val labelEn: String, val intervals: List<Int>) {
    CHROMATIC("كروماتيك", "Chromatic", (0..11).toList()),
    MAJOR("مايجور (C Major)", "Major", listOf(0, 2, 4, 5, 7, 9, 11)),
    MINOR("ماينور طبيعي", "Minor", listOf(0, 2, 3, 5, 7, 8, 10)),
    PENTATONIC_MINOR("خماسي ماينور", "Pentatonic", listOf(0, 3, 5, 7, 10)),
    HARMONIC_MINOR("ماينور توافقي", "Harm. Minor", listOf(0, 2, 3, 5, 7, 8, 11)),
    DORIAN("دوريان", "Dorian", listOf(0, 2, 3, 5, 7, 9, 10)),
    PHRYGIAN("فريجيان", "Phrygian", listOf(0, 1, 3, 5, 7, 8, 10)),
    HIJAZ("مقام حجاز", "Maqam Hijaz", listOf(0, 1, 4, 5, 7, 8, 11)),
    BAYATI("مقام بياتي", "Maqam Bayati", listOf(0, 2, 3, 5, 7, 8, 10)),
    RAST("مقام راست", "Maqam Rast", listOf(0, 2, 4, 5, 7, 9, 10)),
    KURD("مقام كرد", "Maqam Kurd", listOf(0, 1, 3, 5, 7, 8, 10)),
    NAHAWAND("مقام نهاوند", "Maqam Nahawand", listOf(0, 2, 3, 5, 7, 8, 11))
}

enum class FxType(val labelAr: String, val labelEn: String) {
    EQ_3BAND("معادل EQ", "Parametric EQ"),
    COMPRESSOR("ضاغط", "Compressor"),
    DISTORTION("تشويه دافئ", "Saturation"),
    REVERB("صدى صالة", "Hall Reverb"),
    DELAY("تأخير", "Stereo Delay"),
    CHORUS("كوروس", "Chorus"),
    BITCRUSHER("بت كراشر", "Bitcrusher"),
    FILTER("فلتر", "Res. Filter"),
    STEREO_WIDENER("توسيع ستيريو", "Stereo Widener")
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
    val volume: Float = 0.8f,
    val pan: Float = 0f,
    val muted: Boolean = false,
    val solo: Boolean = false,
    val eqLow: Float = 0f,
    val eqMid: Float = 0f,
    val eqHigh: Float = 0f,
    val fxSlots: List<FxSlot> = defaultFxRack()
)

fun defaultFxRack(): List<FxSlot> = FxType.entries.mapIndexed { idx, type ->
    FxSlot(
        id = "fx_$idx",
        type = type,
        enabled = false,
        wetMix = when (type) {
            FxType.REVERB -> 0.25f
            FxType.DELAY -> 0.22f
            FxType.COMPRESSOR -> 0.45f
            FxType.STEREO_WIDENER -> 0.40f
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
    val synthOverrides: SynthParams? = null,
    val samplePath: String? = null
) {
    fun effectiveParams(): SynthParams =
        synthOverrides ?: InstrumentCatalog.findById(presetId).params
}

@Immutable
data class MpcPad(
    val index: Int, // 0..15 in active bank
    val bank: Int,  // 0=A, 1=B, 2=C, 3=D
    val name: String,
    val presetId: String,
    val colorIndex: Int,
    val midiNote: Int = 60,
    val pitchSemitones: Float = 0f,
    val gain: Float = 0.90f,
    val pan: Float = 0f,
    val chokeGroup: Int = 0, // 1 = Hi-Hat choke group
    val mixerChannel: Int = 1,
    val samplePath: String? = null,
    val sampleName: String? = null
)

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
    val genre: String = "Blank / Custom",
    val bpm: Int = 120,
    val swing: Float = 0f,
    val scaleRoot: Int = 0, // C
    val scaleType: ScaleType = ScaleType.MAJOR,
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
    val timeLogs: List<TimeLogEntry> = emptyList(),
    val mpcPads: List<MpcPad> = defaultMpcPads()
)

fun defaultMixerChannels(): List<MixerChannel> = List(17) { idx ->
    if (idx == 0) {
        MixerChannel(
            index = 0,
            label = "MASTER",
            volume = 0.85f,
            fxSlots = defaultFxRack().map { slot ->
                if (slot.type == FxType.COMPRESSOR) slot.copy(enabled = true, wetMix = 0.35f) else slot
            }
        )
    } else {
        MixerChannel(
            index = idx,
            label = "CH %02d".format(idx),
            volume = 0.82f
        )
    }
}

fun defaultPatterns(): List<PatternData> = listOf(
    PatternData(1, "Pattern 1", 0, 16),
    PatternData(2, "Pattern 2", 1, 16),
    PatternData(3, "Pattern 3", 2, 16),
    PatternData(4, "Pattern 4", 3, 16)
)

/**
 * Default 64 FPC/MPC pads (4 Banks: A Drums, B Percussion/808, C Chords/Keys, D Leads/FX).
 */
fun defaultMpcPads(): List<MpcPad> = buildList(64) {
    val bankA = listOf(
        Triple("Kick 808", "drum_2", 0), Triple("Kick Punch", "drum_1", 0), Triple("Snare Tight", "drum_10", 2), Triple("Clap Layer", "drum_12", 2),
        Triple("Closed Hat", "drum_14", 3), Triple("Open Hat", "drum_15", 3), Triple("Rim Shot", "drum_17", 4), Triple("Crash Cymb", "drum_16", 5),
        Triple("808 Sub C", "drum_5", 1), Triple("808 Slide", "drum_6", 1), Triple("Perc Shaker", "drum_18", 6), Triple("Tom Low", "drum_4", 7),
        Triple("Snare Trap", "drum_9", 2), Triple("Boom Kick", "drum_3", 0), Triple("Hi-Hat Roll", "drum_13", 3), Triple("FX Impact", "fx_1", 5)
    )
    bankA.forEachIndexed { i, (name, pid, col) ->
        val choke = if (pid == "drum_14" || pid == "drum_15" || pid == "drum_13") 1 else 0
        add(
            MpcPad(
                index = i, bank = 0, name = name, presetId = pid, colorIndex = col,
                midiNote = InstrumentCatalog.findById(pid).params.baseMidiNote,
                chokeGroup = choke, mixerChannel = (i % 8) + 1
            )
        )
    }

    val bankB = listOf(
        "drum_4", "drum_6", "drum_7", "drum_8",
        "arab_4", "arab_5", "arab_6", "arab_13",
        "drum_16", "drum_17", "drum_18", "drum_11",
        "sub_1", "sub_2", "bass_1", "bass_4"
    )
    bankB.forEachIndexed { i, pid ->
        val p = InstrumentCatalog.findById(pid)
        add(MpcPad(i, 1, p.nameEn.take(12), pid, (i + 2) % 8, p.params.baseMidiNote, mixerChannel = (i % 8) + 1))
    }

    val cNotes = listOf(48, 50, 52, 53, 55, 57, 59, 60, 62, 64, 65, 67, 69, 71, 72, 74)
    cNotes.forEachIndexed { i, midi ->
        val pid = if (i < 8) "keys_1" else "ep_1"
        add(MpcPad(i, 2, midiNoteToLabel(midi), pid, (i + 4) % 8, midiNote = midi, mixerChannel = 9 + (i % 4)))
    }

    val dPresets = listOf(
        "lead_1", "lead_2", "edm_1", "pad_1",
        "pluck_1", "gtr_1", "brass_1", "str_1",
        "bell_1", "vox_1", "chip_1", "cine_1",
        "fx_1", "fx_2", "world_1", "amb_1"
    )
    dPresets.forEachIndexed { i, pid ->
        val p = InstrumentCatalog.findById(pid)
        add(MpcPad(i, 3, p.nameEn.take(12), pid, (i + 1) % 8, p.params.baseMidiNote, mixerChannel = 13 + (i % 4)))
    }
}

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
            id = "loop_funk_groove",
            titleAr = "فانك غروف حيوي",
            titleEn = "Funk Pocket",
            genre = "Funk",
            bpm = 116,
            stepsByPreset = listOf(
                "drum_1" to listOf(0, 6, 10),
                "drum_10" to listOf(4, 12, 15),
                "drum_14" to listOf(0, 2, 4, 6, 8, 10, 12, 14),
                "bass_1" to listOf(0, 3, 6, 10, 14)
            )
        )
    )
}

object DefaultProjectFactory {
    /**
     * Neutral completely blank C Major starter project — zero forced maqams, zero preloaded tracks.
     */
    fun createStarterProject(id: String = "proj_blank_${System.currentTimeMillis()}", title: String = "مشروع جديد"): StudioProject {
        return StudioProject(
            id = id,
            title = title,
            genre = "Custom",
            bpm = 120,
            swing = 0f,
            scaleRoot = 0, // C
            scaleType = ScaleType.MAJOR,
            stepCount = 16,
            activePatternId = 1,
            deadlineAtMs = null,
            totalTrackedSeconds = 0L,
            tracks = emptyList(),
            mixerChannels = defaultMixerChannels(),
            patterns = defaultPatterns(),
            playlistClips = emptyList(),
            audioClips = emptyList(),
            tasks = emptyList(),
            timeLogs = emptyList(),
            mpcPads = defaultMpcPads()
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
