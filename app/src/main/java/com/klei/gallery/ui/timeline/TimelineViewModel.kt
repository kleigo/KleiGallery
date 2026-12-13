package com.klei.gallery.ui.timeline

import android.content.IntentSender
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.klei.gallery.data.AlbumManager
import com.klei.gallery.data.SecureStore
import com.klei.gallery.data.tools.ExifInfo
import com.klei.gallery.data.tools.MediaTools
import com.klei.gallery.data.tools.OcrEngine
import com.klei.gallery.data.tools.OcrResult
import com.klei.gallery.domain.DateSection
import com.klei.gallery.domain.MediaFilter
import com.klei.gallery.domain.MediaItem
import com.klei.gallery.domain.MediaRepository
import com.klei.gallery.domain.MediaType
import com.klei.gallery.domain.TrashMode
import com.klei.gallery.ui.Source
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TimelineViewModel @Inject constructor(
    private val repository: MediaRepository,
    private val albums: AlbumManager,
    private val tools: MediaTools,
    private val ocr: OcrEngine,
    secureStore: SecureStore,
) : ViewModel() {

    private val source = MutableStateFlow<Source>(Source.Pictures)
    fun open(s: Source) { if (source.value != s) source.value = s }

    private val filters: Flow<MediaFilter> = source.flatMapLatest { s ->
        when (s) {
            Source.Pictures -> flowOf(MediaFilter())
            Source.Videos -> flowOf(MediaFilter(type = MediaType.VIDEOS))
            Source.Recent -> flowOf(MediaFilter(addedAfterSec = System.currentTimeMillis() / 1000 - TimeUnit.DAYS.toSeconds(30)))
            Source.Favorites -> repository.observeFavoriteIds().map { MediaFilter(ids = it) }
            Source.Bin -> flowOf(MediaFilter(trash = TrashMode.ONLY, includeLocked = true))
            is Source.Album -> flowOf(MediaFilter(bucketId = s.bucketId))
            is Source.Virtual -> albums.virtualMediaIds(s.albumId).map { MediaFilter(ids = it.toSet()) }
            is Source.Ids -> flowOf(MediaFilter(ids = s.ids))
        }
    }

    val media: Flow<PagingData<MediaItem>> =
        filters.flatMapLatest { repository.pagedMedia(it) }.cachedIn(viewModelScope)

    val sections: StateFlow<List<DateSection>> = filters.flatMapLatest { repository.observeSections(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val count: StateFlow<Int> = filters.flatMapLatest { repository.observeCount(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val favoriteIds: StateFlow<Set<Long>> = repository.observeFavoriteIds()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    val labs = secureStore.labs

    fun setFavorite(ids: Collection<Long>, favorite: Boolean) {
        viewModelScope.launch { repository.setFavorite(ids, favorite) }
    }

    suspend fun itemsFor(ids: Collection<Long>): List<MediaItem> = repository.getByIds(ids)

    fun trashRequest(items: List<MediaItem>): IntentSender = repository.createTrashRequest(items, trash = true)
    fun restoreRequest(items: List<MediaItem>): IntentSender = repository.createTrashRequest(items, trash = false)
    fun deleteRequest(items: List<MediaItem>): IntentSender = repository.createDeleteRequest(items)

    suspend fun recognizeText(item: MediaItem): OcrResult? =
        runCatching { ocr.recognize(item) }.getOrNull()

    suspend fun readExif(item: MediaItem): ExifInfo = withContext(Dispatchers.IO) { tools.readExif(item) }

    suspend fun cleanShareUri(item: MediaItem) = withContext(Dispatchers.IO) { tools.cleanShareUri(item) }

    fun addToVirtualAlbum(albumId: Long, ids: Collection<Long>) {
        viewModelScope.launch { albums.addToVirtualAlbum(albumId, ids) }
    }

    fun removeFromVirtualAlbum(albumId: Long, ids: Collection<Long>) {
        viewModelScope.launch { albums.removeFromVirtualAlbum(albumId, ids) }
    }

    fun setCover(source: Source, uri: String) {
        viewModelScope.launch {
            when (source) {
                is Source.Album -> albums.updatePrefs(source.bucketId) { it.copy(coverUri = uri) }
                is Source.Virtual -> albums.getVirtualAlbum(source.albumId)?.let { albums.updateVirtualAlbum(it.copy(coverUri = uri)) }
                else -> Unit
            }
        }
    }

    suspend fun createVirtualAlbum(name: String): Long = albums.createVirtualAlbum(name)
    val virtualAlbums = albums.virtualAlbums
}
