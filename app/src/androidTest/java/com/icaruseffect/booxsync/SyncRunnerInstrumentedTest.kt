package com.icaruseffect.booxsync

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith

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

        val report = SyncRunner(context).run()

        Log.i(tag, "books=${report.booksSeen} skipped=${report.booksSkipped}")
        report.targets.forEach {
            Log.i(tag, "target=${it.name} pushed=${it.pushed} error=${it.lastError ?: "none"}")
        }

        assertTrue("Provider must yield at least one book", report.booksSeen > 0)
        assertTrue("CWA target must be attempted", report.targets.any { it.name == "CWA" })
    }
}
