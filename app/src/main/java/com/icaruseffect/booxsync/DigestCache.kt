package com.icaruseffect.booxsync

import android.content.Context
import android.content.SharedPreferences
import java.io.File

/**
 * Caches partial-MD5 digests keyed on file path, validated against the file's
 * current size and mtime so unchanged books are not re-hashed on every run.
 */
class DigestCache private constructor(private val prefs: SharedPreferences) {

    companion object {
        fun get(context: Context): DigestCache = DigestCache(
            context.getSharedPreferences("booxsync_cache", Context.MODE_PRIVATE)
        )

        /**
         * Returns the cached digest only when the stored size + mtime still match
         * the file. Pure so it can be unit-tested without Android.
         */
        fun cachedDigestIfFresh(entry: String?, size: Long, mtime: Long): String? {
            if (entry == null) return null
            val parts = entry.split(":")
            if (parts.size != 3) return null
            if (parts[0].toLongOrNull() != size) return null
            if (parts[1].toLongOrNull() != mtime) return null
            return parts[2]
        }
    }

    fun digestFor(file: File): String {
        val key = "digest_${file.absolutePath}"
        val size = file.length()
        val mtime = file.lastModified()
        cachedDigestIfFresh(prefs.getString(key, null), size, mtime)?.let { return it }
        val digest = PartialMd5.digest(file)
        prefs.edit().putString(key, "$size:$mtime:$digest").apply()
        return digest
    }
}
