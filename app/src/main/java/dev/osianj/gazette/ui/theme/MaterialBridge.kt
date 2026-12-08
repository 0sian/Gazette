package dev.osianj.gazette.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight

/**
 * Material 3 is only used for the utility screens (settings, archive, dialogs). This maps the
 * active paper theme onto it so those screens still feel like part of the paper.
 */
@Composable
fun GazetteMaterialTheme(theme: PaperTheme, content: @Composable () -> Unit) {
    val c = theme.colors
    val dark = c.paper.luminance() < 0.3f
    val tint = c.ink.copy(alpha = 0.06f).compositeOver(c.paper)
    val scheme = if (dark) {
        darkColorScheme(
            primary = c.accent, onPrimary = c.paper, secondary = c.ink, onSecondary = c.paper,
            background = c.paper, onBackground = c.ink, surface = c.paper, onSurface = c.ink,
            surfaceVariant = tint, onSurfaceVariant = c.inkMuted, surfaceContainer = tint,
            surfaceContainerHigh = tint, surfaceContainerLow = tint, outline = c.rule,
            outlineVariant = c.rule.copy(alpha = 0.4f), error = c.accent,
            primaryContainer = c.accent.copy(alpha = 0.25f).compositeOver(c.paper), onPrimaryContainer = c.ink,
            inverseSurface = c.ink, inverseOnSurface = c.paper,
        )
    } else {
        lightColorScheme(
            primary = c.accent, onPrimary = Color.White, secondary = c.ink, onSecondary = c.paper,
            background = c.paper, onBackground = c.ink, surface = c.paper, onSurface = c.ink,
            surfaceVariant = tint, onSurfaceVariant = c.inkMuted, surfaceContainer = tint,
            surfaceContainerHigh = tint, surfaceContainerLow = tint, outline = c.rule,
            outlineVariant = c.rule.copy(alpha = 0.3f), error = c.accent,
            primaryContainer = c.accent.copy(alpha = 0.12f).compositeOver(c.paper), onPrimaryContainer = c.ink,
            inverseSurface = c.ink, inverseOnSurface = c.paper,
        )
    }
    val base = Typography()
    val body = theme.type.body.fontFamily
    val display = theme.type.leadHeadline.fontFamily
    val typography = Typography(
        headlineSmall = base.headlineSmall.copy(fontFamily = display, fontWeight = FontWeight.Bold),
        titleLarge = base.titleLarge.copy(fontFamily = display, fontWeight = FontWeight.Bold),
        titleMedium = base.titleMedium.copy(fontFamily = body, fontWeight = FontWeight.SemiBold),
        titleSmall = base.titleSmall.copy(fontFamily = body, fontWeight = FontWeight.SemiBold),
        bodyLarge = base.bodyLarge.copy(fontFamily = body),
        bodyMedium = base.bodyMedium.copy(fontFamily = body),
        bodySmall = base.bodySmall.copy(fontFamily = body),
        labelLarge = base.labelLarge.copy(fontFamily = body, fontWeight = FontWeight.SemiBold),
        labelMedium = base.labelMedium.copy(fontFamily = body),
        labelSmall = base.labelSmall.copy(fontFamily = body),
    )
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}
