package com.icaruseffect.booxsync

import android.content.Context
import android.database.Cursor
import android.net.Uri

class ProviderUnavailableException(message: String) : Exception(message)

class MetadataSource(private val context: Context) {

    companion object {
        const val PROVIDER_URI = "content://com.onyx.content.database.ContentProvider/Metadata"
        val PROJECTION = arrayOf(
            "id", "name", "title", "authors", "type",
            "progress", "readingStatus", "lastAccess", "nativeAbsolutePath"
        )
        val SYNCED_TYPES = setOf(
            "epub", "pdf", "mobi", "azw", "azw3",
            "djvu", "fb2", "txt", "rtf", "cbz", "cbr"
        )
    }

    fun loadBooks(): List<Book> {
        val fromProvider = tryQueryProvider()
        if (fromProvider != null) return BookDeduper.dedupe(fromProvider)
        val fromShell = tryShellFallback()
        if (fromShell != null) return BookDeduper.dedupe(fromShell)
        throw ProviderUnavailableException(
            "NeoReader metadata provider unreadable from app UID and content-query shell fallback failed"
        )
    }

    private fun tryQueryProvider(): List<Book>? {
        return try {
            val books = mutableListOf<Book>()
            context.contentResolver.query(
                Uri.parse(PROVIDER_URI), PROJECTION, null, null, null
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    books.add(cursor.toBook())
                }
            }
            books.filtered()
        } catch (e: SecurityException) {
            null
        } catch (e: Exception) {
            null
        }
    }

    private fun tryShellFallback(): List<Book>? {
        return try {
            val process = Runtime.getRuntime().exec(
                arrayOf(
                    "content", "query",
                    "--uri", PROVIDER_URI,
                    "--projection", PROJECTION.joinToString(":")
                )
            )
            val text = process.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            process.waitFor()
            RowParser.parseRows(text).mapNotNull { it.toBook() }.filtered()
        } catch (e: Exception) {
            null
        }
    }

    private fun List<Book>.filtered(): List<Book> =
        filter { it.type?.lowercase() in SYNCED_TYPES }

    private fun Cursor.toBook(): Book = Book(
        id = get("id") ?: "",
        name = get("name"),
        title = get("title"),
        authors = get("authors"),
        type = get("type"),
        progressRaw = get("progress"),
        readingStatus = get("readingStatus")?.toIntOrNull() ?: 0,
        lastAccess = get("lastAccess")?.toLongOrNull() ?: 0L,
        path = get("nativeAbsolutePath")
    )

    private fun Map<String, String>.toBook(): Book? {
        val type = this["type"]?.takeUnless { it == "NULL" }
        if (type == null || type.lowercase() !in SYNCED_TYPES) return null
        return Book(
            id = this["id"] ?: "",
            name = this["name"].nullIfNullLiteral(),
            title = this["title"].nullIfNullLiteral(),
            authors = this["authors"].nullIfNullLiteral(),
            type = type,
            progressRaw = this["progress"].nullIfNullLiteral(),
            readingStatus = this["readingStatus"]?.toIntOrNull() ?: 0,
            lastAccess = this["lastAccess"]?.toLongOrNull() ?: 0L,
            path = this["nativeAbsolutePath"].nullIfNullLiteral()
        )
    }

    private fun Cursor.get(column: String): String? {
        val index = getColumnIndex(column)
        if (index < 0 || isNull(index)) return null
        return getString(index).nullIfNullLiteral()
    }

    private fun String?.nullIfNullLiteral(): String? =
        if (this == null || this == "NULL") null else this
}
