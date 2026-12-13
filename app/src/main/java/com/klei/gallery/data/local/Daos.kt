package com.klei.gallery.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

data class AlbumItemCount(val albumId: Long, val count: Int)
data class LabelCount(val label: String, val n: Int)

@Dao
interface AlbumDao {
    // Album groups
    @Query("SELECT * FROM album_groups ORDER BY sortIndex, groupId")
    fun observeGroups(): Flow<List<AlbumGroupEntity>>

    @Insert
    suspend fun insertGroup(group: AlbumGroupEntity): Long

    @Update
    suspend fun updateGroup(group: AlbumGroupEntity)

    @Query("DELETE FROM album_groups WHERE groupId = :groupId")
    suspend fun deleteGroup(groupId: Long)

    // Virtual albums
    @Query("SELECT * FROM virtual_albums ORDER BY pinned DESC, sortIndex, createdAt DESC")
    fun observeVirtualAlbums(): Flow<List<VirtualAlbumEntity>>

    @Query("SELECT * FROM virtual_albums WHERE albumId = :albumId")
    suspend fun getVirtualAlbum(albumId: Long): VirtualAlbumEntity?

    @Insert
    suspend fun insertVirtualAlbum(album: VirtualAlbumEntity): Long

    @Update
    suspend fun updateVirtualAlbum(album: VirtualAlbumEntity)

    @Query("DELETE FROM virtual_albums WHERE albumId = :albumId")
    suspend fun deleteVirtualAlbum(albumId: Long)

    @Query("SELECT mediaId FROM virtual_album_items WHERE albumId = :albumId ORDER BY addedAt DESC")
    fun observeVirtualAlbumMediaIds(albumId: Long): Flow<List<Long>>

    @Query("SELECT albumId, COUNT(*) AS count FROM virtual_album_items GROUP BY albumId")
    fun observeVirtualAlbumCounts(): Flow<List<AlbumItemCount>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addToVirtualAlbum(items: List<VirtualAlbumItemEntity>)

    @Query("DELETE FROM virtual_album_items WHERE albumId = :albumId AND mediaId IN (:mediaIds)")
    suspend fun removeFromVirtualAlbum(albumId: Long, mediaIds: List<Long>)

    // System album preferences (cover, pin, hide, lock, group, sort)
    @Query("SELECT * FROM album_prefs")
    fun observePrefs(): Flow<List<AlbumPrefsEntity>>

    @Query("SELECT * FROM album_prefs WHERE bucketId = :bucketId")
    suspend fun getPrefs(bucketId: Long): AlbumPrefsEntity?

    @Upsert
    suspend fun upsertPrefs(prefs: AlbumPrefsEntity)

    @Query("SELECT bucketId FROM album_prefs WHERE locked = 1")
    fun observeLockedBucketIds(): Flow<List<Long>>

    @Query("SELECT bucketId FROM album_prefs WHERE locked = 1")
    suspend fun lockedBucketIds(): List<Long>
}

@Dao
interface FavoriteDao {
    @Query("SELECT mediaId FROM favorites ORDER BY addedAt DESC")
    fun observeIds(): Flow<List<Long>>

    @Query("SELECT EXISTS(SELECT 1 FROM favorites WHERE mediaId = :mediaId)")
    fun observeIsFavorite(mediaId: Long): Flow<Boolean>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun add(items: List<FavoriteEntity>)

    @Query("DELETE FROM favorites WHERE mediaId IN (:mediaIds)")
    suspend fun remove(mediaIds: List<Long>)
}

@Dao
interface LabelDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLabels(labels: List<MediaLabelEntity>)

    @Upsert
    suspend fun upsertIndex(entry: MediaIndexEntity)

    @Query("SELECT mediaId FROM media_index")
    suspend fun indexedIds(): List<Long>

    @Query("SELECT DISTINCT mediaId FROM media_labels WHERE label LIKE '%' || :query || '%' COLLATE NOCASE")
    suspend fun searchLabelIds(query: String): List<Long>

    @Query("SELECT mediaId FROM media_index WHERE ocrText LIKE '%' || :query || '%' COLLATE NOCASE")
    suspend fun searchTextIds(query: String): List<Long>

    @Query("SELECT mediaId FROM media_index WHERE place LIKE '%' || :query || '%' COLLATE NOCASE")
    suspend fun searchPlaceIds(query: String): List<Long>

    @Query("SELECT COUNT(*) FROM media_index")
    suspend fun indexedCount(): Int

    @Query("SELECT label FROM media_labels WHERE mediaId = :mediaId ORDER BY confidence DESC")
    suspend fun labelsFor(mediaId: Long): List<String>

    @Query("SELECT label, COUNT(*) AS n FROM media_labels GROUP BY label ORDER BY n DESC LIMIT :limit")
    suspend fun topLabels(limit: Int): List<LabelCount>

    @Query("DELETE FROM media_labels WHERE mediaId IN (:mediaIds)")
    suspend fun deleteLabels(mediaIds: List<Long>)

    @Query("DELETE FROM media_index WHERE mediaId IN (:mediaIds)")
    suspend fun deleteIndex(mediaIds: List<Long>)
}

@Database(
    entities = [
        AlbumGroupEntity::class,
        VirtualAlbumEntity::class,
        VirtualAlbumItemEntity::class,
        AlbumPrefsEntity::class,
        FavoriteEntity::class,
        MediaLabelEntity::class,
        MediaIndexEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class KleiDatabase : RoomDatabase() {
    abstract fun albumDao(): AlbumDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun labelDao(): LabelDao
}
