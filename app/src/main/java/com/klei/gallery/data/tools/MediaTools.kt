package com.klei.gallery.data.tools

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.klei.gallery.core.MediaPermissions
import com.klei.gallery.domain.MediaItem
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

data class ExifInfo(val rows: List<Pair<String, String>>, val latitude: Double?, val longitude: Double?)

/** Decoding, saving, EXIF reading and metadata-free sharing. All methods block, so call them off the main thread. */
@Singleton
class MediaTools @Inject constructor(@ApplicationContext private val context: Context) {
    private val resolver get() = context.contentResolver

    fun loadBitmap(uri: Uri, maxSize: Int): Bitmap {
        val source = ImageDecoder.createSource(resolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val longest = maxOf(info.size.width, info.size.height)
            if (longest > maxSize) {
                val f = maxSize.toFloat() / longest
                decoder.setTargetSize(
                    (info.size.width * f).toInt().coerceAtLeast(1),
                    (info.size.height * f).toInt().coerceAtLeast(1),
                )
            }
        }
    }

    fun videoDurationMs(uri: Uri): Long {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, uri)
            r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (e: Exception) {
            0L
        } finally {
            r.release()
        }
    }

    fun videoFrame(uri: Uri, timeMs: Long, maxSide: Int): Bitmap? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, uri)
            val full = r.getFrameAtTime(timeMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST) ?: return null
            val f = maxSide.toFloat() / maxOf(full.width, full.height)
            if (f >= 1f) full else Bitmap.createScaledBitmap(full, (full.width * f).toInt(), (full.height * f).toInt(), true)
        } catch (e: Exception) {
            null
        } finally {
            r.release()
        }
    }

    fun saveImage(bitmap: Bitmap, name: String, png: Boolean): Uri? {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, if (png) "image/png" else "image/jpeg")
            put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/KleiGallery")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: return null
        resolver.openOutputStream(uri)?.use {
            bitmap.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 95, it)
        }
        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return uri
    }

    /** Saves a GIF into Pictures/KleiGallery, or a PDF into Download/KleiGallery. */
    fun saveBytes(bytes: ByteArray, name: String, mime: String, asDownload: Boolean): Uri? {
        val folder = if (asDownload) Environment.DIRECTORY_DOWNLOADS else Environment.DIRECTORY_PICTURES
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$folder/KleiGallery")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val collection = if (asDownload) MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        else MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values) ?: return null
        resolver.openOutputStream(uri)?.use { it.write(bytes) }
        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return uri
    }

    fun readExif(item: MediaItem): ExifInfo {
        val rows = ArrayList<Pair<String, String>>()
        var lat: Double? = null
        var lon: Double? = null
        rows += "Date" to Instant.ofEpochMilli(item.dateTaken).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("EEE, MMM d, yyyy  h:mm:ss a"))
        rows += "File" to item.displayName
        rows += "Path" to (item.relativePath + item.displayName)
        rows += "Size" to formatSize(item.size)
        if (item.width > 0 && item.height > 0) {
            val mp = item.width.toLong() * item.height / 1_000_000.0
            rows += "Resolution" to "${item.width} x ${item.height}  (${"%.1f".format(mp)} MP)"
        }
        rows += "Type" to item.mimeType
        if (!item.isVideo) {
            runCatching {
                val source = if (MediaPermissions.hasMediaLocation(context)) MediaStore.setRequireOriginal(item.uri) else item.uri
                resolver.openInputStream(source)?.use { stream ->
                    val exif = ExifInterface(stream)
                    val make = exif.getAttribute(ExifInterface.TAG_MAKE)
                    val model = exif.getAttribute(ExifInterface.TAG_MODEL)
                    if (make != null || model != null) rows += "Camera" to listOfNotNull(make, model).joinToString(" ")
                    exif.getAttribute(ExifInterface.TAG_LENS_MODEL)?.let { rows += "Lens" to it }
                    exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)?.toDoubleOrNull()?.let {
                        rows += "Shutter" to if (it < 1) "1/${(1 / it).toInt()} s" else "$it s"
                    }
                    exif.getAttribute(ExifInterface.TAG_F_NUMBER)?.let { rows += "Aperture" to "f/$it" }
                    exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.let { rows += "ISO" to it }
                    exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0).takeIf { it > 0 }
                        ?.let { rows += "Focal length" to "${"%.1f".format(it)} mm" }
                    exif.latLong?.let {
                        lat = it[0]
                        lon = it[1]
                    }
                }
            }
        }
        val la = lat
        val lo = lon
        if (la != null && lo != null) {
            rows += "GPS" to "${"%.5f".format(la)}, ${"%.5f".format(lo)}"
        } else if (!item.isVideo) {
            rows += "GPS" to if (MediaPermissions.hasMediaLocation(context)) "None" else "Hidden (location access not granted)"
        }
        return ExifInfo(rows, la, lo)
    }

    /** Re-encodes the pixels into a cache file, which drops EXIF and GPS, and returns a shareable URI. */
    fun cleanShareUri(item: MediaItem): Uri {
        val bitmap = loadBitmap(item.uri, 6000)
        val png = item.mimeType == "image/png"
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        val file = File(dir, "klei_${item.id}.${if (png) "png" else "jpg"}")
        file.outputStream().use {
            bitmap.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 97, it)
        }
        bitmap.recycle()
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }

    companion object {
        fun formatSize(bytes: Long): String = when {
            bytes >= 1_048_576 -> "${"%.1f".format(bytes / 1_048_576.0)} MB"
            bytes >= 1024 -> "${bytes / 1024} KB"
            else -> "$bytes B"
        }
    }
}
