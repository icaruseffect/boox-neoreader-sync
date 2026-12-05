package com.icaruseffect.booxsync

/**
 * BookOrbit reading-progress target.
 *
 * BookOrbit exposes a kosync-compatible progress API under `/api/v1/koreader`:
 * the same `PUT /syncs/progress` body and `x-auth-user` / `x-auth-key` headers as
 * the official KOReader sync server, where the key is the MD5 of the password.
 * Documents are matched by partial-MD5, which [PartialMd5] already produces.
 * BookOrbit disables device-side registration, so there is intentionally no
 * register() here — users create sync credentials in the BookOrbit web UI.
 */
class BookOrbitTarget(
    baseUrl: String,
    username: String,
    password: String,
    insecureTls: Boolean = false,
    connectTimeoutMs: Int = 15000,
    readTimeoutMs: Int = 15000
) : SyncTarget {

    override val name: String = "BookOrbit"

    private val client = HttpClient(
        baseUrl = normalizeBaseUrl(baseUrl),
        headers = mapOf(
            "x-auth-user" to username,
            "x-auth-key" to Md5Util.md5Hex(password),
            "Accept" to "application/json"
        ),
        insecureTls = insecureTls,
        connectTimeoutMs = connectTimeoutMs,
        readTimeoutMs = readTimeoutMs
    )

    override fun authCheck(): SyncResult {
        // Probe the progress endpoint with an all-zero digest. Reaching it without an
        // auth rejection proves connectivity and credentials; a 404 only means no
        // progress is stored for the probe digest yet, which is still a healthy link.
        return when (val result = client.get("/syncs/progress/$PROBE_DIGEST").toSyncResult()) {
            is SyncResult.HttpError ->
                if (result.code == 401 || result.code == 403) result else SyncResult.Success(200)
            else -> result
        }
    }

    override fun push(
        document: String,
        progress: String,
        percentage: Double,
        device: String,
        deviceId: String
    ): SyncResult = client.putJson(
        "/syncs/progress",
        Json.progressBody(document, progress, percentage, device, deviceId)
    ).toSyncResult()

    override fun fetchProgress(document: String): SyncResult =
        client.get("/syncs/progress/$document").toSyncResult()

    companion object {
        private const val PROBE_DIGEST = "00000000000000000000000000000000"

        /**
         * Normalizes user input to the BookOrbit kosync base. Accepts a bare origin
         * ("https://host") or the sync URL BookOrbit displays
         * ("https://host/api/v1/koreader").
         */
        fun normalizeBaseUrl(input: String): String {
            val url = input.trim().trimEnd('/')
            return when {
                url.endsWith("/api/v1/koreader") -> url
                url.endsWith("/api/v1") -> "$url/koreader"
                else -> "$url/api/v1/koreader"
            }
        }
    }
}
