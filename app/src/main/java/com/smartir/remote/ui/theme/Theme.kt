package com.smartir.remote.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val Light = lightColorScheme(
    primary = Color(0xFF006A65), onPrimary = Color.White,
    primaryContainer = Color(0xFFB5EFE9), onPrimaryContainer = Color(0xFF00201E),
    secondary = Color(0xFF4A6361), onSecondary = Color.White,
    secondaryContainer = Color(0xFFD5E6E4), onSecondaryContainer = Color(0xFF0B1F1D),
    tertiary = Color(0xFFA24A00), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDCC5), onTertiaryContainer = Color(0xFF341100),
    error = Color(0xFFBA1A1A), onError = Color.White,
    errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002),
    background = Color(0xFFF5F8F7), onBackground = Color(0xFF171D1C),
    surface = Color(0xFFF5F8F7), onSurface = Color(0xFF171D1C),
    surfaceVariant = Color(0xFFDDE5E3), onSurfaceVariant = Color(0xFF3F4948),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFEDF1F0), surfaceContainerHigh = Color(0xFFE6EBEA), surfaceContainerHighest = Color(0xFFDFE5E4),
    outline = Color(0xFF6F7978), outlineVariant = Color(0xFFC4CECC),
    inverseSurface = Color(0xFF2B3231), inverseOnSurface = Color(0xFFECF2F0), inversePrimary = Color(0xFF82D5CD),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF82D5CD), onPrimary = Color(0xFF003734),
    primaryContainer = Color(0xFF00504C), onPrimaryContainer = Color(0xFFB5EFE9),
    secondary = Color(0xFFB1CCC9), onSecondary = Color(0xFF1C3533),
    secondaryContainer = Color(0xFF2C403E), onSecondaryContainer = Color(0xFFD5E6E4),
    tertiary = Color(0xFFFFB786), onTertiary = Color(0xFF522300),
    tertiaryContainer = Color(0xFF743500), onTertiaryContainer = Color(0xFFFFDCC5),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF0F1514), onBackground = Color(0xFFDDE4E2),
    surface = Color(0xFF0F1514), onSurface = Color(0xFFDDE4E2),
    surfaceVariant = Color(0xFF3F4948), onSurfaceVariant = Color(0xFFBEC9C7),
    surfaceContainerLowest = Color(0xFF0A0F0F), surfaceContainerLow = Color(0xFF171E1D),
    surfaceContainer = Color(0xFF1C2322), surfaceContainerHigh = Color(0xFF262D2C), surfaceContainerHighest = Color(0xFF303837),
    outline = Color(0xFF889391), outlineVariant = Color(0xFF3F4948),
    inverseSurface = Color(0xFFDDE4E2), inverseOnSurface = Color(0xFF2B3231), inversePrimary = Color(0xFF006A65),
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(24.dp),
)

@Composable
fun SmartIrTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) Dark else Light, shapes = AppShapes, content = content)
}
