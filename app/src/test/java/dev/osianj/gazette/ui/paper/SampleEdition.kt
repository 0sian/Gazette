package dev.osianj.gazette.ui.paper

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.ui.graphics.asImageBitmap
import dev.osianj.gazette.engine.EngineArticle
import dev.osianj.gazette.engine.EngineInput
import dev.osianj.gazette.engine.ImageInfo
import dev.osianj.gazette.engine.LayoutConfig
import dev.osianj.gazette.engine.LayoutEngine
import dev.osianj.gazette.engine.RankedFeed
import dev.osianj.gazette.engine.SectionSpec
import java.time.LocalDate
import kotlin.random.Random

/** A fictional edition (made-up feeds and stories, generated pictures) for screenshots. */
object SampleEdition {
    const val NOW = 1_796_806_800_000L // a Tuesday morning
    private const val HOUR = 3_600_000L

    private val feeds = mapOf(
        1L to "The Circuit", 2L to "Byte Weekly", 3L to "Open Source Digest", 4L to "Silicon Ledger",
        5L to "Gadget Notes", 6L to "Dev Dispatch", 7L to "Market Morning", 8L to "The Ledger Line",
        9L to "Pound & Pence",
    )

    private data class Story(val feed: Long, val hoursAgo: Double, val title: String, val summary: String, val image: Boolean = true)

    private val stories = listOf(
        Story(1, 1.0, "Lumen unveils a laptop chip that sips power and still outruns last year's flagship",
            "The Lumen L4 pairs eight performance cores with a redesigned memory controller. Early benchmarks suggest battery life gains of a third over its predecessor, though the company has yet to say when machines will ship or what they will cost. Rivals are expected to answer before spring."),
        Story(1, 4.0, "Inside the race to build a repairable phone",
            "Three small manufacturers are betting that screws, not glue, will win back buyers tired of short-lived devices."),
        Story(2, 1.5, "Browser makers agree on a shared standard for passkeys across devices",
            "The agreement means a passkey saved on one platform could finally be used on another without a workaround."),
        Story(2, 3.0, "Why your smart thermostat might be the weakest link at home",
            "Researchers found that a third of popular models accept firmware updates without checking where they came from."),
        Story(2, 6.0, "A field guide to keyboard switches", "Linear, tactile or clicky: what actually changes when you type.", image = false),
        Story(3, 2.0, "Volunteer maintainers of a core compression library ask companies to chip in",
            "The project, which ships in billions of devices, is run by four people in their spare time.", image = false),
        Story(3, 5.0, "Open mapping project passes ten million contributors",
            "Edits now arrive at a rate of one every two seconds, the foundation said."),
        Story(4, 2.5, "Chip foundry posts record quarter on demand for AI accelerators", "Revenue rose 41% year on year.", image = false),
        Story(4, 7.0, "Memory prices expected to climb into the new year", "Analysts point to tight supply.", image = false),
        Story(4, 8.0, "Startup raises funds for low-power edge processors", "The round was led by existing investors.", image = false),
        Story(5, 3.5, "Hands-on with a pocket e-reader that folds like a wallet", "It weighs less than a deck of cards.", image = false),
        Story(5, 9.0, "The best budget headphones we tested this year", "Six pairs under £60 that sound better than they should.", image = false),
        Story(5, 10.0, "Smart rings, reviewed", "Do you really need to track your sleep from your finger?", image = false),
        Story(6, 4.5, "A gentle introduction to structured concurrency", "Cancel things properly, and sleep better.", image = false),
        Story(6, 11.0, "Ten years of the same build tool: a retrospective", "What stuck and what we would change.", image = false),
        Story(6, 12.0, "Writing a tiny database in a weekend", "Pages, a B-tree and a lot of coffee.", image = false),
        Story(7, 1.2, "Shares edge higher as investors await inflation figures",
            "London's leading index opened slightly up, with housebuilders and retailers leading the gains ahead of Wednesday's data."),
        Story(7, 5.0, "Oil slips on signs of easing supply concerns",
            "Brent crude fell below $70 a barrel for the first time in a month."),
        Story(8, 2.2, "Building societies trim mortgage rates for first-time buyers",
            "Several lenders cut their five-year fixed deals by up to a quarter of a point overnight."),
        Story(8, 6.5, "What the pension changes mean for the self-employed", "A plain-English guide to the new rules.", image = false),
        Story(9, 3.2, "Supermarket price war spreads to own-brand staples", "Bread, milk and eggs are the new battleground.", image = false),
        Story(9, 8.5, "How to read your energy bill", "Standing charges, unit rates and what you can actually change.", image = false),
    )

    fun build(pageUnits: Int = 17, config: LayoutConfig = LayoutConfig(pageUnits = pageUnits)): EditionUi {
        val articles = stories.mapIndexed { i, s ->
            EngineArticle(
                id = i + 1L,
                feedId = s.feed,
                title = s.title,
                summary = s.summary,
                canonicalUrl = "sample.example/${i + 1}",
                publishedAt = NOW - (s.hoursAgo * HOUR).toLong(),
                image = if (s.image) ImageInfo("generated://$i", 1600, 1000) else null,
            )
        }
        val input = EngineInput(
            sections = listOf(
                SectionSpec(10, "Technology", (1L..6L).mapIndexed { r, f -> RankedFeed(f, r + 1) }),
                SectionSpec(20, "Money", (7L..9L).mapIndexed { r, f -> RankedFeed(f, r + 1) }),
            ),
            articles = articles,
            now = NOW,
            windowStart = NOW - 24 * HOUR,
        )
        val layout = LayoutEngine(config).layout(input)
        val ui = articles.associate { a ->
            a.id to ArticleUi(
                id = a.id,
                feedId = a.feedId,
                feedTitle = feeds.getValue(a.feedId),
                title = a.title,
                summary = a.summary,
                url = "https://sample.example/${a.id}",
                author = null,
                publishedAt = a.publishedAt,
                image = a.image?.let { picture(a.id.toInt()).asImageBitmap() },
            )
        }
        return EditionUi(
            date = LocalDate.of(2026, 12, 8),
            layout = layout,
            articles = ui,
            generatedAt = NOW,
            number = 214,
            feedCount = layout.slots.map { it.feedId }.distinct().size,
        )
    }

    /** A simple generated "photo": sky gradient, hills and a sun. */
    internal fun picture(seed: Int): Bitmap {
        val w = 800
        val h = 500
        val rnd = Random(seed)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val hue = rnd.nextFloat() * 360f
        val sky = android.graphics.Color.HSVToColor(floatArrayOf(hue, 0.35f, 0.85f))
        val skyLow = android.graphics.Color.HSVToColor(floatArrayOf((hue + 30) % 360, 0.25f, 0.97f))
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { shader = LinearGradient(0f, 0f, 0f, h.toFloat(), sky, skyLow, Shader.TileMode.CLAMP) })
        c.drawCircle(w * (0.2f + rnd.nextFloat() * 0.6f), h * 0.32f, 46f, Paint().apply { color = 0xFFFFF4D6.toInt(); isAntiAlias = true })
        repeat(3) { layer ->
            val p = android.graphics.Path()
            p.moveTo(0f, h.toFloat())
            var x = 0f
            while (x <= w) {
                p.lineTo(x, h * (0.55f + layer * 0.12f) + rnd.nextFloat() * 50f)
                x += 80f
            }
            p.lineTo(w.toFloat(), h.toFloat())
            p.close()
            val v = 0.55f - layer * 0.17f
            c.drawPath(p, Paint().apply { color = android.graphics.Color.HSVToColor(floatArrayOf((hue + 120) % 360, 0.3f, v)); isAntiAlias = true })
        }
        return bmp
    }
}
