package com.icaruseffect.booxsync

import java.util.Base64

class CwaTarget(
    baseUrl: String,
    username: String,
    password: String,
    insecureTls: Boolean = false,
    connectTimeoutMs: Int = 15000,
    readTimeoutMs: Int = 15000
) : SyncTarget {

    override val name: String = "CWA"

    private val client = HttpClient(
        baseUrl = baseUrl,
        headers = mapOf(
            "Authorization" to "Basic " + Base64.getEncoder()
                .encodeToString("$username:$password".toByteArray(Charsets.UTF_8))
        ),
        insecureTls = insecureTls,
        connectTimeoutMs = connectTimeoutMs,
        readTimeoutMs = readTimeoutMs
    )

    override fun authCheck(): SyncResult = client.get("/users/auth").toSyncResult()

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
}
