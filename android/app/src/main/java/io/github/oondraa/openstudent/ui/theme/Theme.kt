package io.github.oondraa.openstudent.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val LightColors = lightColorScheme(
    primary = AccentDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC9F2DE),
    onPrimaryContainer = Color(0xFF00301E),
    secondary = Color(0xFF4D6358),
    background = Paper,
    onBackground = Ink,
    surface = Paper,
    onSurface = Ink,
    surfaceVariant = Color(0xFFEDE8E1),
    onSurfaceVariant = Color(0xFF5E5A57),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFCFAF7),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFF1EDE7),
    surfaceContainerHighest = Color(0xFFEBE6DF),
    outlineVariant = Color(0x1F101012),
)

private val DarkColors = darkColorScheme(
    primary = AccentLight,
    onPrimary = Color(0xFF00301E),
    primaryContainer = Color(0xFF00513A),
    onPrimaryContainer = Color(0xFFC9F2DE),
    secondary = Color(0xFFB3CCBF),
    background = Ink,
    onBackground = Paper,
    surface = Ink,
    onSurface = Paper,
    surfaceVariant = Color(0xFF2A282C),
    onSurfaceVariant = Color(0xFFA9A5A0),
    surfaceContainerLowest = Color(0xFF0A0A0B),
    surfaceContainerLow = Color(0xFF151417),
    surfaceContainer = InkSurface,
    surfaceContainerHigh = Color(0xFF232226),
    surfaceContainerHighest = Color(0xFF2D2C30),
    outlineVariant = Color(0x1FF6F3EE),
)

/** Colours the Material scheme has no slot for: lunch in the timetable, tests on a lesson. */
data class Extra(val lunch: Color, val test: Color)

val LocalExtra = staticCompositionLocalOf { Extra(LunchLight, Color(0xFF9B3FC8)) }

/** `dynamicColor`: Android 12+ takes the colours from the wallpaper (Material You); otherwise ink and green. */
@Composable
fun OpenStudentTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }
    val extra = if (darkTheme) Extra(LunchDark, Color(0xFFBF5AF2)) else Extra(LunchLight, Color(0xFF9B3FC8))
    CompositionLocalProvider(LocalExtra provides extra) {
        MaterialTheme(colorScheme = colorScheme, typography = Typography, content = content)
    }
}
