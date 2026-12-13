package com.klei.gallery.ui.tools

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AColor
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.klei.gallery.data.tools.CollageRenderer
import com.klei.gallery.data.tools.CollageTemplate
import com.klei.gallery.data.tools.GifWriter
import com.klei.gallery.data.tools.MediaTools
import com.klei.gallery.ui.common.SubScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

private fun stamp() = System.currentTimeMillis().toString()

@Composable
private fun Labeled(label: String, value: String, content: @Composable () -> Unit) {
    Column {
        Text("$label: $value", style = MaterialTheme.typography.labelLarge)
        content()
    }
}

// ---------- Collage ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CollageScreen(tools: MediaTools, onBack: () -> Unit) {
    var uris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var template by remember { mutableStateOf(CollageTemplate.GRID) }
    var spacing by remember { mutableFloatStateOf(12f) }
    var radius by remember { mutableFloatStateOf(24f) }
    var bgIndex by remember { mutableStateOf(0) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val backgrounds = listOf("White" to AColor.WHITE, "Midnight" to 0xFF0A121A.toInt(), "Mist" to 0xFFE9F2F8.toInt(), "Cerulean" to 0xFF3B6E8C.toInt())

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(9)) { uris = it }
    val bitmaps by produceState<List<Bitmap>>(emptyList(), uris) {
        value = withContext(Dispatchers.IO) { uris.mapNotNull { runCatching { tools.loadBitmap(it, 1400) }.getOrNull() } }
    }
    val preview by produceState<Bitmap?>(null, bitmaps, template, spacing, radius, bgIndex) {
        value = if (bitmaps.isEmpty()) null else withContext(Dispatchers.Default) {
            CollageRenderer.render(bitmaps, template, spacing / 1000f * 720, radius / 1000f * 720, backgrounds[bgIndex].second, 720)
        }
    }

    SubScreen("Collage maker", onBack) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Button(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, modifier = Modifier.fillMaxWidth()) {
                Text(if (uris.isEmpty()) "Choose photos (up to 9)" else "${uris.size} photos chosen, change")
            }
            preview?.let { Image(it.asImageBitmap(), contentDescription = "Collage preview", modifier = Modifier.fillMaxWidth().height(340.dp), contentScale = ContentScale.Fit) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CollageTemplate.entries.forEach { t -> FilterChip(selected = template == t, onClick = { template = t }, label = { Text(t.label) }) }
            }
            Labeled("Spacing", "${spacing.roundToInt()}") { Slider(value = spacing, onValueChange = { spacing = it }, valueRange = 0f..60f) }
            Labeled("Corner radius", "${radius.roundToInt()}") { Slider(value = radius, onValueChange = { radius = it }, valueRange = 0f..120f) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                backgrounds.forEachIndexed { i, (name, _) -> FilterChip(selected = bgIndex == i, onClick = { bgIndex = i }, label = { Text(name) }) }
            }
            Button(
                enabled = bitmaps.isNotEmpty() && !busy,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    busy = true
                    scope.launch {
                        val saved = withContext(Dispatchers.Default) {
                            val out = CollageRenderer.render(bitmaps, template, spacing / 1000f * 2048, radius / 1000f * 2048, backgrounds[bgIndex].second, 2048)
                            tools.saveImage(out, "Klei_collage_${stamp()}.png", png = true)
                        }
                        status = if (saved != null) "Saved to Pictures/KleiGallery" else "Could not save the collage"
                        busy = false
                    }
                },
            ) { Text(if (busy) "Saving..." else "Save collage") }
            status?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        }
    }
}

// ---------- GIF ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GifScreen(tools: MediaTools, onBack: () -> Unit) {
    var fromVideo by remember { mutableStateOf(false) }
    var photos by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var video by remember { mutableStateOf<Uri?>(null) }
    var videoMs by remember { mutableStateOf(0L) }
    var startFrac by remember { mutableFloatStateOf(0f) }
    var seconds by remember { mutableFloatStateOf(2f) }
    var delayMs by remember { mutableFloatStateOf(400f) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) { photos = it }
    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        video = uri
        videoMs = uri?.let { tools.videoDurationMs(it) } ?: 0L
    }
    val firstFrame by produceState<Bitmap?>(null, fromVideo, photos, video) {
        value = withContext(Dispatchers.IO) {
            runCatching { if (fromVideo) video?.let { tools.videoFrame(it, 0, 480) } else photos.firstOrNull()?.let { tools.loadBitmap(it, 480) } }.getOrNull()
        }
    }

    SubScreen("GIF maker", onBack) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !fromVideo, onClick = { fromVideo = false }, label = { Text("Burst photos") })
                FilterChip(selected = fromVideo, onClick = { fromVideo = true }, label = { Text("Video clip") })
            }
            if (!fromVideo) {
                Button(onClick = { photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (photos.isEmpty()) "Choose photos (2 to 30)" else "${photos.size} photos chosen, change")
                }
                Labeled("Frame delay", "${delayMs.roundToInt()} ms") { Slider(value = delayMs, onValueChange = { delayMs = it }, valueRange = 100f..1000f) }
            } else {
                Button(onClick = { videoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (video == null) "Choose a video" else "Video chosen, change")
                }
                if (video != null && videoMs > 0) {
                    Labeled("Start", "%.1f s".format(startFrac * videoMs / 1000f)) { Slider(value = startFrac, onValueChange = { startFrac = it }, valueRange = 0f..0.95f) }
                    Labeled("Length", "%.1f s".format(seconds)) { Slider(value = seconds, onValueChange = { seconds = it }, valueRange = 1f..5f) }
                }
            }
            firstFrame?.let { Image(it.asImageBitmap(), contentDescription = "First frame", modifier = Modifier.fillMaxWidth().height(240.dp), contentScale = ContentScale.Fit) }
            Button(
                enabled = !busy && ((!fromVideo && photos.size >= 2) || (fromVideo && video != null && videoMs > 0)),
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    busy = true
                    status = "Building GIF..."
                    scope.launch {
                        val bytes = withContext(Dispatchers.Default) {
                            runCatching {
                                val frames = ArrayList<Bitmap>()
                                var delay = delayMs.roundToInt()
                                if (fromVideo) {
                                    delay = 125
                                    val startMs = (startFrac * videoMs).toLong()
                                    val count = (seconds * 8).toInt()
                                    for (i in 0 until count) {
                                        val t = (startMs + i * 125L).coerceAtMost(videoMs - 1)
                                        tools.videoFrame(video!!, t, 480)?.let { frames += it }
                                    }
                                } else {
                                    photos.forEach { frames += tools.loadBitmap(it, 480) }
                                }
                                if (frames.size < 2) error("Not enough frames")
                                val scale = 480f / max(frames[0].width, frames[0].height)
                                val w = (frames[0].width * scale).toInt().coerceAtLeast(2)
                                val h = (frames[0].height * scale).toInt().coerceAtLeast(2)
                                val gif = GifWriter(w, h, delay)
                                val paint = Paint(Paint.FILTER_BITMAP_FLAG)
                                for (f in frames) {
                                    val canvasBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                    val c = Canvas(canvasBmp)
                                    c.drawColor(AColor.BLACK)
                                    val s = max(w / f.width.toFloat(), h / f.height.toFloat())
                                    val dst = RectF((w - f.width * s) / 2, (h - f.height * s) / 2, (w + f.width * s) / 2, (h + f.height * s) / 2)
                                    c.drawBitmap(f, null, dst, paint)
                                    val px = IntArray(w * h)
                                    canvasBmp.getPixels(px, 0, w, 0, 0, w, h)
                                    gif.addFrame(px)
                                }
                                gif.finish()
                            }.getOrNull()
                        }
                        val saved = bytes?.let { tools.saveBytes(it, "Klei_${stamp()}.gif", "image/gif", asDownload = false) }
                        status = if (saved != null) "Saved GIF to Pictures/KleiGallery" else "Could not build the GIF"
                        busy = false
                    }
                },
            ) { Text(if (busy) "Working..." else "Create GIF") }
            status?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        }
    }
}

// ---------- PDF ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PdfScreen(tools: MediaTools, onBack: () -> Unit) {
    var uris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var landscape by remember { mutableStateOf(false) }
    var margin by remember { mutableFloatStateOf(24f) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { uris = it }

    SubScreen("Images to PDF", onBack) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Button(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, modifier = Modifier.fillMaxWidth()) {
                Text(if (uris.isEmpty()) "Choose photos (up to 50)" else "${uris.size} photos chosen, change")
            }
            Text("Pages follow the order you picked them in.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = !landscape, onClick = { landscape = false }, label = { Text("A4 portrait") })
                FilterChip(selected = landscape, onClick = { landscape = true }, label = { Text("A4 landscape") })
            }
            Labeled("Margin", "${margin.roundToInt()} pt") { Slider(value = margin, onValueChange = { margin = it }, valueRange = 0f..60f) }
            Button(
                enabled = uris.isNotEmpty() && !busy,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    busy = true
                    status = "Building PDF..."
                    scope.launch {
                        val bytes = withContext(Dispatchers.Default) {
                            runCatching {
                                val pw = if (landscape) 842 else 595
                                val ph = if (landscape) 595 else 842
                                val doc = PdfDocument()
                                val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
                                uris.forEachIndexed { i, uri ->
                                    val bmp = tools.loadBitmap(uri, 1800)
                                    val page = doc.startPage(PdfDocument.PageInfo.Builder(pw, ph, i + 1).create())
                                    val boxW = pw - margin * 2
                                    val boxH = ph - margin * 2
                                    val s = minOf(boxW / bmp.width, boxH / bmp.height)
                                    val dw = bmp.width * s
                                    val dh = bmp.height * s
                                    val left = (pw - dw) / 2
                                    val top = (ph - dh) / 2
                                    page.canvas.drawBitmap(bmp, null, RectF(left, top, left + dw, top + dh), paint)
                                    doc.finishPage(page)
                                    bmp.recycle()
                                }
                                val out = ByteArrayOutputStream()
                                doc.writeTo(out)
                                doc.close()
                                out.toByteArray()
                            }.getOrNull()
                        }
                        val saved = bytes?.let { tools.saveBytes(it, "Klei_${stamp()}.pdf", "application/pdf", asDownload = true) }
                        status = if (saved != null) "Saved PDF to Download/KleiGallery" else "Could not build the PDF"
                        busy = false
                    }
                },
            ) { Text(if (busy) "Working..." else "Create PDF") }
            status?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
        }
    }
}

// ---------- Photo editor entry ----------

@Composable
fun PickEditScreen(onPicked: (Uri) -> Unit, onBack: () -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) onPicked(uri) }
    SubScreen("Photo editor", onBack) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Edits are saved as a new copy. Your original photo is never changed.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, modifier = Modifier.fillMaxWidth()) {
                Text("Choose a photo to edit")
            }
        }
    }
}
