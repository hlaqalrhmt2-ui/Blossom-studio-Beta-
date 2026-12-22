package com.example.model

import androidx.compose.runtime.Immutable

enum class WorldContinent(val titleAr: String, val titleEn: String) {
    ALL("كل القارات", "All Regions"),
    NORTH_AMERICA("أمريكا الشمالية", "North America"),
    SOUTH_AMERICA("أمريكا الجنوبية", "South America"),
    EUROPE("أوروبا", "Europe"),
    AFRICA("أفريقيا", "Africa"),
    ASIA("آسيا", "Asia"),
    MIDDLE_EAST("الشرق الأوسط", "Middle East"),
    OCEANIA("أوقيانوسيا", "Oceania")
}

enum class MainMusicGenre(val titleAr: String, val titleEn: String, val colorHex: Long) {
    HIP_HOP_RAP("راب وهيب هوب", "Rap & Hip-Hop", 0xFFFF4D6D),
    ROCK_METAL("روك وميتال", "Rock & Metal", 0xFFFF6B35),
    FUNK_SOUL("فانك وسول", "Funk & Soul", 0xFFFFC130),
    ELECTRONIC("إلكترونيك", "Electronic", 0xFF00D4FF),
    POP_RNB("بوب و R&B", "Pop & R&B", 0xFFFF5CA8),
    JAZZ_BLUES("جاز وبلوز", "Jazz & Blues", 0xFF60A5FA),
    WORLD_REGIONS("موسيقى العالم", "World Music", 0xFF34E88C),
    LATIN_AFRO("لاتين وأفرو", "Latin & Afro", 0xFFFB923C),
    CINEMATIC("سينمائي", "Cinematic", 0xFFA855F7)
}

@Immutable
data class GenreKitPreset(
    val id: String,
    val titleAr: String,
    val titleEn: String,
    val mainGenre: MainMusicGenre,
    val subGenre: String,
    val continent: WorldContinent,
    val bpm: Int,
    val swing: Float,
    val scaleRoot: Int,
    val scaleType: ScaleType,
    val stepsByPreset: List<Pair<String, List<Int>>>,
    val recommendedFxId: String? = null
)

/**
 * Hierarchical global genre & subgenre catalog spanning Rap subgenres, Rock, Funk,
 * Electronic, Pop/R&B, Jazz/Blues, Latin/Afro, Cinematic, and all world continents.
 */
object GlobalGenreCatalog {
    val kits: List<GenreKitPreset> = listOf(
        // RAP & HIP-HOP SUBGENRES
        GenreKitPreset(
            "g_trap", "تراب حديث", "Modern Trap", MainMusicGenre.HIP_HOP_RAP, "Trap",
            WorldContinent.NORTH_AMERICA, 140, 0.08f, 0, ScaleType.MINOR,
            listOf("drum_2" to listOf(0, 7, 10), "drum_5" to listOf(0, 6, 10, 14), "drum_10" to listOf(4, 12), "drum_14" to listOf(0, 2, 4, 6, 7, 8, 10, 12, 14, 15)),
            "fxmst_6"
        ),
        GenreKitPreset(
            "g_drill_uk", "دريل بريطاني", "UK Drill", MainMusicGenre.HIP_HOP_RAP, "Drill",
            WorldContinent.EUROPE, 144, 0.12f, 2, ScaleType.MINOR,
            listOf("drum_2" to listOf(0, 10, 13), "drum_9" to listOf(4, 14), "drum_14" to listOf(0, 3, 6, 8, 11, 14), "drum_6" to listOf(0, 6, 10, 15)),
            "fxbs_8"
        ),
        GenreKitPreset(
            "g_drill_ny", "دريل نيويورك", "NY Drill", MainMusicGenre.HIP_HOP_RAP, "Drill",
            WorldContinent.NORTH_AMERICA, 142, 0.10f, 5, ScaleType.PHRYGIAN,
            listOf("drum_2" to listOf(0, 6, 10), "drum_12" to listOf(4, 14), "drum_14" to listOf(0, 2, 3, 6, 8, 11, 14), "drum_5" to listOf(0, 10)),
            "fxbs_1"
        ),
        GenreKitPreset(
            "g_boombap", "بوم باب 90s", "Boom Bap", MainMusicGenre.HIP_HOP_RAP, "Boom Bap",
            WorldContinent.NORTH_AMERICA, 92, 0.22f, 0, ScaleType.MINOR,
            listOf("drum_4" to listOf(0, 3, 8, 10), "drum_11" to listOf(4, 12), "drum_14" to listOf(0, 2, 4, 6, 8, 10, 12, 14), "bass_1" to listOf(0, 6, 10)),
            "fxdr_5"
        ),
        GenreKitPreset(
            "g_west_coast", "ويست كوست G-Funk", "West Coast", MainMusicGenre.HIP_HOP_RAP, "West Coast",
            WorldContinent.NORTH_AMERICA, 96, 0.16f, 7, ScaleType.MINOR,
            listOf("drum_1" to listOf(0, 8, 10), "drum_12" to listOf(4, 12), "drum_14" to listOf(0, 2, 4, 6, 8, 10, 12, 14), "lead_1" to listOf(0, 4, 12)),
            "fxbs_2"
        ),
        GenreKitPreset(
            "g_lofi_rap", "لو-فاي راب", "Lo-Fi Hip-Hop", MainMusicGenre.HIP_HOP_RAP, "Lo-Fi Rap",
            WorldContinent.ASIA, 82, 0.18f, 0, ScaleType.MAJOR,
            listOf("drum_4" to listOf(0, 7, 10), "drum_11" to listOf(4, 12), "drum_18" to listOf(0, 2, 4, 6, 8, 10, 12, 14), "ep_1" to listOf(0, 8)),
            "fxlofi_1"
        ),
        GenreKitPreset(
            "g_phonk", "فونك", "Drift Phonk", MainMusicGenre.HIP_HOP_RAP, "Phonk",
            WorldContinent.EUROPE, 130, 0.06f, 0, ScaleType.MINOR,
            listOf("drum_2" to listOf(0, 4, 8, 12), "drum_10" to listOf(4, 12), "drum_14" to listOf(0, 2, 4, 6, 8, 10, 12, 14), "drum_17" to listOf(0, 3, 6, 8, 11, 14)),
            "fxsat_1"
        ),
        GenreKitPreset(
            "g_arab_rap", "راب عربي", "Arabic Rap", MainMusicGenre.HIP_HOP_RAP, "Regional Rap",
            WorldContinent.MIDDLE_EAST, 118, 0.10f, 0, ScaleType.HIJAZ,
            listOf("drum_2" to listOf(0, 6, 10), "arab_4" to listOf(0, 2, 8), "drum_10" to listOf(4, 12), "drum_14" to listOf(0, 2, 4, 6, 8, 10, 12, 14)),
            "fxarab_1"
        ),

        // ROCK & METAL
        GenreKitPreset(
            "g_classic_rock", "روك كلاسيك", "Classic Rock", MainMusicGenre.ROCK_METAL, "Classic Rock",
            WorldContinent.NORTH_AMERICA, 122, 0.04f, 4, ScaleType.PENTATONIC_MINOR,
            listOf("drum_1" to listOf(0, 6, 8), "drum_11" to listOf(4, 12), "drum_14" to listOf(0, 2, 4, 6, 8, 10, 12, 14), "gtr_1" to listOf(0, 2, 4, 6, 8, 10, 12, 14)),
            "fxsat_3"
        ),
        GenreKitPreset(
            "g_hard_rock", "هارد روك", "Hard Rock", MainMusicGenre.ROCK_METAL, "Hard Rock",
            WorldContinent.EUROPE, 134, 0.0f, 9, ScaleType.MINOR,
            listOf("drum_1" to listOf(0, 2, 8, 10), "drum_11" to listOf(4, 12), "drum_16" to listOf(0, 8), "gtr_2" to listOf(0, 3, 6, 8, 12)),
            "fxsat_6"
        ),
        GenreKitPreset(
            "g_indie_rock", "إندي روك", "Indie Rock", MainMusicGenre.ROCK_METAL, "Indie",
            WorldContinent.OCEANIA, 128, 0.05f, 0, ScaleType.MAJOR,
            listOf("drum_1" to listOf(0, 4, 8, 12), "drum_10" to listOf(4, 12), "drum_15" to listOf(0, 2, 4, 6, 8, 10, 12, 14), "gtr_1" to listOf(0, 3, 6, 8, 11, 14)),
            "fxrev_2"
        ),
        GenreKitPreset(
            "g_metal", "ميتال سريع", "Heavy Metal", MainMusicGenre.ROCK_METAL, "Metal",
            WorldContinent.EUROPE, 160, 0.0f, 4, ScaleType.PHRYGIAN,
            listOf("drum_3" to listOf(0, 1, 2, 3, 8, 9, 10, 11), "drum_10" to listOf(4, 12), "drum_16" to listOf(0, 4, 8, 12), "gtr_3" to listOf(0, 2, 4, 6, 8, 10, 12, 14)),
            "fxsat_5"
        ),

        // FUNK & SOUL
        GenreKitPreset(
            "g_funk", "فانك كلاسيك", "Classic Funk", MainMusicGenre.FUNK_SOUL, "Funk",
            WorldContinent.NORTH_AMERICA, 114, 0.16f, 4, ScaleType.DORIAN,
            listOf("drum_1" to listOf(0, 6, 10), "drum_10" to listOf(4, 12, 15), "drum_14" to listOf(0, 2, 4, 6, 8, 10, 12, 14), "bass_1" to listOf(0, 3, 6, 10, 14)),
            "fxdr_3"
        ),
        GenreKitPreset(
            "g_disco_funk", "ديسكو فانك", "Nu-Disco", MainMusicGenre.FUNK_SOUL, "Disco",
            WorldContinent.EUROPE, 120, 0.08f, 9, ScaleType.MINOR,
            listOf("drum_3" to listOf(0, 4, 8, 12), "drum_12" to listOf(4, 12), "drum_15" to listOf(2, 6, 10, 14), "bass_2" to listOf(0, 2, 5, 8, 10, 14)),
            "fxmst_7"
        ),
        GenreKitPreset(
            "g_neo_soul", "نيو سول", "Neo-Soul", MainMusicGenre.FUNK_SOUL, "Soul",
            WorldContinent.NORTH_AMERICA, 88, 0.24f, 5, ScaleType.MAJOR,
            listOf("drum_4" to listOf(0, 7, 10), "drum_11" to listOf(4, 12), "drum_18" to listOf(0, 3, 6, 8, 11, 14), "ep_1" to listOf(0, 6, 12)),
            "fxmod_1"
        ),

        // ELECTRONIC
        GenreKitPreset(
            "g_house", "هاوس 4×4", "House", MainMusicGenre.ELECTRONIC, "House",
            WorldContinent.NORTH_AMERICA, 124, 0.08f, 0, ScaleType.MINOR,
            listOf("drum_3" to listOf(0, 4, 8, 12), "drum_12" to listOf(4, 12), "drum_15" to listOf(2, 6, 10, 14), "bass_4" to listOf(0, 3, 6, 10, 14)),
            "fxmst_5"
        ),
        GenreKitPreset(
            "g_techno", "تكنو", "Techno", MainMusicGenre.ELECTRONIC, "Techno",
            WorldContinent.EUROPE, 134, 0.0f, 0, ScaleType.MINOR,
            listOf("drum_3" to listOf(0, 4, 8, 12), "drum_14" to listOf(2, 6, 10, 14), "drum_12" to listOf(4, 12), "sub_1" to listOf(2, 6, 10, 14)),
            "fxdr_1"
        ),
        GenreKitPreset(
            "g_synthwave", "سينث ويف 80s", "Synthwave", MainMusicGenre.ELECTRONIC, "Synthwave",
            WorldContinent.EUROPE, 108, 0.0f, 9, ScaleType.MINOR,
            listOf("drum_1" to listOf(0, 4, 8, 12), "drum_11" to listOf(4, 12), "bass_2" to listOf(0, 2, 4, 6, 8, 10, 12, 14), "pad_1" to listOf(0, 8)),
            "fxmod_7"
        ),
        GenreKitPreset(
            "g_dnb", "درام آند باس", "Drum & Bass", MainMusicGenre.ELECTRONIC, "DnB",
            WorldContinent.EUROPE, 174, 0.0f, 5, ScaleType.MINOR,
            listOf("drum_1" to listOf(0, 10), "drum_10" to listOf(4, 12), "drum_14" to listOf(0, 2, 4, 6, 8, 10, 12, 14), "sub_2" to listOf(0, 6, 10)),
            "fxdr_2"
        ),
        GenreKitPreset(
            "g_future_bass", "فيوتشر باس", "Future Bass", MainMusicGenre.ELECTRONIC, "Future Bass",
            WorldContinent.OCEANIA, 150, 0.04f, 0, ScaleType.MAJOR,
            listOf("drum_2" to listOf(0, 10), "drum_12" to listOf(8), "drum_14" to listOf(0, 4, 6, 8, 12, 14), "edm_1" to listOf(0, 3, 6, 10)),
            "fxrev_6"
        ),

        // POP & R&B
        GenreKitPreset(
            "g_pop", "بوب عالمي", "Modern Pop", MainMusicGenre.POP_RNB, "Pop",
            WorldContinent.NORTH_AMERICA, 120, 0.04f, 0, ScaleType.MAJOR,
            listOf("drum_1" to listOf(0, 4, 8, 12), "drum_12" to listOf(4, 12), "drum_14" to listOf(0, 2, 4, 6, 8, 10, 12, 14), "keys_1" to listOf(0, 6, 12)),
            "fxmst_7"
        ),
        GenreKitPreset(
            "g_kpop", "كيبوب", "K-Pop", MainMusicGenre.POP_RNB, "K-Pop",
            WorldContinent.ASIA, 126, 0.03f, 2, ScaleType.MAJOR,
            listOf("drum_2" to listOf(0, 4, 8, 12), "drum_12" to listOf(4, 12), "drum_15" to listOf(2, 6, 10, 14), "pluck_1" to listOf(0, 3, 6, 10, 12)),
            "fxmst_3"
        ),
        GenreKitPreset(
            "g_rnb", "R&B ناعم", "Smooth R&B", MainMusicGenre.POP_RNB, "R&B",
            WorldContinent.NORTH_AMERICA, 90, 0.14f, 7, ScaleType.MAJOR,
            listOf("drum_2" to listOf(0, 10), "drum_10" to listOf(4, 12), "drum_14" to listOf(0, 2, 4, 6, 8, 10, 12, 14), "ep_1" to listOf(0, 8)),
            "fxvox_1"
        ),

        // JAZZ & BLUES
        GenreKitPreset(
            "g_jazz", "جاز سوينغ", "Jazz Swing", MainMusicGenre.JAZZ_BLUES, "Jazz",
            WorldContinent.NORTH_AMERICA, 128, 0.30f, 0, ScaleType.DORIAN,
            listOf("drum_4" to listOf(0, 8), "drum_17" to listOf(4, 12), "drum_16" to listOf(0, 4, 6, 8, 12, 14), "keys_1" to listOf(0, 6, 10)),
            "fxrev_2"
        ),
        GenreKitPreset(
            "g_blues", "بلوز كلاسيك", "Chicago Blues", MainMusicGenre.JAZZ_BLUES, "Blues",
            WorldContinent.NORTH_AMERICA, 96, 0.28f, 4, ScaleType.PENTATONIC_MINOR,
            listOf("drum_1" to listOf(0, 8), "drum_11" to listOf(4, 12), "drum_14" to listOf(0, 3, 4, 7, 8, 11, 12, 15), "gtr_1" to listOf(0, 4, 8, 12)),
            "fxsat_2"
        ),

        // LATIN & AFRO
        GenreKitPreset(
            "g_reggaeton", "ريغيتون", "Reggaeton", MainMusicGenre.LATIN_AFRO, "Reggaeton",
            WorldContinent.SOUTH_AMERICA, 96, 0.06f, 0, ScaleType.MINOR,
            listOf("drum_2" to listOf(0, 4, 8, 12), "drum_10" to listOf(3, 6, 11, 14), "drum_18" to listOf(0, 2, 4, 6, 8, 10, 12, 14), "sub_1" to listOf(0, 6, 12)),
            "fxbs_3"
        ),
        GenreKitPreset(
            "g_afrobeat", "أفروبيت", "Afrobeats", MainMusicGenre.LATIN_AFRO, "Afrobeats",
            WorldContinent.AFRICA, 108, 0.14f, 0, ScaleType.MAJOR,
            listOf("drum_1" to listOf(0, 6, 10, 14), "drum_17" to listOf(3, 6, 11, 14), "drum_18" to listOf(0, 2, 4, 5, 8, 10, 12, 13), "pluck_1" to listOf(0, 3, 6, 10)),
            "fxdr_10"
        ),
        GenreKitPreset(
            "g_amapiano", "أمابيانو", "Amapiano", MainMusicGenre.LATIN_AFRO, "Amapiano",
            WorldContinent.AFRICA, 113, 0.16f, 0, ScaleType.MAJOR,
            listOf("drum_1" to listOf(0, 4, 8, 12), "drum_18" to listOf(0, 2, 3, 6, 8, 10, 11, 14), "drum_5" to listOf(2, 6, 10, 14), "ep_1" to listOf(0, 8)),
            "fxbs_4"
        ),
        GenreKitPreset(
            "g_bossa", "بوسا نوفا", "Bossa Nova", MainMusicGenre.LATIN_AFRO, "Bossa Nova",
            WorldContinent.SOUTH_AMERICA, 128, 0.04f, 0, ScaleType.MAJOR,
            listOf("drum_4" to listOf(0, 6, 8, 14), "drum_17" to listOf(0, 3, 6, 10, 13), "drum_18" to listOf(0, 2, 4, 6, 8, 10, 12, 14), "gtr_1" to listOf(0, 4, 10)),
            "fxrev_2"
        ),

        // WORLD CONTINENTS
        GenreKitPreset(
            "g_maqsoum", "مقسوم شرقي", "Maqsoum", MainMusicGenre.WORLD_REGIONS, "Middle Eastern",
            WorldContinent.MIDDLE_EAST, 112, 0.08f, 0, ScaleType.HIJAZ,
            listOf("arab_4" to listOf(0, 2, 8), "arab_5" to listOf(4, 12), "arab_6" to listOf(0, 2, 4, 6, 8, 10, 12, 14), "arab_1" to listOf(0, 6, 10)),
            "fxarab_1"
        ),
        GenreKitPreset(
            "g_jpop_city", "سيتي بوب ياباني", "City Pop", MainMusicGenre.WORLD_REGIONS, "East Asian",
            WorldContinent.ASIA, 116, 0.06f, 5, ScaleType.MAJOR,
            listOf("drum_1" to listOf(0, 4, 8, 12), "drum_12" to listOf(4, 12), "bass_1" to listOf(0, 3, 6, 10, 14), "ep_1" to listOf(0, 6, 12)),
            "fxmod_1"
        ),
        GenreKitPreset(
            "g_balkan", "بلقاني أوروبي", "Balkan Groove", MainMusicGenre.WORLD_REGIONS, "Balkan",
            WorldContinent.EUROPE, 132, 0.06f, 2, ScaleType.HARMONIC_MINOR,
            listOf("drum_4" to listOf(0, 4, 8, 12), "drum_10" to listOf(2, 6, 10, 14), "brass_1" to listOf(0, 3, 6, 10, 12)),
            "fxrev_1"
        ),
        GenreKitPreset(
            "g_island_oceania", "جزر أوقيانوسيا", "Pacific Island", MainMusicGenre.WORLD_REGIONS, "Island",
            WorldContinent.OCEANIA, 104, 0.12f, 0, ScaleType.MAJOR,
            listOf("drum_1" to listOf(0, 6, 8, 14), "drum_18" to listOf(0, 2, 4, 6, 8, 10, 12, 14), "world_1" to listOf(0, 3, 6, 10)),
            "fxrev_8"
        ),

        // CINEMATIC
        GenreKitPreset(
            "g_orchestral", "أوركسترا سينمائية", "Epic Score", MainMusicGenre.CINEMATIC, "Orchestral",
            WorldContinent.EUROPE, 96, 0.0f, 0, ScaleType.MINOR,
            listOf("drum_4" to listOf(0, 6, 12), "str_1" to listOf(0, 8), "brass_1" to listOf(0, 12), "cine_1" to listOf(0)),
            "fxrev_1"
        )
    )

    fun subGenresFor(main: MainMusicGenre?): List<String> {
        val pool = if (main == null) kits else kits.filter { it.mainGenre == main }
        return pool.map { it.subGenre }.distinct()
    }

    fun filter(
        mainGenre: MainMusicGenre? = null,
        subGenre: String? = null,
        continent: WorldContinent = WorldContinent.ALL,
        query: String = ""
    ): List<GenreKitPreset> {
        val q = query.trim().lowercase()
        return kits.filter { k ->
            (mainGenre == null || k.mainGenre == mainGenre) &&
                (subGenre == null || k.subGenre == subGenre) &&
                (continent == WorldContinent.ALL || k.continent == continent) &&
                (q.isEmpty() ||
                    k.titleAr.lowercase().contains(q) ||
                    k.titleEn.lowercase().contains(q) ||
                    k.subGenre.lowercase().contains(q) ||
                    k.mainGenre.titleAr.lowercase().contains(q) ||
                    k.mainGenre.titleEn.lowercase().contains(q) ||
                    k.continent.titleAr.lowercase().contains(q))
        }
    }
}
