package dev.osianj.gazette.ui.paper

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import kotlin.math.ceil
import androidx.compose.runtime.remember
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import dev.osianj.gazette.engine.Slot
import dev.osianj.gazette.engine.Template
import dev.osianj.gazette.ui.theme.Paper
import java.util.Locale
import java.util.concurrent.TimeUnit

/** Draws one slot in its template, filling the space it's given. */
@Composable
fun StorySlot(
    slot: Slot,
    article: ArticleUi,
    now: Long,
    onOpen: (ArticleUi) -> Unit,
    modifier: Modifier = Modifier,
    wide: Boolean = false,
    /** A large-print edition: full-width stories keep the whole row for their headline. */
    largePrint: Boolean = false,
) {
    val clickable = modifier
        .clipToBounds()
        .semantics(mergeDescendants = true) {}
        .clickable(onClickLabel = "Read story", role = Role.Button) { onOpen(article) }
    when {
        slot.template.isLead -> LeadStory(slot, article, now, clickable)
        slot.template.isSecondary && wide -> WideSecondaryStory(slot, article, now, clickable, picture = !largePrint)
        slot.template.isSecondary -> SecondaryStory(slot, article, now, clickable)
        else -> BriefStory(article, clickable)
    }
}

@Composable
private fun LeadStory(slot: Slot, article: ArticleUi, now: Long, modifier: Modifier) {
    val type = Paper.type
    val colors = Paper.colors
    Column(modifier.fillMaxSize().padding(vertical = 8.dp)) {
        Kicker(article, slot, now)
        Spacer(Modifier.height(4.dp))
        if (slot.template == Template.LEAD_IMAGE) {
            BasicText(
                article.title,
                style = type.leadHeadline.copy(color = colors.ink),
                // The picture below shrinks to make room before the headline is cut.
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            PictureThenText(article.image, article.summary, type.body, Modifier.fillMaxWidth().weight(1f))
        } else {
            // Text-led: a bigger headline and the summary set in two columns.
            BasicText(
                article.title,
                style = type.leadHeadline.copy(color = colors.ink, fontSize = type.leadHeadline.fontSize * 1.22f, lineHeight = type.leadHeadline.lineHeight * 1.2f),
                maxLines = 5,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(10.dp))
            TwoColumnText(article.summary, Modifier.fillMaxWidth().weight(1f))
        }
    }
}

@Composable
private fun SecondaryStory(slot: Slot, article: ArticleUi, now: Long, modifier: Modifier) {
    val type = Paper.type
    val colors = Paper.colors
    Column(modifier.fillMaxSize().padding(vertical = 8.dp)) {
        if (slot.template == Template.SECONDARY_IMAGE) {
            // A fixed share of the slot, so side-by-side stories line up whatever their headlines.
            StoryImage(article.image, Modifier.fillMaxWidth().fillMaxHeight(SECONDARY_PICTURE_SHARE))
            Spacer(Modifier.height(6.dp))
        }
        Kicker(article, slot, now)
        Spacer(Modifier.height(3.dp))
        BasicText(
            article.title,
            style = type.secondaryHeadline.copy(color = colors.ink),
            // The summary below gives way first; a headline is only cut when nothing else is left.
            maxLines = 5,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(4.dp))
        FitText(
            article.summary,
            type.body.copy(fontSize = type.body.fontSize * 0.93f, lineHeight = type.body.lineHeight * 0.93f),
            colors.ink,
            Modifier.fillMaxWidth().weight(1f),
        )
    }
}

private const val SECONDARY_PICTURE_SHARE = 0.36f

@Composable
private fun WideSecondaryStory(slot: Slot, article: ArticleUi, now: Long, modifier: Modifier, picture: Boolean = true) {
    val type = Paper.type
    val colors = Paper.colors
    Row(modifier.fillMaxSize().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val showPicture = picture && slot.template == Template.SECONDARY_IMAGE
        if (showPicture) {
            StoryImage(article.image, Modifier.weight(0.8f).fillMaxHeight())
        }
        Column(Modifier.weight(if (showPicture) 1.2f else 1f).fillMaxHeight()) {
            Kicker(article, slot, now)
            Spacer(Modifier.height(3.dp))
            BasicText(article.title, style = type.secondaryHeadline.copy(color = colors.ink), maxLines = 6, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            FitText(article.summary, type.briefBody, colors.ink, Modifier.fillMaxWidth().weight(1f))
        }
    }
}

@Composable
private fun BriefStory(article: ArticleUi, modifier: Modifier) {
    val locale = LocalLocale.current.platformLocale
    val type = Paper.type
    val colors = Paper.colors
    Column(modifier.fillMaxSize().padding(vertical = 6.dp)) {
        BasicText(
            buildAnnotatedString {
                withStyle(SpanStyle(color = colors.inkMuted, fontSize = 10.sp, letterSpacing = 0.08.sp)) {
                    append(article.feedTitle.uppercase(locale))
                    append("  ")
                }
                append(article.title)
            },
            style = type.briefHeadline.copy(color = colors.ink),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        FitText(article.summary, type.briefBody, colors.inkMuted, Modifier.fillMaxWidth().weight(1f), maxLines = 1)
    }
}

/** Feed name and age, plus a "Breaking" flag where promoted. The feed name gives way first. */
@Composable
private fun Kicker(article: ArticleUi, slot: Slot, now: Long) {
    val locale = LocalLocale.current.platformLocale
    val style = Paper.type.kicker.copy(color = Paper.colors.inkMuted).capScale(LocalDensity.current.fontScale)
    Row {
        if (slot.breaking) {
            BasicText("BREAKING  ·  ", style = style.copy(color = Paper.colors.accent), maxLines = 1)
        }
        BasicText(
            article.feedTitle.uppercase(locale),
            style = style,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        BasicText("  ·  " + ago(article.publishedAt, now).uppercase(locale), style = style, maxLines = 1)
    }
}

/**
 * A picture with its summary underneath. The summary takes the whole lines it needs (up to
 * [maxTextShare] of the height) and the picture takes everything else, so a short summary
 * means a bigger picture rather than an empty band.
 */
@Composable
private fun PictureThenText(image: Any?, text: String, style: TextStyle, modifier: Modifier, maxTextShare: Float = 0.45f) {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val gap = 8.dp
    BoxWithConstraints(modifier) {
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val textPx = remember(text, style, width, height) {
            if (text.isBlank() || width <= 0 || height <= 0) return@remember 0
            val result = measurer.measure(text, style, constraints = Constraints(maxWidth = width))
            val cap = height * maxTextShare
            var bottom = 0f
            for (line in 0 until result.lineCount) {
                val b = result.getLineBottom(line)
                if (b > cap) break
                bottom = b
            }
            ceil(bottom).toInt()
        }
        Column(Modifier.fillMaxSize()) {
            StoryImage(image, Modifier.fillMaxWidth().weight(1f))
            if (textPx > 0) {
                Spacer(Modifier.height(gap))
                FitText(text, style, Paper.colors.ink, Modifier.fillMaxWidth().height(with(density) { textPx.toDp() }))
            }
        }
    }
}

/** Splits the summary across two columns at a word boundary near the middle. */
@Composable
private fun TwoColumnText(text: String, modifier: Modifier) {
    val type = Paper.type
    val colors = Paper.colors
    val style = type.body.copy(fontSize = type.body.fontSize * 1.05f, lineHeight = type.body.lineHeight * 1.05f)
    if (text.length < 160) {
        FitText(text, style, colors.ink, modifier)
        return
    }
    val mid = text.indexOf(' ', text.length / 2).takeIf { it > 0 } ?: (text.length / 2)
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(0.dp)) {
        FitText(text.substring(0, mid), style, colors.ink, Modifier.weight(1f).fillMaxHeight())
        ColumnRule(Modifier.padding(horizontal = 10.dp))
        FitText(text.substring(mid + 1), style, colors.ink, Modifier.weight(1f).fillMaxHeight())
    }
}

@Composable
fun StoryImage(model: Any?, modifier: Modifier) {
    // Slightly muted, as if printed on newsprint.
    val newsprint = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0.82f) })
    val boxed = modifier.clipToBounds().background(Paper.colors.rule.copy(alpha = 0.08f))
    when (model) {
        null -> Box(boxed)
        is ImageBitmap -> Image(model, contentDescription = null, modifier = boxed, contentScale = ContentScale.Crop, colorFilter = newsprint)
        else -> AsyncImage(model = model, contentDescription = null, modifier = boxed, contentScale = ContentScale.Crop, colorFilter = newsprint)
    }
}

@Composable
fun ColumnRule(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxHeight().width(0.75.dp).background(Paper.colors.rule.copy(alpha = 0.55f)))
}

fun ago(publishedAt: Long, now: Long): String {
    val minutes = TimeUnit.MILLISECONDS.toMinutes(now - publishedAt)
    return when {
        minutes < 1 -> "just now"
        minutes < 60 -> "${minutes}m ago"
        minutes < 24 * 60 -> "${minutes / 60}h ago"
        minutes < 48 * 60 -> "yesterday"
        else -> "${minutes / (24 * 60)} days ago"
    }
}
