package com.icaruseffect.booxsync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class RemoteProgressTest {

    @Test
    fun parsesObservedCwaResponseBody() {
        val body = """{"device":"boox-neoreader-sync","device_id":"NoteAir4C","document":"e86780d6a0513f4f2fda90813f8d8eb9","percentage":0.4516129032258064,"progress":"page 42/93","timestamp":1796477675}"""
        val parsed = RemoteProgressParser.parse(body)
        assertNotNull(parsed)
        assertEquals(0.4516129032258064, parsed!!.percentage, 1e-12)
        assertEquals(1796477675L, parsed.timestampSec)
        assertEquals("NoteAir4C", parsed.deviceId)
    }

    @Test
    fun missingTimestampYieldsZeroSoGatesReject() {
        val parsed = RemoteProgressParser.parse("""{"percentage":0.5,"device_id":"x"}""")
        assertNotNull(parsed)
        assertEquals(0L, parsed!!.timestampSec)
    }

    @Test
    fun malformedBodiesAreNull() {
        assertNull(RemoteProgressParser.parse("not json"))
        assertNull(RemoteProgressParser.parse("{}"))
        assertNull(RemoteProgressParser.parse("""{"percentage":"abc"}"""))
    }
}