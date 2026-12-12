package com.yansheng.clash.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme

val WatchMetaColorScheme = ColorScheme(
    primary = Color(0xFF7CD6FF),
    onPrimary = Color(0xFF00344A),
    primaryContainer = Color(0xFF004C6A),
    onPrimaryContainer = Color(0xFFC4E7FF),
    secondary = Color(0xFF5BE49B),
    onSecondary = Color(0xFF00381F),
    secondaryContainer = Color(0xFF005230),
    onSecondaryContainer = Color(0xFF9DF8C3),
    tertiary = Color(0xFFFFCF6E),
    onTertiary = Color(0xFF3E2D00),
    background = Color.Black,
    onBackground = Color(0xFFF1F5F9),
    surfaceContainerLow = Color(0xFF12161C),
    surfaceContainer = Color(0xFF191F28),
    surfaceContainerHigh = Color(0xFF232B36),
    onSurface = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF334155),
    outlineVariant = Color(0xFF1E293B),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF5C1919),
    onErrorContainer = Color(0xFFFFDAD6)
)

@Composable
fun WatchMetaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = WatchMetaColorScheme,
        content = content
    )
}
