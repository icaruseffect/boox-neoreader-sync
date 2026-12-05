package com.icaruseffect.booxsync

class KosyncTarget(
    baseUrl: String,
    private val username: String,
    password: String,
    insecureTls: Boolean = false,
    connectTimeoutMs: Int = 15000,
    readTimeoutMs: Int = 15000
) : SyncTarget {

    override val name: String = "KOReader sync"

    private val authKey: String = Md5Util.md5Hex(password)

    private val client = HttpClient(
        baseUrl = baseUrl,
        headers = mapOf(
            "x-auth-user" to username,
            "x-auth-key" to authKey,
            "Accept" to "application/vnd.koreader.v1+json"
        ),
        insecureTls = insecureTls,
        connectTimeoutMs = connectTimeoutMs,
        readTimeoutMs = readTimeoutMs
    )

    override fun authCheck(): SyncResult = client.get("/api/users/auth").toSyncResult()

    fun register(): SyncResult = client.postJson(
        "/api/users",
        Json.registerBody(username, authKey)
    ).toSyncResult().let { result ->
        if (result is SyncResult.HttpError && result.code == 409) SyncResult.Success(202) else result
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

    override fun fetchProgress(document: String): SyncResult = client.get("/syncs/progress/$document").toSyncResult()
}
