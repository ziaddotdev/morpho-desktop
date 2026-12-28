package app.morpho.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import app.morpho.core.Prefs

// morpho's colour set, unchanged from the Android app. One primary (spruce),
// one accent (amber), warm neutrals, and a dark scheme that keeps the same two
// hues rather than inverting them.
val Spruce = Color(0xFF163B36)
val SpruceDeep = Color(0xFF0F2A26)
val SpruceSoft = Color(0xFFDDE9E6)
val SpruceLight = Color(0xFF7FD1C0)
val Amber = Color(0xFFE0A458)
val Paper = Color(0xFFFBFAF7)
val Ink = Color(0xFF17161B)
val Ink2 = Color(0xFF5A5762)
val Line = Color(0xFFE6E3DC)
val Night = Color(0xFF0E1211)
val NightSurface = Color(0xFF161B1A)
val NightInk = Color(0xFFEDEBE6)
val NightInk2 = Color(0xFFA5A29B)
val NightLine = Color(0xFF262C2A)
val Red = Color(0xFFB3261E)
val Good = Color(0xFF2E7D5B)
val GoodLight = Color(0xFF7FD1C0)
// The two card surfaces, so a card can be one step above the page and a row one
// step above the card, the way LOADERS desktop does it.
val CardPaper = Color(0xFFFFFFFF)
val CardHiPaper = Color(0xFFF4F2ED)
val CardNight = Color(0xFF161B1A)
val CardHiNight = Color(0xFF1E2423)

private val Light = lightColorScheme(
    primary = Spruce,
    onPrimary = Paper,
    primaryContainer = SpruceSoft,
    onPrimaryContainer = Spruce,
    secondary = Amber,
    onSecondary = Color(0xFF2A1D0C),
    surface = Paper,
    onSurface = Ink,
    surfaceVariant = Color(0xFFFFFFFF),
    onSurfaceVariant = Ink2,
    surfaceContainerLow = CardPaper,
    surfaceContainerHigh = CardHiPaper,
    surfaceContainerHighest = CardHiPaper,
    tertiary = Good,
    onTertiary = Paper,
    tertiaryContainer = Color(0xFFD4F4DF),
    onTertiaryContainer = Color(0xFF07331A),
    background = Paper,
    onBackground = Ink,
    outline = Line,
    outlineVariant = Line,
    error = Red,
)

private val Dark = darkColorScheme(
    primary = SpruceLight,
    onPrimary = Night,
    primaryContainer = SpruceDeep,
    onPrimaryContainer = SpruceLight,
    secondary = Amber,
    onSecondary = Color(0xFF2A1D0C),
    surface = Night,
    onSurface = NightInk,
    surfaceVariant = NightSurface,
    onSurfaceVariant = NightInk2,
    surfaceContainerLow = CardNight,
    surfaceContainerHigh = CardHiNight,
    surfaceContainerHighest = CardHiNight,
    tertiary = GoodLight,
    onTertiary = Night,
    tertiaryContainer = Color(0xFF124D2A),
    onTertiaryContainer = Color(0xFFC8FAD9),
    background = Night,
    onBackground = NightInk,
    outline = NightLine,
    outlineVariant = NightLine,
    error = Color(0xFFF2B8B5),
)

/**
 * Latin: Inter. The same static instances the Android build cuts from the
 * variable font at each weight.
 */
val InterFamily: FontFamily = FontFamily(
    Font(resource = "fonts/inter_light.ttf", weight = FontWeight.Light),
    Font(resource = "fonts/inter_regular.ttf", weight = FontWeight.Normal),
    Font(resource = "fonts/inter_medium.ttf", weight = FontWeight.Medium),
    Font(resource = "fonts/inter_semibold.ttf", weight = FontWeight.SemiBold),
    Font(resource = "fonts/inter_bold.ttf", weight = FontWeight.Bold),
)

/**
 * Arabic: IBM Plex Sans Arabic, a first-class face rather than a fallback. Any
 * Arabic text is set in it explicitly.
 */
val ArabicFamily: FontFamily = FontFamily(
    Font(resource = "fonts/plex_arabic_light.ttf", weight = FontWeight.Light),
    Font(resource = "fonts/plex_arabic_regular.ttf", weight = FontWeight.Normal),
    Font(resource = "fonts/plex_arabic_medium.ttf", weight = FontWeight.Medium),
    Font(resource = "fonts/plex_arabic_semibold.ttf", weight = FontWeight.SemiBold),
    Font(resource = "fonts/plex_arabic_bold.ttf", weight = FontWeight.Bold),
)

/** The same scale for Arabic text, opened up: Plex Arabic needs more line height. */
val ArabicBody: TextStyle = TextStyle(
    fontFamily = ArabicFamily,
    fontSize = 15.sp,
    lineHeight = 26.sp,
    fontWeight = FontWeight.Normal,
)

private val MorphoTypography = Typography(
    headlineSmall = TextStyle(
        fontFamily = InterFamily,
        fontSize = 23.sp,
        lineHeight = 29.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.4).sp,
    ),
    titleMedium = TextStyle(fontFamily = InterFamily, fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontFamily = InterFamily, fontSize = 15.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = InterFamily, fontSize = 13.5.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontFamily = InterFamily, fontSize = 12.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = InterFamily, fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
)

/** Whether the interface is Arabic right now. "system" follows the machine. */
fun isArabicNow(): Boolean = when (Prefs.language()) {
    "ar" -> true
    "en" -> false
    else -> java.util.Locale.getDefault().language == "ar"
}

fun currentLang(): Lang = if (isArabicNow()) Lang.AR else Lang.EN

/** Every style moved onto one family, so no screen keeps a stray Latin face. */
private fun Typography.inFamily(family: FontFamily): Typography = Typography(
    displayLarge = displayLarge.copy(fontFamily = family),
    displayMedium = displayMedium.copy(fontFamily = family),
    displaySmall = displaySmall.copy(fontFamily = family),
    headlineLarge = headlineLarge.copy(fontFamily = family),
    headlineMedium = headlineMedium.copy(fontFamily = family),
    headlineSmall = headlineSmall.copy(fontFamily = family),
    titleLarge = titleLarge.copy(fontFamily = family),
    titleMedium = titleMedium.copy(fontFamily = family),
    titleSmall = titleSmall.copy(fontFamily = family),
    bodyLarge = bodyLarge.copy(fontFamily = family),
    bodyMedium = bodyMedium.copy(fontFamily = family),
    bodySmall = bodySmall.copy(fontFamily = family),
    labelLarge = labelLarge.copy(fontFamily = family),
    labelMedium = labelMedium.copy(fontFamily = family),
    labelSmall = labelSmall.copy(fontFamily = family),
)

@Composable
fun MorphoTheme(
    dark: Boolean = isSystemInDarkTheme(),
    arabic: Boolean = isArabicNow(),
    content: @Composable () -> Unit,
) {
    // The direction is set here rather than hoped for: everything from the app
    // bar's chevron to the settings rows reads from it.
    CompositionLocalProvider(
        LocalLayoutDirection provides if (arabic) LayoutDirection.Rtl else LayoutDirection.Ltr,
        LocalLang provides if (arabic) Lang.AR else Lang.EN,
    ) {
        MaterialTheme(
            colorScheme = if (dark) Dark else Light,
            typography = if (arabic) MorphoTypography.inFamily(ArabicFamily) else MorphoTypography,
            content = content,
        )
    }
}
