package dev.osianj.gazette.data.db

import android.content.Context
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
    version = 1,
    exportSchema = true,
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
