package dev.osianj.gazette.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.DeleteColumn
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.AutoMigrationSpec

@Database(
    entities = [
        PageEntity::class,
        FeedEntity::class,
        ArticleEntity::class,
        EditionEntity::class,
        EditionArticleEntity::class,
    ],
    version = 3,
    exportSchema = true,
    autoMigrations = [
        // 2: articles.subjectUrl
        AutoMigration(from = 1, to = 2),
        // 3: edition_articles.feedHtml; editions.status dropped (an edition is only ever saved whole)
        AutoMigration(from = 2, to = 3, spec = GazetteDatabase.DropEditionStatus::class),
    ],
)
abstract class GazetteDatabase : RoomDatabase() {
    abstract fun pageDao(): PageDao
    abstract fun feedDao(): FeedDao
    abstract fun articleDao(): ArticleDao
    abstract fun editionDao(): EditionDao

    @DeleteColumn(tableName = "editions", columnName = "status")
    class DropEditionStatus : AutoMigrationSpec

    companion object {
        fun build(context: Context): GazetteDatabase =
            Room.databaseBuilder(context, GazetteDatabase::class.java, "gazette.db").build()
    }
}
