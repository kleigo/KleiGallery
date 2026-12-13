package com.klei.gallery.domain

import android.content.IntentSender
import android.net.Uri
import androidx.paging.PagingData
import kotlinx.coroutines.flow.Flow
import java.util.concurrent.TimeUnit

data class MediaItem(
    val id: Long,
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val isVideo: Boolean,
    val dateTaken: Long,
    val dateAdded: Long,
    val size: Long,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val bucketId: Long,
    val bucketName: String,
    val relativePath: String,
    val isTrashed: Boolean,
    val expiresAt: Long,
) {
    /** Days left before the system purges a trashed item (0 when not trashed). */
    fun daysUntilPurge(now: Long = System.currentTimeMillis()): Int {
        if (!isTrashed || expiresAt <= 0L) return 0
        val day = TimeUnit.DAYS.toMillis(1)
        return (((expiresAt - now) + day - 1) / day).toInt().coerceAtLeast(0)
    }
}

enum class MediaType { ALL, IMAGES, VIDEOS }
enum class TrashMode { EXCLUDE, ONLY, INCLUDE }
enum class MediaSort { NEWEST, OLDEST, LARGEST, NAME }

data class MediaFilter(
    val type: MediaType = MediaType.ALL,
    val bucketId: Long? = null,
    val ids: Set<Long>? = null,
    val excludedBucketIds: Set<Long> = emptySet(),
    val trash: TrashMode = TrashMode.EXCLUDE,
    val sort: MediaSort = MediaSort.NEWEST,
    /** When false, media from locked albums is removed from the result. */
    val includeLocked: Boolean = false,
    val addedAfterSec: Long? = null,
    val takenFrom: Long? = null,
    val takenTo: Long? = null,
)

data class Album(
    val bucketId: Long,
    val name: String,
    val relativePath: String,
    val itemCount: Int,
    val coverUri: Uri?,
    val newestTaken: Long,
    val pinned: Boolean,
    val hidden: Boolean,
    val locked: Boolean,
    val groupId: Long?,
    val groupByTimeline: Boolean,
    val sortIndex: Int,
)

/** A month block in the timeline: [startIndex] is the absolute index of its first media item. */
data class DateSection(val label: String, val startIndex: Int, val count: Int)

interface MediaRepository {
    fun pagedMedia(filter: MediaFilter = MediaFilter(), pageSize: Int = 120): Flow<PagingData<MediaItem>>
    fun observeCount(filter: MediaFilter = MediaFilter()): Flow<Int>
    fun observeSections(filter: MediaFilter = MediaFilter()): Flow<List<DateSection>>
    fun observeAlbums(includeHidden: Boolean = false, includeLocked: Boolean = true): Flow<List<Album>>
    suspend fun getById(id: Long): MediaItem?
    suspend fun getByIds(ids: Collection<Long>): List<MediaItem>
    fun observeFavoriteIds(): Flow<Set<Long>>
    suspend fun setFavorite(ids: Collection<Long>, favorite: Boolean)

    /** Android 11+ user-consent flows. Launch the returned sender with StartIntentSenderForResult. */
    fun createTrashRequest(items: Collection<MediaItem>, trash: Boolean = true): IntentSender
    fun createDeleteRequest(items: Collection<MediaItem>): IntentSender
    fun createWriteRequest(items: Collection<MediaItem>): IntentSender
}
