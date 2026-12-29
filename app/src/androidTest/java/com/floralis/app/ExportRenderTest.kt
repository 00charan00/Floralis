package com.floralis.app

import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import com.floralis.app.data.export.*
import com.floralis.app.data.models.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

/** Renders the real generated PNGs on a device and checks sharing intents and temp-file cleanup. PNG is the only format. */
class ExportRenderTest {
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val today = LocalDate.of(2026, 6, 15)

    @After fun clean() = ExportEngine.clearAll(ctx)

    private fun data() = AppData(
        profile = Profile(name = "Sam", onboarded = true),
        periods = (0..5).map { i -> LocalDate.of(2026, 1, 1).plusDays(28L * i).let { PeriodRecord("p$i", it.toString(), it.plusDays(4).toString()) } },
        moods = (1..8).map { MoodEntry("m$it", "2026-05-0$it", "10:00", "😊", "Happy") },
    )

    private fun calendarOptions() = ExportOptions(type = ReportType.CALENDAR, month = YearMonth.of(2026, 6), safeDays = true)

    @Test fun summaryPngIsDecodableCard() {
        val o = ExportOptions(from = LocalDate.of(2026, 1, 1), to = today, moods = true)
        val png = ExportEngine.generate(ctx, ExportFilter.build(data(), o, today), o).single()
        assertEquals("png", png.extension)
        val bmp = BitmapFactory.decodeFile(png.path)
        assertNotNull(bmp); assertEquals(1080, bmp.width); assertEquals(1350, bmp.height)
    }

    @Test fun calendarPngRendersWithPhaseColours() {
        val o = calendarOptions()
        val png = ExportEngine.generate(ctx, ExportFilter.build(data(), o, today), o).single()
        val bmp = BitmapFactory.decodeFile(png.path)
        assertNotNull(bmp); assertEquals(1080, bmp.width); assertEquals(1560, bmp.height)
        var rose = 0; var green = 0
        for (y in 0 until bmp.height step 3) for (x in 0 until bmp.width step 3) {
            val p = bmp.getPixel(x, y)
            if (p == Color.parseColor("#C2506E")) rose++
            if (p == Color.parseColor("#4FA36B")) green++
        }
        assertTrue("period cells missing", rose > 50); assertTrue("safe-day dots missing", green > 5)
    }

    @Test fun emptyDataStillProducesValidCalendarPng() {
        val o = calendarOptions()
        val png = ExportEngine.generate(ctx, ExportFilter.build(AppData(), o, today), o).single()
        assertTrue(png.length() > 0); assertNotNull(BitmapFactory.decodeFile(png.path))
    }

    @Test fun shareIntentSendsOnePngWithGrantedUri() {
        val o = calendarOptions()
        val files = ExportEngine.generate(ctx, ExportFilter.build(data(), o, today), o)
        val chooser = ExportEngine.shareIntent(ctx, files)!!
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        @Suppress("DEPRECATION") val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals(Intent.ACTION_SEND, send.action); assertEquals("image/png", send.type)
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        @Suppress("DEPRECATION") val uri = send.getParcelableExtra<android.net.Uri>(Intent.EXTRA_STREAM)!!
        assertEquals("content", uri.scheme); assertEquals("${ctx.packageName}.fileprovider", uri.authority)
        ctx.contentResolver.openInputStream(uri)!!.use { assertTrue(it.readBytes().isNotEmpty()) }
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
        val old = File(dir, "old.png").apply { writeText("x"); setLastModified(System.currentTimeMillis() - 2 * 3600_000L) }
        val fresh = File(dir, "fresh.png").apply { writeText("x") }
        val record = File(ctx.filesDir, "keep.json").apply { writeText("{}") }
        try {
            assertEquals(1, ExportEngine.cleanup(ctx))
            assertFalse(old.exists()); assertTrue(fresh.exists()); assertTrue("user data must never be touched", record.exists())
        } finally { record.delete() }
    }
}
