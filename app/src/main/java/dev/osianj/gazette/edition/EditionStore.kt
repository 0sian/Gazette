package dev.osianj.gazette.edition

import dev.osianj.gazette.data.db.EditionEntity
import dev.osianj.gazette.data.db.GazetteDatabase
import dev.osianj.gazette.engine.EditionCodec
import dev.osianj.gazette.ui.paper.ArticleUi
import dev.osianj.gazette.ui.paper.EditionUi
import java.io.File
import java.time.LocalDate

/** Turns a stored edition back into something the paper can show, entirely from local data. */
class EditionStore(private val db: GazetteDatabase, private val filesDir: File) {

    suspend fun load(editionId: Long): EditionUi? = db.editionDao().get(editionId)?.let { load(it) }

    suspend fun load(edition: EditionEntity): EditionUi? {
        val layout = edition.layoutJson?.let(EditionCodec::decode) ?: return null
        val articles = db.editionDao().getArticles(edition.id).associate { a ->
            a.articleId to ArticleUi(
                id = a.articleId,
                feedId = a.feedId,
                feedTitle = a.feedTitle,
                title = a.title,
                summary = a.summary,
                url = a.url,
                author = a.author,
                publishedAt = a.publishedAt,
                image = a.imagePath?.let { File(filesDir, it) }?.takeIf(File::exists),
            )
        }
        return EditionUi(
            date = LocalDate.parse(edition.date),
            layout = layout,
            articles = articles,
            generatedAt = edition.generatedAt,
            number = edition.number,
            feedCount = layout.slots.map { it.feedId }.distinct().size,
            editionId = edition.id,
        )
    }
}
