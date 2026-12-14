package com.smartspend.ai.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/*
 * Look: a soft "ambient" background (cool light top-left, warm light bottom-right) with
 * frosted-glass cards on top. Screens keep a transparent background so the glow shows through,
 * and cards use a translucent surface so they pick up its tint. Dialogs, sheets and menus use
 * the opaque surfaceContainer* colours so they stay readable.
 */

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFFB4BFFF),
    onPrimary = Color(0xFF0E1124),
    primaryContainer = Color(0xFF323A6E),
    onPrimaryContainer = Color(0xFFE1E5FF),
    secondary = Color(0xFFD4D4DB),
    onSecondary = Color(0xFF111114),
    secondaryContainer = Color(0xFF2E3038),
    onSecondaryContainer = Color(0xFFF4F4F5),
    tertiary = Color(0xFFF2B8A0),
    onTertiary = Color(0xFF2B160C),
    background = Color.Transparent,
    onBackground = Color(0xFFFFFFFF),
    // Dark glass: mostly solid so text stays crisp, a little see-through so the glow still shows
    surface = Color(0xE61C1E24),
    onSurface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFF272930),
    onSurfaceVariant = Color(0xFFD4D4DB),
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = Color(0xFF08090B),
    surfaceContainerLow = Color(0xFF17181D),
    surfaceContainer = Color(0xFF1D1F25),
    surfaceContainerHigh = Color(0xFF25272E),
    surfaceContainerHighest = Color(0xFF2A2C33),
    surfaceBright = Color(0xFF2A2C32),
    surfaceDim = Color(0xFF0B0C10),
    outline = Color(0x80FFFFFF),
    outlineVariant = Color(0x40FFFFFF),
    inverseSurface = Color(0xFFE7E7EA),
    inverseOnSurface = Color(0xFF18181B),
    inversePrimary = Color(0xFF4F46E5),
    error = Color(0xFFFF8A8A),
    onError = Color(0xFF2B0A0A),
    errorContainer = Color(0xFF4A2026),
    onErrorContainer = Color(0xFFFECACA),
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF4338CA),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6E8FF),
    onPrimaryContainer = Color(0xFF26236B),
    secondary = Color(0xFF4B4B55),
    onSecondary = Color.White,
    secondaryContainer = Color(0x14000000),
    onSecondaryContainer = Color(0xFF18181B),
    tertiary = Color(0xFFC2410C),
    onTertiary = Color.White,
    background = Color.Transparent,
    onBackground = Color(0xFF09090B),
    surface = Color(0xEBFFFFFF),
    onSurface = Color(0xFF09090B),
    surfaceVariant = Color(0xCCFFFFFF),
    onSurfaceVariant = Color(0xFF4B4B55),
    surfaceTint = Color.Transparent,
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFAFAFA),
    surfaceContainer = Color(0xFFF5F5F7),
    surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerHighest = Color(0xEBFFFFFF),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFE9E8E6),
    outline = Color(0x52000000),
    outlineVariant = Color(0x24000000),
    inverseSurface = Color(0xFF18181B),
    inverseOnSurface = Color(0xFFF4F4F5),
    inversePrimary = Color(0xFF9DABFF),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0x26DC2626),
    onErrorContainer = Color(0xFF7F1D1D),
)

private val LocalDarkTheme = staticCompositionLocalOf { false }

/** Whether the app (not the phone) is in dark mode. The app can override the phone setting. */
@Composable @ReadOnlyComposable
fun isAppDark(): Boolean = LocalDarkTheme.current

/** Hairline edge that makes the glass cards read as separate panes. */
@Composable @ReadOnlyComposable
fun glassBorder(): BorderStroke =
    BorderStroke(1.dp, if (isAppDark()) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.10f))

/** A soft coloured glow in a card's top-right corner, like light falling on frosted glass. */
fun Modifier.cardGlow(color: Color, strength: Float = 0.35f): Modifier = drawBehind {
    drawRect(
        Brush.radialGradient(
            listOf(color.copy(alpha = strength), color.copy(alpha = 0f)),
            center = Offset(size.width * 0.9f, size.height * 0.05f),
            radius = size.maxDimension * 0.75f,
        )
    )
}

@Composable
fun AmbientBackground(darkTheme: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier.fillMaxSize().drawBehind {
            val w = size.width
            val h = size.height
            fun glow(color: Color, alpha: Float, cx: Float, cy: Float, r: Float) = drawRect(
                Brush.radialGradient(listOf(color.copy(alpha = alpha), color.copy(alpha = 0f)), center = Offset(w * cx, h * cy), radius = w * r)
            )
            if (darkTheme) {
                drawRect(Color(0xFF060709))
                glow(Color(0xFF3A4D72), 0.75f, 0.05f, 0.02f, 1.15f)
                glow(Color(0xFF5B4030), 0.65f, 1.0f, 0.92f, 1.2f)
                glow(Color(0xFF2E3A52), 0.35f, 0.9f, 0.4f, 0.7f)
            } else {
                drawRect(Color(0xFFECEBE8))
                glow(Color(0xFFD5DEF3), 0.95f, 0.05f, 0.02f, 1.15f)
                glow(Color(0xFFF4DFD0), 0.9f, 1.0f, 0.95f, 1.2f)
                glow(Color(0xFFDDEFE3), 0.55f, 0.95f, 0.38f, 0.7f)
            }
        }
    ) { content() }
}

@Composable
fun SmartSpendTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val view = androidx.compose.ui.platform.LocalView.current
    if (!view.isInEditMode) {
        androidx.compose.runtime.SideEffect {
            val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
            androidx.core.view.WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }
    CompositionLocalProvider(LocalDarkTheme provides darkTheme) {
        MaterialTheme(colorScheme = colorScheme, typography = Typography) {
            AmbientBackground(darkTheme) { content() }
        }
    }
}
