package com.icaruseffect.booxsync

import org.junit.Assert.assertEquals
import org.junit.Test

class Md5UtilTest {

    @Test
    fun knownVectors() {
        assertEquals("d41d8cd98f00b204e9800998ecf8427e", Md5Util.md5Hex(""))
        assertEquals("0cc175b9c0f1b6a831c399e269772661", Md5Util.md5Hex("a"))
        assertEquals("900150983cd24fb0d6963f7d28e17f72", Md5Util.md5Hex("abc"))
    }

    @Test
    fun authKeyIsLowercase32Hex() {
        val key = Md5Util.md5Hex("correct horse battery staple")
        assertEquals(32, key.length)
        assertEquals(key, key.lowercase())
    }
}
