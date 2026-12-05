package com.icaruseffect.booxsync

object BookDeduper {

    fun dedupe(books: List<Book>): List<Book> {
        return books
            .groupBy { keyOf(it) }
            .values
            .map { group ->
                group.maxWith(
                    compareBy(
                        { b -> ProgressDecoder.decodeFraction(b.progressRaw, b.readingStatus) != null },
                        { b -> b.lastAccess }
                    )
                )
            }
    }

    private fun keyOf(book: Book): String =
        (book.title ?: book.name ?: book.path ?: book.id).trim().lowercase()
}
