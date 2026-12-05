package com.icaruseffect.booxsync

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull

/**
 * End-to-end check of the M2 worker path on a real device: configure CWA from
 * instrumentation args and run one full [SyncRunner] pass. Skipped when no
 * credentials are supplied.
 */
@RunWith(AndroidJUnit4::class)
class SyncRunnerInstrumentedTest {

    private val tag = "SyncRunnerIT"

    @Test
    fun fullSyncPassAgainstCwa() {
        val args = InstrumentationRegistry.getArguments()
        val url = args.getString("cwaUrl").orEmpty()
        val user = args.getString("cwaUser").orEmpty()
        val pass = args.getString("cwaPass").orEmpty()
        Assume.assumeTrue(
            "No CWA credentials supplied (-e cwaUrl/cwaUser/cwaPass)",
            url.isNotBlank() && user.isNotBlank() && pass.isNotBlank()
        )

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val config = SyncConfig.get(context)
        config.setTargetEnabled(SyncConfig.TARGET_CWA, true)
        config.setBaseUrl(SyncConfig.TARGET_CWA, url)
        config.setUsername(SyncConfig.TARGET_CWA, user)
        config.setPassword(SyncConfig.TARGET_CWA, pass)
        config.setInsecureTls(SyncConfig.TARGET_CWA, false)
        // Isolation: a previously crashed run may have left this set; this test proves one-way push only.
        config.twoWayEnabled = false

        val report = SyncRunner(context).run()

        Log.i(tag, "books=${report.booksSeen} skipped=${report.booksSkipped}")
        report.targets.forEach {
            Log.i(tag, "target=${it.name} pushed=${it.pushed} error=${it.lastError ?: "none"}")
        }

        assertTrue("Provider must yield at least one book", report.booksSeen > 0)
        assertTrue("CWA target must be attempted", report.targets.any { it.name == "CWA" })
    }

    /**
     * End-to-end proof of the two-way pull phase against real CWA + NeoReader:
     * a sub-bucket remote change must NOT sync (rounding guarantee), a genuine
     * page-far change must land in the provider row, then everything is restored
     * byte-exactly so the device is left as found.
     */
    @Test
    fun twoWayPullAppliesRemoteThenRestores() {
        val args = InstrumentationRegistry.getArguments()
        val url = args.getString("cwaUrl").orEmpty()
        val user = args.getString("cwaUser").orEmpty()
        val pass = args.getString("cwaPass").orEmpty()
        Assume.assumeTrue(
            "No CWA credentials supplied (-e cwaUrl/cwaUser/cwaPass)",
            url.isNotBlank() && user.isNotBlank() && pass.isNotBlank()
        )

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val config = SyncConfig.get(context)
        val prevTwoWay = config.twoWayEnabled
        config.setTargetEnabled(SyncConfig.TARGET_CWA, true)
        config.setBaseUrl(SyncConfig.TARGET_CWA, url)
        config.setUsername(SyncConfig.TARGET_CWA, user)
        config.setPassword(SyncConfig.TARGET_CWA, pass)
        config.setInsecureTls(SyncConfig.TARGET_CWA, false)
        config.twoWayEnabled = true

        try {
            val cwa = CwaTarget(url, user, pass)
            // total >= 50 keeps the row's cur/total quantization (<= 1/(2*total))
            // inside the 0.01 assertion tolerance below.
            val book = MetadataSource(context).loadBooks().firstOrNull {
                !it.path.isNullOrBlank() &&
                    ProgressDecoder.decodeFraction(it.progressRaw, it.readingStatus) != null &&
                    (ProgressDecoder.resolveTotal(it.progressRaw) ?: 0) >= 50
            } ?: run {
                Log.i(tag, "no decodable book (total>=50) on device; nothing to probe")
                return
            }
            val path = book.path!!
            val f0 = ProgressDecoder.decodeFraction(book.progressRaw, book.readingStatus)!!
            val total = ProgressDecoder.resolveTotal(book.progressRaw)!!
            val digest = DigestCache.get(context).digestFor(File(path))
            Log.i(tag, "probe book=$path f0=$f0 total=$total")

            val original = captureRow(context, path)!!

            // Rounding-negative probe: f0*total is an integer, so
            // (f0 + 0.25/total)*total always rounds back into the same bucket —
            // the smallest conceivable difference must NEVER trigger a sync.
            val smallPct = f0 + 0.25 / total
            cwa.push(digest, ProgressDecoder.toProgressString(book.progressRaw, smallPct), smallPct, "two-way-probe", "probe-rounding")
            var report = SyncRunner(context).run()
            var cwaReport = report.targets.first { it.name == "CWA" }
            Log.i(tag, "rounding probe: pulled=${cwaReport.pulled}")
            assertEquals("minimal reading-progress difference must never sync", 0, cwaReport.pulled)
            assertRowEquals(context, path, original)

            // Real change: many pages away — a genuinely different bucket.
            val probePct = (f0 + 0.2).coerceAtMost(0.9)
            cwa.push(digest, ProgressDecoder.toProgressString(book.progressRaw, probePct), probePct, "two-way-probe", "probe-real")
            report = SyncRunner(context).run()
            cwaReport = report.targets.first { it.name == "CWA" }
            Log.i(tag, "real probe: pulled=${cwaReport.pulled} pullError=${cwaReport.pullError ?: "none"}")
            assertTrue("remote change must be pulled", cwaReport.pulled >= 1)
            val updated = captureRow(context, path)!!
            val applied = ProgressDecoder.decodeFraction(updated.progress, updated.readingStatus)
            assertNotNull("row must decode after pull", applied)
            assertEquals("applied position must match the remote probe", probePct, applied!!, 0.01)
            val scalarBefore = SCALAR_V2.find(original.extraAttributes ?: "")?.groupValues?.get(1)
            val scalarAfter = SCALAR_V2.find(updated.extraAttributes ?: "")?.groupValues?.get(1)
            if (scalarBefore != null && f0 >= 0.01) {
                // Calibration was sampled this very run, so a scalar row must have moved.
                assertNotNull("scalar row must stay a scalar", scalarAfter)
                assertTrue("reader cursor must have been patched", scalarBefore != scalarAfter)
            }

            // Exact restore: row bytes back, then remote back under our own device
            // id so the echo gate makes the next pull skip it.
            writeRow(context, path, original)
            cwa.push(digest, ProgressDecoder.toProgressString(book.progressRaw, f0), f0, config.deviceName, Build.DEVICE)
            val fetched = cwa.fetchProgress(digest)
            assertTrue(fetched is SyncResult.Success)
            val restoredRemote = RemoteProgressParser.parse((fetched as SyncResult.Success).body)
            assertNotNull(restoredRemote)
            assertEquals(f0, restoredRemote!!.percentage, 0.0001)
            report = SyncRunner(context).run()
            cwaReport = report.targets.first { it.name == "CWA" }
            Log.i(tag, "after restore: pulled=${cwaReport.pulled}")
            assertEquals("restored state must not pull again", 0, cwaReport.pulled)
            assertRowEquals(context, path, original)
        } finally {
            config.twoWayEnabled = prevTwoWay
        }
    }

    private data class RowTriple(val progress: String?, val readingStatus: Int, val extraAttributes: String?)

    private fun captureRow(context: Context, path: String): RowTriple? {
        val cursor = context.contentResolver.query(
            Uri.parse(MetadataSource.PROVIDER_URI),
            arrayOf("progress", "readingStatus", "extraAttributes"),
            "nativeAbsolutePath = ?",
            arrayOf(path),
            null
        ) ?: return null
        return cursor.use { c ->
            if (!c.moveToFirst()) return@use null
            RowTriple(c.getString(0), if (c.isNull(1)) 0 else c.getInt(1), c.getString(2))
        }
    }

    private fun writeRow(context: Context, path: String, row: RowTriple) {
        val uri = Uri.parse(MetadataSource.PROVIDER_URI)
        val values = ContentValues().apply {
            put("progress", row.progress)
            put("readingStatus", row.readingStatus)
            if (row.extraAttributes != null) put("extraAttributes", row.extraAttributes)
        }
        val client = context.contentResolver.acquireUnstableContentProviderClient(uri)
            ?: throw AssertionError("provider client unavailable")
        try {
            client.update(uri, values, "nativeAbsolutePath = ?", arrayOf(path))
        } finally {
            client.release()
        }
    }

    private fun assertRowEquals(context: Context, path: String, expected: RowTriple) {
        assertEquals(expected, captureRow(context, path))
    }

    private companion object {
        val SCALAR_V2 = Regex("\"current_page_position_v2\"\\s*:\\s*\"(\\d+)\"")
    }
}
