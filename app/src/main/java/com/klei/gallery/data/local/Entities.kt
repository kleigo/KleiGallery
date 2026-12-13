package com.klei.gallery.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "album_groups")
data class AlbumGroupEntity(
    @PrimaryKey(autoGenerate = true) val groupId: Long = 0,
    val name: String,
    val sortIndex: Int = 0,
    val collapsed: Boolean = false,
)

@Entity(
    tableName = "virtual_albums",
    foreignKeys = [ForeignKey(
        entity = AlbumGroupEntity::class,
        parentColumns = ["groupId"],
        childColumns = ["groupId"],
        onDelete = ForeignKey.SET_NULL,
    )],
    indices = [Index("groupId")],
)
data class VirtualAlbumEntity(
    @PrimaryKey(autoGenerate = true) val albumId: Long = 0,
    val name: String,
    val groupId: Long? = null,
    val coverUri: String? = null,
    val pinned: Boolean = false,
    val hidden: Boolean = false,
    val groupByTimeline: Boolean = true,
    val sortIndex: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "virtual_album_items",
    primaryKeys = ["albumId", "mediaId"],
    foreignKeys = [ForeignKey(
        entity = VirtualAlbumEntity::class,
        parentColumns = ["albumId"],
        childColumns = ["albumId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index("mediaId")],
)
data class VirtualAlbumItemEntity(
    val albumId: Long,
    val mediaId: Long,
    val addedAt: Long = System.currentTimeMillis(),
)

/** User settings layered on top of a system (MediaStore bucket) album. */
@Entity(
    tableName = "album_prefs",
    foreignKeys = [ForeignKey(
        entity = AlbumGroupEntity::class,
        parentColumns = ["groupId"],
        childColumns = ["groupId"],
        onDelete = ForeignKey.SET_NULL,
    )],
    indices = [Index("groupId")],
)
data class AlbumPrefsEntity(
    @PrimaryKey val bucketId: Long,
    val coverUri: String? = null,
    val pinned: Boolean = false,
    val hidden: Boolean = false,
    val locked: Boolean = false,
    val groupId: Long? = null,
    val groupByTimeline: Boolean = true,
    val sortIndex: Int = Int.MAX_VALUE,
    val sortOrder: String = "NEWEST",
)

@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey val mediaId: Long,
    val addedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "media_labels", primaryKeys = ["mediaId", "label"], indices = [Index("label")])
data class MediaLabelEntity(
    val mediaId: Long,
    val label: String,
    val confidence: Float,
)

@Entity(tableName = "media_index")
data class MediaIndexEntity(
    @PrimaryKey val mediaId: Long,
    val indexedAt: Long,
    val ocrText: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val place: String? = null,
)
