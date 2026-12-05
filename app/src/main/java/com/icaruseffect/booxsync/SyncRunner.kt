package com.icaruseffect.booxsync

import android.content.Context
import android.os.Build
import java.io.File

/**
 * The actual sync pass: read books, digest them, and push changed progress to
 * every enabled target independently. Kept as a plain class (not a Worker) so
 * it can be exercised directly from instrumentation tests.
 *
 * A failing target never aborts the others; per-target outcome is reported and
 * persisted to [SyncConfig] for the UI.
 */
class SyncRunner(private val context: Context) {

    data class TargetReport(val name: String, val pushed: Int, val lastError: String?)
    data class Report(
        val booksSeen: Int,
        val booksSkipped: Int,
        val targets: List<TargetReport>
    )

    private val config = SyncConfig.get(context)
    private val state = PrefsSyncState(
        context.getSharedPreferences("booxsync_state", Context.MODE_PRIVATE)
    )
    private val digestCache = DigestCache.get(context)

    fun run(): Report {
        val deviceName = config.deviceName
        val deviceId = Build.DEVICE ?: "unknown"
        val targets = enabledTargets()

        if (targets.isEmpty()) {
            val report = Report(0, 0, emptyList())
            config.lastRunTimestamp = System.currentTimeMillis()
            config.lastRunSummary = "No sync targets enabled"
            return report
        }

        var booksSeen = 0
        var booksSkipped = 0
        val pushed = mutableMapOf<String, Int>()
        val errors = mutableMapOf<String, String>()

        val books = try {
            MetadataSource(context).loadBooks()
        } catch (e: Exception) {
            val message = e.message ?: "metadata provider unavailable"
            targets.forEach { errors[it.name] = message }
            return persistAndReport(0, 0, errors, pushed)
        }

        for (book in books) {
            booksSeen++
            val path = book.path
            if (path.isNullOrBlank()) { booksSkipped++; continue }
            val file = File(path)
            if (!file.exists() || !file.isFile) { booksSkipped++; continue }
            val fraction = ProgressDecoder.decodeFraction(book.progressRaw, book.readingStatus)
            if (fraction == null) { booksSkipped++; continue }

            val digest = try {
                digestCache.digestFor(file)
            } catch (e: Exception) {
                booksSkipped++
                continue
            }
            val progressStr = ProgressDecoder.toProgressString(book.progressRaw, fraction)

            for (target in targets) {
                val last = state.lastPushed(target.name, digest)
                if (!SyncStatePolicy.shouldPush(last, fraction)) continue
                val result = try {
                    target.push(digest, progressStr, fraction, deviceName, deviceId)
                } catch (e: Exception) {
                    SyncResult.TransportError(e.message ?: "push failed")
                }
                when (result) {
                    is SyncResult.Success -> {
                        state.recordPush(target.name, digest, fraction)
                        pushed[target.name] = (pushed[target.name] ?: 0) + 1
                        errors.remove(target.name)
                    }
                    is SyncResult.HttpError -> errors[target.name] = "HTTP ${result.code}"
                    is SyncResult.TransportError -> errors[target.name] = result.message
                }
            }
        }

        return persistAndReport(booksSeen, booksSkipped, errors, pushed)
    }

    private fun enabledTargets(): List<SyncTarget> {
        val list = mutableListOf<SyncTarget>()
        if (config.targetEnabled(SyncConfig.TARGET_CWA) && config.baseUrl(SyncConfig.TARGET_CWA).isNotBlank()) {
            list += CwaTarget(
                baseUrl = config.baseUrl(SyncConfig.TARGET_CWA),
                username = config.username(SyncConfig.TARGET_CWA),
                password = config.password(SyncConfig.TARGET_CWA),
                insecureTls = config.insecureTls(SyncConfig.TARGET_CWA)
            )
        }
        if (config.targetEnabled(SyncConfig.TARGET_KOSYNC) && config.baseUrl(SyncConfig.TARGET_KOSYNC).isNotBlank()) {
            list += KosyncTarget(
                baseUrl = config.baseUrl(SyncConfig.TARGET_KOSYNC),
                username = config.username(SyncConfig.TARGET_KOSYNC),
                password = config.password(SyncConfig.TARGET_KOSYNC),
                insecureTls = config.insecureTls(SyncConfig.TARGET_KOSYNC)
            )
        }
        if (config.targetEnabled(SyncConfig.TARGET_BOOKORBIT) && config.baseUrl(SyncConfig.TARGET_BOOKORBIT).isNotBlank()) {
            list += BookOrbitTarget(
                baseUrl = config.baseUrl(SyncConfig.TARGET_BOOKORBIT),
                username = config.username(SyncConfig.TARGET_BOOKORBIT),
                password = config.password(SyncConfig.TARGET_BOOKORBIT),
                insecureTls = config.insecureTls(SyncConfig.TARGET_BOOKORBIT)
            )
        }
        return list
    }

    private fun persistAndReport(
        booksSeen: Int,
        booksSkipped: Int,
        errors: Map<String, String>,
        pushed: Map<String, Int>
    ): Report {
        val now = System.currentTimeMillis()
        val targetReports = enabledTargets().map { target ->
            val count = pushed[target.name] ?: 0
            config.setTargetPushedCount(target.name, count)
            val error = errors[target.name]
            config.setTargetLastError(target.name, error.orEmpty())
            if (error == null && count > 0) config.setTargetLastSuccess(target.name, now)
            TargetReport(target.name, count, error)
        }
        config.lastRunTimestamp = now
        val summary = targetReports.joinToString("; ") {
            "${it.name}: ${it.pushed} pushed" + (it.lastError?.let { e -> " (error: $e)" } ?: "")
        }
        config.lastRunSummary = "$booksSeen books, $booksSkipped skipped. $summary"
        return Report(booksSeen, booksSkipped, targetReports)
    }
}
