package com.floralis.app

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import com.floralis.app.data.export.*
import com.floralis.app.data.models.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.LocalDate

/** Renders the real generated PDF/PNG on a device, checks sharing intents and temp-file cleanup. */
class ExportRenderTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val today = LocalDate.of(2026, 6, 15)

    @After fun clean() = ExportEngine.clearAll(ctx)

    private fun data() = AppData(
        profile = Profile(name = "Sam", onboarded = true),
        periods = listOf(
            PeriodRecord("1", "2026-03-01", "2026-03-05"), PeriodRecord("2", "2026-03-29", "2026-04-02"),
            PeriodRecord("3", "2026-04-27", "2026-05-01"), PeriodRecord("4", "2026-05-25", "2026-05-29"),
        ),
        moods = (1..8).map { MoodEntry("m$it", "2026-05-0$it", "10:00", "😊", "Happy") },
        symptoms = listOf(SymptomEntry("s", "2026-05-26", "Cramps")),
    )

    private fun options(formats: Set<ExportFormat>) =
        ExportOptions(from = LocalDate.of(2026, 1, 1), to = today, moods = true, symptoms = true, predictedDates = true, formats = formats)

    @Test fun pdfRendersAndIsNotBlank() {
        val o = options(setOf(ExportFormat.PDF))
        val pdf = ExportEngine.generate(ctx, ExportFilter.build(data(), o, today), o).single()
        ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { r ->
                assertTrue(r.pageCount >= 1)
                r.openPage(0).use { page ->
                    val bmp = Bitmap.createBitmap(page.width, page.height, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    var ink = 0
                    for (y in 0 until bmp.height step 4) for (x in 0 until bmp.width step 4) if (bmp.getPixel(x, y) != Color.WHITE) ink++
                    assertTrue("PDF page rendered blank", ink > 200)
                }
            }
        }
    }

    @Test fun pngIsDecodableCard() {
        val o = options(setOf(ExportFormat.PNG))
        val png = ExportEngine.generate(ctx, ExportFilter.build(data(), o, today), o).single()
        val bmp = BitmapFactory.decodeFile(png.path)
        assertNotNull(bmp); assertEquals(1080, bmp.width); assertEquals(1350, bmp.height)
    }

    @Test fun emptyReportStillProducesValidFiles() {
        val o = options(setOf(ExportFormat.PDF, ExportFormat.PNG, ExportFormat.JSON)).copy(statistics = false)
        val files = ExportEngine.generate(ctx, ExportFilter.build(AppData(), o, today), o)
        assertEquals(3, files.size)
        files.forEach { assertTrue("${it.name} is empty", it.length() > 0) }
        ParcelFileDescriptor.open(files.first { it.extension == "pdf" }, ParcelFileDescriptor.MODE_READ_ONLY).use { PdfRenderer(it).use { r -> assertTrue(r.pageCount >= 1) } }
    }

    @Test fun longReportPaginates() {
        val many = data().copy(moods = (1..400).map { MoodEntry("m$it", "2026-05-01", "10:00", "😊", "Happy") })
        val o = options(setOf(ExportFormat.PDF))
        val pdf = ExportEngine.generate(ctx, ExportFilter.build(many, o, today), o).single()
        ParcelFileDescriptor.open(pdf, ParcelFileDescriptor.MODE_READ_ONLY).use { PdfRenderer(it).use { r -> assertTrue("expected several pages", r.pageCount > 3) } }
    }

    @Test fun singleFileShareUsesActionSendWithGrantedUri() {
        val o = options(setOf(ExportFormat.JSON))
        val files = ExportEngine.generate(ctx, ExportFilter.build(data(), o, today), o)
        val chooser = ExportEngine.shareIntent(ctx, files)!!
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        @Suppress("DEPRECATION") val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND, send.action); assertEquals("application/json", send.type)
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        @Suppress("DEPRECATION") val uri = send.getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM)!!
        assertEquals("content", uri.scheme); assertEquals("${ctx.packageName}.fileprovider", uri.authority)
        // the provider can actually open it
        ctx.contentResolver.openInputStream(uri)!!.use { assertTrue(it.readBytes().isNotEmpty()) }
    }

    @Test fun multipleFilesUseActionSendMultiple() {
        val o = options(setOf(ExportFormat.PDF, ExportFormat.CSV))
        val files = ExportEngine.generate(ctx, ExportFilter.build(data(), o, today), o)
        val chooser = ExportEngine.shareIntent(ctx, files)!!
        @Suppress("DEPRECATION") val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND_MULTIPLE, send.action)
        assertTrue(files.size >= 2)
    }

    @Test fun filesOutsideTheExportFolderAreNotShareable() {
        val secret = File(ctx.filesDir, "secret.txt").apply { writeText("private") }
        try {
            androidx.core.content.FileProvider.getUriForFile(ctx, ExportEngine.authority(ctx), secret)
            fail("FileProvider must not expose private app files")
        } catch (_: IllegalArgumentException) { /* expected */ } finally { secret.delete() }
    }

    @Test fun cleanupRemovesOnlyExpiredTempExports() {
        val dir = ExportEngine.exportDir(ctx)
        val old = File(dir, "old.pdf").apply { writeText("x"); setLastModified(System.currentTimeMillis() - 2 * 3600_000L) }
        val fresh = File(dir, "fresh.pdf").apply { writeText("x") }
        val record = File(ctx.filesDir, "keep.json").apply { writeText("{}") }
        try {
            assertEquals(1, ExportEngine.cleanup(ctx))
            assertFalse(old.exists()); assertTrue(fresh.exists()); assertTrue("user data must never be touched", record.exists())
        } finally { record.delete() }
    }
}
