package com.icaruseffect.booxsync

sealed class SyncResult {
    data class Success(val code: Int, val body: String = "") : SyncResult()
    data class HttpError(val code: Int, val body: String) : SyncResult()
    data class TransportError(val message: String) : SyncResult()

    val isTransient: Boolean
        get() = this is TransportError
}

interface SyncTarget {
    val name: String
    fun authCheck(): SyncResult
    fun push(
        document: String,
        progress: String,
        percentage: Double,
        device: String,
        deviceId: String
    ): SyncResult
    fun fetchProgress(document: String): SyncResult
}

internal fun HttpClient.RequestResult.toSyncResult(): SyncResult = when (this) {
    is HttpClient.RequestResult.Ok -> when (response.code) {
        200, 201, 202 -> SyncResult.Success(response.code, response.body)
        else -> SyncResult.HttpError(response.code, response.body)
    }
    is HttpClient.RequestResult.TransportError -> SyncResult.TransportError(message)
}
