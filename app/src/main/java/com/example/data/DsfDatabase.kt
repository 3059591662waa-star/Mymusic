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

@Entity(tableName = "dsf_tracks")
data class DsfTrackEntity(
    @PrimaryKey val uriString: String,
    val fileName: String,
    val title: String,
    val artist: String,
    val album: String,
    val genre: String?,
    val year: String?,
    val trackNumber: Int?,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val dsdRateLabel: String,
    val samplingFrequencyHz: Int,
    val channelCount: Int,
    val channelLabel: String,
    val bitsPerSample: Int,
    val blockSizePerChannel: Int,
    val sampleCountPerChannel: Long,
    val dataOffset: Long,
    val dataByteSize: Long,
    val id3Version: String?,
    val artworkPath: String?,
    val isFavorite: Boolean = false,
    val addedAtMs: Long = System.currentTimeMillis(),
    val isDsd: Boolean = true,
    val containerFormat: String = "DSF",
    val mimeType: String? = null,
    val bitrateBps: Int = 0,
    val platformSource: String? = null,
    val platformTrackId: String? = null,
    val platformExtraId: String? = null,
)

@Entity(tableName = "platform_favorites")
data class PlatformFavoriteEntity(
    @PrimaryKey val idKey: String, // "${platform.name}:${trackId}"
    val platformName: String,
    val trackId: String,
    val title: String,
    val artist: String,
    val album: String,
    val coverUrl: String?,
    val durationMs: Long,
    val streamUrl: String,
    val extraId: String = "",
    val tagLabel: String = "",
    val addedAtMs: Long = System.currentTimeMillis(),
) {
    fun toOnlineTrackItem(): OnlineTrackItem {
        val platform = runCatching { MusicPlatform.valueOf(platformName) }
            .getOrDefault(MusicPlatform.NETEASE)
        return OnlineTrackItem(
            id = trackId,
            platform = platform,
            title = title,
            artist = artist,
            album = album,
            coverUrl = coverUrl,
            durationMs = durationMs,
            streamUrl = streamUrl,
            platformUri = "platform://${platform.name.lowercase()}/$trackId",
            tagLabel = tagLabel.ifBlank { platform.shortName },
            extraId = extraId,
        )
    }
}

@Entity(tableName = "track_lyrics")
data class DsfLyricsEntity(
    @PrimaryKey val trackUri: String,
    val matchedTitle: String,
    val matchedArtist: String,
    val matchedAlbum: String?,
    val syncedLyricsLrc: String?,
    val plainLyrics: String?,
    val isInstrumental: Boolean = false,
    val sourceLabel: String = "LRCLIB",
    val updatedAtMs: Long = System.currentTimeMillis(),
)

@Dao
interface DsfTrackDao {
    @Query("SELECT * FROM dsf_tracks ORDER BY album ASC, trackNumber ASC, title ASC")
    fun observeAllTracks(): Flow<List<DsfTrackEntity>>

    @Query("SELECT * FROM dsf_tracks WHERE isFavorite = 1 ORDER BY title ASC")
    fun observeFavorites(): Flow<List<DsfTrackEntity>>

    @Query("SELECT * FROM dsf_tracks WHERE uriString = :uriString LIMIT 1")
    suspend fun getTrackByUri(uriString: String): DsfTrackEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTracks(tracks: List<DsfTrackEntity>)

    @Query("UPDATE dsf_tracks SET isFavorite = :isFavorite WHERE uriString = :uriString")
    suspend fun setFavorite(uriString: String, isFavorite: Boolean)

    @Query("DELETE FROM dsf_tracks WHERE uriString = :uriString")
    suspend fun deleteByUri(uriString: String)

    @Query("DELETE FROM dsf_tracks")
    suspend fun deleteAll()
}

@Dao
interface PlatformFavoriteDao {
    @Query("SELECT * FROM platform_favorites ORDER BY addedAtMs DESC")
    fun observeAllPlatformFavorites(): Flow<List<PlatformFavoriteEntity>>

    @Query("SELECT * FROM platform_favorites WHERE platformName = :platformName ORDER BY addedAtMs DESC")
    fun observeByPlatform(platformName: String): Flow<List<PlatformFavoriteEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<PlatformFavoriteEntity>)

    @Query("DELETE FROM platform_favorites WHERE platformName = :platformName")
    suspend fun deleteByPlatform(platformName: String)

    @Query("DELETE FROM platform_favorites WHERE idKey = :idKey")
    suspend fun deleteById(idKey: String)
}

@Dao
interface DsfLyricsDao {
    @Query("SELECT * FROM track_lyrics WHERE trackUri = :trackUri LIMIT 1")
    fun observeLyrics(trackUri: String): Flow<DsfLyricsEntity?>

    @Query("SELECT * FROM track_lyrics WHERE trackUri = :trackUri LIMIT 1")
    suspend fun getLyrics(trackUri: String): DsfLyricsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLyrics(lyrics: DsfLyricsEntity)

    @Query("DELETE FROM track_lyrics WHERE trackUri = :trackUri")
    suspend fun deleteLyrics(trackUri: String)

    @Query("SELECT COALESCE(SUM(LENGTH(CAST(COALESCE(syncedLyricsLrc, '') AS BLOB)) + LENGTH(CAST(COALESCE(plainLyrics, '') AS BLOB))), 0) FROM track_lyrics")
    suspend fun getTotalLyricsBytes(): Long

    @Query("DELETE FROM track_lyrics")
    suspend fun deleteAll()
}

@Database(
    entities = [DsfTrackEntity::class, DsfLyricsEntity::class, PlatformFavoriteEntity::class],
    version = 4,
    exportSchema = false,
)
abstract class PureDsfDatabase : RoomDatabase() {
    abstract fun trackDao(): DsfTrackDao
    abstract fun lyricsDao(): DsfLyricsDao
    abstract fun platformFavoriteDao(): PlatformFavoriteDao

    companion object {
        @Volatile
        private var INSTANCE: PureDsfDatabase? = null

        fun getInstance(context: Context): PureDsfDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    PureDsfDatabase::class.java,
                    "puredsf_library.db",
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
    }
}
