package com.icaruseffect.booxsync

import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URLDecoder
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Reading-order table of an EPUB (pull-direction subset of neosync's EpubSpine):
 * cumulative uncompressed byte ranges per spine item. NeoReader firmware 4.x
 * stores chapter positions in exactly these coordinates, so mapping a remote
 * fraction through the spine avoids per-device page counts. Any parse/IO failure
 * yields null and callers skip the chapter-object patch (shelf + scalar still apply).
 */
internal class EpubSpine private constructor(
    private val file: File,
    val items: List<Item>,
    val totalBytes: Long
) {

    data class Item(
        val index: Int,
        val id: String,
        val start: Long,
        val end: Long,
        internal val entryName: String?
    ) {
        val size: Long get() = end - start
    }

    /** Returns null when the file is not a readable EPUB. */
    companion object {
        fun read(epub: File): EpubSpine? = try {
            ZipFile(epub).use { zip ->
                val container = parse(zip, "META-INF/container.xml") ?: return@use null
                val rootfiles = container.getElementsByTagNameNS("*", "rootfile")
                if (rootfiles.length == 0) return@use null
                val opfPath = (rootfiles.item(0) as Element).getAttribute("full-path")
                val opf = parse(zip, opfPath) ?: return@use null
                val base = if (opfPath.contains("/")) {
                    opfPath.substring(0, opfPath.lastIndexOf('/') + 1)
                } else {
                    ""
                }

                val manifest = HashMap<String, String>()
                val manifestItems = opf.getElementsByTagNameNS("*", "item")
                for (i in 0 until manifestItems.length) {
                    val e = manifestItems.item(i) as Element
                    manifest[e.getAttribute("id")] = e.getAttribute("href")
                }

                val spineItems = ArrayList<Item>()
                var offset = 0L
                val refs = opf.getElementsByTagNameNS("*", "itemref")
                for (i in 0 until refs.length) {
                    val id = (refs.item(i) as Element).getAttribute("idref")
                    val href = manifest[id]
                    var size = 0L
                    var entryName: String? = null
                    if (href != null) {
                        val entry = zip.getEntry(normalize(base + URLDecoder.decode(href, "UTF-8")))
                        if (entry != null) {
                            size = entrySize(zip, entry)
                            entryName = entry.name
                        }
                    }
                    spineItems.add(Item(spineItems.size, id, offset, offset + size, entryName))
                    offset += size
                }
                if (spineItems.isEmpty() || offset <= 0L) return@use null
                EpubSpine(epub, spineItems, offset)
            }
        } catch (e: Exception) {
            null
        }
    }

    /** The spine item containing the given fraction of the book. */
    fun itemAt(fraction: Double): Item {
        val target = globalOffset(fraction)
        return items.firstOrNull { target < it.end } ?: items.last()
    }

    fun globalOffset(fraction: Double): Long {
        val pct = fraction.coerceIn(0.0, 1.0)
        return minOf(totalBytes - 1, (pct * totalBytes).toLong())
    }

    /**
     * NeoReader addresses text inside a chapter by character offset; CrossPoint
     * sync fractions map to bytes. Converts a byte offset in the item to a
     * character offset; returns the input unchanged when the chapter cannot
     * be read (identical for ASCII text).
     */
    fun byteToChar(item: Item, byteOffset: Long): Long {
        val data = readItem(item) ?: return byteOffset
        var chars = 0L
        val limit = minOf(data.size.toLong(), maxOf(0L, byteOffset)).toInt()
        for (i in 0 until limit) {
            if ((data[i].toInt() and 0xC0) != 0x80) chars++ // first byte of a code point
        }
        return chars
    }

    private fun readItem(item: Item): ByteArray? {
        val entryName = item.entryName ?: return null
        return try {
            ZipFile(file).use { zip ->
                val entry = zip.getEntry(entryName) ?: return@use null
                ByteArrayOutputStream().use { out ->
                    zip.getInputStream(entry).use { input ->
                        val buf = ByteArray(8192)
                        while (true) {
                            val r = input.read(buf)
                            if (r <= 0) break
                            out.write(buf, 0, r)
                        }
                    }
                    out.toByteArray()
                }
            }
        } catch (e: Exception) {
            null
        }
    }
}

private fun entrySize(zip: ZipFile, entry: ZipEntry): Long {
    val size = entry.size
    if (size >= 0) return size
    var n = 0L
    zip.getInputStream(entry).use { input ->
        val buf = ByteArray(8192)
        while (true) {
            val r = input.read(buf)
            if (r <= 0) break
            n += r
        }
    }
    return n
}

private fun parse(zip: ZipFile, name: String): Document? {
    val entry = zip.getEntry(name) ?: return null
    val factory = DocumentBuilderFactory.newInstance()
    factory.isNamespaceAware = true
    try {
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
    } catch (e: Exception) {
        // optional hardening; parser default is fine
    }
    return zip.getInputStream(entry).use { factory.newDocumentBuilder().parse(it) }
}

/** Resolves "a/b/../c" and "./" segments; zip entry names never contain them. */
private fun normalize(path: String): String {
    val out = ArrayList<String>()
    for (part in path.split("/")) {
        if (part.isEmpty() || part == ".") continue
        if (part == "..") {
            if (out.isNotEmpty()) out.removeAt(out.size - 1)
        } else {
            out.add(part)
        }
    }
    return out.joinToString("/")
}