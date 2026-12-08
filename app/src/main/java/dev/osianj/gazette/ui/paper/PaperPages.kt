package dev.osianj.gazette.ui.paper

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.osianj.gazette.engine.LaidOutPage
import dev.osianj.gazette.engine.PageKind
import dev.osianj.gazette.ui.plural
import dev.osianj.gazette.ui.theme.Paper
import dev.osianj.gazette.ui.theme.paperBackground
import java.time.format.DateTimeFormatter
import java.util.Locale

const val MASTHEAD_TITLE = "The Gazette"

private val PageMargin = 18.dp
private val HeaderHeight = 30.dp
private val FolioHeight = 26.dp

/** A page of stories. The unit grid fills whatever height is left after header and folio. */
@Composable
fun StoryPage(
    edition: EditionUi,
    page: LaidOutPage,
    pageNumber: Int,
    now: Long,
    onOpen: (ArticleUi) -> Unit,
    modifier: Modifier = Modifier,
) {
    val front = page.kind == PageKind.FRONT
    Column(
        modifier
            .fillMaxSize()
            .paperBackground()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = PageMargin),
    ) {
        if (!front) SectionHeader(page)
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val totalUnits = edition.layout.pageUnits.toFloat()
            val unit = maxHeight / totalUnits
            Column(Modifier.fillMaxSize()) {
                if (front) {
                    Masthead(edition, page.sectionName, Modifier.height(unit * edition.layout.mastheadUnits))
                }
                PageGrid(edition, page, unit, now, onOpen, Modifier.fillMaxWidth().weight(1f))
            }
        }
        Folio(pageNumber, page.sectionName, edition)
    }
}

@Composable
private fun PageGrid(
    edition: EditionUi,
    page: LaidOutPage,
    unit: Dp,
    now: Long,
    onOpen: (ArticleUi) -> Unit,
    modifier: Modifier,
) {
    val rows = PageRows.arrange(page, edition.layout, singleColumn = PageRows.isLargePrint(edition.layout))
    val used = rows.sumOf { it.units }.coerceAtLeast(1)
    // A nearly full page stretches its rows to the bottom; a sparse one keeps natural sizes.
    val stretch = if (used >= page.capacity * 0.8f) page.capacity.toFloat() / used else 1f
    val rule = Paper.colors.rule
    Column(modifier) {
        rows.forEachIndexed { index, row ->
            val rowModifier = Modifier
                .fillMaxWidth()
                .height(unit * row.units * stretch)
                .drawBehind {
                    // A rule above every row; a heavier one under the masthead.
                    val weight = if (index == 0) 1.5.dp.toPx() else 0.75.dp.toPx()
                    drawLine(rule.copy(alpha = if (index == 0) 0.9f else 0.55f), Offset(0f, 0f), Offset(size.width, 0f), weight)
                }
            PageRowView(row, edition, now, onOpen, rowModifier)
        }
        if (stretch == 1f && used < page.capacity) {
            Spacer(Modifier.weight(1f))
            Ornament(Modifier.fillMaxWidth().padding(bottom = 6.dp))
        }
    }
}

@Composable
private fun PageRowView(row: PageRow, edition: EditionUi, now: Long, onOpen: (ArticleUi) -> Unit, modifier: Modifier) {
    val largePrint = PageRows.isLargePrint(edition.layout)
    @Composable
    fun slot(s: dev.osianj.gazette.engine.Slot, m: Modifier, wide: Boolean = false) {
        val article = edition.articles[s.articleId] ?: return
        StorySlot(s, article, now, onOpen, m, wide, largePrint)
    }
    when (row) {
        is PageRow.Lead -> slot(row.slot, modifier)
        is PageRow.WideSecondary -> slot(row.slot, modifier, wide = true)
        is PageRow.WideBrief -> slot(row.slot, modifier)
        is PageRow.SecondaryPair -> Row(modifier) {
            slot(row.left, Modifier.weight(1f).fillMaxHeight())
            ColumnRule(Modifier.padding(horizontal = 9.dp, vertical = 8.dp))
            slot(row.right, Modifier.weight(1f).fillMaxHeight())
        }
        is PageRow.BriefPair -> Row(modifier) {
            slot(row.left, Modifier.weight(1f).fillMaxHeight())
            ColumnRule(Modifier.padding(horizontal = 9.dp, vertical = 6.dp))
            slot(row.right, Modifier.weight(1f).fillMaxHeight())
        }
        is PageRow.SecondaryBesideBriefs -> Row(modifier) {
            slot(row.secondary, Modifier.weight(1f).fillMaxHeight())
            ColumnRule(Modifier.padding(horizontal = 9.dp, vertical = 8.dp))
            Column(Modifier.weight(1f).fillMaxHeight()) {
                row.briefs.forEachIndexed { i, brief ->
                    val divider = Paper.colors.rule
                    slot(
                        brief,
                        Modifier.fillMaxWidth().weight(1f).drawBehind {
                            if (i > 0) drawLine(divider.copy(alpha = 0.35f), Offset(0f, 0f), Offset(size.width, 0f), 0.5.dp.toPx())
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun Masthead(edition: EditionUi, sectionName: String?, modifier: Modifier = Modifier) {
    val locale = LocalLocale.current.platformLocale
    val type = Paper.type
    val colors = Paper.colors
    // The nameplate is artwork: it keeps its size whatever the font scale.
    val fontScale = LocalDensity.current.fontScale
    val date = edition.date.format(DateTimeFormatter.ofPattern(if (fontScale > SHORT_DATE_SCALE) "EEE d MMM yyyy" else "EEEE d MMMM yyyy", locale))
    val nameplate = type.masthead.copy(
        color = colors.ink,
        fontSize = type.masthead.fontSize / fontScale,
        lineHeight = type.masthead.lineHeight / fontScale,
        textAlign = TextAlign.Center,
    )
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.Center) {
        Rule(2.dp)
        Spacer(Modifier.height(2.dp))
        Rule(0.75.dp)
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            BasicText(MASTHEAD_TITLE, style = nameplate, maxLines = 1, modifier = Modifier.semantics { heading() })
        }
        Rule(0.75.dp)
        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            val small = type.dateline.copy(color = colors.ink).capScale(fontScale)
            BasicText("No. ${edition.number}", style = small, modifier = Modifier.weight(1f))
            // The short date leaves room for longer section names.
            val shortDate = fontScale > SHORT_DATE_SCALE
            BasicText(date.uppercase(locale), style = small.copy(textAlign = TextAlign.Center), modifier = Modifier.weight(if (shortDate) 1.7f else 2.4f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicText(
                (sectionName ?: "").uppercase(locale),
                style = small.copy(textAlign = TextAlign.End),
                modifier = Modifier.weight(if (shortDate) 1.5f else 1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Rule(0.75.dp)
    }
}

/** Above this font scale the dateline and folio use short dates ("Tue 8 Dec 2026") so they fit. */
private const val SHORT_DATE_SCALE = 1.15f

/** Small labels (dateline, folio, source lines) grow with the system font only up to this. */
private const val LABEL_MAX_SCALE = 1.3f

/**
 * Caps how far a small label grows with the system font size. Body text and headlines always
 * follow the setting; these one-line labels would otherwise be cut to "BYT…".
 */
fun TextStyle.capScale(fontScale: Float, max: Float = LABEL_MAX_SCALE): TextStyle =
    if (fontScale <= max) this else copy(fontSize = fontSize * (max / fontScale))

@Composable
private fun SectionHeader(page: LaidOutPage) {
    val locale = LocalLocale.current.platformLocale
    val type = Paper.type
    val colors = Paper.colors
    val name = (page.sectionName ?: "").uppercase(locale)
    Column(Modifier.fillMaxWidth().height(HeaderHeight), verticalArrangement = Arrangement.Bottom) {
        Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.padding(bottom = 4.dp)) {
            BasicText(name, style = type.sectionLabel.copy(color = colors.ink), modifier = Modifier.semantics { heading() })
            if (page.kind == PageKind.CONTINUATION) {
                BasicText("  CONTINUED", style = type.sectionLabel.copy(color = colors.inkMuted, fontWeight = null))
            }
        }
    }
}

@Composable
private fun Folio(pageNumber: Int, sectionName: String?, edition: EditionUi) {
    val locale = LocalLocale.current.platformLocale
    val type = Paper.type
    val colors = Paper.colors
    val short = LocalDensity.current.fontScale > SHORT_DATE_SCALE
    val date = edition.date.format(DateTimeFormatter.ofPattern(if (short) "d MMM yyyy" else "d MMMM yyyy", locale))
    Column(Modifier.fillMaxWidth().height(FolioHeight)) {
        Rule(0.75.dp)
        Row(Modifier.fillMaxWidth().weight(1f), verticalAlignment = Alignment.CenterVertically) {
            val style = type.folio.copy(color = colors.inkMuted).capScale(LocalDensity.current.fontScale)
            BasicText("$pageNumber", style = style.copy(color = colors.ink))
            BasicText(
                "  ·  ${MASTHEAD_TITLE.uppercase(locale)}  ·  ${date.uppercase(locale)}",
                style = style,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            sectionName?.let { BasicText(it.uppercase(locale), style = style, maxLines = 1) }
        }
    }
}

/** The back page: the edition is finite, and this is where it ends. */
@Composable
fun EndPage(edition: EditionUi, modifier: Modifier = Modifier) {
    val type = Paper.type
    val colors = Paper.colors
    Column(
        modifier
            .fillMaxSize()
            .paperBackground()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = PageMargin * 2),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Rule(2.dp)
        Spacer(Modifier.height(28.dp))
        BasicText(
            "That's today's paper.",
            style = type.endTitle.copy(color = colors.ink, textAlign = TextAlign.Center),
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(16.dp))
        val stories = edition.storyCount
        val sections = edition.sectionCount
        BasicText(
            "$stories ${plural(stories, "story", "stories")} from ${edition.feedCount} " +
                "${plural(edition.feedCount, "feed")}, in $sections ${plural(sections, "section")}.",
            style = type.body.copy(color = colors.ink, textAlign = TextAlign.Center),
        )
        Spacer(Modifier.height(8.dp))
        BasicText(
            "Tomorrow's edition will be waiting for you in the morning.",
            style = type.body.copy(color = colors.inkMuted, textAlign = TextAlign.Center, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic),
        )
        Spacer(Modifier.height(28.dp))
        Ornament(Modifier.fillMaxWidth())
        Spacer(Modifier.height(28.dp))
        Rule(2.dp)
    }
}

@Composable
fun Ornament(modifier: Modifier = Modifier) {
    BasicText(
        "❧",
        style = Paper.type.endTitle.copy(color = Paper.colors.inkMuted, textAlign = TextAlign.Center, fontSize = Paper.type.endTitle.fontSize * 0.7f),
        modifier = modifier,
    )
}

@Composable
fun Rule(thickness: Dp, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(thickness).background(Paper.colors.rule))
}
