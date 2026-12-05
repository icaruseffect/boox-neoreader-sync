package com.icaruseffect.booxsync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnyxPositionMathTest {

    @Test
    fun scaledPositionMapsCalibratedCursorToRemoteFraction() {
        // Reader sits at cursor 42 while the shelf reads 42/93; remote says 0.8.
        assertEquals(74L, OnyxPositionWriter.scaledPosition(42L, 42.0 / 93.0, 0.8))
    }

    @Test
    fun scaledPositionRefusesDegenerateCalibration() {
        assertEquals(-1L, OnyxPositionWriter.scaledPosition(100L, 0.004, 0.5))
        assertEquals(-1L, OnyxPositionWriter.scaledPosition(100L, 0.0, 0.5))
    }

    @Test
    fun encodedCurRespectsTotalQuantum() {
        assertEquals(74, OnyxPositionWriter.encodedCur(0.8, 93))       // pages
        assertEquals(45, OnyxPositionWriter.encodedCur(0.4516, 100))   // percent
        assertEquals(4516, OnyxPositionWriter.encodedCur(0.4516, 10000)) // basis points
    }

    @Test
    fun encodedCurClampsOutOfRangeFractions() {
        assertEquals(93, OnyxPositionWriter.encodedCur(1.5, 93))
        assertEquals(1, OnyxPositionWriter.encodedCur(-0.5, 93))   // page totals floor at 1
        assertEquals(0, OnyxPositionWriter.encodedCur(-0.5, 100))  // percent/basis floor at 0
    }

    @Test
    fun currentCurParsesOwnProgressString() {
        assertEquals(74, OnyxPositionWriter.currentCur("74/93"))
        assertEquals(-1, OnyxPositionWriter.currentCur("NULL"))
        assertEquals(-1, OnyxPositionWriter.currentCur(null))
        assertEquals(-1, OnyxPositionWriter.currentCur("garbage"))
    }

    @Test
    fun sameEncodedPositionIgnoresSubBucketRoundingNoise() {
        // Remote 0.80 vs local 74/93: raw gap 0.0043, both encode to page 74 — the
        // canonical "minimal reading-progress difference" that must never sync.
        assertTrue(SyncStatePolicy.sameEncodedPosition(0.80, 74.0 / 93.0, 93))
        // A real page turn: 0.78 encodes to page 73, not 74.
        assertFalse(SyncStatePolicy.sameEncodedPosition(0.80, 0.78, 93))
        // Same percent bucket despite tiny raw drift.
        assertTrue(SyncStatePolicy.sameEncodedPosition(0.4516, 0.452, 100))
    }

    @Test
    fun chapterPositionIsZeroPaddedAndSanitized() {
        val out = OnyxPositionWriter.chapterPosition(5, "a\\b\"c", 100L, 200L, 42L)
        assertTrue(out.startsWith("""{\"chapterIndex\":0000000005,"""))
        assertTrue(out.contains("""\"nodePosition\":0000000042,"""))
        assertTrue(out.contains("""\"textOffset\":0000000000,"""))
        assertTrue(out.contains("""\"chapterStartPosition\":0000000100,"""))
        assertTrue(out.contains("""\"chapterEndPosition\":0000000200,"""))
        // Backslashes and quotes stripped from the chapter id.
        assertTrue(out.contains("""\"chapterID\":\"abc\""""))
        assertTrue(out.endsWith("""\"xpath\":[]}"""))
    }
}