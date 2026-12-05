package com.icaruseffect.booxsync

import org.junit.Assert.assertEquals
import org.junit.Test

class BookDeduperTest {

    private fun book(id: String, title: String?, progress: String?, status: Int, lastAccess: Long) =
        Book(id, title, title, null, "epub", progress, status, lastAccess, "/books/$id.epub")

    @Test
    fun keepsDistinctTitles() {
        val books = listOf(book("1", "Dune", "1/2", 1, 100), book("2", "Hyperion", "1/2", 1, 100))
        assertEquals(2, BookDeduper.dedupe(books).size)
    }

    @Test
    fun prefersRowWithProgress() {
        val books = listOf(
            book("1", "Dune", null, 0, 500),
            book("2", "dune ", "10/100", 1, 100)
        )
        val result = BookDeduper.dedupe(books)
        assertEquals(1, result.size)
        assertEquals("2", result[0].id)
    }

    @Test
    fun fallsBackToMostRecentLastAccess() {
        val books = listOf(
            book("1", "Dune", null, 0, 100),
            book("2", "Dune", null, 0, 900)
        )
        val result = BookDeduper.dedupe(books)
        assertEquals(1, result.size)
        assertEquals("2", result[0].id)
    }

    @Test
    fun finishedStatusCountsAsProgress() {
        val books = listOf(
            book("1", "Dune", null, 0, 999),
            book("2", "Dune", null, 2, 100)
        )
        val result = BookDeduper.dedupe(books)
        assertEquals("2", result[0].id)
    }
}
