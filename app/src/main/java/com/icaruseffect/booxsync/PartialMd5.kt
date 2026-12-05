package com.icaruseffect.booxsync

import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest

object PartialMd5 {

    private const val CHUNK_SIZE = 1024L

    private val offsets: List<Long> =
        listOf(CHUNK_SIZE shr 2) + (0..10).map { CHUNK_SIZE shl (2 * it) }

    fun digest(file: File): String {
        val md = MessageDigest.getInstance("MD5")
        RandomAccessFile(file, "r").use { raf ->
            for (offset in offsets) {
                raf.seek(offset)
                val buffer = ByteArray(CHUNK_SIZE.toInt())
                val read = raf.read(buffer)
                if (read <= 0) break
                md.update(buffer, 0, read)
            }
        }
        return md.digest().toHexString()
    }
}

fun ByteArray.toHexString(): String {
    val sb = StringBuilder(size * 2)
    for (b in this) {
        sb.append(HEX[(b.toInt() shr 4) and 0x0F])
        sb.append(HEX[b.toInt() and 0x0F])
    }
    return sb.toString()
}

private val HEX = "0123456789abcdef".toCharArray()
