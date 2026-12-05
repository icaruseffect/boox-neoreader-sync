package com.icaruseffect.booxsync

import org.json.JSONObject

/** One parsed remote-progress record from the kosync API. */
internal data class RemoteProgress(
    val percentage: Double,
    val timestampSec: Long,
    val deviceId: String
)

internal object RemoteProgressParser {
    /**
     * Parses a kosync `/syncs/progress/<digest>` response body. Missing or NaN
     * `percentage`, and any malformed body, yield null; an absent `timestamp`
     * yields 0 so every watermark gate rejects it downstream.
     */
    fun parse(body: String): RemoteProgress? = try {
        val json = JSONObject(body)
        val percentage = if (json.has("percentage")) json.getDouble("percentage") else Double.NaN
        if (percentage.isNaN()) {
            null
        } else {
            RemoteProgress(
                percentage = percentage,
                timestampSec = json.optLong("timestamp"),
                deviceId = json.optString("device_id")
            )
        }
    } catch (e: Exception) {
        null
    }
}