package com.klei.gallery.data.tools

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

// ---------- Collage ----------

enum class CollageTemplate(val label: String) { GRID("Grid"), ROWS("Rows"), COLUMNS("Columns"), HERO("Hero") }

object CollageRenderer {
    private fun layout(t: CollageTemplate, n: Int, w: Float, h: Float, gap: Float): List<RectF> {
        fun cell(cols: Int, rows: Int, i: Int): RectF {
            val cw = (w - gap * (cols + 1)) / cols
            val ch = (h - gap * (rows + 1)) / rows
            val c = i % cols
            val r = i / cols
            return RectF(gap + c * (cw + gap), gap + r * (ch + gap), gap + c * (cw + gap) + cw, gap + r * (ch + gap) + ch)
        }
        return when (t) {
            CollageTemplate.GRID -> {
                val cols = ceil(sqrt(n.toFloat())).toInt()
                val rows = ceil(n / cols.toFloat()).toInt()
                List(n) { cell(cols, rows, it) }
            }
            CollageTemplate.ROWS -> List(n) { cell(1, n, it) }
            CollageTemplate.COLUMNS -> List(n) { cell(n, 1, it) }
            CollageTemplate.HERO -> {
                if (n == 1) return listOf(cell(1, 1, 0))
                val half = (w - gap * 3) / 2
                val rest = n - 1
                val ch = (h - gap * (rest + 1)) / rest
                buildList {
                    add(RectF(gap, gap, gap + half, h - gap))
                    for (i in 0 until rest) add(RectF(gap * 2 + half, gap + i * (ch + gap), gap * 2 + half + half, gap + i * (ch + gap) + ch))
                }
            }
        }
    }

    fun render(images: List<Bitmap>, template: CollageTemplate, spacingPx: Float, radiusPx: Float, background: Int, size: Int): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        canvas.drawColor(background)
        if (images.isEmpty()) return out
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        layout(template, images.size, size.toFloat(), size.toFloat(), spacingPx).forEachIndexed { i, rect ->
            val bmp = images[i]
            val scale = max(rect.width() / bmp.width, rect.height() / bmp.height)
            val dw = bmp.width * scale
            val dh = bmp.height * scale
            canvas.save()
            canvas.clipPath(Path().apply { addRoundRect(rect, radiusPx, radiusPx, Path.Direction.CW) })
            val m = Matrix().apply {
                postScale(scale, scale)
                postTranslate(rect.centerX() - dw / 2, rect.centerY() - dh / 2)
            }
            canvas.drawBitmap(bmp, m, paint)
            canvas.restore()
        }
        return out
    }
}

// ---------- Photo editor ----------

enum class AspectPreset(val label: String, val ratio: Float?) {
    ORIGINAL("Original", null), SQUARE("1:1", 1f), R43("4:3", 4f / 3f), R34("3:4", 3f / 4f),
    R169("16:9", 16f / 9f), R916("9:16", 9f / 16f),
}

enum class FilterPreset(val label: String) {
    NONE("Original"), VIVID("Vivid"), WARM("Warm"), COOL("Cool"), MONO("Mono"), NOIR("Noir"), FADE("Fade"), SEPIA("Sepia"),
}

data class EditParams(
    val quarterTurns: Int = 0,
    val straighten: Float = 0f,
    val aspect: AspectPreset = AspectPreset.ORIGINAL,
    val filter: FilterPreset = FilterPreset.NONE,
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val warmth: Float = 0f,
)

/** A freehand stroke. Points and width are fractions of the output frame, so it scales to any export size. */
data class Stroke(val points: List<Pair<Float, Float>>, val color: Int, val width: Float)

object EditRenderer {
    private fun saturation(s: Float) = ColorMatrix().apply { setSaturation(s) }
    private fun scaleOffset(scale: Float, offset: Float) = ColorMatrix(
        floatArrayOf(scale, 0f, 0f, 0f, offset, 0f, scale, 0f, 0f, offset, 0f, 0f, scale, 0f, offset, 0f, 0f, 0f, 1f, 0f),
    )

    fun colorMatrix(p: EditParams): ColorMatrix {
        val m = ColorMatrix()
        when (p.filter) {
            FilterPreset.NONE -> Unit
            FilterPreset.VIVID -> { m.postConcat(saturation(1.45f)); m.postConcat(scaleOffset(1.08f, -8f)) }
            FilterPreset.WARM -> m.postConcat(ColorMatrix(floatArrayOf(1.08f, 0f, 0f, 0f, 12f, 0f, 1f, 0f, 0f, 4f, 0f, 0f, 0.9f, 0f, -10f, 0f, 0f, 0f, 1f, 0f)))
            FilterPreset.COOL -> m.postConcat(ColorMatrix(floatArrayOf(0.92f, 0f, 0f, 0f, -8f, 0f, 1f, 0f, 0f, 2f, 0f, 0f, 1.1f, 0f, 14f, 0f, 0f, 0f, 1f, 0f)))
            FilterPreset.MONO -> m.postConcat(saturation(0f))
            FilterPreset.NOIR -> { m.postConcat(saturation(0f)); m.postConcat(scaleOffset(1.35f, -35f)) }
            FilterPreset.FADE -> { m.postConcat(saturation(0.75f)); m.postConcat(scaleOffset(0.85f, 28f)) }
            FilterPreset.SEPIA -> m.postConcat(ColorMatrix(floatArrayOf(0.393f, 0.769f, 0.189f, 0f, 0f, 0.349f, 0.686f, 0.168f, 0f, 0f, 0.272f, 0.534f, 0.131f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)))
        }
        m.postConcat(scaleOffset(p.contrast, (1f - p.contrast) * 128f + p.brightness * 255f))
        if (p.warmth != 0f) {
            m.postConcat(ColorMatrix(floatArrayOf(1f, 0f, 0f, 0f, p.warmth * 30f, 0f, 1f, 0f, 0f, 0f, 0f, 0f, 1f, 0f, -p.warmth * 30f, 0f, 0f, 0f, 1f, 0f)))
        }
        return m
    }

    /** Rotate, straighten and crop [src] to the chosen aspect, then apply colour. Output fits within [outMax] pixels. */
    fun render(src: Bitmap, p: EditParams, outMax: Int): Bitmap {
        val turned = if (p.quarterTurns % 4 != 0) {
            Bitmap.createBitmap(src, 0, 0, src.width, src.height, Matrix().apply { postRotate(90f * (p.quarterTurns % 4)) }, true)
        } else src
        val w = turned.width.toFloat()
        val h = turned.height.toFloat()
        val ratio = p.aspect.ratio
        val cropW: Float
        val cropH: Float
        if (ratio == null) {
            cropW = w; cropH = h
        } else if (w / h > ratio) {
            cropH = h; cropW = h * ratio
        } else {
            cropW = w; cropH = w / ratio
        }
        val rad = Math.toRadians(p.straighten.toDouble())
        val c = abs(cos(rad)).toFloat()
        val s = abs(sin(rad)).toFloat()
        val cover = max((cropW * c + cropH * s) / w, (cropW * s + cropH * c) / h).coerceAtLeast(1f)
        val f = min(1f, outMax / max(cropW, cropH))
        val outW = (cropW * f).toInt().coerceAtLeast(1)
        val outH = (cropH * f).toInt().coerceAtLeast(1)

        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val m = Matrix().apply {
            postTranslate(-w / 2, -h / 2)
            postScale(cover * f, cover * f)
            postRotate(p.straighten)
            postTranslate(outW / 2f, outH / 2f)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(colorMatrix(p))
        }
        Canvas(out).drawBitmap(turned, m, paint)
        return out
    }

    fun drawStrokes(target: Bitmap, strokes: List<Stroke>) {
        val canvas = Canvas(target)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        for (st in strokes) {
            if (st.points.isEmpty()) continue
            paint.color = st.color
            paint.strokeWidth = st.width * target.width
            val path = Path()
            st.points.forEachIndexed { i, (x, y) ->
                if (i == 0) path.moveTo(x * target.width, y * target.height) else path.lineTo(x * target.width, y * target.height)
            }
            if (st.points.size == 1) {
                val (x, y) = st.points[0]
                path.lineTo(x * target.width + 0.1f, y * target.height)
            }
            canvas.drawPath(path, paint)
        }
    }
}
