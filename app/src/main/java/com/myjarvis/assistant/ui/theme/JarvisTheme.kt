package com.myjarvis.assistant.ui.theme

import android.os.Build
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myjarvis.assistant.core.AppSettings
import com.myjarvis.assistant.core.ThemeMode

@Immutable
data class JarvisExtras(
    val reduceMotion: Boolean,
    val hapticsEnabled: Boolean,
    val spacingUnit: Dp,
    val isAmoled: Boolean
)

val LocalJarvisExtras = compositionLocalOf {
    JarvisExtras(
        reduceMotion = false,
        hapticsEnabled = true,
        spacingUnit = 16.dp,
        isAmoled = false
    )
}

@Composable
fun JarvisTheme(
    settings: AppSettings,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val accent = Color(settings.accentHex)
    val onAccent = if (accent.luminance() > 0.36f) Color(0xFF07111D) else Color(0xFFF8FAFC)

    val baseScheme: ColorScheme = when (settings.themeMode) {
        ThemeMode.DYNAMIC -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (systemDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                if (systemDark) customDarkScheme(accent, onAccent) else customLightScheme(accent, onAccent)
            }
        }
        ThemeMode.AMOLED -> amoledScheme(accent, onAccent)
        ThemeMode.DARK -> customDarkScheme(accent, onAccent)
        ThemeMode.LIGHT -> customLightScheme(accent, onAccent)
    }

    val systemReduceMotion = remember {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
    val reduceMotion = settings.reduceMotion || systemReduceMotion

    // Animate palette transitions smoothly when user tweaks themes or custom accent colors live.
    val animSpec = MotionSpecs.snappySpring<Color>()
    val primary by animateColorAsState(baseScheme.primary, animSpec, label = "primary")
    val onPrimary by animateColorAsState(baseScheme.onPrimary, animSpec, label = "onPrimary")
    val background by animateColorAsState(baseScheme.background, animSpec, label = "background")
    val surface by animateColorAsState(baseScheme.surface, animSpec, label = "surface")
    val surfaceVariant by animateColorAsState(baseScheme.surfaceVariant, animSpec, label = "surfaceVariant")
    val onBackground by animateColorAsState(baseScheme.onBackground, animSpec, label = "onBackground")
    val onSurface by animateColorAsState(baseScheme.onSurface, animSpec, label = "onSurface")
    val onSurfaceVariant by animateColorAsState(baseScheme.onSurfaceVariant, animSpec, label = "onSurfaceVariant")

    val animatedScheme = baseScheme.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primary.copy(alpha = 0.16f),
        onPrimaryContainer = primary,
        secondaryContainer = primary.copy(alpha = 0.20f),
        onSecondaryContainer = primary,
        background = background,
        surface = surface,
        surfaceVariant = surfaceVariant,
        onBackground = onBackground,
        onSurface = onSurface,
        onSurfaceVariant = onSurfaceVariant,
        outline = onSurface.copy(alpha = 0.16f)
    )

    val fs = settings.densityMode.fontScale
    val typography = remember(fs) {
        Typography(
            headlineMedium = TextStyle(fontSize = (26 * fs).sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.4).sp),
            titleLarge = TextStyle(fontSize = (21 * fs).sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
            titleMedium = TextStyle(fontSize = (16 * fs).sp, fontWeight = FontWeight.SemiBold),
            bodyLarge = TextStyle(fontSize = (15 * fs).sp, lineHeight = (22 * fs).sp),
            bodyMedium = TextStyle(fontSize = (13.5 * fs).sp, lineHeight = (19.5 * fs).sp),
            labelLarge = TextStyle(fontSize = (14 * fs).sp, fontWeight = FontWeight.Medium),
            labelMedium = TextStyle(fontSize = (12 * fs).sp, fontWeight = FontWeight.Medium)
        )
    }

    val extras = JarvisExtras(
        reduceMotion = reduceMotion,
        hapticsEnabled = settings.hapticFeedbackEnabled,
        spacingUnit = (16f * settings.densityMode.paddingScale).dp,
        isAmoled = settings.themeMode == ThemeMode.AMOLED
    )

    CompositionLocalProvider(LocalJarvisExtras provides extras) {
        MaterialTheme(
            colorScheme = animatedScheme,
            typography = typography,
            content = content
        )
    }
}

private fun customDarkScheme(accent: Color, onAccent: Color) = darkColorScheme(
    primary = accent,
    onPrimary = onAccent,
    secondary = accent.copy(alpha = 0.85f),
    background = Color(0xFF0A0F1A),
    surface = Color(0xFF111827),
    surfaceVariant = Color(0xFF1B2436),
    onBackground = Color(0xFFE5ECF4),
    onSurface = Color(0xFFE5ECF4),
    onSurfaceVariant = Color(0xFF94A3B8),
    error = Color(0xFFFB7185)
)

private fun amoledScheme(accent: Color, onAccent: Color) = darkColorScheme(
    primary = accent,
    onPrimary = onAccent,
    secondary = accent.copy(alpha = 0.85f),
    background = Color(0xFF000000),
    surface = Color(0xFF0B0D12),
    surfaceVariant = Color(0xFF151922),
    onBackground = Color(0xFFF1F5F9),
    onSurface = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF9CA3AF),
    error = Color(0xFFFB7185)
)

private fun customLightScheme(accent: Color, onAccent: Color) = lightColorScheme(
    primary = accent,
    onPrimary = onAccent,
    secondary = accent,
    background = Color(0xFFF4F7FB),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE8EEF6),
    onBackground = Color(0xFF0F172A),
    onSurface = Color(0xFF0F172A),
    onSurfaceVariant = Color(0xFF475569),
    error = Color(0xFFE11D48)
)
