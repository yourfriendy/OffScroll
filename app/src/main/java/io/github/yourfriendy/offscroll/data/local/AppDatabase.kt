package io.github.yourfriendy.offscroll.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import io.github.yourfriendy.offscroll.data.local.dao.FavoriteDao
import io.github.yourfriendy.offscroll.data.local.dao.WatchHistoryDao
import io.github.yourfriendy.offscroll.data.local.entity.FavoriteVideo
import io.github.yourfriendy.offscroll.data.local.entity.WatchHistory

import io.github.yourfriendy.offscroll.data.local.dao.PlaylistDao
import io.github.yourfriendy.offscroll.data.local.dao.QueueDao
import io.github.yourfriendy.offscroll.data.local.dao.VideoBookmarkDao
import io.github.yourfriendy.offscroll.data.local.dao.WatchLaterDao
import io.github.yourfriendy.offscroll.data.local.entity.PlaylistEntity
import io.github.yourfriendy.offscroll.data.local.entity.PlaylistVideoEntity
import io.github.yourfriendy.offscroll.data.local.entity.QueueItemEntity
import io.github.yourfriendy.offscroll.data.local.entity.VideoBookmarkEntity
import io.github.yourfriendy.offscroll.data.local.entity.WatchLaterEntity

@Database(
    entities = [
        FavoriteVideo::class, 
        WatchHistory::class, 
        PlaylistEntity::class, 
        PlaylistVideoEntity::class,
        WatchLaterEntity::class,
        QueueItemEntity::class,
        VideoBookmarkEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun favoriteDao(): FavoriteDao
    abstract fun watchHistoryDao(): WatchHistoryDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun watchLaterDao(): WatchLaterDao
    abstract fun queueDao(): QueueDao
    abstract fun videoBookmarkDao(): VideoBookmarkDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "offscroll_database"
                ).fallbackToDestructiveMigration().build()
                INSTANCE = instance
                instance
            }
        }
    }
}
