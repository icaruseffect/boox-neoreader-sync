package com.icaruseffect.booxsync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import kotlin.random.Random

class PartialMd5Test {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun fileWith(content: ByteArray): File =
        tmp.newFile().apply { writeBytes(content) }

    private fun sparseFile(length: Long, tail: ByteArray = ByteArray(0)): File =
        tmp.newFile().apply {
            RandomAccessFile(this, "rw").use { raf ->
                raf.setLength(length)
                if (tail.isNotEmpty()) {
                    raf.seek(length - tail.size)
                    raf.write(tail)
                }
            }
        }

    private fun oracle(file: File): String {
        val md = MessageDigest.getInstance("MD5")
        val offsets = listOf(256L) + (0..10).map { 1024L shl (2 * it) }
        RandomAccessFile(file, "r").use { raf ->
            for (offset in offsets) {
                raf.seek(offset)
                val buffer = ByteArray(1024)
                val read = raf.read(buffer)
                if (read <= 0) break
                md.update(buffer, 0, read)
            }
        }
        return md.digest().toHexString()
    }

    @Test
    fun emptyFileMatchesMd5OfNothing() {
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", PartialMd5.digest(fileWith(ByteArray(0))))
    }

    @Test
    fun tinyFileBelowFirstOffsetMatchesMd5OfNothing() {
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", PartialMd5.digest(fileWith("abc".toByteArray())))
    }

    @Test
    fun exactlyAtFirstOffsetBoundary() {
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", PartialMd5.digest(fileWith(ByteArray(256) { 'a'.code.toByte() })))
    }

    @Test
    fun oneBytePastFirstOffset() {
        val content = ByteArray(256) { 'a'.code.toByte() } + 'a'.code.toByte()
        assertEquals("0cc175b9c0f1b6a831c399e269772661", PartialMd5.digest(fileWith(content)))
    }

    @Test
    fun chunkContentIsAbc() {
        val content = ByteArray(256) { 'a'.code.toByte() } + "abc".toByteArray()
        assertEquals("900150983cd24fb0d6963f7d28e17f72", PartialMd5.digest(fileWith(content)))
    }

    @Test
    fun betweenOffsetsMatchesOracle() {
        val content = ByteArray(1280) { 'a'.code.toByte() }
        val file = fileWith(content)
        assertEquals(oracle(file), PartialMd5.digest(file))
    }

    @Test
    fun randomContentMatchesOracle() {
        val content = Random(42).let { r -> ByteArray(1024 * 1024 + 100) { r.nextInt(256).toByte() } }
        val file = fileWith(content)
        assertEquals(oracle(file), PartialMd5.digest(file))
    }

    @Test
    fun sparseAboveOneGiBStopsAtEof() {
        val file = sparseFile(1073741825L, tail = byteArrayOf(0x5A))
        assertEquals(oracle(file), PartialMd5.digest(file))
    }

    @Test
    fun digestShape() {
        val d = PartialMd5.digest(fileWith("hello".toByteArray()))
        assertTrue(Regex("^[0-9a-f]{32}$").matches(d))
    }
}
