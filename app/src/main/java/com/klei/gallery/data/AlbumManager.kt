package com.klei.gallery.data

import com.klei.gallery.data.local.AlbumDao
import com.klei.gallery.data.local.AlbumGroupEntity
import com.klei.gallery.data.local.AlbumPrefsEntity
import com.klei.gallery.data.local.VirtualAlbumEntity
import com.klei.gallery.data.local.VirtualAlbumItemEntity
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/** All album organisation: groups, virtual albums and per-folder settings. Files on disk are never copied. */
@Singleton
class AlbumManager @Inject constructor(private val dao: AlbumDao) {
    val groups = dao.observeGroups()
    val virtualAlbums = dao.observeVirtualAlbums()
    val virtualCounts = dao.observeVirtualAlbumCounts()

    fun virtualMediaIds(albumId: Long): Flow<List<Long>> = dao.observeVirtualAlbumMediaIds(albumId)

    suspend fun updatePrefs(bucketId: Long, change: (AlbumPrefsEntity) -> AlbumPrefsEntity) {
        val current = dao.getPrefs(bucketId) ?: AlbumPrefsEntity(bucketId = bucketId)
        dao.upsertPrefs(change(current))
    }

    suspend fun createGroup(name: String): Long = dao.insertGroup(AlbumGroupEntity(name = name.trim()))
    suspend fun setGroupCollapsed(group: AlbumGroupEntity, collapsed: Boolean) =
        dao.updateGroup(group.copy(collapsed = collapsed))
    suspend fun deleteGroup(groupId: Long) = dao.deleteGroup(groupId)

    suspend fun createVirtualAlbum(name: String): Long = dao.insertVirtualAlbum(VirtualAlbumEntity(name = name.trim()))
    suspend fun updateVirtualAlbum(album: VirtualAlbumEntity) = dao.updateVirtualAlbum(album)
    suspend fun getVirtualAlbum(albumId: Long) = dao.getVirtualAlbum(albumId)
    suspend fun deleteVirtualAlbum(albumId: Long) = dao.deleteVirtualAlbum(albumId)

    suspend fun addToVirtualAlbum(albumId: Long, mediaIds: Collection<Long>) =
        dao.addToVirtualAlbum(mediaIds.distinct().map { VirtualAlbumItemEntity(albumId, it) })

    suspend fun removeFromVirtualAlbum(albumId: Long, mediaIds: Collection<Long>) {
        mediaIds.distinct().chunked(500).forEach { dao.removeFromVirtualAlbum(albumId, it) }
    }
}
