package dev.ficreader.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import dev.ficreader.data.AppTheme
import dev.ficreader.data.ReaderFont
import dev.ficreader.data.ReaderTheme
import dev.ficreader.data.Settings

// A warm "bookish" palette: brown with an amber accent.
private val Light = lightColorScheme(
    primary = Color(0xFF8B4A12),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDCC4),
    onPrimaryContainer = Color(0xFF2F1400),
    secondary = Color(0xFF755846),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFDCC8),
    onSecondaryContainer = Color(0xFF2B1709),
    tertiary = Color(0xFF5F6135),
    tertiaryContainer = Color(0xFFE5E6AE),
    background = Color(0xFFFFF8F4),
    onBackground = Color(0xFF221A15),
    surface = Color(0xFFFFF8F4),
    onSurface = Color(0xFF221A15),
    surfaceVariant = Color(0xFFF4DED3),
    onSurfaceVariant = Color(0xFF52443B),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFFF1EA),
    surfaceContainer = Color(0xFFFAEBE3),
    surfaceContainerHigh = Color(0xFFF4E5DD),
    surfaceContainerHighest = Color(0xFFEEE0D8),
    outline = Color(0xFF85746A),
    outlineVariant = Color(0xFFD7C3B8),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFFFB782),
    onPrimary = Color(0xFF4F2500),
    primaryContainer = Color(0xFF6E3700),
    onPrimaryContainer = Color(0xFFFFDCC4),
    secondary = Color(0xFFE5BFA8),
    onSecondary = Color(0xFF432B1B),
    secondaryContainer = Color(0xFF5C4130),
    onSecondaryContainer = Color(0xFFFFDCC8),
    tertiary = Color(0xFFC9CA94),
    tertiaryContainer = Color(0xFF47491F),
    background = Color(0xFF19120D),
    onBackground = Color(0xFFF0DFD6),
    surface = Color(0xFF19120D),
    onSurface = Color(0xFFF0DFD6),
    surfaceVariant = Color(0xFF52443B),
    onSurfaceVariant = Color(0xFFD7C3B8),
    surfaceContainerLowest = Color(0xFF140D08),
    surfaceContainerLow = Color(0xFF221A15),
    surfaceContainer = Color(0xFF261E19),
    surfaceContainerHigh = Color(0xFF312823),
    surfaceContainerHighest = Color(0xFF3C332D),
    outline = Color(0xFFA08D83),
    outlineVariant = Color(0xFF52443B),
)

private fun ColorScheme.blackened() = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0C0A09),
    surfaceContainer = Color(0xFF121010),
    surfaceContainerHigh = Color(0xFF1A1716),
    surfaceContainerHighest = Color(0xFF221F1D),
)

@Composable
fun isAppDark(settings: Settings): Boolean = when (settings.appTheme) {
    AppTheme.SYSTEM -> isSystemInDarkTheme()
    AppTheme.LIGHT -> false
    AppTheme.DARK, AppTheme.BLACK -> true
}

@Composable
fun FicReaderTheme(settings: Settings, content: @Composable () -> Unit) {
    val dark = isAppDark(settings)
    val ctx = LocalContext.current
    // The scheme is recreated only when the theme changes: a new ColorScheme object redraws the whole app.
    val config = LocalConfiguration.current
    val scheme = remember(settings.appTheme, settings.dynamicColor, dark, config) {
        val base = when {
            settings.dynamicColor && dark -> dynamicDarkColorScheme(ctx)
            settings.dynamicColor -> dynamicLightColorScheme(ctx)
            dark -> Dark
            else -> Light
        }
        if (settings.appTheme == AppTheme.BLACK) base.blackened() else base
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

/** Reader page colors. */
data class ReaderColors(val background: Color, val text: Color, val secondary: Color, val isDark: Boolean)

@Composable
fun readerColors(settings: Settings): ReaderColors {
    val cs = MaterialTheme.colorScheme
    val appDark = isAppDark(settings)
    return when (settings.readerTheme) {
        ReaderTheme.APP -> ReaderColors(cs.surface, cs.onSurface, cs.onSurfaceVariant, appDark)
        ReaderTheme.PAPER -> ReaderColors(Color(0xFFFCFAF5), Color(0xFF1F1B16), Color(0xFF6B6157), false)
        ReaderTheme.SEPIA -> ReaderColors(Color(0xFFF3E7CF), Color(0xFF4A3828), Color(0xFF7D6650), false)
        ReaderTheme.NIGHT -> ReaderColors(Color(0xFF1E2228), Color(0xFFCBC6BC), Color(0xFF8C9096), true)
        ReaderTheme.BLACK -> ReaderColors(Color.Black, Color(0xFFB8B3AA), Color(0xFF77736C), true)
    }
}

fun ReaderFont.family(): FontFamily = when (this) {
    ReaderFont.SERIF -> FontFamily.Serif
    ReaderFont.SANS -> FontFamily.SansSerif
    ReaderFont.MONO -> FontFamily.Monospace
}

/** Color of the age rating badge. */
fun ratingColor(rating: String?): Color = when (rating?.uppercase()?.trim()) {
    "G" -> Color(0xFF2E7D32)
    "PG-13" -> Color(0xFF00838F)
    "R" -> Color(0xFFEF6C00)
    "NC-17" -> Color(0xFFC62828)
    "NC-21" -> Color(0xFF6A1B9A)
    else -> Color(0xFF757575)
}

/** Scheme for the reader bars: matches the selected page theme. */
@Composable
fun readerColorScheme(settings: Settings, colors: ReaderColors): ColorScheme {
    if (settings.readerTheme == ReaderTheme.APP) return MaterialTheme.colorScheme
    return remember(colors) {
        val src = if (colors.isDark) Dark else Light
        val container = lerp(colors.background, colors.text, 0.07f)
        src.copy(
            background = colors.background,
            surface = colors.background,
            onSurface = colors.text,
            onSurfaceVariant = colors.secondary,
            surfaceContainerLow = container,
            surfaceContainer = container,
            surfaceContainerHigh = lerp(colors.background, colors.text, 0.10f),
        )
    }
}
