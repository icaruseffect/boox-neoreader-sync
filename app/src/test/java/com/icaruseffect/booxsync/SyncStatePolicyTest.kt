package com.icaruseffect.booxsync

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncStatePolicyTest {

    @Test
    fun firstPushAlwaysHappens() {
        assertTrue(SyncStatePolicy.shouldPush(null, 0.0))
        assertTrue(SyncStatePolicy.shouldPush(null, 0.42))
    }

    @Test
    fun smallDeltaIsSkipped() {
        assertFalse(SyncStatePolicy.shouldPush(0.40, 0.405))
        assertFalse(SyncStatePolicy.shouldPush(0.40, 0.41))
    }

    @Test
    fun deltaAboveThresholdPushes() {
        assertTrue(SyncStatePolicy.shouldPush(0.40, 0.42))
        assertTrue(SyncStatePolicy.shouldPush(0.42, 0.40))
    }

    @Test
    fun finishedAlwaysPushes() {
        assertTrue(SyncStatePolicy.shouldPush(0.995, 1.0))
        assertTrue(SyncStatePolicy.shouldPush(1.0, 1.0))
    }

    @Test
    fun clampingIsApplied() {
        assertTrue(SyncStatePolicy.shouldPush(0.0, 1.5))
        assertFalse(SyncStatePolicy.shouldPush(0.0, -0.5))
    }
}
