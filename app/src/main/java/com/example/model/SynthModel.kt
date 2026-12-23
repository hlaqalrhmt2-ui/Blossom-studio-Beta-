package com.example.model

/**
 * Distinct real-time physical/acoustic synthesis engines so each instrument family
 * (Piano, Organ, Brass, Strings, Choir, Oud/Guitar, Woodwinds, Bells, 808, Metallic Hats,
 * Layered Claps, Tuned Membranes, Chiptune, Cinematic FX) has its own unmistakable timbre.
 */
enum class SynthModel {
    AUTO,
    KICK_DRUM,
    SUB_808,
    SNARE_DRUM,
    HAND_CLAP,
    METALLIC_HAT,
    MEMBRANE_PERC,
    GRAND_PIANO,
    ELECTRIC_PIANO,
    ORGAN_B3,
    PLUCKED_STRING,
    BOWED_STRINGS,
    BRASS_HORN,
    WOODWIND_PIPE,
    CHOIR_FORMANT,
    MODAL_BELL,
    ANALOG_SYNTH,
    CINEMATIC_FX,
    CHIPTUNE_8BIT
}

data class GmTarget(
    val program: Int,
    val isDrum: Boolean = false,
    val drumNote: Int = 36
)

object SynthModelResolver {

    fun resolve(presetId: String, category: InstrumentCategory, nameEn: String): SynthModel {
        val n = nameEn.lowercase()
        val id = presetId.lowercase()
        return when (category) {
            InstrumentCategory.DRUMS_808 -> when {
                "808" in n && "clap" !in n -> SynthModel.SUB_808
                "kick" in n -> SynthModel.KICK_DRUM
                "snare" in n -> SynthModel.SNARE_DRUM
                "clap" in n -> SynthModel.HAND_CLAP
                "hat" in n || "shaker" in n || "cymbal" in n || "ride" in n || "crash" in n -> SynthModel.METALLIC_HAT
                "tom" in n || "rim" in n || "conga" in n -> SynthModel.MEMBRANE_PERC
                id == "drum_12" || id == "drum_13" -> SynthModel.HAND_CLAP
                id == "drum_14" || id == "drum_15" || id == "drum_18" -> SynthModel.METALLIC_HAT
                else -> SynthModel.KICK_DRUM
            }
            InstrumentCategory.SUB_BASS -> SynthModel.SUB_808
            InstrumentCategory.BASS -> SynthModel.ANALOG_SYNTH
            InstrumentCategory.LEADS, InstrumentCategory.EDM_LEADS -> SynthModel.ANALOG_SYNTH
            InstrumentCategory.PADS, InstrumentCategory.AMBIENT -> when {
                "choir" in n || "vox" in n -> SynthModel.CHOIR_FORMANT
                "string" in n -> SynthModel.BOWED_STRINGS
                else -> SynthModel.ANALOG_SYNTH
            }
            InstrumentCategory.KEYS_PIANO -> when {
                "organ" in n -> SynthModel.ORGAN_B3
                "rhodes" in n || "wurli" in n || "electric" in n || "fm" in n || "dx" in n || "neo soul" in n -> SynthModel.ELECTRIC_PIANO
                "clav" in n || "harpsi" in n -> SynthModel.PLUCKED_STRING
                else -> SynthModel.GRAND_PIANO
            }
            InstrumentCategory.ELECTRIC_KEYS -> when {
                "organ" in n -> SynthModel.ORGAN_B3
                else -> SynthModel.ELECTRIC_PIANO
            }
            InstrumentCategory.PLUCKS, InstrumentCategory.GUITARS -> when {
                "marim" in n || "kalimba" in n || "bell" in n -> SynthModel.MODAL_BELL
                else -> SynthModel.PLUCKED_STRING
            }
            InstrumentCategory.BRASS -> SynthModel.BRASS_HORN
            InstrumentCategory.STRINGS -> when {
                "pizz" in n -> SynthModel.PLUCKED_STRING
                else -> SynthModel.BOWED_STRINGS
            }
            InstrumentCategory.BELLS_MALLETS -> SynthModel.MODAL_BELL
            InstrumentCategory.ORIENTAL -> when {
                "ney" in n || "mizmar" in n -> SynthModel.WOODWIND_PIPE
                "darbuka" in n || "tabla" in n || "bendir" in n || "daf" in n -> SynthModel.MEMBRANE_PERC
                "riq" in n -> SynthModel.METALLIC_HAT
                "rababa" in n || "kamanja" in n || "pad" in n -> SynthModel.BOWED_STRINGS
                else -> SynthModel.PLUCKED_STRING
            }
            InstrumentCategory.WORLD -> when {
                "flute" in n || "shakuhachi" in n || "duduk" in n -> SynthModel.WOODWIND_PIPE
                "djembe" in n || "tabla" in n -> SynthModel.MEMBRANE_PERC
                "kalimba" in n || "steelpan" in n -> SynthModel.MODAL_BELL
                "erhu" in n -> SynthModel.BOWED_STRINGS
                else -> SynthModel.PLUCKED_STRING
            }
            InstrumentCategory.VOCAL_FORMANT -> SynthModel.CHOIR_FORMANT
            InstrumentCategory.RETRO_8BIT -> SynthModel.CHIPTUNE_8BIT
            InstrumentCategory.CINEMATIC -> when {
                "braaam" in n || "brass" in n || "horn" in n -> SynthModel.BRASS_HORN
                "choir" in n -> SynthModel.CHOIR_FORMANT
                "string" in n -> SynthModel.BOWED_STRINGS
                else -> SynthModel.CINEMATIC_FX
            }
            InstrumentCategory.FX_RISERS -> SynthModel.CINEMATIC_FX
        }
    }
}

/**
 * Maps every built-in Blossom Studio plugin preset to its closest authentic General MIDI (GM)
 * SoundFont program or Bank 128 percussion key so downloaded `.sf2` banks work seamlessly.
 */
object SoundFontProgramMapper {

    fun mapPreset(preset: InstrumentPreset): GmTarget {
        val n = preset.nameEn.lowercase()
        return when (preset.category) {
            InstrumentCategory.DRUMS_808 -> when {
                "808" in n && "clap" !in n -> GmTarget(program = 38, isDrum = false) // Synth Bass 1 for pitched 808 glides
                "kick" in n -> GmTarget(program = 0, isDrum = true, drumNote = 36)
                "snare" in n && "acoustic" in n -> GmTarget(program = 0, isDrum = true, drumNote = 38)
                "snare" in n -> GmTarget(program = 0, isDrum = true, drumNote = 40)
                "clap" in n -> GmTarget(program = 0, isDrum = true, drumNote = 39)
                "open" in n && "hat" in n -> GmTarget(program = 0, isDrum = true, drumNote = 46)
                "hat" in n -> GmTarget(program = 0, isDrum = true, drumNote = 42)
                "tom" in n -> GmTarget(program = 0, isDrum = true, drumNote = 45)
                "rim" in n -> GmTarget(program = 0, isDrum = true, drumNote = 37)
                "shaker" in n -> GmTarget(program = 0, isDrum = true, drumNote = 70)
                else -> GmTarget(program = 0, isDrum = true, drumNote = 36)
            }
            InstrumentCategory.SUB_BASS -> GmTarget(program = 38) // Synth Bass 1
            InstrumentCategory.BASS -> when {
                "slap" in n -> GmTarget(program = 36)
                "fretless" in n -> GmTarget(program = 35)
                "acid" in n || "growl" in n -> GmTarget(program = 39)
                else -> GmTarget(program = 33) // Finger Electric Bass
            }
            InstrumentCategory.LEADS -> when {
                "square" in n || "chip" in n -> GmTarget(program = 80)
                "flute" in n -> GmTarget(program = 73)
                else -> GmTarget(program = 81) // Lead Sawtooth
            }
            InstrumentCategory.EDM_LEADS -> GmTarget(program = 81)
            InstrumentCategory.PADS -> when {
                "choir" in n -> GmTarget(program = 91)
                "string" in n -> GmTarget(program = 49)
                "glass" in n || "crystal" in n -> GmTarget(program = 98)
                else -> GmTarget(program = 89) // Warm Pad
            }
            InstrumentCategory.AMBIENT -> GmTarget(program = 95) // Sweep Pad
            InstrumentCategory.KEYS_PIANO -> when {
                "church" in n -> GmTarget(program = 19)
                "organ" in n -> GmTarget(program = 16)
                "rhodes" in n || "neo soul" in n -> GmTarget(program = 4)
                "wurli" in n || "fm" in n || "dx" in n -> GmTarget(program = 5)
                "clav" in n -> GmTarget(program = 7)
                "harpsi" in n -> GmTarget(program = 6)
                "bright" in n -> GmTarget(program = 1)
                else -> GmTarget(program = 0) // Acoustic Grand Piano
            }
            InstrumentCategory.ELECTRIC_KEYS -> when {
                "organ" in n -> GmTarget(program = 18)
                "fm" in n || "dx" in n || "crystal" in n -> GmTarget(program = 5)
                else -> GmTarget(program = 4) // Electric Piano 1
            }
            InstrumentCategory.PLUCKS -> when {
                "harp" in n -> GmTarget(program = 46)
                "marim" in n -> GmTarget(program = 12)
                "kalimba" in n -> GmTarget(program = 108)
                "koto" in n -> GmTarget(program = 107)
                "pizz" in n -> GmTarget(program = 45)
                "guitar" in n || "nylon" in n -> GmTarget(program = 24)
                else -> GmTarget(program = 46)
            }
            InstrumentCategory.GUITARS -> when {
                "nylon" in n || "flamenco" in n || "spanish" in n -> GmTarget(program = 24)
                "steel" in n || "12-string" in n -> GmTarget(program = 25)
                "jazz" in n -> GmTarget(program = 26)
                "mute" in n -> GmTarget(program = 28)
                "crunch" in n || "rock" in n -> GmTarget(program = 29)
                else -> GmTarget(program = 27) // Clean Electric Guitar
            }
            InstrumentCategory.BRASS -> when {
                "trumpet" in n -> GmTarget(program = 56)
                "trombone" in n -> GmTarget(program = 57)
                "tuba" in n -> GmTarget(program = 58)
                "french" in n -> GmTarget(program = 60)
                "synth" in n || "poly" in n -> GmTarget(program = 62)
                else -> GmTarget(program = 61) // Brass Section
            }
            InstrumentCategory.STRINGS -> when {
                "violin" in n -> GmTarget(program = 40)
                "viola" in n -> GmTarget(program = 41)
                "cello" in n -> GmTarget(program = 42)
                "double bass" in n -> GmTarget(program = 43)
                "tremolo" in n -> GmTarget(program = 44)
                "pizz" in n || "spicc" in n -> GmTarget(program = 45)
                else -> GmTarget(program = 48) // String Ensemble 1
            }
            InstrumentCategory.BELLS_MALLETS -> when {
                "music box" in n -> GmTarget(program = 10)
                "glocken" in n -> GmTarget(program = 9)
                "vibra" in n -> GmTarget(program = 11)
                "marim" in n -> GmTarget(program = 12)
                "xylo" in n -> GmTarget(program = 13)
                "tubular" in n || "church" in n -> GmTarget(program = 14)
                "steel" in n -> GmTarget(program = 114)
                "celesta" in n -> GmTarget(program = 8)
                else -> GmTarget(program = 11)
            }
            InstrumentCategory.ORIENTAL -> when {
                "ney" in n -> GmTarget(program = 73)
                "mizmar" in n -> GmTarget(program = 111)
                "darbuka" in n || "tabla" in n || "bendir" in n || "daf" in n -> GmTarget(program = 0, isDrum = true, drumNote = 63)
                "riq" in n -> GmTarget(program = 0, isDrum = true, drumNote = 54)
                "kamanja" in n || "rababa" in n -> GmTarget(program = 110) // Fiddle
                "saz" in n || "buzuq" in n || "oud" in n -> GmTarget(program = 24)
                "qanun" in n || "santoor" in n -> GmTarget(program = 15) // Dulcimer
                else -> GmTarget(program = 105) // Banjo/Pluck fallback
            }
            InstrumentCategory.WORLD -> when {
                "sitar" in n -> GmTarget(program = 104)
                "koto" in n -> GmTarget(program = 107)
                "shakuhachi" in n -> GmTarget(program = 77)
                "pan" in n -> GmTarget(program = 75)
                "kalimba" in n -> GmTarget(program = 108)
                "djembe" in n -> GmTarget(program = 0, isDrum = true, drumNote = 62)
                "tabla" in n -> GmTarget(program = 0, isDrum = true, drumNote = 60)
                "steelpan" in n -> GmTarget(program = 114)
                "banjo" in n -> GmTarget(program = 105)
                "erhu" in n -> GmTarget(program = 110)
                else -> GmTarget(program = 104)
            }
            InstrumentCategory.VOCAL_FORMANT -> when {
                "ooh" in n -> GmTarget(program = 53)
                "synth" in n || "robot" in n -> GmTarget(program = 54)
                else -> GmTarget(program = 52) // Choir Aahs
            }
            InstrumentCategory.RETRO_8BIT -> GmTarget(program = 80) // Square Lead
            InstrumentCategory.CINEMATIC -> when {
                "braaam" in n || "horn" in n -> GmTarget(program = 61)
                "choir" in n -> GmTarget(program = 52)
                else -> GmTarget(program = 55) // Orchestra Hit / Dramatic
            }
            InstrumentCategory.FX_RISERS -> GmTarget(program = 122) // Seashore / Atmosphere FX
        }
    }
}
