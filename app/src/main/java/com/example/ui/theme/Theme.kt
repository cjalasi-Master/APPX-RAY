package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class AppxRaySemanticColors(
    val verified: Color,
    val verifiedContainer: Color,
    val onVerifiedContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val danger: Color,
    val dangerContainer: Color,
    val onDangerContainer: Color,
    val aiAccent: Color,
    val aiContainer: Color,
    val codeBackground: Color,
    val borderSubtle: Color,
    val isDark: Boolean
)

val LocalAppxRayColors = staticCompositionLocalOf {
    AppxRaySemanticColors(
        verified = SignalMint,
        verifiedContainer = SignalMintContainer,
        onVerifiedContainer = SignalMintOnContainer,
        warning = SignalAmber,
        warningContainer = SignalAmberContainer,
        onWarningContainer = SignalAmberOnContainer,
        danger = SignalRose,
        dangerContainer = SignalRoseContainer,
        onDangerContainer = SignalRoseOnContainer,
        aiAccent = SignalIndigo,
        aiContainer = SignalIndigoContainer,
        codeBackground = BlueprintAbyss,
        borderSubtle = BlueprintBorderSubtle,
        isDark = true
    )
}

private val DarkColorScheme = darkColorScheme(
    primary = RayCyan,
    onPrimary = BlueprintAbyss,
    primaryContainer = RayCyanContainer,
    onPrimaryContainer = RayCyanOnContainer,
    secondary = SignalMint,
    onSecondary = BlueprintAbyss,
    secondaryContainer = SignalMintContainer,
    onSecondaryContainer = SignalMintOnContainer,
    tertiary = SignalIndigo,
    onTertiary = BlueprintAbyss,
    tertiaryContainer = SignalIndigoContainer,
    onTertiaryContainer = Color(0xFFE0E7FF),
    background = BlueprintAbyss,
    onBackground = DarkTextPrimary,
    surface = BlueprintSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = BlueprintSurfaceHigh,
    onSurfaceVariant = DarkTextSecondary,
    surfaceContainerLowest = BlueprintAbyss,
    surfaceContainerLow = BlueprintSurface,
    surfaceContainer = BlueprintSurfaceLow,
    surfaceContainerHigh = BlueprintSurfaceHigh,
    surfaceContainerHighest = BlueprintSurfaceHighest,
    outline = BlueprintBorder,
    outlineVariant = BlueprintBorderSubtle,
    error = SignalRose,
    onError = BlueprintAbyss,
    errorContainer = SignalRoseContainer,
    onErrorContainer = SignalRoseOnContainer
)

private val LightColorScheme = lightColorScheme(
    primary = LabCyan,
    onPrimary = Color.White,
    primaryContainer = LabCyanContainer,
    onPrimaryContainer = LabCyanOnContainer,
    secondary = LabMint,
    onSecondary = Color.White,
    secondaryContainer = LabMintContainer,
    onSecondaryContainer = LabMintOnContainer,
    tertiary = Color(0xFF4F46E5),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE0E7FF),
    onTertiaryContainer = Color(0xFF1E1B4B),
    background = LabPaper,
    onBackground = LightTextPrimary,
    surface = LabSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LabSurfaceHigh,
    onSurfaceVariant = LightTextSecondary,
    surfaceContainerLowest = LabSurface,
    surfaceContainerLow = LabSurfaceLow,
    surfaceContainer = LabSurfaceLow,
    surfaceContainerHigh = LabSurfaceHigh,
    surfaceContainerHighest = LabSurfaceHighest,
    outline = LabBorder,
    outlineVariant = Color(0xFFDCE6F0),
    error = LabRose,
    onError = Color.White,
    errorContainer = LabRoseContainer,
    onErrorContainer = LabRoseOnContainer
)

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

enum class ThemePreference { SYSTEM, DARK, LIGHT }

@Composable
fun AppxRayTheme(
    themePreference: ThemePreference = ThemePreference.DARK,
    content: @Composable () -> Unit
) {
    val useDark = when (themePreference) {
        ThemePreference.DARK -> true
        ThemePreference.LIGHT -> false
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
    }
    val colorScheme = if (useDark) DarkColorScheme else LightColorScheme
    val semanticColors = if (useDark) {
        AppxRaySemanticColors(
            verified = SignalMint,
            verifiedContainer = SignalMintContainer,
            onVerifiedContainer = SignalMintOnContainer,
            warning = SignalAmber,
            warningContainer = SignalAmberContainer,
            onWarningContainer = SignalAmberOnContainer,
            danger = SignalRose,
            dangerContainer = SignalRoseContainer,
            onDangerContainer = SignalRoseOnContainer,
            aiAccent = SignalIndigo,
            aiContainer = SignalIndigoContainer,
            codeBackground = BlueprintAbyss,
            borderSubtle = BlueprintBorderSubtle,
            isDark = true
        )
    } else {
        AppxRaySemanticColors(
            verified = LabMint,
            verifiedContainer = LabMintContainer,
            onVerifiedContainer = LabMintOnContainer,
            warning = LabAmber,
            warningContainer = LabAmberContainer,
            onWarningContainer = LabAmberOnContainer,
            danger = LabRose,
            dangerContainer = LabRoseContainer,
            onDangerContainer = LabRoseOnContainer,
            aiAccent = Color(0xFF4F46E5),
            aiContainer = Color(0xFFE0E7FF),
            codeBackground = Color(0xFF0E1726),
            borderSubtle = Color(0xFFE2EBF3),
            isDark = false
        )
    }

    CompositionLocalProvider(LocalAppxRayColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content
        )
    }
}
