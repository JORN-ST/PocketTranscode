package dev.jorn.pocket

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

internal val Day = lightColorScheme(
    primary = Color(0xFF006B60), onPrimary = Color.White,
    primaryContainer = Color(0xFFC9F7EA), onPrimaryContainer = Color(0xFF004D44),
    secondary = Color(0xFF5742B4), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE7E4FF), onSecondaryContainer = Color(0xFF352873),
    tertiary = Color(0xFF2858A6), onTertiary = Color.White,
    background = Color(0xFFF5F8FC), onBackground = Color(0xFF142235),
    surface = Color.White, onSurface = Color(0xFF142235),
    surfaceVariant = Color(0xFFE5ECF4), onSurfaceVariant = Color(0xFF45556A),
    surfaceContainer = Color(0xFFEDF2F9), surfaceContainerHigh = Color(0xFFE7EEF7),
    surfaceContainerHighest = Color(0xFFE0E9F3),
    outline = Color(0xFF64748A), outlineVariant = Color(0xFFCAD6E5),
    error = Color(0xFFA61B37), surfaceTint = Color(0xFF006B60)
)

internal val Night = darkColorScheme(
    primary = Color(0xFF68E9C9), onPrimary = Color(0xFF00382F),
    primaryContainer = Color(0xFF103D39), onPrimaryContainer = Color(0xFF9FF6DD),
    secondary = Color(0xFFBDB0FF), onSecondary = Color(0xFF261856),
    secondaryContainer = Color(0xFF332E59), onSecondaryContainer = Color(0xFFE4DEFF),
    tertiary = Color(0xFFABC9FF), onTertiary = Color(0xFF0C305E),
    background = Color(0xFF0C111B), onBackground = Color(0xFFF1F6FF),
    surface = Color(0xFF141D2B), onSurface = Color(0xFFF1F6FF),
    surfaceVariant = Color(0xFF202C3E), onSurfaceVariant = Color(0xFFB7C7DA),
    surfaceContainer = Color(0xFF182232), surfaceContainerHigh = Color(0xFF202C40),
    surfaceContainerHighest = Color(0xFF28364B),
    outline = Color(0xFF899EB7), outlineVariant = Color(0xFF344259),
    error = Color(0xFFFFA9B6), surfaceTint = Color(0xFF68E9C9)
)

internal fun studioColors(dark: Boolean) = if (dark) Night else Day

@Composable
internal fun PocketTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = studioColors(isSystemInDarkTheme())) {
        Surface(color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground, content = content)
    }
}
