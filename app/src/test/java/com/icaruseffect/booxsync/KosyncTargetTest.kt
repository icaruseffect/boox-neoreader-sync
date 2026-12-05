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

class KosyncTargetTest {

    private lateinit var server: HttpServer
    private val lastUser = AtomicReference<String?>()
    private val lastKey = AtomicReference<String?>()
    private val lastPushBody = AtomicReference<String?>()
    private val lastRegisterBody = AtomicReference<String?>()

    @Before
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/api/users/auth") { exchange ->
            captureAuth(exchange)
            respond(exchange, 200, "{}")
        }
        server.createContext("/api/users") { exchange ->
            lastRegisterBody.set(exchange.requestBody.readBytes().toString(Charsets.UTF_8))
            respond(exchange, 201, "{}")
        }
        server.createContext("/syncs/progress") { exchange ->
            captureAuth(exchange)
            lastPushBody.set(exchange.requestBody.readBytes().toString(Charsets.UTF_8))
            respond(exchange, 200, "{}")
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.stop(0)
    }

    private fun captureAuth(exchange: HttpExchange) {
        lastUser.set(exchange.requestHeaders.getFirst("x-auth-user"))
        lastKey.set(exchange.requestHeaders.getFirst("x-auth-key"))
    }

    private fun respond(exchange: HttpExchange, code: Int, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        exchange.sendResponseHeaders(code, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    private fun target() = KosyncTarget(
        baseUrl = "http://127.0.0.1:${server.address.port}",
        username = "bob",
        password = "hunter2"
    )

    @Test
    fun authHeadersCarryMd5KeyNotPassword() {
        val result = target().authCheck()
        assertTrue(result is SyncResult.Success)
        assertEquals("bob", lastUser.get())
        assertEquals(Md5Util.md5Hex("hunter2"), lastKey.get())
    }

    @Test
    fun registerPostsMd5KeyAsPassword() {
        val result = target().register()
        assertTrue(result is SyncResult.Success)
        val body = lastRegisterBody.get()!!
        assertTrue(body.contains("\"username\":\"bob\""))
        assertTrue(body.contains("\"password\":\"${Md5Util.md5Hex("hunter2")}\""))
    }

    @Test
    fun pushUsesSameBodyShapeAsCwa() {
        val result = target().push("digest42", "percent 73", 0.73, "Boox", "boox-9")
        assertTrue(result is SyncResult.Success)
        val body = lastPushBody.get()!!
        assertTrue(body.contains("\"document\":\"digest42\""))
        assertTrue(body.contains("\"progress\":\"percent 73\""))
        assertTrue(body.contains("\"percentage\":0.73"))
        assertTrue(body.contains("\"device\":\"Boox\""))
        assertTrue(body.contains("\"device_id\":\"boox-9\""))
    }

    @Test
    fun fetchProgressHitsDocumentEndpoint() {
        server.createContext("/syncs/progress/digest42") { exchange ->
            respond(exchange, 200, "{\"progress\":\"percent 73\",\"percentage\":0.73}")
        }
        val result = target().fetchProgress("digest42")
        assertTrue(result is SyncResult.Success)
    }

    @Test
    fun unauthorizedIsReported() {
        server.removeContext("/api/users/auth")
        server.createContext("/api/users/auth") { exchange -> respond(exchange, 401, "{\"error\":2001}") }
        val result = target().authCheck()
        assertTrue(result is SyncResult.HttpError)
        assertEquals(401, (result as SyncResult.HttpError).code)
    }
}
