package com.icaruseffect.booxsync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressDecoderTest {

    @Test
    fun basisPointsEncoding() {
        assertEquals(0.5, ProgressDecoder.decodeFraction("5000/10000", 1)!!, 1e-9)
        assertEquals(0.0, ProgressDecoder.decodeFraction("0/10000", 0)!!, 1e-9)
        assertEquals(1.0, ProgressDecoder.decodeFraction("10000/10000", 1)!!, 1e-9)
    }

    @Test
    fun percentEncoding() {
        assertEquals(0.42, ProgressDecoder.decodeFraction("42/100", 1)!!, 1e-9)
        assertEquals(0.0, ProgressDecoder.decodeFraction("0/100", 1)!!, 1e-9)
    }

    @Test
    fun pagesEncoding() {
        assertEquals(173.0 / 488.0, ProgressDecoder.decodeFraction("173/488", 1)!!, 1e-9)
    }

    @Test
    fun finishedStatusIsExactlyOne() {
        assertEquals(1.0, ProgressDecoder.decodeFraction("10/100", 2)!!, 1e-9)
        assertEquals(1.0, ProgressDecoder.decodeFraction(null, 2)!!, 1e-9)
        assertEquals(1.0, ProgressDecoder.decodeFraction("garbage", 2)!!, 1e-9)
    }

    @Test
    fun nullAndMalformed() {
        assertNull(ProgressDecoder.decodeFraction(null, 1))
        assertNull(ProgressDecoder.decodeFraction("NULL", 1))
        assertNull(ProgressDecoder.decodeFraction("", 1))
        assertNull(ProgressDecoder.decodeFraction("garbage", 1))
        assertNull(ProgressDecoder.decodeFraction("1/2/3", 1))
        assertNull(ProgressDecoder.decodeFraction("a/b", 1))
        assertNull(ProgressDecoder.decodeFraction("10/0", 1))
        assertNull(ProgressDecoder.decodeFraction("10/-5", 1))
    }

    @Test
    fun clamping() {
        assertEquals(1.0, ProgressDecoder.decodeFraction("150/100", 1)!!, 1e-9)
        assertEquals(0.0, ProgressDecoder.decodeFraction("-5/100", 1)!!, 1e-9)
        assertEquals(1.0, ProgressDecoder.decodeFraction("99999/10000", 1)!!, 1e-9)
    }

    @Test
    fun progressStringForPages() {
        val s = ProgressDecoder.toProgressString("173/488", 173.0 / 488.0)
        assertEquals("page 173/488", s)
    }

    @Test
    fun progressStringForPercentEncodings() {
        assertEquals("percent 42", ProgressDecoder.toProgressString("42/100", 0.42))
        assertEquals("percent 50", ProgressDecoder.toProgressString("5000/10000", 0.5))
    }

    @Test
    fun progressStringConstraints() {
        val long = "1/" + "9".repeat(400)
        val s = ProgressDecoder.toProgressString(long, 0.5)
        assertTrue(s.length <= 255)
        assertTrue(s.isNotEmpty())
        assertTrue(!s.contains(':'))
        assertEquals("percent 0", ProgressDecoder.toProgressString(null, 0.0))
    }
}
