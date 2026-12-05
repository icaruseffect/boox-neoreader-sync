package com.icaruseffect.booxsync

import android.app.ActivityManager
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

    data class TargetReport(
        val name: String,
        val pushed: Int,
        val pulled: Int = 0,
        val lastError: String?,
        val pullError: String? = null
    )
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
    private val positionWriter = OnyxPositionWriter(context)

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
        val pulled = mutableMapOf<String, Int>()
        val errors = mutableMapOf<String, String>()
        val pullErrors = mutableMapOf<String, String>()

        if (config.twoWayEnabled) killNeoReader()

        val books = try {
            MetadataSource(context).loadBooks()
        } catch (e: Exception) {
            val message = e.message ?: "metadata provider unavailable"
            targets.forEach { errors[it.target.name] = message }
            return persistAndReport(0, 0, errors, pushed, pulled, pullErrors)
        }

        for (book in books) {
            booksSeen++
            val path = book.path
            if (path.isNullOrBlank()) { booksSkipped++; continue }
            val file = File(path)
            if (!file.exists() || !file.isFile) { booksSkipped++; continue }
            val decoded = ProgressDecoder.decodeFraction(book.progressRaw, book.readingStatus)
            if (decoded == null) { booksSkipped++; continue }

            val digest = try {
                digestCache.digestFor(file)
            } catch (e: Exception) {
                booksSkipped++
                continue
            }

            // Two-way pull runs before push so we never overwrite newer remote
            // progress with stale local state.
            var fraction = decoded!!
            var progressRaw = book.progressRaw
            if (config.twoWayEnabled) {
                val snap = positionWriter.snapshot(book)
                val total = snap?.let { ProgressDecoder.resolveTotal(it.progressRaw) }
                if (snap != null && total != null) {
                    sampleCalibration(digest, snap)
                    for (bt in targets) {
                        when (val outcome = pullRemote(bt, digest, fraction, total, book, snap)) {
                            is PullApplied -> {
                                fraction = outcome.newFraction
                                progressRaw = outcome.newProgressRaw
                                pulled[bt.target.name] = (pulled[bt.target.name] ?: 0) + 1
                            }
                            is PullFailed -> pullErrors[bt.target.name] = outcome.message
                            is PullSkipped -> {} // routine: echo/stale/same-page/sub-threshold
                        }
                    }
                }
            }
            val progressStr = ProgressDecoder.toProgressString(progressRaw, fraction)

            for (bt in targets) {
                val target = bt.target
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

        return persistAndReport(booksSeen, booksSkipped, errors, pushed, pulled, pullErrors)
    }

    private data class BoundTarget(val key: String, val target: SyncTarget)

    private fun enabledTargets(): List<BoundTarget> {
        val list = mutableListOf<BoundTarget>()
        if (config.targetEnabled(SyncConfig.TARGET_CWA) && config.baseUrl(SyncConfig.TARGET_CWA).isNotBlank()) {
            list += BoundTarget(
                SyncConfig.TARGET_CWA,
                CwaTarget(
                    baseUrl = config.baseUrl(SyncConfig.TARGET_CWA),
                    username = config.username(SyncConfig.TARGET_CWA),
                    password = config.password(SyncConfig.TARGET_CWA),
                    insecureTls = config.insecureTls(SyncConfig.TARGET_CWA)
                )
            )
        }
        if (config.targetEnabled(SyncConfig.TARGET_KOSYNC) && config.baseUrl(SyncConfig.TARGET_KOSYNC).isNotBlank()) {
            list += BoundTarget(
                SyncConfig.TARGET_KOSYNC,
                KosyncTarget(
                    baseUrl = config.baseUrl(SyncConfig.TARGET_KOSYNC),
                    username = config.username(SyncConfig.TARGET_KOSYNC),
                    password = config.password(SyncConfig.TARGET_KOSYNC),
                    insecureTls = config.insecureTls(SyncConfig.TARGET_KOSYNC)
                )
            )
        }
        if (config.targetEnabled(SyncConfig.TARGET_BOOKORBIT) && config.baseUrl(SyncConfig.TARGET_BOOKORBIT).isNotBlank()) {
            list += BoundTarget(
                SyncConfig.TARGET_BOOKORBIT,
                BookOrbitTarget(
                    baseUrl = config.baseUrl(SyncConfig.TARGET_BOOKORBIT),
                    username = config.username(SyncConfig.TARGET_BOOKORBIT),
                    password = config.password(SyncConfig.TARGET_BOOKORBIT),
                    insecureTls = config.insecureTls(SyncConfig.TARGET_BOOKORBIT)
                )
            )
        }
        return list
    }

    private fun persistAndReport(
        booksSeen: Int,
        booksSkipped: Int,
        errors: Map<String, String>,
        pushed: Map<String, Int>,
        pulled: Map<String, Int>,
        pullErrors: Map<String, String>
    ): Report {
        val now = System.currentTimeMillis()
        val targetReports = enabledTargets().map { bt ->
            val target = bt.target
            val count = pushed[target.name] ?: 0
            val pullCount = pulled[target.name] ?: 0
            config.setTargetPushedCount(target.name, count)
            val error = errors[target.name]
            config.setTargetLastError(target.name, error.orEmpty())
            if (error == null && count > 0) config.setTargetLastSuccess(target.name, now)
            TargetReport(target.name, count, pullCount, error, pullErrors[target.name])
        }
        config.lastRunTimestamp = now
        val summary = targetReports.joinToString("; ") {
            "${it.name}: ${it.pushed} pushed, ${it.pulled} pulled" +
                (it.lastError?.let { e -> " (error: $e)" } ?: "") +
                (it.pullError?.let { e -> " (pull error: $e)" } ?: "")
        }
        config.lastRunSummary = "$booksSeen books, $booksSkipped skipped. $summary"
        return Report(booksSeen, booksSkipped, targetReports)
    }

    // --- two-way pull phase ---

    private sealed interface PullOutcome

    private data class PullApplied(val newFraction: Double, val newProgressRaw: String) : PullOutcome

    private data class PullFailed(val message: String) : PullOutcome

    private data class PullSkipped(val reason: String) : PullOutcome

    /**
     * Kill-before-write, mirroring the reference implementations: NeoReader keeps
     * open books' rows in memory and rewrites extraAttributes on flush, so its
     * background processes are killed before touching the provider. The API is
     * background-only by contract, so an active foreground reading session is
     * never interrupted; otherwise an applied position takes effect on the next
     * cold open.
     */
    private fun killNeoReader() {
        try {
            (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)
                ?.killBackgroundProcesses(OnyxPositionWriter.NEOREADER_PACKAGE)
        } catch (e: Exception) {
            // best effort; the provider write lands regardless
        }
    }

    private fun pullRemote(
        bt: BoundTarget,
        digest: String,
        localFraction: Double,
        total: Int,
        book: Book,
        snap: RowSnapshot
    ): PullOutcome {
        val body = try {
            when (val result = bt.target.fetchProgress(digest)) {
                is SyncResult.Success -> result.body
                is SyncResult.HttpError -> return PullFailed("HTTP ${result.code}")
                is SyncResult.TransportError -> return PullFailed(result.message)
            }
        } catch (e: Exception) {
            return PullFailed(e.message ?: "fetch failed")
        }
        val parsed = RemoteProgressParser.parse(body) ?: return PullSkipped("unparseable progress body")
        if (parsed.deviceId == Build.DEVICE) return PullSkipped("echo of our own push")
        if (parsed.timestampSec <= state.lastRemoteApplied(bt.key, digest)) return PullSkipped("stale watermark")
        if (parsed.timestampSec * 1000L <= book.lastAccess) return PullSkipped("local copy newer")
        val remoteFraction = parsed.percentage.coerceIn(0.0, 1.0)
        // Rounding gate: same encoded bucket OR sub-threshold drift never triggers a pull.
        if (SyncStatePolicy.sameEncodedPosition(localFraction, remoteFraction, total) ||
            !SyncStatePolicy.meaningfullyDifferent(localFraction, remoteFraction)
        ) {
            return PullSkipped("same position")
        }
        return when (val applied = positionWriter.applyRemote(book, remoteFraction, state.calibration(digest), snap)) {
            is ApplyOutcome.Skipped -> PullSkipped(applied.reason)
            is ApplyOutcome.Applied -> {
                state.recordRemoteApplied(bt.key, digest, parsed.timestampSec)
                // Record against the source target so this run's push phase sees no
                // delta and does not bounce the applied value straight back.
                state.recordPush(bt.target.name, digest, remoteFraction)
                state.recordWritten(digest, applied.newProgressRaw, applied.positionWritten)
                PullApplied(remoteFraction, applied.newProgressRaw)
            }
        }
    }

    /** Sample the shelf-fraction ↔ reader-cursor correspondence from a NeoReader-authored row. */
    private fun sampleCalibration(digest: String, snap: RowSnapshot) {
        val pos = snap.positionV2
        if (pos < 0) return
        val frac = ProgressDecoder.decodeFraction(snap.progressRaw, snap.readingStatus) ?: return
        if (frac < 0.01) return
        val written = state.lastWritten(digest)
        if (written != null && written.first == snap.progressRaw && written.second == pos) return
        state.recordCalibration(digest, pos, frac)
    }
}
