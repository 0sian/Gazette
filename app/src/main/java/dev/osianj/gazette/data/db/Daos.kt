package dev.osianj.gazette.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface PageDao {
    @Query("SELECT * FROM pages ORDER BY position")
    fun observeAll(): Flow<List<PageEntity>>

    @Query("SELECT * FROM pages ORDER BY position")
    suspend fun getAll(): List<PageEntity>

    @Query("SELECT * FROM pages WHERE id = :id")
    suspend fun get(id: Long): PageEntity?

    @Query("SELECT * FROM pages WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun findByName(name: String): PageEntity?

    @Query("SELECT COALESCE(MAX(position), 0) FROM pages")
    suspend fun maxPosition(): Int

    @Insert
    suspend fun insert(page: PageEntity): Long

    @Update
    suspend fun update(page: PageEntity)

    @Update
    suspend fun updateAll(pages: List<PageEntity>)

    @Delete
    suspend fun delete(page: PageEntity)
}

@Dao
interface FeedDao {
    @Query("SELECT * FROM feeds ORDER BY pageId, rank")
    fun observeAll(): Flow<List<FeedEntity>>

    @Query("SELECT * FROM feeds ORDER BY pageId, rank")
    suspend fun getAll(): List<FeedEntity>

    @Query("SELECT * FROM feeds WHERE enabled = 1 ORDER BY pageId, rank")
    suspend fun getEnabled(): List<FeedEntity>

    @Query("SELECT * FROM feeds WHERE pageId = :pageId ORDER BY rank")
    suspend fun getForPage(pageId: Long): List<FeedEntity>

    @Query("SELECT * FROM feeds WHERE id = :id")
    suspend fun get(id: Long): FeedEntity?

    @Query("SELECT * FROM feeds WHERE url = :url LIMIT 1")
    suspend fun findByUrl(url: String): FeedEntity?

    @Query("SELECT COALESCE(MAX(rank), 0) FROM feeds WHERE pageId = :pageId")
    suspend fun maxRank(pageId: Long): Int

    @Insert
    suspend fun insert(feed: FeedEntity): Long

    @Update
    suspend fun update(feed: FeedEntity)

    @Update
    suspend fun updateAll(feeds: List<FeedEntity>)

    @Delete
    suspend fun delete(feed: FeedEntity)

    @Query(
        """UPDATE feeds SET etag = :etag, lastModified = :lastModified,
           lastFetchedAt = :fetchedAt, lastError = NULL WHERE id = :id""",
    )
    suspend fun markFetched(id: Long, etag: String?, lastModified: String?, fetchedAt: Long)

    @Query("UPDATE feeds SET lastFetchedAt = :fetchedAt, lastError = :error WHERE id = :id")
    suspend fun markFailed(id: Long, error: String, fetchedAt: Long)
}

@Dao
interface ArticleDao {
    /** Existing (feedId, guid) pairs are left alone; returns -1 for those rows. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(articles: List<ArticleEntity>): List<Long>

    /** Fills in a subject link for a story stored before it was known (e.g. by an older version). */
    @Query("UPDATE articles SET subjectUrl = :subjectUrl WHERE feedId = :feedId AND guid = :guid AND subjectUrl IS NULL")
    suspend fun fillSubjectUrl(feedId: Long, guid: String, subjectUrl: String)

    @Query("SELECT * FROM articles WHERE publishedAt >= :since ORDER BY publishedAt DESC")
    suspend fun getPublishedSince(since: Long): List<ArticleEntity>

    @Query("SELECT * FROM articles WHERE feedId = :feedId ORDER BY publishedAt DESC")
    suspend fun getForFeed(feedId: Long): List<ArticleEntity>

    @Query("SELECT COUNT(*) FROM articles WHERE feedId = :feedId")
    suspend fun countForFeed(feedId: Long): Int

    @Query("DELETE FROM articles WHERE fetchedAt < :cutoff")
    suspend fun deleteFetchedBefore(cutoff: Long): Int
}

@Dao
interface EditionDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(edition: EditionEntity): Long

    @Query("SELECT * FROM editions WHERE id = :id")
    suspend fun get(id: Long): EditionEntity?

    @Query("SELECT * FROM editions WHERE date = :date")
    suspend fun getByDate(date: String): EditionEntity?

    @Query("SELECT * FROM editions WHERE status = 'READY' ORDER BY date DESC")
    fun observeReady(): Flow<List<EditionEntity>>

    @Query("SELECT * FROM editions WHERE status = 'READY' ORDER BY date DESC LIMIT 1")
    fun observeLatestReady(): Flow<EditionEntity?>

    @Query("SELECT * FROM editions WHERE status = 'READY' ORDER BY date DESC LIMIT 1")
    suspend fun latestReady(): EditionEntity?

    @Query("SELECT * FROM editions WHERE status = 'READY' AND date < :date ORDER BY date DESC LIMIT 1")
    suspend fun latestReadyBefore(date: String): EditionEntity?

    @Query("SELECT generatedAt FROM editions")
    suspend fun allGeneratedAt(): List<Long>

    @Query("SELECT COALESCE(MAX(number), 0) FROM editions")
    suspend fun maxNumber(): Int

    @Query("SELECT * FROM editions WHERE date < :date")
    suspend fun getOlderThan(date: String): List<EditionEntity>

    @Query("DELETE FROM editions WHERE id = :id")
    suspend fun delete(id: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertArticles(articles: List<EditionArticleEntity>)

    @Query("SELECT * FROM edition_articles WHERE editionId = :editionId")
    suspend fun getArticles(editionId: Long): List<EditionArticleEntity>

    @Query("SELECT * FROM edition_articles WHERE editionId = :editionId AND articleId = :articleId")
    suspend fun getArticle(editionId: Long, articleId: Long): EditionArticleEntity?

    /** Stores a clean copy; a byline found on the page fills in a missing author. */
    @Query(
        "UPDATE edition_articles SET readerHtml = :html, readerStatus = :status, author = COALESCE(author, :byline) " +
            "WHERE editionId = :editionId AND articleId = :articleId",
    )
    suspend fun setReader(editionId: Long, articleId: Long, html: String?, status: ReaderStatus, byline: String? = null)

    /** Ids of every article printed in an edition other than [exceptDate]'s, for the no-repeat rule. */
    @Query("SELECT DISTINCT ea.articleId FROM edition_articles ea JOIN editions e ON e.id = ea.editionId WHERE e.date != :exceptDate")
    suspend fun printedArticleIds(exceptDate: String): List<Long>

    @Query("SELECT DISTINCT ea.canonicalUrl FROM edition_articles ea JOIN editions e ON e.id = ea.editionId WHERE e.date != :exceptDate")
    suspend fun printedCanonicalUrls(exceptDate: String): List<String>
}
