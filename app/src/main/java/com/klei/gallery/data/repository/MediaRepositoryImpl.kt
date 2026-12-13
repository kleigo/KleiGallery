package com.klei.gallery.data.repository

import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.provider.MediaStore
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import com.klei.gallery.data.local.AlbumDao
import com.klei.gallery.data.local.FavoriteDao
import com.klei.gallery.data.local.FavoriteEntity
import com.klei.gallery.data.media.MediaPagingSource
import com.klei.gallery.data.media.MediaQueries
import com.klei.gallery.data.media.mediaChanges
import com.klei.gallery.domain.Album
import com.klei.gallery.domain.DateSection
import com.klei.gallery.domain.MediaFilter
import com.klei.gallery.domain.MediaItem
import com.klei.gallery.domain.MediaRepository
import com.klei.gallery.domain.TrashMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@Singleton
class MediaRepositoryImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val albumDao: AlbumDao,
    private val favoriteDao: FavoriteDao,
) : MediaRepository {

    private val resolver get() = context.contentResolver

    private fun applyLocks(filter: MediaFilter, locked: List<Long>): MediaFilter =
        if (filter.includeLocked || filter.bucketId != null || locked.isEmpty()) filter
        else filter.copy(excludedBucketIds = filter.excludedBucketIds + locked)

    private fun effectiveFilter(filter: MediaFilter): Flow<MediaFilter> =
        albumDao.observeLockedBucketIds().distinctUntilChanged().map { applyLocks(filter, it) }

    override fun pagedMedia(filter: MediaFilter, pageSize: Int): Flow<PagingData<MediaItem>> =
        effectiveFilter(filter).flatMapLatest { effective ->
            Pager(
                config = PagingConfig(
                    pageSize = pageSize,
                    initialLoadSize = pageSize * 2,
                    prefetchDistance = pageSize,
                    enablePlaceholders = true,
                    maxSize = pageSize * 10,
                ),
                pagingSourceFactory = { MediaPagingSource(resolver, effective) },
            ).flow
        }

    override fun observeCount(filter: MediaFilter): Flow<Int> =
        effectiveFilter(filter).flatMapLatest { effective ->
            resolver.mediaChanges()
                .onStart { emit(Unit) }
                .debounce(300)
                .map { MediaQueries.count(resolver, effective) }
        }.flowOn(Dispatchers.IO).distinctUntilChanged()

    override fun observeSections(filter: MediaFilter): Flow<List<DateSection>> =
        effectiveFilter(filter).flatMapLatest { effective ->
            resolver.mediaChanges()
                .onStart { emit(Unit) }
                .debounce(500)
                .map { MediaQueries.sections(resolver, effective) }
        }.flowOn(Dispatchers.IO)

    override fun observeAlbums(includeHidden: Boolean, includeLocked: Boolean): Flow<List<Album>> {
        val buckets = resolver.mediaChanges()
            .onStart { emit(Unit) }
            .debounce(400)
            .map { MediaQueries.buckets(resolver) }
            .flowOn(Dispatchers.IO)
        return combine(buckets, albumDao.observePrefs()) { rows, prefs ->
            val byBucket = prefs.associateBy { it.bucketId }
            rows.map { r ->
                val p = byBucket[r.bucketId]
                Album(
                    bucketId = r.bucketId,
                    name = r.name,
                    relativePath = r.relativePath,
                    itemCount = r.count,
                    coverUri = p?.coverUri?.let { Uri.parse(it) } ?: r.coverUri,
                    newestTaken = r.newest,
                    pinned = p?.pinned ?: false,
                    hidden = p?.hidden ?: false,
                    locked = p?.locked ?: false,
                    groupId = p?.groupId,
                    groupByTimeline = p?.groupByTimeline ?: true,
                    sortIndex = p?.sortIndex ?: Int.MAX_VALUE,
                )
            }.filter { (includeHidden || !it.hidden) && (includeLocked || !it.locked) }
                .sortedWith(
                    compareByDescending<Album> { it.pinned }
                        .thenBy { it.sortIndex }
                        .thenByDescending { it.newestTaken },
                )
        }
    }

    override suspend fun getById(id: Long): MediaItem? = getByIds(listOf(id)).firstOrNull()

    override suspend fun getByIds(ids: Collection<Long>): List<MediaItem> = withContext(Dispatchers.IO) {
        ids.distinct().chunked(500).flatMap { chunk ->
            MediaQueries.query(
                resolver,
                MediaFilter(ids = chunk.toSet(), trash = TrashMode.INCLUDE, includeLocked = true),
                offset = 0,
                limit = chunk.size,
            )
        }
    }

    override fun observeFavoriteIds(): Flow<Set<Long>> =
        favoriteDao.observeIds().map { it.toSet() }

    override suspend fun setFavorite(ids: Collection<Long>, favorite: Boolean) {
        val list = ids.distinct()
        if (favorite) favoriteDao.add(list.map { FavoriteEntity(it) })
        else list.chunked(500).forEach { favoriteDao.remove(it) }
    }

    override fun createTrashRequest(items: Collection<MediaItem>, trash: Boolean): IntentSender =
        MediaStore.createTrashRequest(resolver, items.map { it.uri }, trash).intentSender

    override fun createDeleteRequest(items: Collection<MediaItem>): IntentSender =
        MediaStore.createDeleteRequest(resolver, items.map { it.uri }).intentSender

    override fun createWriteRequest(items: Collection<MediaItem>): IntentSender =
        MediaStore.createWriteRequest(resolver, items.map { it.uri }).intentSender
}
