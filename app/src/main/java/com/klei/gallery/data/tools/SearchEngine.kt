package com.klei.gallery.data.tools

import android.content.Context
import com.klei.gallery.data.local.LabelDao
import com.klei.gallery.data.local.LabelCount
import com.klei.gallery.data.media.MediaQueries
import com.klei.gallery.domain.MediaFilter
import com.klei.gallery.domain.MediaRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.Month
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** Offline search across object labels, text in photos, place names, album names and dates. */
@Singleton
class SearchEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val labelDao: LabelDao,
    private val repository: MediaRepository,
) {
    suspend fun suggestions(): List<LabelCount> = labelDao.topLabels(14)

    suspend fun search(query: String): Set<Long> = withContext(Dispatchers.IO) {
        val q = query.trim().lowercase(Locale.getDefault())
        if (q.isEmpty()) return@withContext emptySet()
        val ids = LinkedHashSet<Long>()
        ids += labelDao.searchLabelIds(q)
        ids += labelDao.searchTextIds(q)
        ids += labelDao.searchPlaceIds(q)

        val resolver = context.contentResolver
        repository.observeAlbums(includeHidden = true, includeLocked = false).first()
            .filter { it.name.contains(q, ignoreCase = true) }
            .forEach { album ->
                MediaQueries.query(resolver, MediaFilter(bucketId = album.bucketId), 0, 20_000).forEach { ids += it.id }
            }

        val zone = ZoneId.systemDefault()
        val tokens = q.split(Regex("[\\s,/-]+")).filter { it.isNotEmpty() }
        val year = tokens.firstNotNullOfOrNull { t -> t.toIntOrNull()?.takeIf { it in 1990..2100 } }
        val month = tokens.firstNotNullOfOrNull { t ->
            Month.entries.firstOrNull { m ->
                val full = m.getDisplayName(TextStyle.FULL, Locale.getDefault()).lowercase()
                t == full || (t.length >= 3 && full.startsWith(t))
            }
        }
        if (year != null || month != null) {
            val years = if (year != null) listOf(year) else (LocalDate.now().year downTo LocalDate.now().year - 15).toList()
            for (y in years) {
                val from = if (month != null) LocalDate.of(y, month, 1) else LocalDate.of(y, 1, 1)
                val to = if (month != null) from.plusMonths(1) else from.plusYears(1)
                val filter = MediaFilter(
                    takenFrom = from.atStartOfDay(zone).toInstant().toEpochMilli(),
                    takenTo = to.atStartOfDay(zone).toInstant().toEpochMilli(),
                )
                MediaQueries.query(resolver, filter, 0, 20_000).forEach { ids += it.id }
            }
        }
        ids
    }
}
