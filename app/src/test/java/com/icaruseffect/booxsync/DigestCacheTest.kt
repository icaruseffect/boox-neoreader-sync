package com.icaruseffect.booxsync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DigestCacheTest {

    @Test
    fun freshEntryReturnsCachedDigest() {
        val entry = "1024:1700000000000:abc123def456"
        assertEquals("abc123def456", DigestCache.cachedDigestIfFresh(entry, 1024, 1700000000000))
    }

    @Test
    fun changedSizeInvalidatesCache() {
        val entry = "1024:1700000000000:abc123"
        assertNull(DigestCache.cachedDigestIfFresh(entry, 2048, 1700000000000))
    }

    @Test
    fun changedMtimeInvalidatesCache() {
        val entry = "1024:1700000000000:abc123"
        assertNull(DigestCache.cachedDigestIfFresh(entry, 1024, 1700000000001))
    }

    @Test
    fun malformedOrMissingEntryInvalidates() {
        assertNull(DigestCache.cachedDigestIfFresh(null, 1024, 1700000000000))
        assertNull(DigestCache.cachedDigestIfFresh("garbage", 1024, 1700000000000))
        assertNull(DigestCache.cachedDigestIfFresh("1024:1700000000000", 1024, 1700000000000))
    }
}
