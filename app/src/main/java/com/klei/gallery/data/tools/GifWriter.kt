package com.klei.gallery.data.tools

import java.io.ByteArrayOutputStream

/**
 * Minimal animated GIF89a encoder. Frames use a fixed 3-3-2 bit RGB palette, which keeps encoding
 * fast and memory-light at the cost of some colour banding.
 */
class GifWriter(private val width: Int, private val height: Int, private val delayMs: Int) {
    private val out = ByteArrayOutputStream()

    init {
        out.write("GIF89a".toByteArray())
        word(width)
        word(height)
        out.write(0xF7) // global colour table, 256 entries
        out.write(0)
        out.write(0)
        for (i in 0 until 256) {
            out.write(((i shr 5) and 7) * 255 / 7)
            out.write(((i shr 2) and 7) * 255 / 7)
            out.write((i and 3) * 255 / 3)
        }
        out.write(byteArrayOf(0x21, 0xFF.toByte(), 0x0B))
        out.write("NETSCAPE2.0".toByteArray())
        out.write(byteArrayOf(0x03, 0x01, 0x00, 0x00, 0x00)) // loop forever
    }

    private fun word(v: Int) {
        out.write(v and 0xFF)
        out.write((v shr 8) and 0xFF)
    }

    /** [argb] must hold exactly width * height pixels. */
    fun addFrame(argb: IntArray) {
        val indices = ByteArray(argb.size) { i ->
            val c = argb[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            (((r shr 5) shl 5) or ((g shr 5) shl 2) or (b shr 6)).toByte()
        }
        out.write(byteArrayOf(0x21, 0xF9.toByte(), 0x04, 0x00))
        word((delayMs / 10).coerceAtLeast(2))
        out.write(0)
        out.write(0)
        out.write(0x2C)
        word(0)
        word(0)
        word(width)
        word(height)
        out.write(0)
        lzw(indices)
    }

    fun finish(): ByteArray {
        out.write(0x3B)
        return out.toByteArray()
    }

    private fun lzw(data: ByteArray) {
        val minCode = 8
        val clear = 1 shl minCode
        val eoi = clear + 1
        out.write(minCode)

        val block = ByteArrayOutputStream()
        var bitBuffer = 0
        var bitCount = 0
        fun flushBlocks(final: Boolean) {
            val bytes = block.toByteArray()
            var pos = 0
            while (bytes.size - pos >= 255 || (final && pos < bytes.size)) {
                val n = minOf(255, bytes.size - pos)
                out.write(n)
                out.write(bytes, pos, n)
                pos += n
            }
            block.reset()
            if (pos < bytes.size) block.write(bytes, pos, bytes.size - pos)
        }

        var nBits = minCode + 1
        var maxCode = (1 shl nBits) - 1
        var freeEnt = eoi + 1
        var clearFlag = false

        fun emit(code: Int) {
            bitBuffer = bitBuffer or (code shl bitCount)
            bitCount += nBits
            while (bitCount >= 8) {
                block.write(bitBuffer and 0xFF)
                bitBuffer = bitBuffer ushr 8
                bitCount -= 8
            }
            if (block.size() >= 255) flushBlocks(false)
            if (clearFlag) {
                nBits = minCode + 1
                maxCode = (1 shl nBits) - 1
                clearFlag = false
            } else if (freeEnt > maxCode) {
                nBits++
                maxCode = if (nBits == 12) 4096 else (1 shl nBits) - 1
            }
        }

        val dict = HashMap<Int, Int>(8192)
        clearFlag = true
        emit(clear)
        var ent = data[0].toInt() and 0xFF
        for (i in 1 until data.size) {
            val c = data[i].toInt() and 0xFF
            val key = (ent shl 8) or c
            val found = dict[key]
            if (found != null) {
                ent = found
            } else {
                emit(ent)
                ent = c
                if (freeEnt < 4096) {
                    dict[key] = freeEnt++
                } else {
                    dict.clear()
                    freeEnt = eoi + 1
                    clearFlag = true
                    emit(clear)
                }
            }
        }
        emit(ent)
        emit(eoi)
        if (bitCount > 0) block.write(bitBuffer and 0xFF)
        flushBlocks(true)
        out.write(0)
    }
}
