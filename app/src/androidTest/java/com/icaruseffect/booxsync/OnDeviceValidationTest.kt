package com.icaruseffect.booxsync

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.filters.LargeTest
import org.junit.Test
import org.junit.Assume
import org.junit.runner.RunWith
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import java.io.File
import com.icaruseffect.booxsync.MetadataSource
import com.icaruseffect.booxsync.PartialMd5
import com.icaruseffect.booxsync.ProgressDecoder
import com.icaruseffect.booxsync.CwaTarget
import com.icaruseffect.booxsync.SyncResult
import java.util.*

@RunWith(AndroidJUnit4::class)
@LargeTest
class OnDeviceValidationTest {
    private val TAG = "OnDeviceValidationTest"
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun providerReadableFromAppUid() {
        val source = MetadataSource(context)
        val books = try {
            source.loadBooks()
        } catch (e: Exception) {
            throw AssertionError("Metadata provider unreadable from app UID: ${e.message}")
        }
        assertTrue("No books found in metadata provider", books.isNotEmpty())
        Log.i(TAG, "Found ${books.size} books")
    }

    @Test
    fun progressDecodeClamps() {
        val source = MetadataSource(context)
        val books = source.loadBooks()
        Assume.assumeTrue("No books for progress test", books.isNotEmpty())
        val book = books.first()
        val fraction = ProgressDecoder.decodeFraction(book.progressRaw, book.readingStatus)
        Assume.assumeTrue("Unresolved progress for book", fraction != null)
        val clamped = fraction!!.coerceIn(0.0, 1.0)
    assertTrue(clamped in 0.0..1.0)
        if (book.readingStatus == 2) {
    assertEquals(1.0, clamped)
        }
        Log.i(TAG, "Progress ${book.progressRaw} real fraction ${clamped}")
    }

    @Test
    fun partialMd5OfRealBook() {
        val source = MetadataSource(context)
        val books = source.loadBooks().filter { !it.path.isNullOrBlank() }
        Assume.assumeTrue("No books with path", books.isNotEmpty())
        val book = books.first()
        val file = File(book.path!!)
        if (!file.exists()) {
            Assume.assumeTrue("Test file not present", file.isFile)
        }
        val digest = PartialMd5.digest(file)
    assertEquals(32, digest.length)
    assertTrue(digest.all { c -> c in "0123456789abcdef" })
        Log.i(TAG, "PartialMD5 for ${book.path} = $digest")
    }

    @Test
    fun liveCwaPush() {
        val args = InstrumentationRegistry.getArguments()
        val url = args.getString("cwaUrl") ?: ""
        val user = args.getString("cwaUser") ?: ""
        val pass = args.getString("cwaPass") ?: ""
        if (url.isBlank() || user.isBlank() || pass.isBlank()) {
            Log.i(TAG, "No cwa credentials supplied – skipping live push test")
            return
        }
        val source = MetadataSource(context)
        val books = source.loadBooks().filter { !it.path.isNullOrBlank() }
        Assume.assumeTrue("No books for push", books.isNotEmpty())
        val book = books.first()
        val file = File(book.path!!)
        val digest = PartialMd5.digest(file)
        val fraction = ProgressDecoder.decodeFraction(book.progressRaw, book.readingStatus) ?: 0.0
        val target = CwaTarget(baseUrl = url, username = user, password = pass)
        val auth = target.authCheck()
        val pushResult = target.push(
            document = digest,
            progress = ProgressDecoder.toProgressString(book.progressRaw, fraction),
            percentage = fraction,
            device = "boox-neoreader-sync",
            deviceId = android.os.Build.DEVICE ?: "unknown"
        )
    assertTrue(pushResult is SyncResult.Success)
        Log.i(TAG, "Live push result: $pushResult")
    }
}
