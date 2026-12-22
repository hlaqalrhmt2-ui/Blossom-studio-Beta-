package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

enum class StudioThemeVariant(val labelAr: String, val labelEn: String) {
    OBSIDIAN_PRISM("أوبسيديان طيفي (مطابق للشعار)", "Obsidian Prism"),
    WARM_CHARCOAL("فحمي دافئ وبرتقالي", "Warm Charcoal"),
    OLED_BLACK("أسود OLED للاستوديو", "OLED Studio"),
    SLATE_STUDIO("رمادي أردوازي هادئ", "Slate Studio")
}

@Immutable
data class StudioPalette(
    val bg: Color,
    val panel: Color,
    val panelAlt: Color,
    val recessed: Color,
    val border: Color,
    val borderLight: Color,
    val stepEven: Color,
    val stepOdd: Color,
    val accent: Color,
    val accentBright: Color,
    val accentDim: Color,
    val onAccent: Color,
    val prismBrush: Brush = PrismSpectralBrush,
    val ledGreen: Color = LedGreen,
    val ledAmber: Color = LedAmber,
    val ledRed: Color = LedRed,
    val ledBlue: Color = LedBlue,
    val ledPurple: Color = LedPurple,
    val ledCyan: Color = LedCyan,
    val ledRose: Color = LedRose,
    val textPrimary: Color = TextPrimary,
    val textSecondary: Color = TextSecondary,
    val textMuted: Color = TextMuted
)

val ObsidianPrismPalette = StudioPalette(
    bg = ObsidianBg,
    panel = ObsidianPanel,
    panelAlt = ObsidianPanelAlt,
    recessed = ObsidianRecessed,
    border = ObsidianBorder,
    borderLight = ObsidianBorderLight,
    stepEven = ObsidianStepEven,
    stepOdd = ObsidianStepOdd,
    accent = PrismAccentPrimary,
    accentBright = PrismAccentBright,
    accentDim = PrismAccentDim,
    onAccent = Color(0xFF14070B),
    prismBrush = PrismSpectralBrush
)

val WarmCharcoalPalette = StudioPalette(
    bg = CharcoalBg,
    panel = CharcoalPanel,
    panelAlt = CharcoalPanelAlt,
    recessed = CharcoalRecessed,
    border = CharcoalBorder,
    borderLight = CharcoalBorderLight,
    stepEven = CharcoalStepEven,
    stepOdd = CharcoalStepOdd,
    accent = TangerinePrimary,
    accentBright = TangerineLight,
    accentDim = TangerineDim,
    onAccent = Color(0xFF1A0E03)
)

val OledStudioPalette = StudioPalette(
    bg = OledBg,
    panel = OledPanel,
    panelAlt = OledPanelAlt,
    recessed = OledRecessed,
    border = OledBorder,
    borderLight = Color(0xFF3A404E),
    stepEven = Color(0xFF191D26),
    stepOdd = Color(0xFF252132),
    accent = OledAccent,
    accentBright = Color(0xFF6EF2C7),
    accentDim = OledAccentDim,
    onAccent = Color(0xFF031F16)
)

val SlateStudioPalette = StudioPalette(
    bg = SlateBg,
    panel = SlatePanel,
    panelAlt = SlatePanelAlt,
    recessed = SlateRecessed,
    border = SlateBorder,
    borderLight = Color(0xFF5A6270),
    stepEven = Color(0xFF2D333F),
    stepOdd = Color(0xFF3B3844),
    accent = SlateAccent,
    accentBright = Color(0xFF8CD0FF),
    accentDim = SlateAccentDim,
    onAccent = Color(0xFF061B2E)
)

val LocalStudioPalette = staticCompositionLocalOf { ObsidianPrismPalette }

private val StudioShapes = Shapes(
    extraSmall = RoundedCornerShape(3.dp),
    small = RoundedCornerShape(5.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(10.dp),
    extraLarge = RoundedCornerShape(14.dp)
)

@Composable
fun BlossomStudioTheme(
    variant: StudioThemeVariant = StudioThemeVariant.OBSIDIAN_PRISM,
    content: @Composable () -> Unit
) {
    val palette = when (variant) {
        StudioThemeVariant.OBSIDIAN_PRISM -> ObsidianPrismPalette
        StudioThemeVariant.WARM_CHARCOAL -> WarmCharcoalPalette
        StudioThemeVariant.OLED_BLACK -> OledStudioPalette
        StudioThemeVariant.SLATE_STUDIO -> SlateStudioPalette
    }

    val colorScheme = darkColorScheme(
        primary = palette.accent,
        onPrimary = palette.onAccent,
        primaryContainer = palette.accentDim,
        onPrimaryContainer = palette.accentBright,
        secondary = palette.ledCyan,
        onSecondary = Color(0xFF041C21),
        secondaryContainer = Color(0xFF10323C),
        onSecondaryContainer = palette.ledCyan,
        tertiary = palette.ledPurple,
        background = palette.bg,
        onBackground = palette.textPrimary,
        surface = palette.panel,
        onSurface = palette.textPrimary,
        surfaceVariant = palette.panelAlt,
        onSurfaceVariant = palette.textSecondary,
        surfaceContainerLowest = palette.recessed,
        surfaceContainerLow = palette.bg,
        surfaceContainer = palette.panel,
        surfaceContainerHigh = palette.panelAlt,
        surfaceContainerHighest = palette.border,
        outline = palette.border,
        outlineVariant = palette.borderLight,
        error = palette.ledRed,
        onError = Color.White
    )

    CompositionLocalProvider(LocalStudioPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = StudioShapes,
            content = content
        )
    }
}
