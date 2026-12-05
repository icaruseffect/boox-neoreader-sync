package com.icaruseffect.booxsync

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import java.io.File
import java.util.Locale

/** One read of a book's Metadata row, as of now. */
data class RowSnapshot(
    val progressRaw: String?,
    val readingStatus: Int,
    val positionV2: Long,
    val extraAttributes: String?,
    val lastAccessMs: Long
)

sealed interface ApplyOutcome {
    /**
     * @param positionWritten the reader-cursor value written into extraAttributes,
     *   or -1 when only the shelf progress/status changed.
     */
    data class Applied(
        val newProgressRaw: String,
        val positionPatched: Boolean,
        val positionWritten: Long
    ) : ApplyOutcome

    data class Skipped(val reason: String) : ApplyOutcome
}

/**
 * Writes pulled remote progress into Onyx's Metadata provider so NeoReader
 * reflects it: the shelf `progress` (+ `readingStatus`) always; the reader
 * cursor (`current_page_position_v2` scalar, or the v2/v3 chapter object for
 * EPUBs with a parseable spine) only with a valid calibration sample. Provider
 * writes only — no shell fallback; runs after [MetadataSource] proved readable.
 */
class OnyxPositionWriter(private val context: Context) {

    private val spineCache = HashMap<String, EpubSpine?>()

    /** Current row state for [book], or null when the cursor is empty/unreadable. */
    fun snapshot(book: Book): RowSnapshot? {
        return try {
            val cursor = context.contentResolver.query(
                Uri.parse(MetadataSource.PROVIDER_URI),
                arrayOf("progress", "readingStatus", "extraAttributes", "lastAccess", "nativeAbsolutePath"),
                "nativeAbsolutePath = ?",
                arrayOf(book.path),
                null
            ) ?: return null
            cursor.use { c ->
                if (!c.moveToFirst()) return@use null
                val extra = c.getString(2)
                RowSnapshot(
                    progressRaw = c.getString(0),
                    readingStatus = if (c.isNull(1)) 0 else c.getInt(1),
                    positionV2 = POSITION_V2.find(extra ?: "")?.groupValues?.get(1)?.toLongOrNull() ?: -1L,
                    extraAttributes = extra,
                    lastAccessMs = if (c.isNull(3)) 0L else c.getLong(3)
                )
            }
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Applies a remote fraction to the book's row. Never performs a no-op
     * rewrite: a remote position that encodes to the row's current `cur`
     * bucket is skipped ("same page") even if upstream gates were bypassed.
     */
    fun applyRemote(
        book: Book,
        remoteFraction: Double,
        calibration: Pair<Long, Double>?,
        snapshot: RowSnapshot
    ): ApplyOutcome {
        val total = ProgressDecoder.resolveTotal(snapshot.progressRaw)
            ?: return ApplyOutcome.Skipped("unknown total")
        val cur = encodedCur(remoteFraction, total)
        if (cur == currentCur(snapshot.progressRaw)) return ApplyOutcome.Skipped("same page")

        val values = ContentValues().apply {
            put("progress", "$cur/$total")
            put("readingStatus", if (cur >= total) 2 else 1)
            // Deliberately NOT writing lastAccess: NeoReader's shelf sorts by it,
            // so a remote write would reorder the user's shelf. Conflict anchoring
            // lives in our own persisted watermark instead.
        }

        var patchedExtra: String? = null
        var positionWritten = -1L
        val calPos = calibration?.first ?: -1L
        val calFrac = calibration?.second ?: 0.0
        if (calPos >= 0 && calFrac > 0.005 && snapshot.extraAttributes != null) {
            val pos = scaledPosition(calPos, calFrac, remoteFraction)
            if (pos >= 0) {
                var extra = snapshot.extraAttributes
                var scalarPatched = false
                if (pos != snapshot.positionV2 && POSITION_V2.containsMatchIn(extra)) {
                    // Patch only the position value; the rest of NeoReader's
                    // settings blob must stay byte-identical. escapeReplacement
                    // keeps the digits verbatim.
                    extra = POSITION_V2.replaceFirst(
                        extra,
                        Regex.escapeReplacement("\"current_page_position_v2\":\"$pos\"")
                    )
                    scalarPatched = true
                }
                if (book.type.equals("epub", ignoreCase = true)) {
                    val spine = spineFor(book.path)
                    if (spine != null) {
                        val item = spine.itemAt(remoteFraction)
                        val charOffset =
                            spine.byteToChar(item, spine.globalOffset(remoteFraction) - item.start)
                        val objValue = chapterPosition(item.index, item.id, item.start, item.end, charOffset)
                        // Replace every occurrence: both v2 and v3 objects get the
                        // same value (neosync writeChapterPosition semantics).
                        extra = POSITION_OBJ.replace(extra) { m ->
                            "\"" + m.groupValues[1] + "\":\"" + Regex.escapeReplacement(objValue) + "\""
                        }
                    }
                }
                if (scalarPatched || extra != snapshot.extraAttributes) {
                    patchedExtra = extra
                    positionWritten = if (scalarPatched) pos else -1L
                }
            }
        }
        if (patchedExtra != null) values.put("extraAttributes", patchedExtra)

        val uri = Uri.parse(MetadataSource.PROVIDER_URI)
        // Unstable client like the references: minSdk 26 has no ContentProviderClient.close().
        val client = context.contentResolver.acquireUnstableContentProviderClient(uri)
            ?: return ApplyOutcome.Skipped("provider unavailable")
        return try {
            val rows = client.update(uri, values, "nativeAbsolutePath = ?", arrayOf(book.path))
            if (rows > 0) {
                ApplyOutcome.Applied("$cur/$total", patchedExtra != null, positionWritten)
            } else {
                ApplyOutcome.Skipped("row not found")
            }
        } catch (e: SecurityException) {
            ApplyOutcome.Skipped("provider write denied")
        } catch (e: Exception) {
            ApplyOutcome.Skipped("write failed: ${e.message}")
        } finally {
            client.release()
        }
    }

    private fun spineFor(path: String?): EpubSpine? {
        if (path.isNullOrBlank()) return null
        if (!spineCache.containsKey(path)) spineCache[path] = EpubSpine.read(File(path))
        return spineCache[path]
    }

    companion object {
        const val NEOREADER_PACKAGE = "com.onyx.kreader"

        private val POSITION_V2 = Regex("\"current_page_position_v2\"\\s*:\\s*\"(\\d+)\"")
        private val POSITION_OBJ = Regex("\"(current_page_position_v[23])\"\\s*:\\s*\"(\\{.*?\\})\"")

        /** Scales a calibrated reader cursor to a remote fraction; -1 when unscalable. */
        fun scaledPosition(localPosition: Long, localFraction: Double, remoteFraction: Double): Long =
            if (localFraction <= 0.005) -1L
            else maxOf(0L, Math.round(localPosition * (remoteFraction.coerceIn(0.0, 1.0) / localFraction)))

        /**
         * The `cur` value a remote fraction encodes to for this row's total.
         * Percent/basis-point totals clamp to [0, total]; page totals to [1, total].
         */
        fun encodedCur(remoteFraction: Double, total: Int): Int {
            val rounded = Math.round(remoteFraction.coerceIn(0.0, 1.0) * total).toInt()
            return if (total == 100 || total == 10000) rounded.coerceIn(0, total) else rounded.coerceIn(1, total)
        }

        /** The row's own `cur` from its "cur/total" progress string; -1 when unparseable. */
        fun currentCur(progressRaw: String?): Int =
            progressRaw?.split("/")?.getOrNull(0)?.trim()?.toIntOrNull() ?: -1

        /**
         * NeoReader's chapter-based position value (stringified inner JSON,
         * zero-padded 10-digit numbers) — ported from neosync's
         * OnyxMetadataRepository.chapterPosition.
         */
        fun chapterPosition(
            chapterIndex: Int,
            chapterId: String,
            chapterStart: Long,
            chapterEnd: Long,
            nodePosition: Long
        ): String = String.format(
            Locale.ROOT,
            "{\\\"chapterIndex\\\":%010d,\\\"nodePosition\\\":%010d,\\\"textOffset\\\":0000000000," +
                "\\\"chapterStartPosition\\\":%010d,\\\"chapterEndPosition\\\":%010d," +
                "\\\"chapterID\\\":\\\"%s\\\",\\\"xpath\\\":[]}",
            chapterIndex, nodePosition, chapterStart, chapterEnd,
            chapterId.replace("\\", "").replace("\"", "")
        )
    }
}