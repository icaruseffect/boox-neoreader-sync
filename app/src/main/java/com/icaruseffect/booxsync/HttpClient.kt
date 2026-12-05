package com.icaruseffect.booxsync

import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

internal class HttpClient(
    private val baseUrl: String,
    private val headers: Map<String, String>,
    private val insecureTls: Boolean = false,
    private val connectTimeoutMs: Int = 15000,
    private val readTimeoutMs: Int = 15000
) {

    data class Response(val code: Int, val body: String)

    sealed class RequestResult {
        data class Ok(val response: Response) : RequestResult()
        data class TransportError(val message: String, val transient: Boolean = true) : RequestResult()
    }

    fun get(path: String): RequestResult = request("GET", path, null)

    fun putJson(path: String, body: String): RequestResult = request("PUT", path, body)

    fun postJson(path: String, body: String): RequestResult = request("POST", path, body)

    private fun request(method: String, path: String, body: String?): RequestResult {
        val url = URL(baseUrl.trimEnd('/') + path)
        val connection = try {
            (url.openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                headers.forEach { (key, value) -> setRequestProperty(key, value) }
                if (insecureTls && this is HttpsURLConnection) {
                    sslSocketFactory = trustAllSocketFactory()
                    hostnameVerifier = HostnameVerifier { _, _ -> true }
                }
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
            }
        } catch (e: IOException) {
            return RequestResult.TransportError(e.message ?: "connect failed")
        }
        return try {
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
            RequestResult.Ok(Response(code, text))
        } catch (e: SocketTimeoutException) {
            RequestResult.TransportError("timeout after ${readTimeoutMs}ms")
        } catch (e: IOException) {
            RequestResult.TransportError(e.message ?: "io error")
        } finally {
            connection.disconnect()
        }
    }

    private fun trustAllSocketFactory() = trustAllContext.socketFactory

    companion object {
        private val trustAllContext: SSLContext by lazy {
            val trustManager = object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {}
                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
            SSLContext.getInstance("TLS").apply {
                init(null, arrayOf<TrustManager>(trustManager), SecureRandom())
            }
        }
    }
}
