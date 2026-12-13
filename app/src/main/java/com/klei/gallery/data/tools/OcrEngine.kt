package com.klei.gallery.data.tools

import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.klei.gallery.domain.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** One recognised line. Coordinates are fractions (0..1) of the image so they scale with any display size. */
data class OcrLine(val text: String, val left: Float, val top: Float, val right: Float, val bottom: Float)

data class OcrResult(val aspect: Float, val lines: List<OcrLine>) {
    val fullText: String get() = lines.joinToString("\n") { it.text }
}

@Singleton
class OcrEngine @Inject constructor(private val tools: MediaTools) {
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    suspend fun recognize(item: MediaItem): OcrResult? = withContext(Dispatchers.Default) {
        if (item.isVideo) return@withContext null
        val bitmap = tools.loadBitmap(item.uri, 1600)
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        val text = recognizer.process(InputImage.fromBitmap(bitmap, 0)).await()
        bitmap.recycle()
        val lines = text.textBlocks.flatMap { it.lines }.mapNotNull { line ->
            line.boundingBox?.let { b -> OcrLine(line.text, b.left / w, b.top / h, b.right / w, b.bottom / h) }
        }
        if (lines.isEmpty()) null else OcrResult(w / h, lines)
    }
}
