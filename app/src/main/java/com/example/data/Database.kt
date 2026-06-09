package com.example.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "playlist_items")
data class PlaylistItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uriString: String,
    val name: String,
    val addedTime: Long = System.currentTimeMillis()
)

@Entity(tableName = "app_settings")
data class AppSettings(
    @PrimaryKey val id: Int = 1,
    val fixedIntervalSeconds: Int = 5,
    val isTimeRandom: Boolean = false,
    val randomIntervalMinSeconds: Int = 3,
    val randomIntervalMaxSeconds: Int = 8,
    val isSequenceRandom: Boolean = false,
    val isAllowRepeat: Boolean = false, // True random (consecutive duplicates allowed) vs Non-repeating random
    val isLooping: Boolean = true,
    val autoPlayOnStart: Boolean = true,
    val isFullScreen: Boolean = false,
    val scaleMode: String = "FIT", // "FIT", "CROP", "ORIGINAL"
    val keepScreenOn: Boolean = true,
    val addTimeSeconds: Int = 10
)

@Dao
interface SlideshowDao {
    @Query("SELECT * FROM playlist_items ORDER BY id ASC")
    fun getAllPlaylistItems(): Flow<List<PlaylistItem>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistItem(item: PlaylistItem)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistItems(items: List<PlaylistItem>)

    @Query("DELETE FROM playlist_items WHERE id = :id")
    suspend fun deletePlaylistItemById(id: Long)

    @Query("DELETE FROM playlist_items")
    suspend fun clearPlaylist()

    @Query("SELECT * FROM app_settings WHERE id = 1")
    fun getSettingsFlow(): Flow<AppSettings?>

    @Query("SELECT * FROM app_settings WHERE id = 1")
    suspend fun getSettings(): AppSettings?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSettings(settings: AppSettings)
}

@Database(entities = [PlaylistItem::class, AppSettings::class], version = 3, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun slideshowDao(): SlideshowDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "slideshow_database"
                )
                .fallbackToDestructiveMigration()
                .build()
                INSTANCE = instance
                instance
            }
        }
    }
}

class SlideshowRepository(private val slideshowDao: SlideshowDao) {
    val playlistItems: Flow<List<PlaylistItem>> = slideshowDao.getAllPlaylistItems()
    val settings: Flow<AppSettings?> = slideshowDao.getSettingsFlow()

    suspend fun insertItem(item: PlaylistItem) {
        slideshowDao.insertPlaylistItem(item)
    }

    suspend fun insertItems(items: List<PlaylistItem>) {
        slideshowDao.insertPlaylistItems(items)
    }

    suspend fun deleteItemById(id: Long) {
        slideshowDao.deletePlaylistItemById(id)
    }

    suspend fun clearPlaylist() {
        slideshowDao.clearPlaylist()
    }

    suspend fun getSettingsDirect(): AppSettings {
        return slideshowDao.getSettings() ?: AppSettings().also {
            slideshowDao.saveSettings(it)
        }
    }

    suspend fun updateSettings(settings: AppSettings) {
        slideshowDao.saveSettings(settings)
    }
}
