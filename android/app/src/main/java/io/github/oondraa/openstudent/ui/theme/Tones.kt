package io.github.oondraa.openstudent.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// The web app's tone colours (styles.css --green, --teal, --orange, --red), each a touch darker in light mode
// so text in them stays readable on white.

object Tones {
    val green @Composable get() = if (isSystemInDarkTheme()) Color(0xFF30D158) else Color(0xFF248A3D)
    val teal @Composable get() = if (isSystemInDarkTheme()) Color(0xFF40C8E0) else Color(0xFF0E7C93)
    val orange @Composable get() = if (isSystemInDarkTheme()) Color(0xFFFF9F0A) else Color(0xFFC25E00)
    val red @Composable get() = if (isSystemInDarkTheme()) Color(0xFFFF453A) else Color(0xFFD70015)
    val neutral @Composable get() = if (isSystemInDarkTheme()) Color(0xFF8E8E93) else Color(0xFF6C6C70)
}

/** Each part's own tint, as on the web home screen and in the Více list (styles.css .tint-*). */
object Tints {
    val timetable = Color(0xFF00A36C)
    val lunch = Color(0xFFFF375F)
    val tests = Color(0xFFAF52DE)
    val rooms = Color(0xFFAF52DE)
    val ends = Color(0xFF34C759)
    val teachers = Color(0xFF30B0C7)
    val settings = Color(0xFF8E8E93)
}
