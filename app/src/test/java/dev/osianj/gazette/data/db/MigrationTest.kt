package dev.osianj.gazette.data.db

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Upgrades keep what's on people's phones: each migration is run against the exported schema. */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {

    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), GazetteDatabase::class.java)

    @Test fun oneToTwoKeepsArticlesAndAddsSubjectUrl() {
        helper.createDatabase(DB, 1).use { db ->
            db.execSQL("INSERT INTO pages (id, name, position, breakingEnabled) VALUES (1, 'Deals', 0, 1)")
            db.execSQL(
                "INSERT INTO feeds (id, pageId, url, title, rank, enabled, addedAt) VALUES (9, 1, 'https://deals.example/feed', 'Deals', 1, 1, 0)",
            )
            db.execSQL(
                "INSERT INTO articles (id, feedId, guid, url, canonicalUrl, title, summary, publishedAt, publishedEstimated, fetchedAt) " +
                    "VALUES (1, 9, 'g1', 'https://deals.example/n/1', 'deals.example/n/1', 'POSTAL 2', '', 1, 0, 1)",
            )
        }
        helper.runMigrationsAndValidate(DB, 2, true).use { db ->
            db.query("SELECT title, subjectUrl FROM articles").use { c ->
                c.moveToFirst()
                assertEquals("POSTAL 2", c.getString(0))
                assertNull(c.getString(1))
            }
        }
    }

    @Test fun twoToThreeKeepsEditionsAndAddsTheFeedsCopy() {
        helper.createDatabase(DB, 2).use { db ->
            db.execSQL(
                "INSERT INTO editions (id, date, status, generatedAt, windowStart, windowEnd, layoutJson, number, storyCount) " +
                    "VALUES (4, '2026-12-08', 'READY', 5, 1, 5, '{}', 12, 1)",
            )
            db.execSQL(
                "INSERT INTO edition_articles (editionId, articleId, feedId, feedTitle, title, summary, url, canonicalUrl, publishedAt, readerStatus) " +
                    "VALUES (4, 1, 9, 'Deals', 'POSTAL 2', '', 'https://deals.example/n/1', 'deals.example/n/1', 1, 'PENDING')",
            )
        }
        helper.runMigrationsAndValidate(DB, 3, true).use { db ->
            db.query("SELECT date, number, layoutJson FROM editions").use { c ->
                c.moveToFirst()
                assertEquals("2026-12-08", c.getString(0))
                assertEquals(12, c.getInt(1))
                assertEquals("{}", c.getString(2))
            }
            db.query("SELECT title, feedHtml FROM edition_articles").use { c ->
                c.moveToFirst()
                assertEquals("POSTAL 2", c.getString(0))
                assertNull(c.getString(1))
            }
        }
    }

    private companion object {
        const val DB = "migration-test.db"
    }
}
