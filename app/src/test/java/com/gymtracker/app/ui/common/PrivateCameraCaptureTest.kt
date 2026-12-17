package com.gymtracker.app.ui.common

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.gymtracker.app.R
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class PrivateCameraCaptureTest {

    private lateinit var context: Context

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        File(context.cacheDir, PrivateCameraCapture.CAPTURE_DIR_NAME).deleteRecursively()
    }

    @After
    fun teardown() {
        File(context.cacheDir, PrivateCameraCapture.CAPTURE_DIR_NAME).deleteRecursively()
    }

    private fun testFileProviderUri(ctx: Context, file: File): Uri =
        Uri.parse("content://${ctx.packageName}.fileprovider/${PrivateCameraCapture.CAPTURE_DIR_NAME}/${file.name}")

    @Test
    fun `createTempCaptureFile creates jpg inside cacheDir ai_captures with FileProvider uri`() {
        val target = PrivateCameraCapture.createTempCaptureFile(
            context = context,
            nowMs = 1_700_000_000_000L,
            uriProvider = ::testFileProviderUri
        )

        assertTrue(target.file.exists())
        assertTrue(target.file.name.startsWith("capture_1700000000000_"))
        assertTrue(target.file.name.endsWith(".jpg"))
        assertEquals(
            File(context.cacheDir, PrivateCameraCapture.CAPTURE_DIR_NAME).canonicalPath,
            target.file.parentFile?.canonicalPath
        )
        assertEquals("content", target.uri.scheme)
        assertEquals("${context.packageName}.fileprovider", target.uri.authority)
        assertTrue(target.uri.toString().contains("/ai_captures/"))
    }

    @Test
    fun `cleanupTempCapture deletes file in ai_captures and ignores external or null files`() {
        val target = PrivateCameraCapture.createTempCaptureFile(
            context = context,
            uriProvider = ::testFileProviderUri
        )
        assertTrue(target.file.exists())

        assertTrue(PrivateCameraCapture.cleanupTempCapture(target.file))
        assertFalse(target.file.exists())
        assertFalse(PrivateCameraCapture.cleanupTempCapture(target.file))
        assertFalse(PrivateCameraCapture.cleanupTempCapture(null as File?))

        val outside = File(context.cacheDir, "outside_capture.jpg").apply { writeText("keep") }
        try {
            assertFalse(PrivateCameraCapture.cleanupTempCapture(outside))
            assertTrue(outside.exists())
        } finally {
            outside.delete()
        }
    }

    @Test
    fun `cleanupTempCapture by FileProvider uri deletes matching capture file`() {
        val target = PrivateCameraCapture.createTempCaptureFile(
            context = context,
            uriProvider = ::testFileProviderUri
        )
        assertTrue(target.file.exists())

        assertTrue(PrivateCameraCapture.cleanupTempCapture(context, target.uri))
        assertFalse(target.file.exists())
        assertFalse(PrivateCameraCapture.cleanupTempCapture(context, Uri.parse("content://other.provider/ai_captures/x.jpg")))
        assertFalse(PrivateCameraCapture.cleanupTempCapture(context, null as Uri?))
    }

    @Test
    fun `sweepStaleCaptures deletes files older than maxAgeHours and keeps fresh ones`() {
        val nowMs = 1_700_100_000_000L
        val dir = PrivateCameraCapture.capturesDir(context)
        val stale1 = File(dir, "capture_old_1.jpg").apply {
            writeText("stale1")
            setLastModified(nowMs - 25L * 3_600_000L)
        }
        val stale2 = File(dir, "capture_old_2.jpg").apply {
            writeText("stale2")
            setLastModified(nowMs - 48L * 3_600_000L)
        }
        val fresh = File(dir, "capture_fresh.jpg").apply {
            writeText("fresh")
            setLastModified(nowMs - 2L * 3_600_000L)
        }

        val deletedCount = PrivateCameraCapture.sweepStaleCaptures(context, maxAgeHours = 24L, nowMs = nowMs)

        assertEquals(2, deletedCount)
        assertFalse(stale1.exists())
        assertFalse(stale2.exists())
        assertTrue(fresh.exists())
    }

    @Test
    fun `sweepStaleCaptures returns zero when captures directory does not exist`() {
        val dir = File(context.cacheDir, PrivateCameraCapture.CAPTURE_DIR_NAME)
        assertFalse(dir.exists())

        assertEquals(0, PrivateCameraCapture.sweepStaleCaptures(context))
    }

    @Test
    fun `file_paths xml declares cache-path for ai_captures`() {
        val parser = context.resources.getXml(R.xml.file_paths)
        var found = false
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "cache-path") {
                val nameAttr = parser.getAttributeValue(null, "name")
                val pathAttr = parser.getAttributeValue(null, "path")
                if (nameAttr == PrivateCameraCapture.CAPTURE_DIR_NAME && pathAttr == "${PrivateCameraCapture.CAPTURE_DIR_NAME}/") {
                    found = true
                }
            }
            event = parser.next()
        }
        assertTrue("Expected <cache-path name=\"ai_captures\" path=\"ai_captures/\" /> in file_paths.xml", found)
    }
}
