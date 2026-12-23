package com.example.model

import androidx.compose.runtime.Immutable

enum class WaveformType {
    SINE,
    TRIANGLE,
    SAW,
    SQUARE,
    SUPERSAW,
    FM_BELL,
    NOISE,
    FORMANT,
    PLUCK_KS
}

enum class FilterMode {
    LOW_PASS,
    HIGH_PASS,
    BAND_PASS
}

enum class InstrumentCategory(val titleAr: String, val titleEn: String, val colorHex: Long) {
    DRUMS_808("إيقاعات و 808", "Drums & 808", 0xFFFF5E4D),
    SUB_BASS("ساب باص", "Sub Bass", 0xFFE5484D),
    BASS("باص سينث", "Synth Bass", 0xFFFF7A45),
    LEADS("ليد سولو", "Trap & Pop Leads", 0xFFFFBC36),
    EDM_LEADS("ليد إلكتروني", "EDM & Synth Leads", 0xFFF59E0B),
    PADS("باد وأجواء", "Analog Pads", 0xFF4F9EFF),
    AMBIENT("أمبينت وسديم", "Ambient Textures", 0xFF38BDF8),
    KEYS_PIANO("بيانو أكوستيك", "Acoustic Keys", 0xFF2EE08E),
    ELECTRIC_KEYS("مفاتيح كهربائية", "Electric Keys", 0xFF10B981),
    PLUCKS("بلاك ونقر", "Plucks & Arps", 0xFF26D9E6),
    GUITARS("غيتارات", "Guitars", 0xFFFB923C),
    BRASS("نحاسيات", "Brass & Horns", 0xFFF97316),
    STRINGS("وتريات", "Strings", 0xFFA775FF),
    BELLS_MALLETS("أجراس وماليت", "Bells & Mallets", 0xFFFF4DA6),
    ORIENTAL("آلات شرقية", "Oriental / Arabic", 0xFFEAB308),
    WORLD("آلات عالمية", "World Ethnic", 0xFFD97706),
    VOCAL_FORMANT("أصوات وفوكال", "Vocal Formant", 0xFF60A5FA),
    RETRO_8BIT("ريترو 8-Bit", "Retro Arcade", 0xFF9BE83C),
    CINEMATIC("سينمائي", "Cinematic", 0xFF818CF8),
    FX_RISERS("مؤثرات وصعود", "FX & Risers", 0xFF34D399)
}

@Immutable
data class SynthParams(
    val waveform: WaveformType = WaveformType.SAW,
    val secondWaveform: WaveformType = WaveformType.SINE,
    val oscMix: Float = 0.25f,
    val detuneCents: Float = 6f,
    val attackSec: Float = 0.01f,
    val decaySec: Float = 0.22f,
    val sustainLevel: Float = 0.5f,
    val releaseSec: Float = 0.18f,
    val filterCutoffHz: Float = 6500f,
    val filterResonance: Float = 0.2f,
    val filterMode: FilterMode = FilterMode.LOW_PASS,
    val pitchSweepSemitones: Float = 0f,
    val pitchSweepSec: Float = 0.05f,
    val fmRatio: Float = 2.0f,
    val fmDepth: Float = 0.0f,
    val noiseMix: Float = 0.0f,
    val drive: Float = 0.0f,
    val bitcrush: Float = 0.0f,
    val baseMidiNote: Int = 60,
    val isPercussive: Boolean = false,
    val synthModel: SynthModel = SynthModel.AUTO
)

@Immutable
data class InstrumentPreset(
    val id: String,
    val nameEn: String,
    val nameAr: String,
    val category: InstrumentCategory,
    val engineTag: String,
    val tags: List<String>,
    val params: SynthParams
)

/**
 * Built-in catalog of exactly 1,000 distinct playable synthesizer plugin presets across 20 categories
 * (50 unique presets per category). Every preset preserves backward compatibility with starter IDs
 * (`drum_1..18`, `arab_1..18`, `bass_1..18`, etc.) and drives the real-time polyphonic DSP engine.
 */
object InstrumentCatalog {
    const val TOTAL_PLUGINS = 1000

    val allPresets: List<InstrumentPreset> by lazy { buildCatalog() }

    private val byIdMap: Map<String, InstrumentPreset> by lazy {
        allPresets.associateBy { it.id }
    }

    private val byCategoryMap: Map<InstrumentCategory, List<InstrumentPreset>> by lazy {
        allPresets.groupBy { it.category }
    }

    fun findById(id: String): InstrumentPreset = byIdMap[id] ?: allPresets.first()

    fun byCategory(category: InstrumentCategory): List<InstrumentPreset> =
        byCategoryMap[category].orEmpty()

    fun search(query: String, category: InstrumentCategory? = null): List<InstrumentPreset> {
        val pool = if (category == null) allPresets else byCategory(category)
        val trimmed = query.trim().lowercase()
        if (trimmed.isEmpty()) return pool
        return pool.filter { preset ->
            preset.nameEn.lowercase().contains(trimmed) ||
                preset.nameAr.lowercase().contains(trimmed) ||
                preset.engineTag.lowercase().contains(trimmed) ||
                preset.id.lowercase().contains(trimmed) ||
                preset.tags.any { it.lowercase().contains(trimmed) }
        }
    }

    private val toneVariants = listOf(
        "Core" to "أساسي",
        "Warm" to "دافئ",
        "Bright" to "لامع",
        "Dark" to "داكن",
        "Analog" to "أنالوج",
        "Tape" to "شريطي",
        "Wide" to "عريض",
        "Punch" to "قوي",
        "Silk" to "حريري",
        "Deep" to "عميق",
        "Crisp" to "حاد",
        "Velvet" to "مخملي",
        "Raw" to "خام",
        "Airy" to "هوائي",
        "Heavy" to "ثقيل",
        "Soft" to "ناعم",
        "Drive" to "مشبع",
        "Glass" to "زجاجي",
        "Gold" to "ذهبي",
        "Night" to "ليلي",
        "Cyber" to "سايبر",
        "Retro" to "ريترو",
        "LoFi" to "لو-فاي",
        "Studio" to "استوديو",
        "Club" to "كلوب",
        "Cinema" to "سينمائي",
        "Tight" to "محكم",
        "Lush" to "غني",
        "Gritty" to "خشن",
        "Dream" to "حالم",
        "Subtle" to "لطيف",
        "Hyper" to "فائق",
        "Fat" to "دسم",
        "Hollow" to "أجوف",
        "Edge" to "محدد",
        "Shimmer" to "متلألئ"
    )

    private fun buildFamily50(
        prefix: String,
        category: InstrumentCategory,
        engineName: String,
        coreNames: List<Pair<String, String>>,
        extraTags: List<String> = emptyList(),
        paramsBuilder: (Int) -> SynthParams
    ): List<InstrumentPreset> = List(50) { i ->
        val (en, ar) = if (i < coreNames.size) {
            coreNames[i]
        } else {
            val baseIdx = (i - coreNames.size) % coreNames.size
            val varIdx = ((i - coreNames.size) / coreNames.size * 7 + i * 3) % toneVariants.size
            val (baseEn, baseAr) = coreNames[baseIdx]
            val (vEn, vAr) = toneVariants[varIdx]
            val num = i + 1
            "$baseEn $vEn $num" to "$baseAr $vAr $num"
        }
        val edition = when (i / 10) {
            0 -> "PRO"
            1 -> "MK2"
            2 -> "HD"
            3 -> "X"
            else -> "SIG"
        }
        val resolvedModel = SynthModelResolver.resolve("${prefix}_${i + 1}", category, en)
        InstrumentPreset(
            id = "${prefix}_${i + 1}",
            nameEn = en,
            nameAr = ar,
            category = category,
            engineTag = "$engineName $edition",
            tags = listOf(prefix, category.titleEn.lowercase(), engineName.lowercase(), edition.lowercase()) + extraTags,
            params = paramsBuilder(i).let { p -> sanitizeParams(p).copy(synthModel = resolvedModel) }
        )
    }

    private fun sanitizeParams(p: SynthParams): SynthParams = p.copy(
        oscMix = p.oscMix.coerceIn(0f, 1f),
        detuneCents = p.detuneCents.coerceIn(0f, 60f),
        attackSec = p.attackSec.coerceIn(0.001f, 2.0f),
        decaySec = p.decaySec.coerceIn(0.02f, 2.5f),
        sustainLevel = p.sustainLevel.coerceIn(0f, 1f),
        releaseSec = p.releaseSec.coerceIn(0.02f, 2.5f),
        filterCutoffHz = p.filterCutoffHz.coerceIn(80f, 15000f),
        filterResonance = p.filterResonance.coerceIn(0f, 0.85f),
        fmRatio = p.fmRatio.coerceIn(0.5f, 8.0f),
        fmDepth = p.fmDepth.coerceIn(0f, 3.0f),
        noiseMix = p.noiseMix.coerceIn(0f, 1f),
        drive = p.drive.coerceIn(0f, 1f),
        bitcrush = p.bitcrush.coerceIn(0f, 0.9f),
        baseMidiNote = p.baseMidiNote.coerceIn(24, 96)
    )

    private fun buildCatalog(): List<InstrumentPreset> = buildList(TOTAL_PLUGINS) {
        // 1. DRUMS & 808 (50) — preserves drum_1..drum_18
        val drumsCore = listOf(
            "Punch Kick 01" to "كيك قوي",
            "Trap Kick Deep" to "كيك تراب عميق",
            "House Kick 909" to "كيك هاوس 909",
            "Boom Bap Kick" to "كيك بوم باب",
            "808 Glide Sub" to "808 ساب ممتد",
            "808 Spinz Dist" to "808 سبينز مشبع",
            "808 Zay Tight" to "808 زاي محكم",
            "808 Soft Plug" to "808 ناعم",
            "Crisp Snare" to "سنير حاد",
            "Trap Snare Tight" to "سنير تراب",
            "Acoustic Snare" to "سنير أكوستيك",
            "Studio Clap 808" to "تصفيق 808",
            "Wide Stereo Clap" to "تصفيق عريض",
            "Closed HiHat" to "هاي هات مغلق",
            "Open HiHat" to "هاي هات مفتوح",
            "Low Floor Tom" to "توم أرضي عميق",
            "Rimshot Click" to "ريم شوت حاد",
            "Shaker Crisp" to "شيكر ناعم"
        )
        addAll(
            buildFamily50(
                "drum", InstrumentCategory.DRUMS_808, "PulseDrum", drumsCore, listOf("drum", "perc", "808", "beat")
            ) { i ->
                val archetype = i % 18
                val v = (i / 18) * 0.14f
                when (archetype) {
                    0 -> SynthParams(WaveformType.SINE, WaveformType.TRIANGLE, 0.2f + v * 0.2f, 0f, 0.001f, 0.22f + v * 0.08f, 0f, 0.08f, 360f + v * 260f, 0.25f, FilterMode.LOW_PASS, 34f + v * 12f, 0.045f, noiseMix = 0.08f, drive = 0.32f + v * 0.3f, baseMidiNote = 36, isPercussive = true)
                    1 -> SynthParams(WaveformType.SINE, WaveformType.SINE, 0.1f, 0f, 0.001f, 0.30f + v * 0.1f, 0f, 0.12f, 260f + v * 180f, 0.28f, FilterMode.LOW_PASS, 30f, 0.055f, noiseMix = 0.05f, drive = 0.45f + v * 0.25f, baseMidiNote = 34, isPercussive = true)
                    2 -> SynthParams(WaveformType.SINE, WaveformType.TRIANGLE, 0.25f, 0f, 0.001f, 0.20f + v * 0.05f, 0f, 0.09f, 520f + v * 280f, 0.2f, FilterMode.LOW_PASS, 38f, 0.032f, noiseMix = 0.12f, drive = 0.25f + v * 0.2f, baseMidiNote = 37, isPercussive = true)
                    3 -> SynthParams(WaveformType.TRIANGLE, WaveformType.SINE, 0.4f, 0f, 0.002f, 0.26f, 0f, 0.10f, 440f + v * 200f, 0.28f, FilterMode.LOW_PASS, 26f, 0.04f, noiseMix = 0.16f, drive = 0.48f, bitcrush = 0.18f + v * 0.2f, baseMidiNote = 35, isPercussive = true)
                    4 -> SynthParams(WaveformType.SINE, WaveformType.TRIANGLE, 0.18f, 0f, 0.003f, 0.85f + v * 0.3f, 0.18f, 0.25f, 340f + v * 190f, 0.15f, FilterMode.LOW_PASS, 20f, 0.04f, drive = 0.35f + v * 0.3f, baseMidiNote = 31, isPercussive = true)
                    5 -> SynthParams(WaveformType.SINE, WaveformType.SAW, 0.22f, 0f, 0.002f, 0.78f, 0.12f, 0.20f, 520f + v * 320f, 0.2f, FilterMode.LOW_PASS, 24f, 0.035f, drive = 0.60f, baseMidiNote = 33, isPercussive = true)
                    6 -> SynthParams(WaveformType.SINE, WaveformType.TRIANGLE, 0.15f, 0f, 0.001f, 0.55f + v * 0.2f, 0.08f, 0.16f, 400f + v * 140f, 0.15f, FilterMode.LOW_PASS, 28f, 0.032f, drive = 0.52f, baseMidiNote = 36, isPercussive = true)
                    7 -> SynthParams(WaveformType.SINE, WaveformType.SINE, 0f, 0f, 0.004f, 0.92f, 0.22f, 0.30f, 220f + v * 120f, 0.1f, FilterMode.LOW_PASS, 15f, 0.05f, drive = 0.18f + v * 0.2f, baseMidiNote = 29, isPercussive = true)
                    8 -> SynthParams(WaveformType.TRIANGLE, WaveformType.NOISE, 0.68f, 0f, 0.001f, 0.15f + v * 0.06f, 0f, 0.08f, 4200f + v * 1200f, 0.28f, FilterMode.BAND_PASS, 14f, 0.025f, noiseMix = 0.72f, drive = 0.25f, baseMidiNote = 50, isPercussive = true)
                    9 -> SynthParams(WaveformType.SINE, WaveformType.NOISE, 0.75f, 0f, 0.001f, 0.12f, 0f, 0.06f, 5800f + v * 1400f, 0.35f, FilterMode.HIGH_PASS, 18f, 0.018f, noiseMix = 0.78f, drive = 0.32f, baseMidiNote = 54, isPercussive = true)
                    10 -> SynthParams(WaveformType.TRIANGLE, WaveformType.NOISE, 0.55f, 0f, 0.002f, 0.21f, 0f, 0.10f, 3400f + v * 900f, 0.2f, FilterMode.BAND_PASS, 10f, 0.03f, noiseMix = 0.60f, drive = 0.18f, baseMidiNote = 48, isPercussive = true)
                    11 -> SynthParams(WaveformType.NOISE, WaveformType.NOISE, 0.5f, 0f, 0.004f, 0.19f + v * 0.06f, 0f, 0.09f, 2200f + v * 800f, 0.40f, FilterMode.BAND_PASS, 0f, 0.01f, noiseMix = 0.95f, drive = 0.30f, baseMidiNote = 62, isPercussive = true)
                    12 -> SynthParams(WaveformType.NOISE, WaveformType.SQUARE, 0.15f, 18f, 0.005f, 0.24f, 0f, 0.12f, 2800f + v * 900f, 0.3f, FilterMode.BAND_PASS, 4f, 0.02f, noiseMix = 0.90f, drive = 0.25f, baseMidiNote = 64, isPercussive = true)
                    13 -> SynthParams(WaveformType.NOISE, WaveformType.SQUARE, 0.2f, 15f, 0.001f, 0.055f + v * 0.025f, 0f, 0.03f, 8200f + v * 1500f, 0.3f, FilterMode.HIGH_PASS, 0f, 0.01f, noiseMix = 0.95f, bitcrush = 0.12f, baseMidiNote = 76, isPercussive = true)
                    14 -> SynthParams(WaveformType.NOISE, WaveformType.SQUARE, 0.25f, 22f, 0.001f, 0.32f + v * 0.1f, 0f, 0.16f, 7200f + v * 1200f, 0.26f, FilterMode.HIGH_PASS, 0f, 0.01f, noiseMix = 0.92f, baseMidiNote = 74, isPercussive = true)
                    15 -> SynthParams(WaveformType.SINE, WaveformType.TRIANGLE, 0.3f, 0f, 0.001f, 0.28f + v * 0.08f, 0f, 0.12f, 950f + v * 320f, 0.2f, FilterMode.LOW_PASS, 18f, 0.05f, noiseMix = 0.08f, baseMidiNote = 41 + (i % 5), isPercussive = true)
                    16 -> SynthParams(WaveformType.SQUARE, WaveformType.TRIANGLE, 0.45f, 0f, 0.001f, 0.05f, 0f, 0.03f, 2600f + v * 900f, 0.52f, FilterMode.BAND_PASS, 12f, 0.01f, noiseMix = 0.2f, drive = 0.4f, baseMidiNote = 68, isPercussive = true)
                    else -> SynthParams(WaveformType.NOISE, WaveformType.NOISE, 0.5f, 0f, 0.012f, 0.09f + v * 0.04f, 0f, 0.04f, 9200f + v * 1400f, 0.25f, FilterMode.HIGH_PASS, 0f, 0.01f, noiseMix = 1.0f, baseMidiNote = 80, isPercussive = true)
                }
            }
        )

        // 2. SUB BASS (50)
        addAll(
            buildFamily50(
                "sub", InstrumentCategory.SUB_BASS, "DeepCore",
                listOf(
                    "Pure Sine Sub" to "ساب ساين نقي", "Warm Tube Sub" to "ساب تيوب دافئ", "Drill Glide Sub" to "ساب دريل",
                    "Cinema Rumble" to "رامبل سينمائي", "Reese Sub Low" to "ريس ساب منخفض", "Trap Foundation" to "أساس تراب",
                    "Dub Sub Weight" to "ثقل دوب", "Octave Sub" to "ساب أوكتاف", "Analog Floor" to "أرضية أنالوج",
                    "Velvet Low End" to "لو إند مخملي", "Phonk Cowbell Sub" to "ساب فونك", "UK Bass Weight" to "باص بريطاني"
                ),
                listOf("sub", "low", "808")
            ) { i ->
                SynthParams(
                    waveform = if (i % 4 == 0) WaveformType.SINE else if (i % 4 == 1) WaveformType.TRIANGLE else WaveformType.SAW,
                    secondWaveform = WaveformType.SINE,
                    oscMix = 0.15f + (i % 6) * 0.08f,
                    detuneCents = (i % 5) * 4f,
                    attackSec = 0.004f + (i % 4) * 0.006f,
                    decaySec = 0.35f + (i % 7) * 0.09f,
                    sustainLevel = 0.65f + (i % 4) * 0.08f,
                    releaseSec = 0.16f + (i % 5) * 0.05f,
                    filterCutoffHz = 180f + (i % 8) * 65f,
                    filterResonance = 0.12f + (i % 4) * 0.08f,
                    drive = 0.08f + (i % 6) * 0.10f,
                    baseMidiNote = 32 + (i % 6)
                )
            }
        )

        // 3. SYNTH BASS (50) — preserves bass_1..18
        addAll(
            buildFamily50(
                "bass", InstrumentCategory.BASS, "SubForge",
                listOf(
                    "Analog Sub" to "ساب أنالوج", "Acid 303 Squelch" to "أسيد 303", "Reese Dark" to "ريس مظلم",
                    "Moog Fat Bass" to "موغ دسم", "FM Punch Bass" to "باص FM قوي", "Slap Synth" to "سلاب سينث",
                    "Dub Wobble" to "ووبل دوب", "Garage Organ Bass" to "باص كراج", "Growl Saw" to "جراول سو",
                    "Pluck House" to "بلاك هاوس", "Detroit Sub" to "ساب ديترويت", "Tech Rumble" to "رامبل تكنو",
                    "Fretless Warm" to "فريتلِس دافئ", "Donk Bounce" to "دونك باونس", "Octave Square" to "سكوير أوكتاف",
                    "Dirty Grinder" to "جريندر مشبع", "Velvet Low" to "باص مخملي", "Laser Bass" to "باص ليزر"
                ),
                listOf("bass", "synth")
            ) { i ->
                SynthParams(
                    waveform = when (i % 5) { 0 -> WaveformType.SINE; 1 -> WaveformType.SAW; 2 -> WaveformType.SQUARE; 3 -> WaveformType.SUPERSAW; else -> WaveformType.TRIANGLE },
                    secondWaveform = if (i % 2 == 0) WaveformType.SINE else WaveformType.SAW,
                    oscMix = 0.2f + (i % 5) * 0.08f,
                    detuneCents = if (i % 9 == 2) 24f else (i % 6) * 4.5f,
                    attackSec = 0.004f + (i % 3) * 0.008f,
                    decaySec = 0.22f + (i % 7) * 0.06f,
                    sustainLevel = 0.42f + (i % 5) * 0.1f,
                    releaseSec = 0.10f + (i % 5) * 0.05f,
                    filterCutoffHz = 320f + (i % 10) * 190f,
                    filterResonance = if (i % 18 == 1) 0.72f else 0.18f + (i % 6) * 0.08f,
                    fmRatio = 1.0f + (i % 3) * 0.5f,
                    fmDepth = if (i % 5 == 4) 1.3f else 0f,
                    drive = 0.12f + (i % 6) * 0.11f,
                    baseMidiNote = 38 + (i % 7)
                )
            }
        )

        // 4. TRAP & POP LEADS (50) — preserves lead_1..18
        addAll(
            buildFamily50(
                "lead", InstrumentCategory.LEADS, "VoltLead",
                listOf(
                    "SuperSaw Anthem" to "سوبر سو ملحمي", "Hyper Lead" to "هايبر ليد", "Retro Square" to "سكوير ريترو",
                    "Hardstyle Screamer" to "ليد هاردستايل", "Silky Sine" to "ساين حريري", "Euro Trance" to "يورو ترانس",
                    "ChipTune 8-Bit" to "تشيب تون 8-بت", "Analog Mono" to "أنالوج مونو", "Acid Lead" to "ليد أسيد",
                    "Bright Saw" to "سو لامع", "Future Bass Lead" to "ليد فيوتشر", "FM Glass Lead" to "ليد زجاجي",
                    "Festival Stack" to "مهرجان ستاك", "Dirty Pulse" to "نبض مشبع", "Warm Flute Lead" to "ليد فلوت دافئ",
                    "Synth Pop Hook" to "هوك بوب", "Glitch Cut" to "جليتش ليد", "Neon Siren" to "صفارة نيون"
                ),
                listOf("lead", "melody", "hook")
            ) { i ->
                SynthParams(
                    waveform = when (i % 4) { 0 -> WaveformType.SUPERSAW; 1 -> WaveformType.SAW; 2 -> WaveformType.SQUARE; else -> WaveformType.FM_BELL },
                    secondWaveform = WaveformType.SAW,
                    oscMix = 0.25f + (i % 5) * 0.07f,
                    detuneCents = 6f + (i % 8) * 4.5f,
                    attackSec = 0.004f + (i % 5) * 0.008f,
                    decaySec = 0.20f + (i % 6) * 0.06f,
                    sustainLevel = 0.58f + (i % 4) * 0.08f,
                    releaseSec = 0.16f + (i % 6) * 0.05f,
                    filterCutoffHz = 2400f + (i % 10) * 950f,
                    filterResonance = 0.14f + (i % 5) * 0.09f,
                    fmRatio = 1.5f + (i % 4) * 0.5f,
                    fmDepth = if (i % 4 == 3) 0.9f else 0.08f,
                    drive = if (i % 5 == 3) 0.5f else 0.12f,
                    bitcrush = if (i % 18 == 6) 0.45f else 0f,
                    baseMidiNote = 62 + (i % 8)
                )
            }
        )

        // 5. EDM & SYNTH LEADS (50)
        addAll(
            buildFamily50(
                "edm", InstrumentCategory.EDM_LEADS, "LaserLead",
                listOf(
                    "Big Room Stack" to "بيج روم ستاك", "Progressive Pluck" to "بروغريسيف", "Psytrance Zap" to "ساي ترانس",
                    "Slap House Hook" to "سلاب هاوس", "Melodic Techno" to "تكنو ميلودي", "Future Rave" to "فيوتشر ريف",
                    "Trance Gate Lead" to "ترانس جيت", "Electro Buzz" to "إلكترو باز", "Synthwave Lead" to "سينثويف",
                    "Hard Techno Screamer" to "هارد تكنو", "Dubstep Tearout" to "دبستيب", "Festival Brass Lead" to "ليد مهرجان"
                ),
                listOf("edm", "house", "trance", "techno")
            ) { i ->
                SynthParams(
                    waveform = if (i % 3 == 0) WaveformType.SUPERSAW else if (i % 3 == 1) WaveformType.SAW else WaveformType.SQUARE,
                    secondWaveform = WaveformType.FM_BELL,
                    oscMix = 0.30f + (i % 6) * 0.06f,
                    detuneCents = 14f + (i % 8) * 5f,
                    attackSec = 0.003f + (i % 4) * 0.006f,
                    decaySec = 0.18f + (i % 6) * 0.05f,
                    sustainLevel = 0.72f,
                    releaseSec = 0.22f + (i % 5) * 0.06f,
                    filterCutoffHz = 3200f + (i % 8) * 1200f,
                    filterResonance = 0.22f + (i % 5) * 0.09f,
                    fmRatio = 2.0f + (i % 3) * 0.5f,
                    fmDepth = (i % 5) * 0.22f,
                    drive = 0.18f + (i % 5) * 0.11f,
                    baseMidiNote = 60 + (i % 10)
                )
            }
        )

        // 6. ANALOG PADS (50) — preserves pad_1..18
        addAll(
            buildFamily50(
                "pad", InstrumentCategory.PADS, "AetherPad",
                listOf(
                    "Warm Analog Pad" to "باد أنالوج دافئ", "Deep Space" to "فضاء عميق", "Glass Shimmer" to "بريق زجاجي",
                    "Dark Tension" to "توتر داكن", "Cloud Nine" to "سحابة حالمة", "Lush Strings Pad" to "باد وتري ناعم",
                    "Cathedral Drone" to "درون كاتدرائية", "Tape Wash" to "غسيل شريطي", "Sunset Horizon" to "أفق الغروب",
                    "Crystal Mist" to "ضباب كريستال", "Midnight Velvet" to "مخمل الليل", "Cyber Atmosphere" to "جو سايبر",
                    "Arctic Wind" to "رياح قطبية", "Golden Halo" to "هالة ذهبية", "Ambient Drift" to "انجراف أمبينت",
                    "Lo-Fi Warmth" to "دفء لو-فاي", "Cosmic Choir" to "جوقة كونية", "Nebula Bloom" to "تفتح السديم"
                ),
                listOf("pad", "chord", "warm")
            ) { i ->
                SynthParams(
                    waveform = when (i % 3) { 0 -> WaveformType.SUPERSAW; 1 -> WaveformType.TRIANGLE; else -> WaveformType.FORMANT },
                    secondWaveform = WaveformType.SINE,
                    oscMix = 0.35f + (i % 4) * 0.09f,
                    detuneCents = 12f + (i % 6) * 5f,
                    attackSec = 0.14f + (i % 6) * 0.07f,
                    decaySec = 0.45f + (i % 5) * 0.14f,
                    sustainLevel = 0.78f,
                    releaseSec = 0.55f + (i % 6) * 0.15f,
                    filterCutoffHz = 850f + (i % 8) * 420f,
                    filterResonance = 0.12f + (i % 5) * 0.07f,
                    noiseMix = if (i % 7 == 0) 0.12f else 0.02f,
                    baseMidiNote = 55 + (i % 7)
                )
            }
        )

        // 7. AMBIENT TEXTURES (50)
        addAll(
            buildFamily50(
                "amb", InstrumentCategory.AMBIENT, "NebulaDSP",
                listOf(
                    "Horizon Drone" to "درون الأفق", "Astral Shimmer" to "بريق نجمي", "Ocean Mist" to "ضباب البحر",
                    "Ice Cavern" to "كهف جليدي", "Solar Wind" to "رياح شمسية", "Dusty Vinyl Air" to "هواء فينيل",
                    "Rainy Window" to "نافذة ممطرة", "Deep Orbit" to "مدار عميق", "Soft Aurora" to "شفق ناعم",
                    "Dream Cloud" to "سحابة حلم", "Silent Temple" to "معبد هادئ", "Magnetic Field" to "حقل مغناطيسي"
                ),
                listOf("ambient", "drone", "texture", "atmosphere")
            ) { i ->
                SynthParams(
                    waveform = if (i % 2 == 0) WaveformType.FORMANT else WaveformType.TRIANGLE,
                    secondWaveform = WaveformType.NOISE,
                    oscMix = 0.18f + (i % 5) * 0.08f,
                    detuneCents = 16f + (i % 6) * 4f,
                    attackSec = 0.35f + (i % 6) * 0.12f,
                    decaySec = 0.9f + (i % 4) * 0.25f,
                    sustainLevel = 0.85f,
                    releaseSec = 0.95f + (i % 5) * 0.2f,
                    filterCutoffHz = 600f + (i % 9) * 320f,
                    filterResonance = 0.22f + (i % 4) * 0.08f,
                    noiseMix = 0.08f + (i % 5) * 0.06f,
                    baseMidiNote = 52 + (i % 10)
                )
            }
        )

        // 8. ACOUSTIC KEYS & PIANO (50) — preserves keys_1..18
        addAll(
            buildFamily50(
                "keys", InstrumentCategory.KEYS_PIANO, "GrandCore",
                listOf(
                    "Studio Grand" to "بيانو غراند", "Rhodes Classic" to "رودز كلاسيك", "FM Electric Piano" to "بيانو كهربائي FM",
                    "Upright Warm" to "بيانو دافئ", "Wurlitzer Vintage" to "ورليتزر قديم", "Organ B3" to "أورغن B3",
                    "Church Organ" to "أورغن ضخم", "Clavinet Funk" to "كلافينت فانك", "Lo-Fi Piano" to "بيانو لو-فاي",
                    "Toy Piano" to "بيانو ألعاب", "Bright Upright" to "بيانو مشرق", "Soft Felt Keys" to "مفاتيح لباد ناعمة",
                    "DX7 Tine" to "دي إكس 7 كلاسيك", "House Piano Korg" to "بيانو هاوس", "Harpsichord" to "هاربسيكورد",
                    "Soul Organ" to "أورغن سول", "Jazz Keys" to "مفاتيح جاز", "Neo Soul EP" to "إليكتريك نيو سول"
                ),
                listOf("piano", "keys", "chords")
            ) { i ->
                SynthParams(
                    waveform = when (i % 4) { 0 -> WaveformType.TRIANGLE; 1 -> WaveformType.SINE; 2 -> WaveformType.FM_BELL; else -> WaveformType.SAW },
                    secondWaveform = WaveformType.SINE,
                    oscMix = 0.35f + (i % 4) * 0.07f,
                    detuneCents = 3f + (i % 4) * 2.5f,
                    attackSec = 0.004f + (i % 4) * 0.005f,
                    decaySec = 0.44f + (i % 6) * 0.14f,
                    sustainLevel = if (i % 6 == 5) 0.80f else 0.16f + (i % 3) * 0.06f,
                    releaseSec = 0.24f + (i % 5) * 0.08f,
                    filterCutoffHz = 1800f + (i % 8) * 750f,
                    filterResonance = 0.10f + (i % 3) * 0.04f,
                    fmRatio = if (i % 4 == 2) 3.0f else 2.0f,
                    fmDepth = 0.22f + (i % 5) * 0.18f,
                    bitcrush = if (i % 18 == 8) 0.28f else 0f,
                    baseMidiNote = 60 + (i % 5)
                )
            }
        )

        // 9. ELECTRIC KEYS (50)
        addAll(
            buildFamily50(
                "ep", InstrumentCategory.ELECTRIC_KEYS, "TineLab",
                listOf(
                    "Mk1 Suitcase" to "رودز حقيبة", "Vintage Wurli" to "ورليتزر كلاسيك", "FM Crystal EP" to "كريستال EP",
                    "Dreamy Tine" to "تاين حالم", "Lo-Fi Dust EP" to "لو-فاي EP", "Gospel Organ" to "أورغن غوسبل",
                    "Neo Soul Trem" to "نيو سول", "Bright DX EP" to "دي إكس لامع", "Analog Electric" to "أنالوج EP",
                    "Glass Keys" to "مفاتيح زجاجية", "Midnight Lounge" to "لاونج ليلي", "Warm Suitcase" to "حقيبة دافئة"
                ),
                listOf("ep", "rhodes", "organ", "electric")
            ) { i ->
                SynthParams(
                    waveform = if (i % 2 == 0) WaveformType.FM_BELL else WaveformType.SINE,
                    secondWaveform = WaveformType.TRIANGLE,
                    oscMix = 0.30f + (i % 5) * 0.08f,
                    detuneCents = 4f + (i % 5) * 2.5f,
                    attackSec = 0.004f + (i % 3) * 0.004f,
                    decaySec = 0.52f + (i % 6) * 0.15f,
                    sustainLevel = 0.22f + (i % 4) * 0.12f,
                    releaseSec = 0.30f + (i % 5) * 0.08f,
                    filterCutoffHz = 2000f + (i % 7) * 650f,
                    fmRatio = listOf(2.0f, 3.0f, 1.5f, 4.0f)[i % 4],
                    fmDepth = 0.45f + (i % 5) * 0.20f,
                    drive = (i % 4) * 0.10f,
                    baseMidiNote = 60 + (i % 6)
                )
            }
        )

        // 10. PLUCKS & ARPS (50) — preserves pluck_1..18
        addAll(
            buildFamily50(
                "pluck", InstrumentCategory.PLUCKS, "PluckLab",
                listOf(
                    "Future Pluck" to "بلاك فيوتشر", "Tropical Marim" to "تروبيكال ماريمبا", "Acoustic Harp" to "هارب أكوستيك",
                    "Kalimba Sweet" to "كاليمبا عذبة", "Glass Pluck" to "بلاك زجاجي", "Trance Gate" to "ترانس بلاك",
                    "Mute Guitar" to "غيتار مكتوم", "Nylon Pick" to "غيتار نايلون", "Crystal Drop" to "قطرة كريستال",
                    "Synth Koto" to "كوتو سينث", "Pizz Pluck" to "بلاك بيتزيكاتو", "Steel String" to "وتر فولاذي",
                    "Analog Bubble" to "فقاعة أنالوج", "Deep House Pluck" to "بلاك ديب هاوس", "Bell Pluck" to "بلاك جرس",
                    "Woody Tap" to "نقر خشبي", "Sparkle Arp" to "أربيجيو متلألئ", "Silk Guitar" to "غيتار حريري"
                ),
                listOf("pluck", "arp", "short")
            ) { i ->
                SynthParams(
                    waveform = when (i % 3) { 0 -> WaveformType.PLUCK_KS; 1 -> WaveformType.SAW; else -> WaveformType.TRIANGLE },
                    secondWaveform = WaveformType.SINE,
                    oscMix = 0.18f + (i % 4) * 0.07f,
                    detuneCents = 4f + (i % 5) * 2.5f,
                    attackSec = 0.002f,
                    decaySec = 0.12f + (i % 7) * 0.04f,
                    sustainLevel = 0.02f,
                    releaseSec = 0.10f + (i % 5) * 0.04f,
                    filterCutoffHz = 1600f + (i % 9) * 780f,
                    filterResonance = 0.18f + (i % 4) * 0.08f,
                    fmRatio = 2.0f + (i % 3),
                    fmDepth = if (i % 4 == 0) 0.45f else 0.12f,
                    baseMidiNote = 62 + (i % 8)
                )
            }
        )

        // 11. GUITARS (50)
        addAll(
            buildFamily50(
                "gtr", InstrumentCategory.GUITARS, "StringAmp",
                listOf(
                    "Nylon Acoustic" to "غيتار نايلون", "Steel Folk" to "غيتار فولاذي", "Clean Strat" to "سترات نظيف",
                    "Lo-Fi Guitar" to "غيتار لو-فاي", "Mute Funk" to "فانك مكتوم", "Warm Jazz Arch" to "غيتار جاز",
                    "Chorus Dream" to "غيتار كوروس", "Crunch Rock" to "غيتار كرانش", "Flamenco Pick" to "فلامنكو",
                    "Slide Blues" to "بلوز سلايد", "12-String Air" to "12 وتر", "Trap Spanish" to "غيتار إسباني"
                ),
                listOf("guitar", "string", "acoustic", "electric")
            ) { i ->
                SynthParams(
                    waveform = WaveformType.PLUCK_KS,
                    secondWaveform = if (i % 3 == 0) WaveformType.SAW else WaveformType.TRIANGLE,
                    oscMix = 0.12f + (i % 5) * 0.06f,
                    detuneCents = 3f + (i % 6) * 3f,
                    attackSec = 0.002f + (i % 3) * 0.003f,
                    decaySec = 0.28f + (i % 7) * 0.09f,
                    sustainLevel = 0.06f,
                    releaseSec = 0.18f + (i % 5) * 0.06f,
                    filterCutoffHz = 1800f + (i % 8) * 650f,
                    filterResonance = 0.16f + (i % 4) * 0.06f,
                    drive = if (i % 5 == 4) 0.55f else 0.08f + (i % 4) * 0.08f,
                    baseMidiNote = 52 + (i % 12)
                )
            }
        )

        // 12. BRASS & HORNS (50) — preserves brass_1..18
        addAll(
            buildFamily50(
                "brass", InstrumentCategory.BRASS, "HornSection",
                listOf(
                    "Trap Brass Hit" to "نحاس تراب قوي", "Analog Brass" to "نحاس أنالوج", "Epic Horn" to "هورن ملحمي",
                    "Synth Trumpet" to "ترومبيت سينث", "Warm Trombone" to "ترومبون دافئ", "French Horn" to "فرنش هورن",
                    "80s Polysynth" to "بوليسينث 80s", "Jazz Stab" to "ستاب جاز", "Cinema Braaam" to "برام سينمائي",
                    "Golden Section" to "قسم ذهبي", "Punchy Brass" to "نحاس ضارب", "Velvet Horn" to "هورن مخملي",
                    "Funk Brass" to "نحاس فانك", "Bright Flare" to "توهج نحاسي", "Low Tuba" to "توبا عميق",
                    "Power Stack" to "باور ستاك", "Royal Fanfare" to "فانفير ملكي", "Dark Brass" to "نحاس مظلم"
                ),
                listOf("brass", "horn", "hit")
            ) { i ->
                SynthParams(
                    waveform = if (i % 2 == 0) WaveformType.SUPERSAW else WaveformType.SAW,
                    secondWaveform = WaveformType.SQUARE,
                    oscMix = 0.28f + (i % 4) * 0.06f,
                    detuneCents = 10f + (i % 6) * 4f,
                    attackSec = 0.020f + (i % 5) * 0.015f,
                    decaySec = 0.28f + (i % 6) * 0.08f,
                    sustainLevel = 0.72f,
                    releaseSec = 0.18f + (i % 5) * 0.06f,
                    filterCutoffHz = 1100f + (i % 8) * 580f,
                    filterResonance = 0.20f + (i % 4) * 0.09f,
                    drive = 0.14f + (i % 5) * 0.10f,
                    baseMidiNote = 53 + (i % 8)
                )
            }
        )

        // 13. STRINGS (50) — preserves str_1..18
        addAll(
            buildFamily50(
                "str", InstrumentCategory.STRINGS, "OrchestLab",
                listOf(
                    "Solo Violin" to "كمان منفرد", "Cello Ensemble" to "مجموعة تشيلو", "Chamber Strings" to "وتريات الغرفة",
                    "Pizzicato Fast" to "بيتزيكاتو سريع", "Cinema Legato" to "ليغاتو سينمائي", "Tremolo Tense" to "تريمولو متوتر",
                    "Viola Warm" to "فيولا دافئة", "Double Bass" to "كونترباص", "Spiccato Pulse" to "سبيكاتو إيقاعي",
                    "Symphony Full" to "سيمفونية كاملة", "Sad Strings" to "وتريات حزينة", "Bright Arco" to "آركو لامع",
                    "Tape Mellotron" to "ميلوترون شريطي", "Dark Octaves" to "أوكتاف مظلم", "Soft Quartet" to "رباعي ناعم",
                    "Dramatic Swell" to "تصاعد درامي", "Pop Strings" to "وتريات بوب", "Airy Harmonics" to "هارمونيك هوائي"
                ),
                listOf("strings", "violin", "cello", "orchestra")
            ) { i ->
                val pizz = (i % 18 == 3 || i % 18 == 8)
                SynthParams(
                    waveform = if (i % 3 == 0) WaveformType.SUPERSAW else WaveformType.SAW,
                    secondWaveform = WaveformType.TRIANGLE,
                    oscMix = 0.34f + (i % 4) * 0.06f,
                    detuneCents = 10f + (i % 6) * 4.5f,
                    attackSec = if (pizz) 0.004f else 0.10f + (i % 5) * 0.055f,
                    decaySec = if (pizz) 0.14f else 0.48f,
                    sustainLevel = if (pizz) 0.06f else 0.78f,
                    releaseSec = 0.28f + (i % 5) * 0.09f,
                    filterCutoffHz = 1800f + (i % 7) * 650f,
                    filterResonance = 0.14f + (i % 3) * 0.05f,
                    baseMidiNote = 55 + (i % 9)
                )
            }
        )

        // 14. BELLS & MALLETS (50) — preserves bell_1..18
        addAll(
            buildFamily50(
                "bell", InstrumentCategory.BELLS_MALLETS, "ChimeFM",
                listOf(
                    "Music Box" to "صندوق موسيقى", "Glockenspiel" to "غلوكنشبيل", "Vibraphone" to "فيبرافون",
                    "Warm Marimba" to "ماريمبا دافئة", "Tubular Bell" to "جرس أنبوبي", "Crystal Bell" to "جرس كريستال",
                    "Steel Drum" to "ستيل درام", "Celesta Dream" to "سيليستا حالمة", "Xylophone" to "إكسيليفون",
                    "Church Chime" to "جرس كنيسة", "Ice Mallet" to "ماليت جليدي", "Glass Harp" to "هارب زجاجي",
                    "FM Bell 80s" to "جرس FM 80s", "Wind Chimes" to "أجراس الرياح", "Soft Bell" to "جرس ناعم",
                    "Toy Xylophone" to "إكسيليفون ألعاب", "Diamond Ting" to "رنين ألماسي", "Gong Shimmer" to "غونغ متوهج"
                ),
                listOf("bell", "mallet", "chime", "fm")
            ) { i ->
                SynthParams(
                    waveform = WaveformType.FM_BELL,
                    secondWaveform = WaveformType.SINE,
                    oscMix = 0.24f + (i % 5) * 0.06f,
                    detuneCents = 2f + (i % 5) * 2f,
                    attackSec = 0.002f,
                    decaySec = 0.30f + (i % 7) * 0.15f,
                    sustainLevel = 0.04f,
                    releaseSec = 0.32f + (i % 6) * 0.14f,
                    filterCutoffHz = 3200f + (i % 6) * 1050f,
                    fmRatio = listOf(2.0f, 3.0f, 3.5f, 4.0f, 2.75f, 1.414f, 5.0f)[i % 7],
                    fmDepth = 0.55f + (i % 5) * 0.32f,
                    baseMidiNote = 67 + (i % 8)
                )
            }
        )

        // 15. ORIENTAL / ARABIC (50) — preserves arab_1..18
        addAll(
            buildFamily50(
                "arab", InstrumentCategory.ORIENTAL, "MaqamSynth",
                listOf(
                    "Oud Warm" to "عود شرقي دافئ", "Qanun Shimmer" to "قانون متلألئ", "Ney Breath" to "ناي شجي",
                    "Darbuka Doum" to "دربكة دم", "Darbuka Tek" to "دربكة تك", "Riq Jingle" to "رق شرقي",
                    "Mizmar Lead" to "مزمار شعبي", "Baglama Saz" to "ساز تركي", "Buzuq Pluck" to "بزق لامع",
                    "Santoor Strings" to "سنطور فارسي", "Rababa Bowed" to "ربابة بدوية", "Tabla Bass" to "طبلة باص",
                    "Bendir Frame" to "بندير دافئ", "Daf Deep" to "دف عميق", "Hijaz String Pad" to "باد حجاز",
                    "Kamanja Solo" to "كمنجة شرقية", "Tar Pluck" to "تار أصيل", "Desert Drone" to "درون الصحراء"
                ),
                listOf("arabic", "oriental", "maqam", "oud", "qanun", "ney", "darbuka")
            ) { i ->
                val arch = i % 18
                val isPerc = arch in listOf(3, 4, 5, 11, 12, 13)
                SynthParams(
                    waveform = when (arch) {
                        0, 1, 7, 8, 9, 16 -> WaveformType.PLUCK_KS
                        2, 17 -> WaveformType.FORMANT
                        3, 11, 12, 13 -> WaveformType.SINE
                        4, 5 -> WaveformType.NOISE
                        6 -> WaveformType.SQUARE
                        else -> WaveformType.SAW
                    },
                    secondWaveform = if (arch == 2) WaveformType.NOISE else WaveformType.TRIANGLE,
                    oscMix = if (arch == 2) 0.16f else 0.28f + (i % 4) * 0.06f,
                    detuneCents = if (arch in listOf(1, 9, 14, 15)) 14f else 4f + (i % 4) * 2f,
                    attackSec = if (isPerc) 0.001f else if (arch == 2 || arch == 10 || arch == 14) 0.075f else 0.004f,
                    decaySec = if (isPerc) 0.16f + (i % 3) * 0.04f else 0.36f + (i % 5) * 0.1f,
                    sustainLevel = if (isPerc) 0f else if (arch in listOf(2, 6, 10, 14, 15, 17)) 0.72f else 0.12f,
                    releaseSec = if (isPerc) 0.09f else 0.26f + (i % 4) * 0.06f,
                    filterCutoffHz = if (arch == 3 || arch == 11) 660f + (i % 4) * 90f else if (arch == 4 || arch == 5) 5400f else 2600f + (i % 6) * 520f,
                    filterResonance = if (arch == 6 || arch == 2) 0.42f else 0.20f,
                    filterMode = if (arch == 4 || arch == 5) FilterMode.BAND_PASS else FilterMode.LOW_PASS,
                    pitchSweepSemitones = if (arch in listOf(3, 11, 12, 13)) 18f else 0f,
                    pitchSweepSec = 0.04f,
                    noiseMix = if (arch == 2) 0.14f else if (arch == 4 || arch == 5) 0.85f else 0.02f,
                    baseMidiNote = if (arch == 3 || arch == 11) 43 else if (arch == 4) 69 else 62 + (i % 3),
                    isPercussive = isPerc
                )
            }
        )

        // 16. WORLD ETHNIC (50)
        addAll(
            buildFamily50(
                "world", InstrumentCategory.WORLD, "TerraTone",
                listOf(
                    "Sitar Drone" to "سيتار هندي", "Koto Pluck" to "كوتو ياباني", "Shakuhachi" to "فلوت ياباني",
                    "Duduk Mournful" to "دودوك حزين", "Kalimba Earth" to "كاليمبا إفريقية", "Djembe Hit" to "جيمبي",
                    "Tabla High" to "طبلة هندية", "Steelpan Island" to "ستيل بان", "Pan Flute" to "بان فلوت",
                    "Banjo Twang" to "بانجو", "Mandolin Trem" to "ماندولين", "Erhu Solo" to "إرهو صيني"
                ),
                listOf("world", "ethnic", "folk")
            ) { i ->
                val perc = i % 12 == 5 || i % 12 == 6
                SynthParams(
                    waveform = when (i % 4) { 0 -> WaveformType.PLUCK_KS; 1 -> WaveformType.FORMANT; 2 -> WaveformType.FM_BELL; else -> WaveformType.TRIANGLE },
                    secondWaveform = WaveformType.SINE,
                    oscMix = 0.26f,
                    detuneCents = 8f + (i % 5) * 4f,
                    attackSec = if (perc) 0.002f else 0.025f + (i % 4) * 0.025f,
                    decaySec = if (perc) 0.18f else 0.38f + (i % 5) * 0.1f,
                    sustainLevel = if (perc) 0f else 0.38f,
                    releaseSec = 0.22f + (i % 4) * 0.08f,
                    filterCutoffHz = 1800f + (i % 8) * 520f,
                    filterResonance = 0.28f + (i % 4) * 0.09f,
                    pitchSweepSemitones = if (perc) 14f else 0f,
                    baseMidiNote = if (perc) 50 else 60 + (i % 8),
                    isPercussive = perc
                )
            }
        )

        // 17. VOCAL & FORMANT (50) — preserves vox_1..18
        addAll(
            buildFamily50(
                "vox", InstrumentCategory.VOCAL_FORMANT, "VoxForm",
                listOf(
                    "Aah Choir" to "جوقة آه", "Ooh Velvet" to "أوه مخملي", "Eeh Bright" to "إيه مشرق",
                    "Robot Vocoder" to "فوكودر روبوت", "Angelic Voice" to "صوت ملائكي", "Chop Vox Lead" to "فوكال تشوب",
                    "Dark Chant" to "ترنيمة داكنة", "Breath Pad" to "باد أنفاس", "TalkBox Bass" to "توك بوكس باص",
                    "Ethereal Hum" to "همهمة أثيرية", "Formant Pluck" to "بلاك فورمانت", "Synth Diva" to "ديفا سينث",
                    "Airy Whisper" to "همس هوائي", "Cyber Choir" to "جوقة سايبر", "Male Ooh" to "جوقة رجالي",
                    "Female Aah" to "جوقة نسائي", "Vocal Drone" to "درون صوتي", "Glitch Vox" to "جليتش فوكال"
                ),
                listOf("vocal", "choir", "formant", "vox")
            ) { i ->
                val shortVox = (i % 18 == 5 || i % 18 == 10)
                SynthParams(
                    waveform = WaveformType.FORMANT,
                    secondWaveform = if (i % 2 == 0) WaveformType.TRIANGLE else WaveformType.SAW,
                    oscMix = 0.30f + (i % 4) * 0.06f,
                    detuneCents = 8f + (i % 6) * 4f,
                    attackSec = if (shortVox) 0.008f else 0.10f + (i % 5) * 0.055f,
                    decaySec = 0.34f + (i % 4) * 0.08f,
                    sustainLevel = if (shortVox) 0.15f else 0.78f,
                    releaseSec = 0.40f + (i % 4) * 0.1f,
                    filterCutoffHz = 1050f + (i % 8) * 380f,
                    filterResonance = 0.48f,
                    filterMode = FilterMode.BAND_PASS,
                    noiseMix = if (i % 5 == 2) 0.22f else 0.04f,
                    bitcrush = if (i % 18 == 3) 0.38f else 0f,
                    baseMidiNote = 58 + (i % 8)
                )
            }
        )

        // 18. RETRO 8-BIT / ARCADE (50)
        addAll(
            buildFamily50(
                "chip", InstrumentCategory.RETRO_8BIT, "PixelChip",
                listOf(
                    "NES Square" to "سكوير NES", "GameBoy Pulse" to "نبض غيم بوي", "SID Arpeggio" to "آربيجيو SID",
                    "Pixel Bass" to "باص بيكسل", "Coin Pickup" to "رنين عملة", "Laser Shoot" to "ليزر ريترو",
                    "Boss Theme Lead" to "ليد بوس", "Triangle Bass" to "مثلث كلاسيك", "Noise Snare 8Bit" to "سنير 8-بت",
                    "Warp Jump" to "قفزة وارب", "Dungeon Synth" to "سينث زنزانة", "Arcade Chime" to "جرس أركيد"
                ),
                listOf("8bit", "chiptune", "retro", "arcade")
            ) { i ->
                SynthParams(
                    waveform = when (i % 3) { 0 -> WaveformType.SQUARE; 1 -> WaveformType.TRIANGLE; else -> WaveformType.SAW },
                    secondWaveform = WaveformType.SQUARE,
                    oscMix = 0.25f,
                    detuneCents = (i % 4) * 6f,
                    attackSec = 0.001f,
                    decaySec = 0.14f + (i % 5) * 0.06f,
                    sustainLevel = 0.52f,
                    releaseSec = 0.06f + (i % 4) * 0.04f,
                    filterCutoffHz = 3600f + (i % 6) * 1400f,
                    bitcrush = 0.38f + (i % 5) * 0.1f,
                    pitchSweepSemitones = if (i % 6 == 4) 24f else 0f,
                    baseMidiNote = 60 + (i % 12)
                )
            }
        )

        // 19. CINEMATIC (50)
        addAll(
            buildFamily50(
                "cine", InstrumentCategory.CINEMATIC, "ScoreMax",
                listOf(
                    "Trailer Braaam" to "برام تريلر", "Tension Pulse" to "نبض توتر", "Deep Taiko" to "تايكو عميق",
                    "Epic Choir Swell" to "جوقة ملحمية", "Frozen Piano" to "بيانو متجمد", "Dark Cello Hit" to "ضربة تشيلو",
                    "Heroic Brass" to "نحاس بطولي", "Ghost Violin" to "كمان طيفي", "Sub Boom" to "انفجار ساب",
                    "Clockwork Tick" to "تكتكة ساعة", "War Horn" to "بوق حربي", "Horizon Pad" to "باد الأفق"
                ),
                listOf("cinematic", "movie", "score", "epic")
            ) { i ->
                val isHit = i % 4 == 0 || i % 12 == 2 || i % 12 == 8
                SynthParams(
                    waveform = when (i % 4) { 0 -> WaveformType.SUPERSAW; 1 -> WaveformType.FORMANT; 2 -> WaveformType.SINE; else -> WaveformType.SAW },
                    secondWaveform = WaveformType.NOISE,
                    oscMix = 0.22f + (i % 5) * 0.08f,
                    detuneCents = 14f + (i % 6) * 5f,
                    attackSec = if (isHit) 0.008f else 0.22f + (i % 5) * 0.1f,
                    decaySec = 0.58f + (i % 5) * 0.18f,
                    sustainLevel = if (isHit) 0.12f else 0.78f,
                    releaseSec = 0.65f + (i % 4) * 0.18f,
                    filterCutoffHz = 650f + (i % 8) * 520f,
                    drive = 0.22f + (i % 5) * 0.11f,
                    pitchSweepSemitones = if (isHit) 18f else 0f,
                    baseMidiNote = 42 + (i % 10),
                    isPercussive = isHit
                )
            }
        )

        // 20. FX & RISERS (50) — preserves fx_1..18
        addAll(
            buildFamily50(
                "fx", InstrumentCategory.FX_RISERS, "FluxFX",
                listOf(
                    "White Riser" to "صعود ضوضاء", "Sub Drop Impact" to "ساب دروب قوي", "Laser Zap" to "ليزر زاب",
                    "Sweep Up" to "سويب صاعد", "Sweep Down" to "سويب هابط", "Glitch Burst" to "انفجار جليتش",
                    "Vinyl Crackle" to "خشخشة فينيل", "Thunder Boom" to "رعد عميق", "Reverse Crash" to "كراش عكسي",
                    "Radio Static" to "راديو مشوش", "Alarm Pulse" to "نبض إنذار", "Sci-Fi Ping" to "رنين خيالي",
                    "Tape Stop" to "توقف شريطي", "Metal Impact" to "ضربة معدنية", "Air Whoosh" to "نفحة هواء",
                    "Coin Spark" to "وميض لعبة", "Bass Bomb" to "قنبلة باص", "Echo Hit" to "ضربة صدى"
                ),
                listOf("fx", "riser", "impact", "transition")
            ) { i ->
                val arch = i % 18
                SynthParams(
                    waveform = if (arch in listOf(0, 6, 9, 14)) WaveformType.NOISE else if (arch % 2 == 0) WaveformType.SINE else WaveformType.SAW,
                    secondWaveform = WaveformType.NOISE,
                    oscMix = 0.35f,
                    attackSec = if (arch in listOf(0, 3, 8)) 0.35f else 0.002f,
                    decaySec = 0.42f + (i % 6) * 0.14f,
                    sustainLevel = 0.05f,
                    releaseSec = 0.25f,
                    filterCutoffHz = 1200f + (i % 8) * 1000f,
                    filterResonance = 0.38f,
                    pitchSweepSemitones = when (arch) { 1, 4, 12, 16 -> 36f; 2, 11 -> 44f; 3 -> -24f; else -> 12f },
                    pitchSweepSec = if (arch in listOf(1, 3, 4, 12)) 0.45f else 0.09f,
                    noiseMix = if (arch in listOf(0, 6, 7, 8, 9, 14)) 0.85f else 0.18f,
                    drive = if (arch in listOf(1, 5, 13, 16)) 0.62f else 0.18f,
                    bitcrush = if (arch in listOf(5, 9, 13)) 0.55f else 0f,
                    baseMidiNote = 48 + (i % 6),
                    isPercussive = true
                )
            }
        )
    }
}
