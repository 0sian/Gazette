package dev.osianj.gazette.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.osianj.gazette.R

/** Colours of the paper. Everything the paper UI draws comes from here. */
@Immutable
data class PaperColors(
    val paper: Color,
    val ink: Color,
    val inkMuted: Color,
    val rule: Color,
    val accent: Color,
    /** Speckle colour for the paper texture; transparent disables it. */
    val grain: Color,
    val shadow: Color,
)

/** The three type roles of the paper, from which every text style is derived. */
@Immutable
data class PaperFonts(
    val display: FontFamily,
    val body: FontFamily,
    val label: FontFamily,
)

@Immutable
data class PaperTypography(
    val masthead: TextStyle,
    val dateline: TextStyle,
    val sectionLabel: TextStyle,
    val kicker: TextStyle,
    val leadHeadline: TextStyle,
    val secondaryHeadline: TextStyle,
    val briefHeadline: TextStyle,
    val body: TextStyle,
    val briefBody: TextStyle,
    val folio: TextStyle,
    val endTitle: TextStyle,
)

@Immutable
data class PaperTheme(
    val name: String,
    val colors: PaperColors,
    val type: PaperTypography,
    val texture: Boolean = true,
)

val LocalPaperTheme = staticCompositionLocalOf { PaperThemes.Classic }

object Paper {
    val theme: PaperTheme @Composable get() = LocalPaperTheme.current
    val colors: PaperColors @Composable get() = LocalPaperTheme.current.colors
    val type: PaperTypography @Composable get() = LocalPaperTheme.current.type
}

@Composable
fun PaperThemeProvider(theme: PaperTheme, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalPaperTheme provides theme, content = content)
}

object PaperFontSets {

    @OptIn(ExperimentalTextApi::class)
    private fun variable(res: Int, weight: Int, style: FontStyle = FontStyle.Normal) = Font(
        resId = res,
        weight = FontWeight(weight),
        style = style,
        variationSettings = FontVariation.Settings(FontVariation.weight(weight)),
    )

    val PlayfairDisplay = FontFamily(
        variable(R.font.playfair_display, 400),
        variable(R.font.playfair_display, 600),
        variable(R.font.playfair_display, 700),
        variable(R.font.playfair_display, 900),
    )

    val SourceSerif = FontFamily(
        variable(R.font.source_serif, 400),
        variable(R.font.source_serif, 600),
        variable(R.font.source_serif, 700),
        variable(R.font.source_serif_italic, 400, FontStyle.Italic),
        variable(R.font.source_serif_italic, 600, FontStyle.Italic),
    )

    val Default = PaperFonts(display = PlayfairDisplay, body = SourceSerif, label = SourceSerif)
}

object PaperThemes {

    fun typography(fonts: PaperFonts): PaperTypography {
        val tight = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)
        fun display(size: TextUnit, weight: Int, lineHeight: TextUnit) = TextStyle(
            fontFamily = fonts.display,
            fontWeight = FontWeight(weight),
            fontSize = size,
            lineHeight = lineHeight,
            lineHeightStyle = tight,
        )
        return PaperTypography(
            masthead = display(46.sp, 900, 50.sp).copy(letterSpacing = (-0.01).em),
            dateline = TextStyle(fontFamily = fonts.label, fontSize = 11.sp, letterSpacing = 0.12.em, fontWeight = FontWeight(600)),
            sectionLabel = TextStyle(fontFamily = fonts.label, fontSize = 12.sp, letterSpacing = 0.22.em, fontWeight = FontWeight(700)),
            kicker = TextStyle(fontFamily = fonts.label, fontSize = 10.sp, letterSpacing = 0.1.em, fontWeight = FontWeight(600)),
            leadHeadline = display(27.sp, 700, 31.sp),
            secondaryHeadline = display(17.sp, 700, 20.sp),
            briefHeadline = TextStyle(fontFamily = fonts.body, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight(700)),
            body = TextStyle(fontFamily = fonts.body, fontSize = 14.sp, lineHeight = 19.sp),
            briefBody = TextStyle(fontFamily = fonts.body, fontSize = 12.5.sp, lineHeight = 16.sp),
            folio = TextStyle(fontFamily = fonts.label, fontSize = 10.sp, letterSpacing = 0.15.em),
            endTitle = display(34.sp, 700, 40.sp),
        )
    }

    val Classic = PaperTheme(
        name = "Classic",
        colors = PaperColors(
            paper = Color(0xFFF4EFE3),
            ink = Color(0xFF1C1A17),
            inkMuted = Color(0xFF5E584E),
            rule = Color(0xFF2B2823),
            accent = Color(0xFF9B2C1F),
            grain = Color(0xFF6B5A3E),
            shadow = Color(0xFF000000),
        ),
        type = typography(PaperFontSets.Default),
    )

    val Night = PaperTheme(
        name = "Night",
        colors = PaperColors(
            paper = Color(0xFF1E1C19),
            ink = Color(0xFFE9E3D6),
            inkMuted = Color(0xFFA9A193),
            rule = Color(0xFF8A8275),
            accent = Color(0xFFE07A5F),
            grain = Color(0xFFFFFFFF),
            shadow = Color(0xFF000000),
        ),
        type = typography(PaperFontSets.Default),
    )
}
