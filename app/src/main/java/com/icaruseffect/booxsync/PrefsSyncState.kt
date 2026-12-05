package com.icaruseffect.booxsync

import android.content.SharedPreferences

class PrefsSyncState(private val prefs: SharedPreferences) : SyncState {

    override fun lastPushed(target: String, document: String): Double? {
        val key = key(target, document)
        if (!prefs.contains(key)) return null
        return Double.fromBits(prefs.getLong(key, 0L))
    }

    override fun recordPush(target: String, document: String, percentage: Double) {
        prefs.edit()
            .putLong(key(target, document), percentage.coerceIn(0.0, 1.0).toBits())
            .apply()
    }

    override fun clear(target: String) {
        val prefix = "state_$target"
        prefs.edit().apply {
            prefs.all.keys.filter { it.startsWith(prefix) }.forEach { remove(it) }
            apply()
        }
    }

    // --- two-way sync state ---

    /** Last remote timestamp we applied for this target/document pair (echo/stale gate). */
    fun lastRemoteApplied(target: String, document: String): Long =
        prefs.getLong("remote_${target}_$document", 0L)

    fun recordRemoteApplied(target: String, document: String, timestampSec: Long) {
        prefs.edit().putLong("remote_${target}_$document", timestampSec).apply()
    }

    /** NeoReader-authored calibration sample: reader cursor position vs. shelf fraction. */
    fun calibration(document: String): Pair<Long, Double>? {
        val posKey = "cal_pos_$document"
        if (!prefs.contains(posKey)) return null
        val pos = prefs.getLong(posKey, -1L)
        if (pos < 0) return null
        val pctKey = "cal_pct_$document"
        if (!prefs.contains(pctKey)) return null
        return pos to Double.fromBits(prefs.getLong(pctKey, 0L))
    }

    fun recordCalibration(document: String, position: Long, fraction: Double) {
        prefs.edit()
            .putLong("cal_pos_$document", position)
            .putLong("cal_pct_$document", fraction.coerceIn(0.0, 1.0).toBits())
            .apply()
    }

    /** Marker of the row we last wrote ourselves, so sampling can skip our own writes. */
    fun lastWritten(document: String): Pair<String, Long>? {
        val progKey = "written_prog_$document"
        val posKey = "written_pos_$document"
        if (!prefs.contains(progKey) || !prefs.contains(posKey)) return null
        val prog = prefs.getString(progKey, null) ?: return null
        return prog to prefs.getLong(posKey, -1L)
    }

    fun recordWritten(document: String, progressRaw: String, positionV2: Long) {
        prefs.edit()
            .putString("written_prog_$document", progressRaw)
            .putLong("written_pos_$document", positionV2)
            .apply()
    }

    private fun key(target: String, document: String) = "state_${target}_$document"
}
