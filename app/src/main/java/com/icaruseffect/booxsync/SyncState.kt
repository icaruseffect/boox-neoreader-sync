package com.icaruseffect.booxsync

interface SyncState {
    fun lastPushed(target: String, document: String): Double?
    fun recordPush(target: String, document: String, percentage: Double)
    fun clear(target: String)
}

object SyncStatePolicy {

    const val THRESHOLD = 0.01

    fun shouldPush(last: Double?, new: Double): Boolean {
        val clamped = new.coerceIn(0.0, 1.0)
        if (clamped >= 1.0) return true
        if (last == null) return true
        return kotlin.math.abs(clamped - last) > THRESHOLD
    }
}
