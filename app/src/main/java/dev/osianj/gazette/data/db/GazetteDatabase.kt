package dev.osianj.gazette.data.db

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        PageEntity::class,
        FeedEntity::class,
        ArticleEntity::class,
        EditionEntity::class,
        EditionArticleEntity::class,
    ],
    version = 2,
    exportSchema = true,
    autoMigrations = [
        // 2: articles.subjectUrl
        AutoMigration(from = 1, to = 2),
    ],
)
abstract class GazetteDatabase : RoomDatabase() {
    abstract fun pageDao(): PageDao
    abstract fun feedDao(): FeedDao
    abstract fun articleDao(): ArticleDao
    abstract fun editionDao(): EditionDao

    companion object {
        fun build(context: Context): GazetteDatabase =
            Room.databaseBuilder(context, GazetteDatabase::class.java, "gazette.db").build()
    }
}
