package com.klei.gallery.data.media

import android.content.ContentResolver
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.klei.gallery.domain.MediaFilter
import com.klei.gallery.domain.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Offset/limit pager over MediaStore. Pages are loaded on demand, so a library with
 * 20,000+ items never sits in memory at once. The source invalidates itself when
 * MediaStore changes, which makes Paging reload from the current scroll position.
 */
internal class MediaPagingSource(
    private val resolver: ContentResolver,
    private val filter: MediaFilter,
) : PagingSource<Int, MediaItem>() {

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            invalidate()
        }
    }

    init {
        resolver.registerContentObserver(MediaQueries.COLLECTION, true, observer)
        registerInvalidatedCallback { resolver.unregisterContentObserver(observer) }
    }

    private var total = -1

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, MediaItem> =
        withContext(Dispatchers.IO) {
            val offset = params.key ?: 0
            try {
                if (params is LoadParams.Refresh || total < 0) {
                    total = MediaQueries.count(resolver, filter)
                }
                val items = MediaQueries.query(resolver, filter, offset, params.loadSize)
                LoadResult.Page(
                    data = items,
                    prevKey = if (offset == 0) null else (offset - params.loadSize).coerceAtLeast(0),
                    nextKey = if (items.size < params.loadSize) null else offset + items.size,
                    itemsBefore = offset,
                    itemsAfter = (total - offset - items.size).coerceAtLeast(0),
                )
            } catch (e: Exception) {
                LoadResult.Error(e)
            }
        }

    override fun getRefreshKey(state: PagingState<Int, MediaItem>): Int? =
        state.anchorPosition?.let { (it - state.config.initialLoadSize / 2).coerceAtLeast(0) }
}
