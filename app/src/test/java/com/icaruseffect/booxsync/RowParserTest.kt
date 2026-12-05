package com.icaruseffect.booxsync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RowParserTest {

    @Test
    fun parsesSimpleRow() {
        val row = RowParser.parseRow("Row: 0 id=7, title=Dune, progress=10/100")
        assertEquals("7", row!!["id"])
        assertEquals("Dune", row["title"])
        assertEquals("10/100", row["progress"])
    }

    @Test
    fun valueContainingCommaStaysIntact() {
        val row = RowParser.parseRow("Row: 3 id=1, title=Hello, World, progress=1/2, type=epub")
        assertEquals("Hello, World", row!!["title"])
        assertEquals("1/2", row["progress"])
        assertEquals("epub", row["type"])
    }

    @Test
    fun nullLiteralIsPreservedAsLiteral() {
        val row = RowParser.parseRow("Row: 1 id=2, title=NULL, nativeAbsolutePath=NULL")
        assertEquals("NULL", row!!["title"])
        assertEquals("NULL", row["nativeAbsolutePath"])
    }

    @Test
    fun missingColumnsAreAbsent() {
        val row = RowParser.parseRow("Row: 2 id=9, title=OnlyTitle")
        assertEquals(null, row!!["progress"])
        assertEquals(2, row.size)
    }

    @Test
    fun nonRowLinesAreIgnored() {
        assertNull(RowParser.parseRow("some header line"))
        assertNull(RowParser.parseRow(""))
        assertEquals(2, RowParser.parseRows("Row: 0 id=1\nnoise\nRow: 1 id=2").size)
    }

    @Test
    fun keyEqualsInsideValueIsKept() {
        val row = RowParser.parseRow("Row: 0 id=1, title=a=b, type=pdf")
        assertEquals("a=b", row!!["title"])
    }
}
