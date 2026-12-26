package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

data class AttendanceSemanticColors(
    val present: Color,
    val presentSoft: Color,
    val absent: Color,
    val absentSoft: Color,
    val warning: Color,
    val warningSoft: Color,
    val warningText: Color,
    val girlsAccent: Color
)

private val LightSemanticColors = AttendanceSemanticColors(
    present = PresentGreen,
    presentSoft = PresentGreenSoft,
    absent = AbsentRed,
    absentSoft = AbsentRedSoft,
    warning = WarningAmber,
    warningSoft = WarningAmberSoft,
    warningText = WarningAmberText,
    girlsAccent = GirlsPink
)

private val DarkSemanticColors = AttendanceSemanticColors(
    present = PresentGreenDark,
    presentSoft = PresentGreenSoftDark,
    absent = AbsentRedDark,
    absentSoft = AbsentRedSoftDark,
    warning = WarningAmberDark,
    warningSoft = WarningAmberSoftDark,
    warningText = WarningAmberDark,
    girlsAccent = GirlsPink
)

val LocalSemanticColors = staticCompositionLocalOf { LightSemanticColors }

private val LightColorScheme = lightColorScheme(
    primary = CobaltPrimary,
    onPrimary = Color.White,
    primaryContainer = CobaltContainer,
    onPrimaryContainer = OnCobaltContainer,
    secondary = SlateSecondary,
    onSecondary = Color.White,
    secondaryContainer = SlateContainer,
    onSecondaryContainer = OnSlateContainer,
    tertiary = IndigoTertiary,
    onTertiary = Color.White,
    tertiaryContainer = IndigoContainer,
    onTertiaryContainer = OnIndigoContainer,
    error = AbsentRed,
    onError = Color.White,
    errorContainer = AbsentRedSoft,
    onErrorContainer = AbsentRed,
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = Color(0xFF04214D),
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = Color(0xFFD6E6FF),
    secondary = Color(0xFF9FB3D0),
    onSecondary = Color(0xFF102033),
    secondaryContainer = DarkSurfaceVariant,
    onSecondaryContainer = DarkOnSurface,
    tertiary = Color(0xFFA5B4FC),
    onTertiary = Color(0xFF1E1B4B),
    tertiaryContainer = Color(0xFF312E81),
    onTertiaryContainer = Color(0xFFE0E7FF),
    error = AbsentRedDark,
    onError = Color(0xFF450A0A),
    errorContainer = AbsentRedSoftDark,
    onErrorContainer = AbsentRedDark,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun AttendanceTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val semanticColors = if (darkTheme) DarkSemanticColors else LightSemanticColors

    CompositionLocalProvider(LocalSemanticColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
