package com.kua.miguel.mobdeve.s11.argamosakuamp.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.kua.miguel.mobdeve.s11.argamosakuamp.R
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.Settings
import com.kua.miguel.mobdeve.s11.argamosakuamp.data.ThemeChoice

@Immutable
data class Palette(
    val dark: Boolean,
    val bg: Color, val ink: Color, val muted: Color, val line: Color,
    val primary: Color, val onPrimary: Color, val link: Color,
    val soft: Color, val onSoft: Color, val pressed: Color,
    val tile: Color, val tileInk: Color, val stepper: Color,
    val field: Color, val fieldLine: Color, val chipLine: Color, val off: Color,
    val red: Color, val redSoft: Color, val warnSoft: Color, val onWarnSoft: Color,
    val header: Color, val onHeader: Color, val barOff: Color,
    val snack: Color, val onSnack: Color, val snackAction: Color,
    val sheet: Color,
)

val LightPalette = Palette(
    dark = false,
    bg = Color(0xFFFFFEED), ink = Color(0xFF1B1F17), muted = Color(0xFF565C4B), line = Color(0xFFDDDDC2),
    primary = Color(0xFF1F5E38), onPrimary = Color(0xFFFFFEED), link = Color(0xFF1F5E38),
    soft = Color(0xFFE6ECCF), onSoft = Color(0xFF174A2B), pressed = Color(0xFFF6F6DF),
    tile = Color(0xFFEFEFD6), tileInk = Color(0xFF4A5241), stepper = Color(0xFFF0F0D8),
    field = Color(0xFFFFFFFA), fieldLine = Color(0xFF8A8F7C), chipLine = Color(0xFFC9CBAE), off = Color(0xFF8A8F7C),
    red = Color(0xFFA3211A), redSoft = Color(0xFFFBE6DD), warnSoft = Color(0xFFFBE9BE), onWarnSoft = Color(0xFF5E3F00),
    header = Color(0xFF1F5E38), onHeader = Color(0xFFFFFEED), barOff = Color(0xFF4F8463),
    snack = Color(0xFF1B1F17), onSnack = Color(0xFFFFFEED), snackAction = Color(0xFFC9E6A5),
    sheet = Color(0xFFFFFEED),
)

val DarkPalette = Palette(
    dark = true,
    bg = Color(0xFF14170F), ink = Color(0xFFF4F3DE), muted = Color(0xFFB6BBA4), line = Color(0xFF343A2A),
    primary = Color(0xFF9FD6A6), onPrimary = Color(0xFF0E2B18), link = Color(0xFFA9DBAE),
    soft = Color(0xFF2B3522), onSoft = Color(0xFFD3EBB9), pressed = Color(0xFF20251A),
    tile = Color(0xFF262C1F), tileInk = Color(0xFFC7CCB5), stepper = Color(0xFF262C1F),
    field = Color(0xFF1B1F16), fieldLine = Color(0xFF8C937B), chipLine = Color(0xFF555D47), off = Color(0xFF767D67),
    red = Color(0xFFFFB3A5), redSoft = Color(0xFF45201A), warnSoft = Color(0xFF453612), onWarnSoft = Color(0xFFFBE0A0),
    header = Color(0xFF1C4A2E), onHeader = Color(0xFFFFFEED), barOff = Color(0xFF4F7D60),
    snack = Color(0xFFF4F3DE), onSnack = Color(0xFF1B1F17), snackAction = Color(0xFF1F5E38),
    sheet = Color(0xFF1B1F16),
)

val LocalPalette = staticCompositionLocalOf { LightPalette }
val LocalSettings = staticCompositionLocalOf { Settings() }

val Hanken = FontFamily(
    Font(R.font.hanken_regular, FontWeight.Normal), Font(R.font.hanken_medium, FontWeight.Medium),
    Font(R.font.hanken_semibold, FontWeight.SemiBold), Font(R.font.hanken_strong, FontWeight(650)), Font(R.font.hanken_bold, FontWeight.Bold),
)
val Wordmark = FontFamily(Font(R.font.inter_wordmark, FontWeight.SemiBold))

val Strong = FontWeight(650)

/** The type sizes of the design. Everything else is made from these. */
object Type {
    private val base = TextStyle(fontFamily = Hanken, lineHeight = 1.35.em)
    val big = base.copy(fontSize = 38.sp, lineHeight = 1.05.em, fontWeight = FontWeight.Bold, letterSpacing = (-0.025).em)
    val title = base.copy(fontSize = 26.sp, lineHeight = 1.15.em, fontWeight = FontWeight.Bold, letterSpacing = (-0.02).em)
    val bar = base.copy(fontSize = 21.sp, lineHeight = 1.2.em, fontWeight = FontWeight.Bold)
    val item = base.copy(fontSize = 21.sp, lineHeight = 1.15.em, fontWeight = Strong, letterSpacing = (-0.01).em)
    val number = base.copy(fontSize = 19.sp, lineHeight = 1.2.em, fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum")
    val button = base.copy(fontSize = 18.sp, lineHeight = 1.2.em, fontWeight = Strong)
    val lead = base.copy(fontSize = 18.sp)
    val section = base.copy(fontSize = 17.sp, fontWeight = Strong)
    val body = base.copy(fontSize = 16.sp)
    val label = base.copy(fontSize = 15.sp, fontWeight = Strong)
    val small = base.copy(fontSize = 15.sp)
    val tiny = base.copy(fontSize = 13.sp, lineHeight = 1.2.em, fontWeight = FontWeight.SemiBold)
}

@Composable
fun isDark(settings: Settings) = when (settings.theme) {
    ThemeChoice.LIGHT -> false
    ThemeChoice.DARK -> true
    ThemeChoice.DEVICE -> isSystemInDarkTheme()
}

@Composable
fun OffTheme(settings: Settings, content: @Composable () -> Unit) {
    val p = if (isDark(settings)) DarkPalette else LightPalette
    val density = LocalDensity.current
    val scheme = (if (p.dark) darkColorScheme() else lightColorScheme()).copy(
        primary = p.primary, onPrimary = p.onPrimary, background = p.bg, onBackground = p.ink, surface = p.bg, onSurface = p.ink, error = p.red,
    )
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(
            LocalPalette provides p, LocalSettings provides settings, LocalContentColor provides p.ink, LocalTextStyle provides Type.body.copy(color = p.ink),
            // The app's own text size works on top of the phone's, so neither is ignored.
            LocalDensity provides Density(density.density, density.fontScale * settings.textSize),
            LocalTextSelectionColors provides TextSelectionColors(p.primary, p.primary.copy(alpha = .3f)),
            content = content,
        )
    }
}
