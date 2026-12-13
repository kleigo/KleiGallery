package com.klei.gallery.data.tools

import android.graphics.Bitmap

/**
 * Experimental local patch fill. Masked pixels are filled from the outside in, each ring taking the
 * average of its already known neighbours, then lightly smoothed. Works best on small objects over simple backgrounds.
 */
object Inpainter {
    fun fill(source: Bitmap, mask: BooleanArray): Bitmap {
        val w = source.width
        val h = source.height
        val px = IntArray(w * h)
        source.getPixels(px, 0, w, 0, 0, w, h)
        val known = BooleanArray(w * h) { !mask[it] }

        var unknown = IntArray(mask.count { it })
        run {
            var n = 0
            for (i in mask.indices) if (mask[i]) unknown[n++] = i
        }
        val fillIdx = IntArray(unknown.size)
        val fillColor = IntArray(unknown.size)

        while (unknown.isNotEmpty()) {
            var filled = 0
            for (idx in unknown) {
                val x = idx % w
                val y = idx / w
                var a = 0; var r = 0; var g = 0; var b = 0; var n = 0
                for (dy in -1..1) for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    val nx = x + dx
                    val ny = y + dy
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val ni = ny * w + nx
                    if (!known[ni]) continue
                    val c = px[ni]
                    a += (c ushr 24) and 0xFF; r += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; b += c and 0xFF
                    n++
                }
                if (n > 0) {
                    fillIdx[filled] = idx
                    fillColor[filled] = ((a / n) shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
                    filled++
                }
            }
            if (filled == 0) break
            for (k in 0 until filled) {
                px[fillIdx[k]] = fillColor[k]
                known[fillIdx[k]] = true
            }
            unknown = unknown.filter { !known[it] }.toIntArray()
        }

        // Two smoothing passes restricted to the filled area so it blends with its surroundings.
        repeat(2) {
            val copy = px.copyOf()
            for (i in mask.indices) {
                if (!mask[i]) continue
                val x = i % w
                val y = i / w
                var r = 0; var g = 0; var b = 0; var n = 0
                for (dy in -1..1) for (dx in -1..1) {
                    val nx = x + dx
                    val ny = y + dy
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val c = copy[ny * w + nx]
                    r += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; b += c and 0xFF
                    n++
                }
                px[i] = (0xFF shl 24) or ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
            }
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }

    /** Grows the mask by [radius] pixels so hard object edges and halos are covered too. */
    fun dilate(mask: BooleanArray, w: Int, h: Int, radius: Int): BooleanArray {
        var current = mask
        repeat(radius) {
            val next = current.copyOf()
            for (y in 0 until h) for (x in 0 until w) {
                if (current[y * w + x]) continue
                if ((x > 0 && current[y * w + x - 1]) || (x < w - 1 && current[y * w + x + 1]) ||
                    (y > 0 && current[(y - 1) * w + x]) || (y < h - 1 && current[(y + 1) * w + x])
                ) next[y * w + x] = true
            }
            current = next
        }
        return current
    }
}
