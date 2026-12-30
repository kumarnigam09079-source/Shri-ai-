package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

@Immutable
data class ShriHudColors(
    val isDark: Boolean,
    val backgroundStart: Color,
    val backgroundEnd: Color,
    val glassSurface: Color,
    val glassBorder: Color,
    val glassHighlight: Color,
    val cyanGlow: Color,
    val blueGlow: Color,
    val purpleGlow: Color,
    val userBubble: Color,
    val aiBubble: Color,
    val subtleText: Color,
    val onlineDot: Color,
    val listeningColor: Color,
    val thinkingColor: Color,
    val speakingColor: Color,
    val warningColor: Color,
    val errorColor: Color
)

private val DarkHudColors = ShriHudColors(
    isDark = true,
    backgroundStart = VoidBlack,
    backgroundEnd = DeepNavy,
    glassSurface = DarkGlassSurface,
    glassBorder = DarkGlassBorder,
    glassHighlight = Color(0x22A855F7),
    cyanGlow = NeonCyan,
    blueGlow = NeonBlue,
    purpleGlow = NeonPurple,
    userBubble = DarkUserBubble,
    aiBubble = DarkAiBubble,
    subtleText = MutedIce,
    onlineDot = StatusOnline,
    listeningColor = StatusListening,
    thinkingColor = StatusThinking,
    speakingColor = StatusSpeaking,
    warningColor = StatusWarning,
    errorColor = StatusError
)

private val LightHudColors = ShriHudColors(
    isDark = false,
    backgroundStart = HoloBg,
    backgroundEnd = Color(0xFFE5E9FA),
    glassSurface = LightGlassSurface,
    glassBorder = LightGlassBorder,
    glassHighlight = Color(0x147C3AED),
    cyanGlow = HoloPrimary,
    blueGlow = HoloSecondary,
    purpleGlow = HoloSecondary,
    userBubble = LightUserBubble,
    aiBubble = LightAiBubble,
    subtleText = HoloMutedInk,
    onlineDot = Color(0xFF059669),
    listeningColor = HoloPrimary,
    thinkingColor = HoloSecondary,
    speakingColor = Color(0xFF4F46E5),
    warningColor = Color(0xFFD97706),
    errorColor = Color(0xFFE11D48)
)

val LocalShriHudColors = staticCompositionLocalOf { DarkHudColors }

object ShriTheme {
    val hud: ShriHudColors
        @Composable get() = LocalShriHudColors.current
}

private val ShriDarkColorScheme = darkColorScheme(
    primary = NeonCyan,
    onPrimary = VoidBlack,
    primaryContainer = Color(0xFF172554),
    onPrimaryContainer = SoftCyan,
    secondary = NeonPurple,
    onSecondary = Color.White,
    secondaryContainer = DeepViolet,
    onSecondaryContainer = IceWhite,
    tertiary = NeonBlue,
    onTertiary = Color.White,
    background = VoidBlack,
    onBackground = IceWhite,
    surface = PanelNavy,
    onSurface = IceWhite,
    surfaceVariant = ElevatedNavy,
    onSurfaceVariant = MutedIce,
    outline = DarkGlassBorder,
    outlineVariant = DarkPurpleBorder,
    error = StatusError,
    onError = VoidBlack
)

private val ShriLightColorScheme = lightColorScheme(
    primary = HoloPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = HoloInk,
    secondary = HoloSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEDE9FE),
    onSecondaryContainer = HoloInk,
    tertiary = Color(0xFF059669),
    onTertiary = Color.White,
    background = HoloBg,
    onBackground = HoloInk,
    surface = HoloSurface,
    onSurface = HoloInk,
    surfaceVariant = HoloElevated,
    onSurfaceVariant = HoloMutedInk,
    outline = LightGlassBorder,
    outlineVariant = Color(0x307C3AED),
    error = Color(0xFFBE123C),
    onError = Color.White
)

private val ShriShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun ShriAiTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) ShriDarkColorScheme else ShriLightColorScheme
    val hudColors = if (darkTheme) DarkHudColors else LightHudColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(LocalShriHudColors provides hudColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = ShriTypography,
            shapes = ShriShapes,
            content = content
        )
    }
}
