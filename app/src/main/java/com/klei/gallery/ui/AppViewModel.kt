package com.klei.gallery.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.klei.gallery.data.AlbumManager
import com.klei.gallery.data.SecureStore
import com.klei.gallery.data.local.AlbumGroupEntity
import com.klei.gallery.data.local.VirtualAlbumEntity
import com.klei.gallery.data.tools.IndexProgress
import com.klei.gallery.data.tools.MediaIndexer
import com.klei.gallery.data.tools.MediaTools
import com.klei.gallery.data.tools.SearchEngine
import com.klei.gallery.domain.Album
import com.klei.gallery.domain.MediaRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AppViewModel @Inject constructor(
    repository: MediaRepository,
    private val albums: AlbumManager,
    private val indexer: MediaIndexer,
    private val search: SearchEngine,
    private val store: SecureStore,
    val tools: MediaTools,
) : ViewModel() {

    val systemAlbums: StateFlow<List<Album>> = repository.observeAlbums(includeHidden = true, includeLocked = true)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val groups: StateFlow<List<AlbumGroupEntity>> = albums.groups
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val virtualAlbums: StateFlow<List<VirtualAlbumEntity>> = albums.virtualAlbums
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val virtualCounts: StateFlow<Map<Long, Int>> = albums.virtualCounts
        .map { list -> list.associate { it.albumId to it.count } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val labs = store.labs
    val indexProgress: StateFlow<IndexProgress> = indexer.progress

    fun startIndexing() {
        viewModelScope.launch { runCatching { indexer.run() } }
    }

    suspend fun suggestions() = search.suggestions()
    suspend fun search(query: String): Set<Long> = search.search(query)

    fun setLab(key: String, value: Boolean) = store.set(key, value)

    fun togglePinned(a: Album) = update(a.bucketId) { it.copy(pinned = !a.pinned) }
    fun toggleHidden(a: Album) = update(a.bucketId) { it.copy(hidden = !a.hidden) }
    fun setLocked(a: Album, locked: Boolean) = update(a.bucketId) { it.copy(locked = locked) }
    fun toggleTimelineGrouping(a: Album) = update(a.bucketId) { it.copy(groupByTimeline = !a.groupByTimeline) }
    fun resetCover(a: Album) = update(a.bucketId) { it.copy(coverUri = null) }
    fun setAlbumGroup(a: Album, groupId: Long?) = update(a.bucketId) { it.copy(groupId = groupId) }

    private fun update(bucketId: Long, change: (com.klei.gallery.data.local.AlbumPrefsEntity) -> com.klei.gallery.data.local.AlbumPrefsEntity) {
        viewModelScope.launch { albums.updatePrefs(bucketId, change) }
    }

    fun createGroup(name: String) { viewModelScope.launch { albums.createGroup(name) } }
    fun toggleGroup(g: AlbumGroupEntity) { viewModelScope.launch { albums.setGroupCollapsed(g, !g.collapsed) } }
    fun deleteGroup(id: Long) { viewModelScope.launch { albums.deleteGroup(id) } }
    fun createVirtualAlbum(name: String) { viewModelScope.launch { albums.createVirtualAlbum(name) } }
    fun deleteVirtualAlbum(id: Long) { viewModelScope.launch { albums.deleteVirtualAlbum(id) } }

    fun toggleVirtualPinned(a: VirtualAlbumEntity) = updateVirtual(a.copy(pinned = !a.pinned))
    fun toggleVirtualHidden(a: VirtualAlbumEntity) = updateVirtual(a.copy(hidden = !a.hidden))
    fun toggleVirtualGrouping(a: VirtualAlbumEntity) = updateVirtual(a.copy(groupByTimeline = !a.groupByTimeline))
    fun setVirtualGroup(a: VirtualAlbumEntity, groupId: Long?) = updateVirtual(a.copy(groupId = groupId))
    private fun updateVirtual(a: VirtualAlbumEntity) { viewModelScope.launch { albums.updateVirtualAlbum(a) } }
}
