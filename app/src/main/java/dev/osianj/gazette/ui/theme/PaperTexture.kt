package dev.osianj.gazette.ui.theme

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import kotlin.random.Random

/**
 * Newsprint: a procedurally generated, tiled grain over the paper colour, plus a faint
 * vignette. No bitmap assets, so it works for any theme colour.
 */
@Composable
fun Modifier.paperBackground(theme: PaperTheme = Paper.theme): Modifier {
    val colors = theme.colors
    val grain = remember(colors.grain, theme.texture) {
        if (theme.texture) grainTile(colors.grain) else null
    }
    return this
        .background(colors.paper)
        .drawWithCache {
            val grainBrush = grain?.let { ShaderBrush(ImageShader(it, TileMode.Repeated, TileMode.Repeated)) }
            val vignette = Brush.radialGradient(
                0.65f to Color.Transparent,
                1f to colors.shadow.copy(alpha = 0.07f),
                center = Offset(size.width / 2, size.height / 2),
                radius = maxOf(size.width, size.height) * 0.75f,
            )
            onDrawBehind {
                grainBrush?.let { drawRect(it) }
                if (theme.texture) drawRect(vignette)
            }
        }
}

private fun grainTile(color: Color, size: Int = 192, seed: Int = 1891): ImageBitmap {
    val rnd = Random(seed)
    val base = color.toArgb() and 0x00FFFFFF
    val pixels = IntArray(size * size) {
        val r = rnd.nextFloat()
        // Mostly clear; sparse faint specks plus the occasional darker fibre.
        val alpha = when {
            r < 0.55f -> 0
            r < 0.97f -> (rnd.nextFloat() * 10).toInt()
            else -> 14 + (rnd.nextFloat() * 16).toInt()
        }
        (alpha shl 24) or base
    }
    val bitmap = android.graphics.Bitmap.createBitmap(pixels, size, size, android.graphics.Bitmap.Config.ARGB_8888)
    return bitmap.asImageBitmap()
}
