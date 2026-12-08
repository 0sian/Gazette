package dev.osianj.gazette

import android.content.Context
import com.prof18.rssparser.RssParserBuilder
import dev.osianj.gazette.data.FeedRepository
import dev.osianj.gazette.data.GazettePrefs
import dev.osianj.gazette.data.db.GazetteDatabase
import dev.osianj.gazette.edition.EditionBuilder
import dev.osianj.gazette.edition.EditionScheduler
import dev.osianj.gazette.edition.EditionStore
import dev.osianj.gazette.fetch.FeedFetcher
import dev.osianj.gazette.fetch.ImageFetcher
import dev.osianj.gazette.fetch.NetworkStatus
import dev.osianj.gazette.reader.ReaderExtractor
import dev.osianj.gazette.reader.ReaderRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import dev.osianj.gazette.fetch.FeedParser

/** Manual dependency graph; one instance lives on [GazetteApp]. */
class AppContainer(context: Context) {
    val database: GazetteDatabase = GazetteDatabase.build(context)
    val httpClient = FeedFetcher.defaultClient()
    val feedFetcher = FeedFetcher(httpClient)
    val feedParser = FeedParser(RssParserBuilder(callFactory = httpClient).build())
    val feedRepository = FeedRepository(database, feedFetcher, feedParser)
    val prefs = GazettePrefs(context)
    val imageFetcher = ImageFetcher(httpClient)
    val editionBuilder = EditionBuilder(database, feedRepository, imageFetcher, context.filesDir)
    val editionStore = EditionStore(database, context.filesDir)
    val editionScheduler = EditionScheduler(context)
    val networkStatus = NetworkStatus(context)
    val reader = ReaderRepository(database, ReaderExtractor(httpClient), context.filesDir, networkStatus::isUnmetered)
    /** For work that should outlive a screen, such as fetching clean copies after an edition is set. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
}
