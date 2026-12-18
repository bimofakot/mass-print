package com.massbim.massprint.core.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

// Ink & Paper Studio — Official Brand Palette
val CobaltPrintBlue = Color(0xFF2563EB)
val CobaltPrintBlueDark = Color(0xFF60A5FA)
val CobaltDeep = Color(0xFF1E40AF)
val PrimaryContainerLight = Color(0xFFDBEAFE)
val OnPrimaryContainerLight = Color(0xFF1E3A8A)
val PrimaryContainerDark = Color(0xFF1E3A8A)
val OnPrimaryContainerDark = Color(0xFFDBEAFE)

val CrispTeal = Color(0xFF0D9488)
val CrispTealBright = Color(0xFF14B8A6)
val SecondaryContainerLight = Color(0xFFCCFBF1)
val OnSecondaryContainerLight = Color(0xFF134E4A)
val SecondaryContainerDark = Color(0xFF115E59)
val OnSecondaryContainerDark = Color(0xFFCCFBF1)

val WarmPaperAmber = Color(0xFFF59E0B)
val WarmPaperAmberDark = Color(0xFFFBBF24)
val TertiaryContainerLight = Color(0xFFFEF3C7)
val OnTertiaryContainerLight = Color(0xFF78350F)
val TertiaryContainerDark = Color(0xFF78350F)
val OnTertiaryContainerDark = Color(0xFFFEF3C7)

// Studio Surfaces
val LightBackground = Color(0xFFF8FAFC)
val LightSurface = Color(0xFFF8FAFC)
val LightSurfaceContainerLowest = Color(0xFFFFFFFF)
val LightSurfaceContainerLow = Color(0xFFF1F5F9)
val LightSurfaceContainer = Color(0xFFE2E8F0)
val LightSurfaceContainerHigh = Color(0xFFCBD5E1)
val LightOnSurface = Color(0xFF0F172A)
val LightOnSurfaceVariant = Color(0xFF475569)
val LightOutline = Color(0xFF94A3B8)
val LightOutlineVariant = Color(0xFFE2E8F0)

val DarkBackground = Color(0xFF0F172A)
val DarkSurface = Color(0xFF0F172A)
val DarkSurfaceContainerLowest = Color(0xFF0B1120)
val DarkSurfaceContainerLow = Color(0xFF162033)
val DarkSurfaceContainer = Color(0xFF1E293B)
val DarkSurfaceContainerHigh = Color(0xFF334155)
val DarkOnSurface = Color(0xFFF8FAFC)
val DarkOnSurfaceVariant = Color(0xFFCBD5E1)
val DarkOutline = Color(0xFF64748B)
val DarkOutlineVariant = Color(0xFF334155)

// True-Paper Contrast: always pure white paper even in Dark Mode
val TruePaperWhite = Color(0xFFFFFFFF)
val TruePaperBorder = Color(0xFFE2E8F0)
val TruePaperInk = Color(0xFF0F172A)
val TruePaperSubtleInk = Color(0xFF475569)

val SoftErrorLight = Color(0xFFDC2626)
val SoftErrorContainerLight = Color(0xFFFEE2E2)
val SoftErrorDark = Color(0xFFF87171)
val SoftErrorContainerDark = Color(0xFF7F1D1D)

val InkPaperLightColorScheme = lightColorScheme(
    primary = CobaltPrintBlue,
    onPrimary = Color.White,
    primaryContainer = PrimaryContainerLight,
    onPrimaryContainer = OnPrimaryContainerLight,
    secondary = CrispTeal,
    onSecondary = Color.White,
    secondaryContainer = SecondaryContainerLight,
    onSecondaryContainer = OnSecondaryContainerLight,
    tertiary = WarmPaperAmber,
    onTertiary = Color(0xFF1E293B),
    tertiaryContainer = TertiaryContainerLight,
    onTertiaryContainer = OnTertiaryContainerLight,
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceContainerLow,
    onSurfaceVariant = LightOnSurfaceVariant,
    surfaceContainerLowest = LightSurfaceContainerLowest,
    surfaceContainerLow = LightSurfaceContainerLow,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = SoftErrorLight,
    onError = Color.White,
    errorContainer = SoftErrorContainerLight,
    onErrorContainer = Color(0xFF7F1D1D),
)

val InkPaperDarkColorScheme = darkColorScheme(
    primary = CobaltPrintBlueDark,
    onPrimary = Color(0xFF0F172A),
    primaryContainer = PrimaryContainerDark,
    onPrimaryContainer = OnPrimaryContainerDark,
    secondary = CrispTealBright,
    onSecondary = Color(0xFF042F2E),
    secondaryContainer = SecondaryContainerDark,
    onSecondaryContainer = OnSecondaryContainerDark,
    tertiary = WarmPaperAmberDark,
    onTertiary = Color(0xFF1E293B),
    tertiaryContainer = TertiaryContainerDark,
    onTertiaryContainer = OnTertiaryContainerDark,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceContainer,
    onSurfaceVariant = DarkOnSurfaceVariant,
    surfaceContainerLowest = DarkSurfaceContainerLowest,
    surfaceContainerLow = DarkSurfaceContainerLow,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = SoftErrorDark,
    onError = Color(0xFF450A0A),
    errorContainer = SoftErrorContainerDark,
    onErrorContainer = Color(0xFFFEE2E2),
)
