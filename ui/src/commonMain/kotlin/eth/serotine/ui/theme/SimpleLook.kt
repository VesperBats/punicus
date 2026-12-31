package eth.serotine.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/**
 * Whether explanations are drawn behind a "?" button instead of in full (docs/simple-ui.md, *Short
 * texts*). Only [SimpleLook] turns it on. It decides how a text is drawn, never what is known, checked or
 * allowed: a UiState stays the same in both views, and a warning is in sight in both.
 */
internal val LocalBrief = staticCompositionLocalOf { false }

/**
 * Simple mode's look (docs/simple-ui.md, *The look*), inside [SerotineTheme]: the website's palette,
 * rounder shapes, and explanations behind a "?" ([LocalBrief]). Light or dark as the theme around it.
 * Every simple screen draws itself in it, and `App` the screens both views share, with [on] false in Detailed
 * view: the theme around it as it is. One composable for both, so that a change of view keeps what [content]
 * remembers.
 */
@Composable
internal fun SimpleLook(on: Boolean = true, content: @Composable () -> Unit) {
    val outer = MaterialTheme.colorScheme
    val colors = when {
        !on -> outer
        outer.surface.luminance() < 0.5f -> DarkColors
        else -> LightColors
    }
    MaterialTheme(
        colorScheme = colors,
        shapes = if (on) SimpleShapes else MaterialTheme.shapes,
        typography = MaterialTheme.typography,
    ) {
        CompositionLocalProvider(
            LocalBrief provides on,
            LocalContentColor provides if (on) colors.onBackground else LocalContentColor.current,
            content = content,
        )
    }
}

private val SimpleShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

// The website's colours (website/css/site.css), light and dark.
private val LightColors = lightColorScheme(
    primary = Color(0xFF5D45A3),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE6DCF7),
    onPrimaryContainer = Color(0xFF23164D),
    secondary = Color(0xFF4A566B),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE6DCF7),
    onSecondaryContainer = Color(0xFF1B2A41),
    tertiary = Color(0xFF8A4B0F),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFFBECD7),
    onTertiaryContainer = Color(0xFF5C3109),
    background = Color(0xFFFBF8FF),
    onBackground = Color(0xFF1B2A41),
    surface = Color(0xFFFBF8FF),
    onSurface = Color(0xFF1B2A41),
    surfaceVariant = Color(0xFFECE6F6),
    onSurfaceVariant = Color(0xFF4A566B),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF6F2FD),
    surfaceContainer = Color(0xFFF1EBFB),
    surfaceContainerHigh = Color(0xFFECE4F9),
    surfaceContainerHighest = Color(0xFFE6DCF7),
    outline = Color(0xFF7A7391),
    outlineVariant = Color(0xFFD6CDE8),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFCDBCFF),
    onPrimary = Color(0xFF23164D),
    primaryContainer = Color(0xFF3D3170),
    onPrimaryContainer = Color(0xFFE6DCF7),
    secondary = Color(0xFFB3ABC6),
    onSecondary = Color(0xFF1E1A2A),
    secondaryContainer = Color(0xFF2F2850),
    onSecondaryContainer = Color(0xFFECE7F6),
    tertiary = Color(0xFFF0C088),
    onTertiary = Color(0xFF33240F),
    tertiaryContainer = Color(0xFF33240F),
    onTertiaryContainer = Color(0xFFF0C088),
    background = Color(0xFF14121B),
    onBackground = Color(0xFFECE7F6),
    surface = Color(0xFF14121B),
    onSurface = Color(0xFFECE7F6),
    surfaceVariant = Color(0xFF2A2440),
    onSurfaceVariant = Color(0xFFB3ABC6),
    surfaceContainerLowest = Color(0xFF0F0D15),
    surfaceContainerLow = Color(0xFF191622),
    surfaceContainer = Color(0xFF1E1A2A),
    surfaceContainerHigh = Color(0xFF241F35),
    surfaceContainerHighest = Color(0xFF2A2440),
    outline = Color(0xFF8D84A5),
    outlineVariant = Color(0xFF3A3352),
)
