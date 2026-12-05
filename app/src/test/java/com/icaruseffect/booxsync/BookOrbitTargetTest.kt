package com.icaruseffect.booxsync

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicReference

class BookOrbitTargetTest {

    private lateinit var server: HttpServer
    private val lastUser = AtomicReference<String?>()
    private val lastKey = AtomicReference<String?>()
    private val lastMethod = AtomicReference<String?>()
    private val lastPushBody = AtomicReference<String?>()
    private val authStatus = AtomicReference(200)
    private val pushStatus = AtomicReference(200)

    @Before
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        // BookOrbit mounts the kosync progress API under /api/v1/koreader.
        server.createContext("/api/v1/koreader/syncs/progress") { exchange ->
            lastMethod.set(exchange.requestMethod)
            lastUser.set(exchange.requestHeaders.getFirst("x-auth-user"))
            lastKey.set(exchange.requestHeaders.getFirst("x-auth-key"))
            val status = if (exchange.requestMethod == "PUT") pushStatus.get() else authStatus.get()
            if (exchange.requestMethod == "PUT") {
                lastPushBody.set(exchange.requestBody.readBytes().toString(Charsets.UTF_8))
            }
            respond(exchange, status, "{}")
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.stop(0)
    }

    private fun respond(exchange: HttpExchange, code: Int, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        exchange.sendResponseHeaders(code, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    private fun target() = BookOrbitTarget(
        baseUrl = "http://127.0.0.1:${server.address.port}",
        username = "bob",
        password = "hunter2"
    )

    @Test
    fun authHeadersCarryMd5KeyNotPassword() {
        val result = target().authCheck()
        assertTrue(result is SyncResult.Success)
        assertEquals("GET", lastMethod.get())
        assertEquals("bob", lastUser.get())
        assertEquals(Md5Util.md5Hex("hunter2"), lastKey.get())
    }

    @Test
    fun pushUsesKosyncBodyShapeUnderKoreaderBase() {
        val result = target().push("digest42", "percent 73", 0.73, "Boox", "boox-9")
        assertTrue(result is SyncResult.Success)
        assertEquals("PUT", lastMethod.get())
        val body = lastPushBody.get()!!
        assertTrue(body.contains("\"document\":\"digest42\""))
        assertTrue(body.contains("\"progress\":\"percent 73\""))
        assertTrue(body.contains("\"percentage\":0.73"))
        assertTrue(body.contains("\"device\":\"Boox\""))
        assertTrue(body.contains("\"device_id\":\"boox-9\""))
    }

    @Test
    fun unauthorizedAuthCheckIsReported() {
        authStatus.set(401)
        val result = target().authCheck()
        assertTrue(result is SyncResult.HttpError)
        assertEquals(401, (result as SyncResult.HttpError).code)
    }

    @Test
    fun probeNotFoundStillCountsAsConnected() {
        // A 404 on the probe digest means reachable + authenticated, not a failure.
        authStatus.set(404)
        val result = target().authCheck()
        assertTrue(result is SyncResult.Success)
    }

    @Test
    fun normalizeBaseUrlAppendsKoreaderApi() {
        assertEquals("https://h/api/v1/koreader", BookOrbitTarget.normalizeBaseUrl("https://h"))
        assertEquals("https://h/api/v1/koreader", BookOrbitTarget.normalizeBaseUrl("https://h/"))
        assertEquals("https://h/api/v1/koreader", BookOrbitTarget.normalizeBaseUrl("https://h/api/v1"))
        assertEquals(
            "https://h/api/v1/koreader",
            BookOrbitTarget.normalizeBaseUrl("https://h/api/v1/koreader")
        )
    }
}
