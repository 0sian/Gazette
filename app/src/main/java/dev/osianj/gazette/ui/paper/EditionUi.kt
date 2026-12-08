package dev.osianj.gazette.ui.paper

import androidx.compose.runtime.Immutable
import dev.osianj.gazette.engine.EditionLayout
import java.time.LocalDate

/** Everything the paper needs to draw one story. */
@Immutable
data class ArticleUi(
    val id: Long,
    val feedId: Long,
    val feedTitle: String,
    val title: String,
    val summary: String,
    val url: String,
    val author: String?,
    val publishedAt: Long,
    /** Anything Coil can load (URL string, File), or an ImageBitmap; null for none. */
    val image: Any?,
)

/** One edition, ready to render. */
@Immutable
data class EditionUi(
    val date: LocalDate,
    val layout: EditionLayout,
    val articles: Map<Long, ArticleUi>,
    val generatedAt: Long,
    /** Running count of editions, printed in the masthead. */
    val number: Int,
    val feedCount: Int,
    /** The stored edition this was loaded from; 0 for previews. */
    val editionId: Long = 0,
) {
    val storyCount: Int get() = layout.slots.size
    val sectionCount: Int get() = layout.storyPages.mapNotNull { it.pageId }.distinct().size
}
