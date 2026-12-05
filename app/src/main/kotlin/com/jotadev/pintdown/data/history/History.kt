package com.jotadev.pintdown.data.history

import androidx.room.AutoMigration
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

/** One saved file: a PNG in Pictures/PintDown or an MP4 in Movies/PintDown (MediaStore); this row points at it. */
@Entity(tableName = "history", indices = [Index("pinId")])
data class HistoryEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val pinId: String,
    val imageIndex: Int,
    val title: String?,
    val author: String?,
    val uri: String,
    val displayName: String,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val isOriginal: Boolean,
    val savedAt: Long,
    @ColumnInfo(defaultValue = "0") val isVideo: Boolean = false,
    val durationMs: Long? = null,
) {
    val mimeType: String get() = if (isVideo) "video/mp4" else "image/png"
}

@Dao
interface HistoryDao {
    @Query("SELECT * FROM history ORDER BY savedAt DESC, id DESC")
    fun observeAll(): Flow<List<HistoryEntry>>

    @Query("SELECT * FROM history WHERE pinId = :pinId ORDER BY savedAt DESC")
    fun observeForPin(pinId: String): Flow<List<HistoryEntry>>

    @Query("SELECT id, uri FROM history")
    suspend fun allUris(): List<IdUri>

    @Insert
    suspend fun insert(entry: HistoryEntry): Long

    @Query("DELETE FROM history WHERE id IN (:ids)")
    suspend fun delete(ids: List<Long>)

    @Query("DELETE FROM history")
    suspend fun clear()

    data class IdUri(val id: Long, val uri: String)
}

@Database(
    entities = [HistoryEntry::class],
    version = 2,
    exportSchema = true,
    // 2: videos (isVideo, durationMs). Existing rows are images.
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun history(): HistoryDao
}
