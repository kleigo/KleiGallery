package com.klei.gallery.ui.editor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.segmentation.subject.SubjectSegmentation
import com.google.mlkit.vision.segmentation.subject.SubjectSegmenterOptions
import com.klei.gallery.data.tools.AspectPreset
import com.klei.gallery.data.tools.EditParams
import com.klei.gallery.data.tools.EditRenderer
import com.klei.gallery.data.tools.FilterPreset
import com.klei.gallery.data.tools.Inpainter
import com.klei.gallery.data.tools.MediaTools
import com.klei.gallery.data.tools.Stroke
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

private enum class Tool(val label: String) { CROP("Crop"), FILTERS("Filters"), ADJUST("Adjust"), MARKUP("Markup"), ERASE("Erase") }

private val INK_COLORS = listOf(0xFFFFFFFF, 0xFF000000, 0xFFF2545B, 0xFFFFD84D, 0xFF1FA971, 0xFF7EB6D9)

/** Non-destructive editor: the original file is never touched, Save writes a new copy to Pictures/KleiGallery. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditorScreen(uri: Uri, tools: MediaTools, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tool by remember { mutableStateOf(Tool.CROP) }
    var params by remember { mutableStateOf(EditParams()) }
    val strokes = remember { mutableStateListOf<Stroke>() }
    var inkColor by remember { mutableStateOf(INK_COLORS[2].toInt()) }
    var inkWidth by remember { mutableFloatStateOf(0.012f) }
    var working by remember { mutableStateOf<Bitmap?>(null) }
    var previous by remember { mutableStateOf<Bitmap?>(null) }
    var erased by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var eraseByTap by remember { mutableStateOf(true) }
    val brush = remember { mutableStateListOf<Stroke>() }

    val loaded by produceState<Bitmap?>(null, uri) {
        value = withContext(Dispatchers.IO) { runCatching { tools.loadBitmap(uri, 2048) }.getOrNull() }
    }
    val base = working ?: loaded
    val preview by produceState<Bitmap?>(null, base, params) {
        value = base?.let { b -> withContext(Dispatchers.Default) { EditRenderer.render(b, params, 1280) } }
    }

    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

    fun save() {
        val src = base ?: return
        busy = true
        scope.launch {
            val saved = withContext(Dispatchers.Default) {
                runCatching {
                    val full = if (erased) src else tools.loadBitmap(uri, 4096)
                    val out = EditRenderer.render(full, params, 4096)
                    EditRenderer.drawStrokes(out, strokes.toList())
                    tools.saveImage(out, "Klei_edit_${System.currentTimeMillis()}.jpg", png = false)
                }.getOrNull()
            }
            busy = false
            toast(if (saved != null) "Saved a copy to Pictures/KleiGallery" else "Could not save")
        }
    }

    fun runErase(mask: BooleanArray, bmp: Bitmap) {
        busy = true
        scope.launch {
            val result = withContext(Dispatchers.Default) {
                runCatching { Inpainter.fill(bmp, Inpainter.dilate(mask, bmp.width, bmp.height, 4)) }.getOrNull()
            }
            if (result != null) {
                previous = bmp
                working = result
                erased = true
                brush.clear()
            } else toast("Erase failed")
            busy = false
        }
    }

    Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.White) }
            Text("Edit", color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (previous != null) {
                IconButton(onClick = { working = previous; previous = null }) { Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo erase", tint = Color.White) }
            }
            Button(onClick = { save() }, enabled = !busy && base != null) { Text(if (busy) "Working..." else "Save copy") }
        }

        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val shown: Bitmap? = if (tool == Tool.ERASE) base else preview
            if (shown == null) {
                Text("Loading...", color = Color.White, modifier = Modifier.align(Alignment.Center))
            } else {
                val aspect = shown.width.toFloat() / shown.height
                val boxAspect = maxWidth / maxHeight
                val fitW = if (aspect > boxAspect) maxWidth else maxHeight * aspect
                val fitH = if (aspect > boxAspect) maxWidth / aspect else maxHeight
                Box(Modifier.align(Alignment.Center).size(fitW, fitH)) {
                    Image(shown.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                    val liveStrokes = if (tool == Tool.ERASE) brush.toList() else strokes.toList()
                    ComposeCanvas(
                        Modifier
                            .fillMaxSize()
                            .pointerInput(tool, eraseByTap, inkColor, inkWidth, base) {
                                val w = size.width.toFloat()
                                val h = size.height.toFloat()
                                if (tool == Tool.MARKUP || (tool == Tool.ERASE && !eraseByTap)) {
                                    val target = if (tool == Tool.MARKUP) strokes else brush
                                    val color = if (tool == Tool.MARKUP) inkColor else 0x99F2545B.toInt()
                                    val width = if (tool == Tool.MARKUP) inkWidth else 0.04f
                                    detectDragGestures(
                                        onDragStart = { o -> target += Stroke(listOf(o.x / w to o.y / h), color, width) },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            val last = target.last()
                                            target[target.lastIndex] = last.copy(points = last.points + (change.position.x / w to change.position.y / h))
                                        },
                                    )
                                } else if (tool == Tool.ERASE) {
                                    detectTapGestures { o ->
                                        val bmp = base ?: return@detectTapGestures
                                        busy = true
                                        scope.launch {
                                            val mask = withContext(Dispatchers.Default) { subjectMaskAt(bmp, (o.x / w * bmp.width).toInt(), (o.y / h * bmp.height).toInt()) }
                                            busy = false
                                            if (mask == null) toast("No subject found there. Try the brush.") else runErase(mask, bmp)
                                        }
                                    }
                                }
                            },
                    ) {
                        liveStrokes.forEach { st ->
                            if (st.points.isEmpty()) return@forEach
                            val path = androidx.compose.ui.graphics.Path()
                            st.points.forEachIndexed { i, (x, y) -> if (i == 0) path.moveTo(x * size.width, y * size.height) else path.lineTo(x * size.width, y * size.height) }
                            if (st.points.size == 1) path.lineTo(st.points[0].first * size.width + 0.1f, st.points[0].second * size.height)
                            drawPath(path, Color(st.color), style = DrawStroke(width = st.width * size.width, cap = StrokeCap.Round))
                        }
                    }
                }
            }
        }

        TabRow(selectedTabIndex = tool.ordinal, containerColor = Color(0xFF0A121A)) {
            Tool.entries.forEach { t -> Tab(selected = tool == t, onClick = { tool = t }, text = { Text(t.label) }) }
        }
        Column(
            Modifier.fillMaxWidth().background(Color(0xFF0A121A)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (tool) {
                Tool.CROP -> {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AspectPreset.entries.forEach { a -> FilterChip(selected = params.aspect == a, onClick = { params = params.copy(aspect = a) }, label = { Text(a.label) }) }
                        IconButton(onClick = { params = params.copy(quarterTurns = (params.quarterTurns + 1) % 4) }) {
                            Icon(Icons.Filled.RotateRight, contentDescription = "Rotate", tint = Color.White)
                        }
                    }
                    Text("Straighten ${"%.1f".format(params.straighten)} deg", color = Color.White)
                    Slider(value = params.straighten, onValueChange = { params = params.copy(straighten = it) }, valueRange = -30f..30f)
                }
                Tool.FILTERS -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterPreset.entries.forEach { f -> FilterChip(selected = params.filter == f, onClick = { params = params.copy(filter = f) }, label = { Text(f.label) }) }
                }
                Tool.ADJUST -> {
                    Text("Brightness", color = Color.White)
                    Slider(value = params.brightness, onValueChange = { params = params.copy(brightness = it) }, valueRange = -0.4f..0.4f)
                    Text("Contrast", color = Color.White)
                    Slider(value = params.contrast, onValueChange = { params = params.copy(contrast = it) }, valueRange = 0.6f..1.5f)
                    Text("Warmth", color = Color.White)
                    Slider(value = params.warmth, onValueChange = { params = params.copy(warmth = it) }, valueRange = -1f..1f)
                }
                Tool.MARKUP -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        INK_COLORS.forEach { c ->
                            Box(
                                Modifier.size(if (inkColor == c.toInt()) 34.dp else 28.dp).clip(CircleShape).background(Color(c))
                                    .pointerInput(c) { detectTapGestures { inkColor = c.toInt() } },
                            )
                        }
                        IconButton(onClick = { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) }) {
                            Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo stroke", tint = Color.White)
                        }
                    }
                    Slider(value = inkWidth, onValueChange = { inkWidth = it }, valueRange = 0.004f..0.04f)
                }
                Tool.ERASE -> {
                    Text("Experimental. Works best on small objects over simple backgrounds. Exports up to 2048 px.", color = Color(0xFFA9BECC), style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = eraseByTap, onClick = { eraseByTap = true }, label = { Text("Tap a subject") })
                        FilterChip(selected = !eraseByTap, onClick = { eraseByTap = false }, label = { Text("Brush") })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!eraseByTap) {
                            Button(enabled = brush.isNotEmpty() && !busy, onClick = {
                                val bmp = base ?: return@Button
                                runErase(brushMask(brush.toList(), bmp.width, bmp.height), bmp)
                            }) { Text("Erase painted area") }
                        }
                        OutlinedButton(enabled = !busy && base != null, onClick = {
                            val bmp = base ?: return@OutlinedButton
                            busy = true
                            scope.launch {
                                val cut = withContext(Dispatchers.Default) { runCatching { cutOut(bmp) }.getOrNull() }
                                val saved = cut?.let { tools.saveImage(it, "Klei_cutout_${System.currentTimeMillis()}.png", png = true) }
                                busy = false
                                toast(if (saved != null) "Subject cut-out saved as PNG" else "Could not isolate a subject")
                            }
                        }) { Text("Save subject cut-out") }
                    }
                }
            }
        }
    }
}

private fun brushMask(strokes: List<Stroke>, w: Int, h: Int): BooleanArray {
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    for (st in strokes) {
        paint.strokeWidth = st.width * w
        val path = android.graphics.Path()
        st.points.forEachIndexed { i, (x, y) -> if (i == 0) path.moveTo(x * w, y * h) else path.lineTo(x * w, y * h) }
        if (st.points.size == 1) path.lineTo(st.points[0].first * w + 0.1f, st.points[0].second * h)
        canvas.drawPath(path, paint)
    }
    val px = IntArray(w * h)
    bmp.getPixels(px, 0, w, 0, 0, w, h)
    bmp.recycle()
    return BooleanArray(w * h) { (px[it] ushr 24) > 40 }
}

/** Finds the subject under (x, y) with ML Kit Subject Segmentation and returns its pixel mask. */
private suspend fun subjectMaskAt(bmp: Bitmap, x: Int, y: Int): BooleanArray? {
    val options = SubjectSegmenterOptions.Builder()
        .enableMultipleSubjects(SubjectSegmenterOptions.SubjectResultOptions.Builder().enableConfidenceMask().build())
        .build()
    val client = SubjectSegmentation.getClient(options)
    return try {
        val result = client.process(InputImage.fromBitmap(bmp, 0)).await()
        for (subject in result.subjects) {
            val conf = subject.confidenceMask ?: continue
            val lx = x - subject.startX
            val ly = y - subject.startY
            if (lx < 0 || ly < 0 || lx >= subject.width || ly >= subject.height) continue
            if (conf.get(ly * subject.width + lx) <= 0.5f) continue
            val mask = BooleanArray(bmp.width * bmp.height)
            for (yy in 0 until subject.height) for (xx in 0 until subject.width) {
                if (conf.get(yy * subject.width + xx) > 0.5f) {
                    val gx = subject.startX + xx
                    val gy = subject.startY + yy
                    if (gx in 0 until bmp.width && gy in 0 until bmp.height) mask[gy * bmp.width + gx] = true
                }
            }
            return mask
        }
        null
    } finally {
        client.close()
    }
}

private suspend fun cutOut(bmp: Bitmap): Bitmap? {
    val client = SubjectSegmentation.getClient(SubjectSegmenterOptions.Builder().enableForegroundBitmap().build())
    return try {
        client.process(InputImage.fromBitmap(bmp, 0)).await().foregroundBitmap
    } finally {
        client.close()
    }
}
