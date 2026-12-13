package com.klei.gallery.data.media

import android.content.ContentResolver
import android.content.ContentUris
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import com.klei.gallery.domain.DateSection
import com.klei.gallery.domain.MediaFilter
import com.klei.gallery.domain.MediaItem
import com.klei.gallery.domain.MediaSort
import com.klei.gallery.domain.MediaType
import com.klei.gallery.domain.TrashMode
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** One MediaStore bucket (device folder) aggregated from a lightweight column scan. */
internal data class BucketRow(
    val bucketId: Long,
    val name: String,
    val relativePath: String,
    val count: Int,
    val coverUri: Uri?,
    val newest: Long,
)

internal object MediaQueries {
    val COLLECTION: Uri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)

    private const val TYPE_IMAGE = MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE
    private const val TYPE_VIDEO = MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO

    private val PROJECTION = arrayOf(
        MediaStore.MediaColumns._ID,
        MediaStore.Files.FileColumns.MEDIA_TYPE,
        MediaStore.MediaColumns.DISPLAY_NAME,
        MediaStore.MediaColumns.MIME_TYPE,
        MediaStore.MediaColumns.DATE_TAKEN,
        MediaStore.MediaColumns.DATE_ADDED,
        MediaStore.MediaColumns.SIZE,
        MediaStore.MediaColumns.WIDTH,
        MediaStore.MediaColumns.HEIGHT,
        MediaStore.MediaColumns.DURATION,
        MediaStore.MediaColumns.BUCKET_ID,
        MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
        MediaStore.MediaColumns.RELATIVE_PATH,
        MediaStore.MediaColumns.IS_TRASHED,
        MediaStore.MediaColumns.DATE_EXPIRES,
    )

    private val BUCKET_PROJECTION = arrayOf(
        MediaStore.MediaColumns._ID,
        MediaStore.Files.FileColumns.MEDIA_TYPE,
        MediaStore.MediaColumns.BUCKET_ID,
        MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
        MediaStore.MediaColumns.RELATIVE_PATH,
        MediaStore.MediaColumns.DATE_TAKEN,
        MediaStore.MediaColumns.DATE_ADDED,
    )

    fun query(resolver: ContentResolver, filter: MediaFilter, offset: Int, limit: Int): List<MediaItem> {
        if (limit <= 0) return emptyList()
        val args = buildArgs(filter).apply {
            putInt(ContentResolver.QUERY_ARG_LIMIT, limit)
            putInt(ContentResolver.QUERY_ARG_OFFSET, offset)
        }
        val out = ArrayList<MediaItem>(limit)
        resolver.query(COLLECTION, PROJECTION, args, null)?.use { c ->
            val reader = Reader(c)
            while (c.moveToNext()) out += reader.read(c)
        }
        return out
    }

    fun count(resolver: ContentResolver, filter: MediaFilter): Int =
        resolver.query(COLLECTION, arrayOf(MediaStore.MediaColumns._ID), buildArgs(filter), null)
            ?.use { it.count } ?: 0

    /** Groups the whole result into month sections by scanning only the date columns. */
    fun sections(resolver: ContentResolver, filter: MediaFilter): List<DateSection> {
        val out = ArrayList<DateSection>()
        val formatter = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())
        val zone = ZoneId.systemDefault()
        var lastKey = Int.MIN_VALUE
        var label = ""
        var start = 0
        var index = 0
        resolver.query(
            COLLECTION,
            arrayOf(MediaStore.MediaColumns.DATE_TAKEN, MediaStore.MediaColumns.DATE_ADDED),
            buildArgs(filter),
            null,
        )?.use { c ->
            val iTaken = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
            val iAdded = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            while (c.moveToNext()) {
                val taken = c.getLong(iTaken).takeIf { it > 0 } ?: (c.getLong(iAdded) * 1000)
                val date = Instant.ofEpochMilli(taken).atZone(zone)
                val key = date.year * 12 + date.monthValue
                if (key != lastKey) {
                    if (lastKey != Int.MIN_VALUE) out += DateSection(label, start, index - start)
                    lastKey = key
                    start = index
                    label = date.format(formatter)
                }
                index++
            }
        }
        if (index > start) out += DateSection(label, start, index - start)
        return out
    }

    fun buckets(resolver: ContentResolver): List<BucketRow> {
        val args = buildArgs(MediaFilter(includeLocked = true))
        val map = LinkedHashMap<Long, Accumulator>()
        resolver.query(COLLECTION, BUCKET_PROJECTION, args, null)?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val iType = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
            val iBucket = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_ID)
            val iName = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
            val iPath = c.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
            val iTaken = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
            val iAdded = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            while (c.moveToNext()) {
                val bucketId = c.getLong(iBucket)
                val acc = map.getOrPut(bucketId) {
                    // Rows arrive newest first, so the first row of a bucket is its cover.
                    val id = c.getLong(iId)
                    val base = if (c.getInt(iType) == TYPE_VIDEO)
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    else
                        MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    val added = c.getLong(iAdded) * 1000
                    Accumulator(
                        name = c.getString(iName) ?: "Unknown",
                        path = c.getString(iPath) ?: "",
                        cover = ContentUris.withAppendedId(base, id),
                        newest = c.getLong(iTaken).takeIf { it > 0 } ?: added,
                    )
                }
                acc.count++
            }
        }
        return map.map { (id, a) -> BucketRow(id, a.name, a.path, a.count, a.cover, a.newest) }
    }

    private class Accumulator(val name: String, val path: String, val cover: Uri, val newest: Long) {
        var count = 0
    }

    private fun buildArgs(f: MediaFilter): Bundle {
        val clauses = ArrayList<String>()
        val selectionArgs = ArrayList<String>()

        clauses += when (f.type) {
            MediaType.ALL -> "${MediaStore.Files.FileColumns.MEDIA_TYPE} IN ($TYPE_IMAGE,$TYPE_VIDEO)"
            MediaType.IMAGES -> "${MediaStore.Files.FileColumns.MEDIA_TYPE} = $TYPE_IMAGE"
            MediaType.VIDEOS -> "${MediaStore.Files.FileColumns.MEDIA_TYPE} = $TYPE_VIDEO"
        }
        f.bucketId?.let {
            clauses += "${MediaStore.MediaColumns.BUCKET_ID} = ?"
            selectionArgs += it.toString()
        }
        if (f.excludedBucketIds.isNotEmpty()) {
            clauses += "${MediaStore.MediaColumns.BUCKET_ID} NOT IN (${f.excludedBucketIds.joinToString(",")})"
        }
        f.addedAfterSec?.let { clauses += "${MediaStore.MediaColumns.DATE_ADDED} >= $it" }
        f.takenFrom?.let { clauses += "${MediaStore.MediaColumns.DATE_TAKEN} >= $it" }
        f.takenTo?.let { clauses += "${MediaStore.MediaColumns.DATE_TAKEN} < $it" }
        f.ids?.let {
            clauses += "${MediaStore.MediaColumns._ID} IN (${it.joinToString(",")})"
        }

        val columns: Array<String>
        val descending: Boolean
        when (f.sort) {
            MediaSort.NEWEST -> {
                columns = arrayOf(MediaStore.MediaColumns.DATE_TAKEN, MediaStore.MediaColumns.DATE_ADDED, MediaStore.MediaColumns._ID)
                descending = true
            }
            MediaSort.OLDEST -> {
                columns = arrayOf(MediaStore.MediaColumns.DATE_TAKEN, MediaStore.MediaColumns.DATE_ADDED, MediaStore.MediaColumns._ID)
                descending = false
            }
            MediaSort.LARGEST -> {
                columns = arrayOf(MediaStore.MediaColumns.SIZE, MediaStore.MediaColumns._ID)
                descending = true
            }
            MediaSort.NAME -> {
                columns = arrayOf(MediaStore.MediaColumns.DISPLAY_NAME)
                descending = false
            }
        }

        return Bundle().apply {
            putString(ContentResolver.QUERY_ARG_SQL_SELECTION, clauses.joinToString(" AND "))
            putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, selectionArgs.toTypedArray())
            putStringArray(ContentResolver.QUERY_ARG_SORT_COLUMNS, columns)
            putInt(
                ContentResolver.QUERY_ARG_SORT_DIRECTION,
                if (descending) ContentResolver.QUERY_SORT_DIRECTION_DESCENDING
                else ContentResolver.QUERY_SORT_DIRECTION_ASCENDING,
            )
            putInt(
                MediaStore.QUERY_ARG_MATCH_TRASHED,
                when (f.trash) {
                    TrashMode.EXCLUDE -> MediaStore.MATCH_EXCLUDE
                    TrashMode.ONLY -> MediaStore.MATCH_ONLY
                    TrashMode.INCLUDE -> MediaStore.MATCH_INCLUDE
                },
            )
        }
    }

    private class Reader(c: Cursor) {
        private val iId = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
        private val iType = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
        private val iName = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
        private val iMime = c.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
        private val iTaken = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
        private val iAdded = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
        private val iSize = c.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
        private val iWidth = c.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
        private val iHeight = c.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
        private val iDuration = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DURATION)
        private val iBucket = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_ID)
        private val iBucketName = c.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
        private val iPath = c.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
        private val iTrashed = c.getColumnIndexOrThrow(MediaStore.MediaColumns.IS_TRASHED)
        private val iExpires = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_EXPIRES)

        fun read(c: Cursor): MediaItem {
            val isVideo = c.getInt(iType) == TYPE_VIDEO
            val id = c.getLong(iId)
            val base = if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val added = c.getLong(iAdded) * 1000
            return MediaItem(
                id = id,
                uri = ContentUris.withAppendedId(base, id),
                displayName = c.getString(iName) ?: "",
                mimeType = c.getString(iMime) ?: "",
                isVideo = isVideo,
                dateTaken = c.getLong(iTaken).takeIf { it > 0 } ?: added,
                dateAdded = added,
                size = c.getLong(iSize),
                width = c.getInt(iWidth),
                height = c.getInt(iHeight),
                durationMs = c.getLong(iDuration),
                bucketId = c.getLong(iBucket),
                bucketName = c.getString(iBucketName) ?: "",
                relativePath = c.getString(iPath) ?: "",
                isTrashed = c.getInt(iTrashed) == 1,
                expiresAt = c.getLong(iExpires) * 1000,
            )
        }
    }
}
