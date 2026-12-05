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

    private fun key(target: String, document: String) = "state_${target}_$document"
}
