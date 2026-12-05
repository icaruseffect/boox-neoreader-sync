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

    /** True when the raw fractions differ by more than [THRESHOLD] (or `b` is finished). */
    fun meaningfullyDifferent(a: Double, b: Double): Boolean =
        kotlin.math.abs(b.coerceIn(0.0, 1.0) - a.coerceIn(0.0, 1.0)) > THRESHOLD ||
            b.coerceIn(0.0, 1.0) >= 1.0

    /**
     * True when both fractions round to the same provider bucket (`round(f*total)`) —
     * i.e. they encode to the exact same stored position (page/percent/basis point),
     * regardless of raw-double drift such as 0.80 vs 74/93.
     */
    fun sameEncodedPosition(a: Double, b: Double, total: Int): Boolean =
        Math.round(a.coerceIn(0.0, 1.0) * total) == Math.round(b.coerceIn(0.0, 1.0) * total)
}
