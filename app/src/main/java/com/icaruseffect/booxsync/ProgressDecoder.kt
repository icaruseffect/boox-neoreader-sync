package com.icaruseffect.booxsync

object ProgressDecoder {

    const val STATUS_UNOPENED = 0
    const val STATUS_READING = 1
    const val STATUS_FINISHED = 2

    fun decodeFraction(progress: String?, readingStatus: Int): Double? {
        if (readingStatus == STATUS_FINISHED) return 1.0
        if (progress.isNullOrBlank() || progress == "NULL") return null
        val parts = progress.split("/")
        if (parts.size != 2) return null
        val cur = parts[0].trim().toDoubleOrNull() ?: return null
        val total = parts[1].trim().toDoubleOrNull() ?: return null
        if (total <= 0.0) return null
        val fraction = when (total) {
            10000.0 -> cur / 10000.0
            100.0 -> cur / 100.0
            else -> cur / total
        }
        return fraction.coerceIn(0.0, 1.0)
    }

    /** Total of a `cur/total` progress string (pages, percent or basis points); null when unresolvable. */
    fun resolveTotal(progress: String?): Int? {
        if (progress.isNullOrBlank() || progress == "NULL") return null
        val parts = progress.split("/")
        if (parts.size != 2) return null
        val total = parts[1].trim().toIntOrNull() ?: return null
        return if (total > 0) total else null
    }

    fun toProgressString(raw: String?, fraction: Double): String {
        val safe = fraction.coerceIn(0.0, 1.0)
        val candidate = if (!raw.isNullOrBlank() && raw != "NULL") {
            val parts = raw.split("/")
            if (parts.size == 2) {
                val total = parts[1].trim().toDoubleOrNull()
                if (total != null && total != 10000.0 && total != 100.0) {
                    "page ${parts[0].trim()}/${parts[1].trim()}"
                } else {
                    "percent ${(safe * 100.0).toInt()}"
                }
            } else {
                "percent ${(safe * 100.0).toInt()}"
            }
        } else {
            "percent ${(safe * 100.0).toInt()}"
        }
        return candidate.replace(':', ' ').take(255).ifEmpty { "percent 0" }
    }
}
