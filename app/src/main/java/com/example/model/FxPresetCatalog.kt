package com.example.model

import androidx.compose.runtime.Immutable

enum class FxCategory(val titleAr: String, val titleEn: String, val colorHex: Long) {
    REVERB("صدى ومساحات", "Reverb Spaces", 0xFF4F9EFF),
    DELAY("تأخير وإيكو", "Delay & Echo", 0xFF26D9E6),
    MASTERING("ماسترينغ", "Master Chains", 0xFFFFBC36),
    VOCAL("فوكال وصوت", "Vocal Chains", 0xFFFF4DA6),
    DRUMS("إيقاعات ودرامز", "Drum Processing", 0xFFFF5E4D),
    BASS_808("باص و 808", "Bass & 808", 0xFFE5484D),
    SATURATION("تشويه وتدفئة", "Drive & Warmth", 0xFFFB923C),
    LOFI("لو-فاي وفينيل", "Lo-Fi & Tape", 0xFFD97706),
    MODULATION("كوروس وموديوليشن", "Modulation", 0xFFA775FF),
    FILTER("فلاتر وحركة", "Filters & EQ", 0xFF2EE08E),
    GLITCH("جليتش وكراش", "Glitch & Crush", 0xFF9BE83C),
    ORIENTAL("مساحات شرقية", "Oriental Hall", 0xFFEAB308)
}

@Immutable
data class FxRackPreset(
    val id: String,
    val nameEn: String,
    val nameAr: String,
    val category: FxCategory,
    val eqLow: Float,
    val eqMid: Float,
    val eqHigh: Float,
    val slots: List<FxSlot>,
    val tags: List<String>
)

/**
 * Built-in catalog of exactly 600 distinct real multi-FX DSP rack presets across 12 categories
 * (50 unique presets per category). Each preset configures the live 3-band EQ + 8 DSP insert slots
 * on any Mixer Channel (including Master).
 */
object FxPresetCatalog {
    const val TOTAL_FX_PRESETS = 600

    val allPresets: List<FxRackPreset> by lazy { buildFxCatalog() }

    private val byIdMap: Map<String, FxRackPreset> by lazy {
        allPresets.associateBy { it.id }
    }

    private val byCategoryMap: Map<FxCategory, List<FxRackPreset>> by lazy {
        allPresets.groupBy { it.category }
    }

    fun findById(id: String): FxRackPreset = byIdMap[id] ?: allPresets.first()

    fun byCategory(category: FxCategory): List<FxRackPreset> = byCategoryMap[category].orEmpty()

    fun search(query: String, category: FxCategory? = null): List<FxRackPreset> {
        val pool = if (category == null) allPresets else byCategory(category)
        val trimmed = query.trim().lowercase()
        if (trimmed.isEmpty()) return pool
        return pool.filter { p ->
            p.nameEn.lowercase().contains(trimmed) ||
                p.nameAr.lowercase().contains(trimmed) ||
                p.id.lowercase().contains(trimmed) ||
                p.tags.any { it.lowercase().contains(trimmed) }
        }
    }

    private val adjectives = listOf(
        "Clean" to "نقي", "Warm" to "دافئ", "Wide" to "عريض", "Deep" to "عميق",
        "Bright" to "لامع", "Dark" to "داكن", "Lush" to "غني", "Tight" to "محكم",
        "Punch" to "ضارب", "Soft" to "ناعم", "Heavy" to "ثقيل", "Silk" to "حريري",
        "Raw" to "خام", "Crisp" to "حاد", "Airy" to "هوائي", "Vintage" to "كلاسيك",
        "Tape" to "شريطي", "Analog" to "أنالوج", "Studio" to "استوديو", "Club" to "كلوب",
        "Arena" to "ساحة", "Dream" to "حالم", "Subtle" to "خفيف", "Extreme" to "قوي",
        "Golden" to "ذهبي", "Velvet" to "مخملي", "Glass" to "زجاجي", "Shadow" to "ظلي"
    )

    private fun makeSlots(config: Map<FxType, Triple<Float, Float, Float>>): List<FxSlot> =
        FxType.entries.mapIndexed { idx, type ->
            val triple = config[type]
            if (triple != null) {
                FxSlot(
                    id = "fx_$idx",
                    type = type,
                    enabled = true,
                    wetMix = triple.first.coerceIn(0f, 1f),
                    paramA = triple.second.coerceIn(0f, 1f),
                    paramB = triple.third.coerceIn(0f, 1f)
                )
            } else {
                FxSlot(id = "fx_$idx", type = type, enabled = false, wetMix = 0.25f, paramA = 0.5f, paramB = 0.45f)
            }
        }

    private fun buildFamily(
        prefix: String,
        cat: FxCategory,
        bases: List<Pair<String, String>>,
        builder: (Int) -> FxRackPreset
    ): List<FxRackPreset> = List(50) { i ->
        val raw = builder(i)
        val (baseEn, baseAr) = bases[i % bases.size]
        val (adjEn, adjAr) = adjectives[(i * 3 + i / bases.size) % adjectives.size]
        val num = i + 1
        raw.copy(
            id = "${prefix}_$num",
            nameEn = if (i < bases.size) "$baseEn ($adjEn)" else "$baseEn $adjEn $num",
            nameAr = if (i < bases.size) "$baseAr • $adjAr" else "$baseAr $adjAr $num",
            category = cat,
            tags = listOf(prefix, cat.titleEn.lowercase(), adjEn.lowercase(), baseEn.lowercase())
        )
    }

    private fun buildFxCatalog(): List<FxRackPreset> = buildList(TOTAL_FX_PRESETS) {
        // 1. REVERB (50)
        addAll(
            buildFamily("fxrev", FxCategory.REVERB, listOf(
                "Grand Hall" to "صالة كبرى", "Studio Room" to "غرفة استوديو", "Cathedral" to "كاتدرائية",
                "Vocal Plate" to "بليت فوكال", "Chamber Air" to "غرفة هوائية", "Shimmer Space" to "مساحة متلألئة",
                "Dark Cavern" to "كهف مظلم", "Spring Tank" to "سبرينغ كلاسيك", "Cloud Tail" to "ذيل سحابي",
                "Tight Ambience" to "أمبينس محكم"
            )) { i ->
                val wet = 0.16f + (i % 10) * 0.065f
                val decay = 0.25f + (i % 8) * 0.08f
                FxRackPreset(
                    id = "", nameEn = "", nameAr = "", category = FxCategory.REVERB,
                    eqLow = -0.15f + (i % 4) * 0.08f, eqMid = 0f, eqHigh = 0.12f - (i % 5) * 0.08f,
                    slots = makeSlots(mapOf(
                        FxType.REVERB to Triple(wet, decay, 0.5f),
                        FxType.FILTER to Triple(if (i % 3 == 0) 0.25f else 0f, 0.4f + (i % 5) * 0.1f, 0.4f),
                        FxType.CHORUS to Triple(if (i % 4 == 0) 0.22f else 0f, 0.5f, 0.5f)
                    ).filterValues { it.first > 0.01f }),
                    tags = emptyList()
                )
            }
        )

        // 2. DELAY (50)
        addAll(
            buildFamily("fxdly", FxCategory.DELAY, listOf(
                "Ping Pong" to "بينغ بونغ", "Slapback" to "سلاب باك", "Quarter Echo" to "إيكو ربع",
                "Eighth Groove" to "تأخير ثمن", "Dub Feedback" to "دوب إيكو", "Tape Echo" to "إيكو شريطي",
                "Throw Vocal" to "تأخير فوكال", "Ambient Repeat" to "تكرار أمبينت", "Dotted Stereo" to "ستيريو منقوط",
                "Filtered Trail" to "ذيل مفلتر"
            )) { i ->
                FxRackPreset(
                    id = "", nameEn = "", nameAr = "", category = FxCategory.DELAY,
                    eqLow = -0.1f, eqMid = 0.05f, eqHigh = -0.05f + (i % 4) * 0.08f,
                    slots = makeSlots(mapOf(
                        FxType.DELAY to Triple(0.18f + (i % 8) * 0.07f, 0.18f + (i % 9) * 0.08f, 0.25f + (i % 7) * 0.08f),
                        FxType.REVERB to Triple(0.14f + (i % 4) * 0.08f, 0.42f, 0.5f)
                    )),
                    tags = emptyList()
                )
            }
        )

        // 3. MASTERING (50)
        addAll(
            buildFamily("fxmst", FxCategory.MASTERING, listOf(
                "Loudness Glue" to "ضغط ماستر قوي", "Warm Analog Sum" to "جمع أنالوج دافئ", "Radio Ready" to "جاهز للراديو",
                "Streaming -14" to "بث -14 LUFS", "Punchy Club" to "ماستر كلوب", "Trap Knock" to "ضربة تراب",
                "Pop Sparkle" to "بريق بوب", "Open Acoustic" to "أكوستيك مفتوح", "Cinema Wide" to "عرض سينمائي",
                "Clean Limiter" to "محدد نقي"
            )) { i ->
                FxRackPreset(
                    id = "", nameEn = "", nameAr = "", category = FxCategory.MASTERING,
                    eqLow = 0.08f + (i % 4) * 0.07f, eqMid = -0.04f + (i % 3) * 0.05f, eqHigh = 0.10f + (i % 5) * 0.06f,
                    slots = makeSlots(mapOf(
                        FxType.EQ_3BAND to Triple(0.6f, 0.52f + (i % 4) * 0.05f, 0.5f),
                        FxType.COMPRESSOR to Triple(0.45f + (i % 5) * 0.09f, 0.42f + (i % 5) * 0.08f, 0.45f + (i % 4) * 0.1f),
                        FxType.DISTORTION to Triple(0.10f + (i % 5) * 0.05f, 0.25f + (i % 4) * 0.1f, 0.5f)
                    )),
                    tags = emptyList()
                )
            }
        )

        // 4. VOCAL CHAINS (50)
        addAll(
            buildFamily("fxvox", FxCategory.VOCAL, listOf(
                "Lead Polish" to "تلميع فوكال", "Auto Crisp" to "وضوح غنائي", "Rap Presence" to "حضور راب",
                "Ballad Silky" to "بالاد حريري", "Double Chorus" to "دبل كوروس", "Broadcast Mic" to "صوت إذاعي",
                "Adlib Echo" to "إيكو أدليب", "Airy Top" to "نسمة علوية", "Intimate Dry" to "قريب وجاف",
                "Arabic Mawwal" to "موال عربي"
            )) { i ->
                FxRackPreset(
                    id = "", nameEn = "", nameAr = "", category = FxCategory.VOCAL,
                    eqLow = -0.22f + (i % 3) * 0.06f, eqMid = 0.12f + (i % 4) * 0.06f, eqHigh = 0.20f + (i % 4) * 0.08f,
                    slots = makeSlots(mapOf(
                        FxType.COMPRESSOR to Triple(0.55f + (i % 5) * 0.08f, 0.5f, 0.55f),
                        FxType.REVERB to Triple(0.18f + (i % 6) * 0.06f, 0.48f + (i % 4) * 0.08f, 0.5f),
                        FxType.DELAY to Triple(0.12f + (i % 5) * 0.05f, 0.32f + (i % 4) * 0.1f, 0.35f),
                        FxType.CHORUS to Triple(if (i % 3 == 0) 0.22f else 0.08f, 0.4f, 0.5f)
                    )),
                    tags = emptyList()
                )
            }
        )

        // 5. DRUM PROCESSING (50)
        addAll(
            buildFamily("fxdr", FxCategory.DRUMS, listOf(
                "Kick Punch" to "قوة الكيك", "Snare Snap" to "حدة السنير", "Drum Bus Glue" to "ترابط الإيقاع",
                "NY Parallel" to "ضغط متوازي", "Boom Bap Grit" to "بوم باب خشن", "Hat Air" to "هواء هاي هات",
                "Room Smash" to "تحطيم الغرفة", "Transient Edge" to "حافة الترانزيت", "Tight Gate" to "ضبط محكم",
                "Warm Perc" to "إيقاعات دافئة"
            )) { i ->
                FxRackPreset(
                    id = "", nameEn = "", nameAr = "", category = FxCategory.DRUMS,
                    eqLow = 0.18f + (i % 5) * 0.08f, eqMid = -0.10f + (i % 4) * 0.08f, eqHigh = 0.15f + (i % 4) * 0.07f,
                    slots = makeSlots(mapOf(
                        FxType.COMPRESSOR to Triple(0.62f, 0.55f + (i % 4) * 0.09f, 0.65f),
                        FxType.DISTORTION to Triple(0.16f + (i % 6) * 0.08f, 0.35f + (i % 5) * 0.1f, 0.5f),
                        FxType.REVERB to Triple(if (i % 4 == 0) 0.18f else 0.06f, 0.28f, 0.5f)
                    )),
                    tags = emptyList()
                )
            }
        )

        // 6. BASS & 808 (50)
        addAll(
            buildFamily("fxbs", FxCategory.BASS_808, listOf(
                "808 Clipper" to "تشبيع 808", "Sub Focus" to "تركيز الساب", "Growl Bass" to "جراول باص",
                "Phone Audible" to "وضوح على الهاتف", "Tube Thick" to "تيوب سميك", "Warm Fuzz" to "فاز دافئ",
                "Clean Low" to "لو نقي", "Drill Slide" to "باص دريل", "Sidechain Feel" to "ضغط سايدتشين",
                "Mono Punch" to "مونو ضارب"
            )) { i ->
                FxRackPreset(
                    id = "", nameEn = "", nameAr = "", category = FxCategory.BASS_808,
                    eqLow = 0.32f + (i % 4) * 0.12f, eqMid = 0.06f + (i % 4) * 0.07f, eqHigh = -0.22f + (i % 5) * 0.08f,
                    slots = makeSlots(mapOf(
                        FxType.DISTORTION to Triple(0.28f + (i % 7) * 0.09f, 0.45f + (i % 5) * 0.1f, 0.5f),
                        FxType.COMPRESSOR to Triple(0.58f, 0.45f, 0.60f),
                        FxType.FILTER to Triple(0.22f, 0.38f + (i % 5) * 0.1f, 0.3f)
                    )),
                    tags = emptyList()
                )
            }
        )

        // 7. SATURATION & WARMTH (50)
        addAll(
            buildFamily("fxsat", FxCategory.SATURATION, listOf(
                "Tape Warmth" to "دفء الشريط", "Tube Preamp" to "بري أمب تيوب", "Console Drive" to "درايف كونسول",
                "Analog Exciter" to "مثير أنالوج", "Soft Overdrive" to "أوفردرايف ناعم", "Hard Fuzz" to "فاز حاد",
                "Transformer" to "ترانسفورمر", "Harmonic Glow" to "توهج هارمونيك", "Crunchy Edge" to "حافة كرانش",
                "Heat Color" to "تلوين حراري"
            )) { i ->
                FxRackPreset(
                    id = "", nameEn = "", nameAr = "", category = FxCategory.SATURATION,
                    eqLow = 0.12f, eqMid = 0.08f, eqHigh = -0.08f + (i % 5) * 0.06f,
                    slots = makeSlots(mapOf(
                        FxType.DISTORTION to Triple(0.25f + (i % 8) * 0.09f, 0.28f + (i % 9) * 0.08f, 0.5f),
                        FxType.EQ_3BAND to Triple(0.55f, 0.58f, 0.5f)
                    )),
                    tags = emptyList()
                )
            }
        )

        // 8. LO-FI & TAPE (50)
        addAll(
            buildFamily("fxlofi", FxCategory.LOFI, listOf(
                "Cassette Dust" to "كاسيت قديم", "Vinyl Warm" to "فينيل دافئ", "Radio 1950" to "راديو قديم",
                "Telephone" to "صوت هاتف", "Wobbly Tape" to "شريط مهتز", "Bedroom Dust" to "غرفة لو-فاي",
                "Underwater" to "تحت الماء", "VHS Blur" to "شريط VHS", "Sample 12-Bit" to "سامبل 12-بت",
                "Night Rain" to "مطر ليلي"
            )) { i ->
                FxRackPreset(
                    id = "", nameEn = "", nameAr = "", category = FxCategory.LOFI,
                    eqLow = -0.18f + (i % 4) * 0.08f, eqMid = 0.18f, eqHigh = -0.35f - (i % 4) * 0.08f,
                    slots = makeSlots(mapOf(
                        FxType.BITCRUSHER to Triple(0.32f + (i % 6) * 0.09f, 0.35f + (i % 5) * 0.11f, 0.5f),
                        FxType.FILTER to Triple(0.55f + (i % 4) * 0.09f, 0.22f + (i % 5) * 0.09f, 0.4f),
                        FxType.CHORUS to Triple(0.28f + (i % 4) * 0.08f, 0.5f, 0.5f),
                        FxType.REVERB to Triple(0.20f, 0.42f, 0.5f)
                    )),
                    tags = emptyList()
                )
            }
        )

        // 9. MODULATION / CHORUS (50)
        addAll(
            buildFamily("fxmod", FxCategory.MODULATION, listOf(
                "Stereo Chorus" to "كوروس ستيريو", "Wide Ensemble" to "إنسيمبل عريض", "Dream Detune" to "ديتون حالم",
                "Micro Width" to "عرض دقيق", "Liquid Wash" to "غسيل سائل", "Shimmer Choir" to "جوقة لامعة",
                "80s Roland" to "كوروس 80s", "Dimension Space" to "مساحة أبعاد", "Soft Spread" to "توزيع ناعم",
                "Air Doubler" to "مضاعف هواء"
            )) { i ->
                FxRackPreset(
                    id = "", nameEn = "", nameAr = "", category = FxCategory.MODULATION,
                    eqLow = -0.05f, eqMid = 0f, eqHigh = 0.14f,
                    slots = makeSlots(mapOf(
                        FxType.CHORUS to Triple(0.35f + (i % 7) * 0.09f, 0.45f, 0.5f),
                        FxType.DELAY to Triple(0.14f + (i % 4) * 0.05f, 0.22f, 0.28f),
                        FxType.REVERB to Triple(0.22f, 0.52f, 0.5f)
                    )),
                    tags = emptyList()
                )
            }
        )

        // 10. FILTERS & EQ (50)
        addAll(
            buildFamily("fxflt", FxCategory.FILTER, listOf(
                "Warm Lowpass" to "لو-باس دافئ", "Muffled Intro" to "انترو مكتوم", "Bright Lift" to "رفع الإشراق",
                "Mid Scoop" to "تفريغ الوسط", "Vocal Pocket" to "جيب الفوكال", "Sub Cut Clean" to "قص الساب",
                "Bass Boost EQ" to "تعزيز الباص", "Silky Tilt" to "إمالة حريرية", "Club Filter" to "فلتر كلوب",
                "Sweep Cut" to "قص تدريجي"
            )) { i ->
                FxRackPreset(
                    id = "", nameEn = "", nameAr = "", category = FxCategory.FILTER,
                    eqLow = -0.3f + (i % 7) * 0.12f, eqMid = -0.25f + (i % 6) * 0.10f, eqHigh = -0.2f + (i % 7) * 0.10f,
                    slots = makeSlots(mapOf(
                        FxType.FILTER to Triple(0.45f + (i % 6) * 0.09f, 0.18f + (i % 8) * 0.1f, 0.4f),
                        FxType.EQ_3BAND to Triple(0.7f, 0.42f + (i % 5) * 0.08f, 0.5f)
                    )),
                    tags = emptyList()
                )
            }
        )

        // 11. GLITCH & CRUSH (50)
        addAll(
            buildFamily("fxglt", FxCategory.GLITCH, listOf(
                "8-Bit Crush" to "كراش 8-بت", "Arcade Grit" to "خامة أركيد", "Cyber Break" to "سايبر بريك",
                "Digital Tear" to "تمزيق رقمي", "Bit Decay" to "تلاشي البت", "Lo-Sample" to "سامبل منخفض",
                "Robot Box" to "صندوق روبوت", "Static Edge" to "حافة تشويش", "Pixel Drive" to "درايف بيكسل",
                "Glitch Echo" to "إيكو جليتش"
            )) { i ->
                FxRackPreset(
                    id = "", nameEn = "", nameAr = "", category = FxCategory.GLITCH,
                    eqLow = -0.1f, eqMid = 0.16f, eqHigh = 0.12f,
                    slots = makeSlots(mapOf(
                        FxType.BITCRUSHER to Triple(0.45f + (i % 6) * 0.09f, 0.42f + (i % 6) * 0.09f, 0.5f),
                        FxType.DISTORTION to Triple(0.32f + (i % 5) * 0.1f, 0.5f, 0.5f),
                        FxType.DELAY to Triple(0.24f, 0.2f + (i % 6) * 0.08f, 0.55f)
                    )),
                    tags = emptyList()
                )
            }
        )

        // 12. ORIENTAL HALL (50)
        addAll(
            buildFamily("fxarab", FxCategory.ORIENTAL, listOf(
                "Cairo Studio" to "استوديو القاهرة", "Damascus Hall" to "صالة دمشق", "Beirut Stage" to "مسرح بيروت",
                "Oud Warmth" to "دفء العود", "Qanun Shimmer" to "بريق القانون", "Ney Desert Echo" to "صدى الناي الصحراوي",
                "Darbuka Room" to "غرفة الدربكة", "Tarab Plate" to "بليت طرب", "Maqam Deep" to "عمق المقام",
                "Gulf Majlis" to "مجلس خليجي"
            )) { i ->
                FxRackPreset(
                    id = "", nameEn = "", nameAr = "", category = FxCategory.ORIENTAL,
                    eqLow = 0.10f + (i % 3) * 0.08f, eqMid = 0.16f + (i % 4) * 0.05f, eqHigh = 0.10f,
                    slots = makeSlots(mapOf(
                        FxType.REVERB to Triple(0.28f + (i % 7) * 0.06f, 0.48f + (i % 5) * 0.08f, 0.5f),
                        FxType.DELAY to Triple(0.18f + (i % 5) * 0.05f, 0.36f + (i % 4) * 0.08f, 0.38f),
                        FxType.COMPRESSOR to Triple(0.38f, 0.48f, 0.42f)
                    )),
                    tags = emptyList()
                )
            }
        )
    }
}
