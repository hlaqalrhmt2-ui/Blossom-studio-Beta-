package com.example.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// Blossom Studio — Obsidian Prism Hardware DAW Palette (Matches the new spectral B emblem)
val ObsidianBg = Color(0xFF0A0E16)
val ObsidianPanel = Color(0xFF111622)
val ObsidianPanelAlt = Color(0xFF181F2E)
val ObsidianRecessed = Color(0xFF06090F)
val ObsidianBorder = Color(0xFF232C3F)
val ObsidianBorderLight = Color(0xFF334059)
val ObsidianStepEven = Color(0xFF1C2333)
val ObsidianStepOdd = Color(0xFF262238)

val PrismCoral = Color(0xFFFF5E4D)
val PrismAmber = Color(0xFFFFB238)
val PrismCyan = Color(0xFF26D9F5)
val PrismBlue = Color(0xFF4F8CFF)
val PrismViolet = Color(0xFF9B5CFF)
val PrismMagenta = Color(0xFFFF3DA8)
val PrismEmerald = Color(0xFF28E08C)

val PrismAccentPrimary = Color(0xFFFF6A3D)
val PrismAccentBright = Color(0xFFFF9A5A)
val PrismAccentDim = Color(0xFF3A1D29)

val PrismSpectralBrush: Brush = Brush.horizontalGradient(
    colors = listOf(
        PrismMagenta,
        PrismCoral,
        PrismAmber,
        PrismEmerald,
        PrismCyan,
        PrismBlue,
        PrismViolet
    )
)

// Warm Charcoal & Tangerine Hardware DAW Palette (Alternative Theme)
val CharcoalBg = Color(0xFF1B1D21)
val CharcoalPanel = Color(0xFF24272D)
val CharcoalPanelAlt = Color(0xFF2B2F37)
val CharcoalRecessed = Color(0xFF14161A)
val CharcoalBorder = Color(0xFF363B45)
val CharcoalBorderLight = Color(0xFF474E5B)
val CharcoalStepEven = Color(0xFF32363F)
val CharcoalStepOdd = Color(0xFF3E3B39)

val TangerinePrimary = Color(0xFFF08A24)
val TangerineLight = Color(0xFFFFAB4C)
val TangerineDim = Color(0xFF5A3716)

// OLED Black Studio Palette
val OledBg = Color(0xFF07080B)
val OledPanel = Color(0xFF101319)
val OledPanelAlt = Color(0xFF171B24)
val OledRecessed = Color(0xFF030406)
val OledBorder = Color(0xFF252A36)
val OledAccent = Color(0xFF2ED8A3)
val OledAccentDim = Color(0xFF103F31)

// Slate Studio Palette (Ableton-inspired calm slate)
val SlateBg = Color(0xFF1E2229)
val SlatePanel = Color(0xFF272C35)
val SlatePanelAlt = Color(0xFF303642)
val SlateRecessed = Color(0xFF15181E)
val SlateBorder = Color(0xFF3F4654)
val SlateAccent = Color(0xFF55B6FF)
val SlateAccentDim = Color(0xFF183A56)

// Studio LED & Signal Colors
val LedGreen = Color(0xFF2EE08E)
val LedAmber = Color(0xFFFFBC36)
val LedRed = Color(0xFFFF4D5E)
val LedBlue = Color(0xFF4F9EFF)
val LedPurple = Color(0xFFA775FF)
val LedCyan = Color(0xFF26D9E6)
val LedRose = Color(0xFFFF4DA6)
val LedLime = Color(0xFF9BE83C)

// High-Contrast Typography Colors
val TextPrimary = Color(0xFFF0F3F8)
val TextSecondary = Color(0xFFA0A9BA)
val TextMuted = Color(0xFF6B7487)

val TrackColors = listOf(
    Color(0xFFFF5E4D), // Coral
    Color(0xFF26D9F5), // Cyan
    Color(0xFF2EE08E), // Emerald
    Color(0xFFFFBC36), // Amber
    Color(0xFFA775FF), // Violet
    Color(0xFFFF3DA8), // Magenta
    Color(0xFF4F9EFF), // Electric Blue
    Color(0xFFFF8533), // Tangerine
    Color(0xFF9BE83C), // Lime
    Color(0xFF38E4C8), // Mint
    Color(0xFFEC6B9E), // Rose
    Color(0xFF7B8BFF)  // Indigo
)
