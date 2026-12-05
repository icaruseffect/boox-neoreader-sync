package com.icaruseffect.booxsync

import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.InetSocketAddress
import java.util.Base64
import java.util.concurrent.atomic.AtomicReference

class CwaTargetTest {

    private lateinit var server: HttpServer
    private var authStatus = 200
    private var pushStatus = 202
    private val lastAuthHeader = AtomicReference<String?>()
    private val lastPushBody = AtomicReference<String?>()

    @Before
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/kosync/users/auth") { exchange ->
            lastAuthHeader.set(exchange.requestHeaders.getFirst("Authorization"))
            respond(exchange, authStatus, "{}")
        }
        server.createContext("/kosync/syncs/progress") { exchange ->
            lastPushBody.set(exchange.requestBody.readBytes().toString(Charsets.UTF_8))
            respond(exchange, pushStatus, "{}")
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.stop(0)
    }

    private fun respond(exchange: com.sun.net.httpserver.HttpExchange, code: Int, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        exchange.sendResponseHeaders(code, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    private fun target() = CwaTarget(
        baseUrl = "http://127.0.0.1:${server.address.port}/kosync",
        username = "alice",
        password = "s3cret"
    )

    @Test
    fun authCheckSuccessSendsBasicAuth() {
        val result = target().authCheck()
        assertTrue(result is SyncResult.Success)
        assertEquals(200, (result as SyncResult.Success).code)
        val expected = "Basic " + Base64.getEncoder().encodeToString("alice:s3cret".toByteArray())
        assertEquals(expected, lastAuthHeader.get())
    }

    @Test
    fun authCheckUnauthorizedIsPermanent() {
        authStatus = 401
        val result = target().authCheck()
        assertTrue(result is SyncResult.HttpError)
        assertEquals(401, (result as SyncResult.HttpError).code)
        assertFalse(result.isTransient)
    }

    @Test
    fun pushSendsExpectedJsonBody() {
        val result = target().push("abc123digest", "page 173/488", 0.3545, "Boox Air4C", "boox-1")
        assertTrue(result is SyncResult.Success)
        assertEquals(202, (result as SyncResult.Success).code)
        val body = lastPushBody.get()!!
        assertTrue(body.contains("\"document\":\"abc123digest\""))
        assertTrue(body.contains("\"progress\":\"page 173/488\""))
        assertTrue(body.contains("\"percentage\":0.3545"))
        assertTrue(body.contains("\"device\":\"Boox Air4C\""))
        assertTrue(body.contains("\"device_id\":\"boox-1\""))
    }

    @Test
    fun pushAccepts200And202() {
        pushStatus = 200
        assertTrue(target().push("d", "percent 1", 0.01, "dev", "id") is SyncResult.Success)
        pushStatus = 202
        assertTrue(target().push("d", "percent 1", 0.01, "dev", "id") is SyncResult.Success)
    }

    @Test
    fun percentageIsClampedInBody() {
        target().push("d", "percent 150", 1.5, "dev", "id")
        assertTrue(lastPushBody.get()!!.contains("\"percentage\":1.0"))
        target().push("d", "percent -5", -0.5, "dev", "id")
        assertTrue(lastPushBody.get()!!.contains("\"percentage\":0.0"))
    }

    @Test
    fun timeoutIsTransient() {
        server.removeContext("/kosync/syncs/progress")
        server.createContext("/kosync/syncs/progress") { exchange ->
            Thread.sleep(3000)
            respond(exchange, 200, "{}")
        }
        val impatient = CwaTarget(
            baseUrl = "http://127.0.0.1:${server.address.port}/kosync",
            username = "alice",
            password = "s3cret",
            readTimeoutMs = 300
        )
        val result = impatient.push("d", "percent 1", 0.01, "dev", "id")
        assertTrue(result is SyncResult.TransportError)
        assertTrue(result.isTransient)
    }

    @Test
    fun fetchProgressHitsDocumentEndpoint() {
        server.createContext("/kosync/syncs/progress/digest42") { exchange ->
            respond(exchange, 200, "{\"document\":\"digest42\",\"percentage\":0.73,\"progress\":\"percent 73\"}")
        }
        val result = target().fetchProgress("digest42")
        assertTrue(result is SyncResult.Success)
        val parsed = RemoteProgressParser.parse((result as SyncResult.Success).body)
        assertNotNull(parsed)
        assertEquals(0.73, parsed!!.percentage, 1e-9)
    }
}
