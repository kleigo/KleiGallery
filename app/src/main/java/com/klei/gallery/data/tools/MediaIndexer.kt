package com.klei.gallery.data.tools

import android.content.Context
import android.location.Geocoder
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.klei.gallery.data.local.LabelDao
import com.klei.gallery.data.local.MediaIndexEntity
import com.klei.gallery.data.local.MediaLabelEntity
import com.klei.gallery.data.media.MediaQueries
import com.klei.gallery.domain.MediaFilter
import com.klei.gallery.domain.MediaType
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

data class IndexProgress(val done: Int = 0, val total: Int = 0, val running: Boolean = false)

/** Labels every photo on-device with ML Kit, reads its text and location, and caches the results in Room. */
@Singleton
class MediaIndexer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val labelDao: LabelDao,
    private val tools: MediaTools,
) {
    private val mutex = Mutex()
    private val _progress = MutableStateFlow(IndexProgress())
    val progress: StateFlow<IndexProgress> = _progress

    suspend fun run() {
        if (mutex.isLocked) return
        mutex.withLock {
            withContext(Dispatchers.Default) {
                val filter = MediaFilter(type = MediaType.IMAGES, includeLocked = true)
                val resolver = context.contentResolver
                val total = MediaQueries.count(resolver, filter)
                val done = labelDao.indexedIds().toHashSet()
                var processed = done.size.coerceAtMost(total)
                _progress.value = IndexProgress(processed, total, true)
                val labeler = ImageLabeling.getClient(ImageLabelerOptions.Builder().setConfidenceThreshold(0.6f).build())
                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                try {
                    var offset = 0
                    while (true) {
                        val page = MediaQueries.query(resolver, filter, offset, 200)
                        if (page.isEmpty()) break
                        offset += page.size
                        for (item in page) {
                            if (item.id in done) continue
                            try {
                                val bitmap = tools.loadBitmap(item.uri, 1280)
                                val image = InputImage.fromBitmap(bitmap, 0)
                                val labels = labeler.process(image).await()
                                val text = recognizer.process(image).await().text
                                bitmap.recycle()
                                val exif = tools.readExif(item)
                                val place = if (exif.latitude != null && exif.longitude != null) {
                                    reverseGeocode(exif.latitude, exif.longitude)
                                } else null
                                labelDao.insertLabels(labels.map {
                                    MediaLabelEntity(item.id, it.text.lowercase(Locale.ROOT), it.confidence)
                                })
                                labelDao.upsertIndex(
                                    MediaIndexEntity(
                                        mediaId = item.id,
                                        indexedAt = System.currentTimeMillis(),
                                        ocrText = text.take(4000).ifBlank { null },
                                        latitude = exif.latitude,
                                        longitude = exif.longitude,
                                        place = place,
                                    ),
                                )
                            } catch (e: Exception) {
                                // An unreadable file is marked as indexed so it is not retried on every launch.
                                labelDao.upsertIndex(MediaIndexEntity(item.id, System.currentTimeMillis()))
                            }
                            processed++
                            if (processed % 5 == 0) _progress.value = IndexProgress(processed, total, true)
                        }
                    }
                } finally {
                    labeler.close()
                    recognizer.close()
                    _progress.value = IndexProgress(processed, total, false)
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun reverseGeocode(lat: Double, lon: Double): String? = runCatching {
        Geocoder(context, Locale.getDefault()).getFromLocation(lat, lon, 1)?.firstOrNull()?.let { a ->
            listOfNotNull(a.subLocality, a.locality, a.adminArea, a.countryName).distinct().joinToString(", ")
        }
    }.getOrNull()
}
