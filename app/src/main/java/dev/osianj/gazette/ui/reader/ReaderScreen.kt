package dev.osianj.gazette.ui.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.osianj.gazette.fetch.UrlNormalizer
import dev.osianj.gazette.reader.ReaderBlock
import dev.osianj.gazette.reader.ReaderState
import dev.osianj.gazette.reader.ReaderStory
import dev.osianj.gazette.reader.RichText
import dev.osianj.gazette.reader.SpanStyle as ReaderSpan
import dev.osianj.gazette.ui.paper.Rule
import dev.osianj.gazette.ui.paper.StoryImage
import dev.osianj.gazette.ui.theme.Paper
import dev.osianj.gazette.ui.theme.paperBackground
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One story, set as a single column of newsprint. */
@Composable
fun ReaderScreen(
    state: ReaderState,
    onBack: () -> Unit,
    onOpenOriginal: (String) -> Unit,
    onShare: (ReaderStory) -> Unit,
) {
    val colors = Paper.colors
    Box(Modifier.fillMaxSize().paperBackground()) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .windowInsetsPadding(WindowInsets.safeDrawing),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val story = (state as? ReaderState.Ready)?.story ?: (state as? ReaderState.Unavailable)?.story
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back to the paper", tint = colors.ink)
                }
                Spacer(Modifier.weight(1f))
                if (story != null) {
                    IconButton(onClick = { onShare(story) }) {
                        Icon(Icons.Rounded.Share, contentDescription = "Share", tint = colors.ink)
                    }
                }
            }
            Column(
                Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp)
                    .padding(bottom = 48.dp),
            ) {
                when (state) {
                    ReaderState.Loading -> Note("Fetching the story…")
                    ReaderState.Missing -> Note("This story is no longer in the archive.")
                    is ReaderState.Ready -> {
                        StoryHeader(state.story)
                        SelectionContainer { Column { state.blocks.forEach { Block(it) } } }
                        Footer(state.story, onOpenOriginal, note = null)
                    }
                    is ReaderState.Unavailable -> {
                        StoryHeader(state.story)
                        if (state.story.summary.isNotBlank()) Paragraph(AnnotatedString(state.story.summary))
                        Footer(
                            state.story,
                            onOpenOriginal,
                            note = "Gazette couldn't make a clean copy of this story. It may be behind a paywall, " +
                                "or need a connection to fetch.",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StoryHeader(story: ReaderStory) {
    val locale = LocalLocale.current.platformLocale
    val type = Paper.type
    val colors = Paper.colors
    BasicText(
        "${story.feedTitle.uppercase(locale)}  ·  ${printedAt(story.publishedAt, locale)}",
        style = type.kicker.copy(color = colors.accent),
    )
    Spacer(Modifier.height(10.dp))
    BasicText(
        story.title,
        style = type.leadHeadline.copy(color = colors.ink, fontSize = 30.sp, lineHeight = 35.sp),
        modifier = Modifier.semantics { heading() },
    )
    story.byline?.let {
        Spacer(Modifier.height(10.dp))
        BasicText("By $it", style = type.body.copy(color = colors.inkMuted, fontStyle = FontStyle.Italic, fontSize = 15.sp))
    }
    Spacer(Modifier.height(14.dp))
    Rule(1.dp)
    Spacer(Modifier.height(16.dp))
    val image = story.image
    if (image != null) {
        val ratio = if ((story.imageWidth ?: 0) > 0 && (story.imageHeight ?: 0) > 0) story.imageWidth!!.toFloat() / story.imageHeight!! else 1.6f
        StoryImage(image, Modifier.fillMaxWidth().aspectRatio(ratio.coerceIn(0.75f, 2.4f)))
        Spacer(Modifier.height(18.dp))
    }
}

private fun bodyStyle(base: TextStyle) = base.copy(fontSize = 18.sp, lineHeight = 29.sp)

@Composable
private fun Paragraph(text: AnnotatedString, style: TextStyle = bodyStyle(Paper.type.body)) {
    BasicText(text, style = style.copy(color = Paper.colors.ink), modifier = Modifier.padding(bottom = 16.dp))
}

@Composable
private fun Block(block: ReaderBlock) {
    val type = Paper.type
    val colors = Paper.colors
    when (block) {
        is ReaderBlock.Paragraph -> Paragraph(rich(block.text))
        is ReaderBlock.Heading -> BasicText(
            block.text,
            style = type.secondaryHeadline.copy(color = colors.ink, fontSize = 22.sp, lineHeight = 27.sp),
            modifier = Modifier.padding(top = 10.dp, bottom = 12.dp).semantics { heading() },
        )
        is ReaderBlock.Quote -> Row(Modifier.height(IntrinsicSize.Min).padding(top = 6.dp, bottom = 18.dp)) {
            Box(Modifier.width(3.dp).fillMaxHeight().background(colors.accent))
            Spacer(Modifier.width(14.dp))
            BasicText(
                rich(block.text),
                style = bodyStyle(type.body).copy(color = colors.ink, fontStyle = FontStyle.Italic, fontSize = 19.sp),
            )
        }
        is ReaderBlock.ListItem -> Row(Modifier.padding(start = 6.dp, bottom = 10.dp)) {
            BasicText(block.marker, style = bodyStyle(type.body).copy(color = colors.inkMuted), modifier = Modifier.width(26.dp))
            BasicText(rich(block.text), style = bodyStyle(type.body).copy(color = colors.ink))
        }
        is ReaderBlock.Code -> BasicText(
            block.text,
            style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 14.sp, lineHeight = 20.sp, color = colors.ink),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp)
                .background(colors.rule.copy(alpha = 0.12f))
                .padding(12.dp),
        )
    }
}

@Composable
private fun rich(text: RichText): AnnotatedString {
    val colors = Paper.colors
    return remember(text, colors) {
        buildAnnotatedString {
            append(text.text)
            text.spans.forEach { span ->
                when (span.style) {
                    ReaderSpan.BOLD -> addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), span.start, span.end)
                    ReaderSpan.ITALIC -> addStyle(SpanStyle(fontStyle = FontStyle.Italic), span.start, span.end)
                    ReaderSpan.CODE -> addStyle(SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 0.9.em), span.start, span.end)
                    ReaderSpan.LINK -> span.url?.let { url ->
                        addLink(
                            LinkAnnotation.Url(
                                url,
                                TextLinkStyles(SpanStyle(color = colors.accent, textDecoration = TextDecoration.Underline)),
                            ),
                            span.start,
                            span.end,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Footer(story: ReaderStory, onOpenOriginal: (String) -> Unit, note: String?) {
    val type = Paper.type
    val colors = Paper.colors
    Spacer(Modifier.height(12.dp))
    note?.let {
        BasicText(it, style = type.body.copy(color = colors.inkMuted, fontStyle = FontStyle.Italic))
        Spacer(Modifier.height(16.dp))
    }
    Rule(1.dp)
    val host = UrlNormalizer.displayHost(story.url)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClickLabel = "Open in browser") { onOpenOriginal(story.url) }
            .padding(vertical = 16.dp),
        horizontalArrangement = Arrangement.Center,
    ) {
        BasicText(
            "Read the original at $host  →",
            style = type.kicker.copy(color = colors.ink, fontSize = 13.sp, letterSpacing = 0.06.em),
        )
    }
    Rule(1.dp)
}

@Composable
private fun Note(text: String) {
    Spacer(Modifier.height(120.dp))
    BasicText(text, style = Paper.type.body.copy(color = Paper.colors.inkMuted, fontStyle = FontStyle.Italic, fontSize = 17.sp))
}

private fun printedAt(millis: Long, locale: Locale): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofPattern("EEE d MMM, HH:mm", locale))
