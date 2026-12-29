package com.floralis.app.data.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/** Renders shareable PNG images into the cache export folder. PNG is the only export format. */
object ExportEngine {
    private const val MAX_AGE_MS = 60 * 60 * 1000L

    fun exportDir(ctx: Context) = File(ctx.cacheDir, "exports").also { it.mkdirs() }
    fun authority(ctx: Context) = "${ctx.packageName}.fileprovider"

    /** Generates the image for [d] into the cache export directory. */
    fun generate(ctx: Context, d: ExportData, o: ExportOptions): List<File> {
        cleanup(ctx)
        val stamp = "${o.type.name.lowercase()}_${if (d.calendar != null) d.calendar.month else d.generatedOn}"
        val file = File(exportDir(ctx), "Floralis_$stamp.png")
        if (d.calendar != null) writeCalendarPng(file, d) else writeSummaryPng(file, d)
        return listOf(file)
    }

    /** Deletes expired temporary exports only; user records are never touched. */
    fun cleanup(ctx: Context, olderThanMs: Long = MAX_AGE_MS, now: Long = System.currentTimeMillis()): Int {
        var n = 0
        exportDir(ctx).listFiles()?.forEach { if (now - it.lastModified() > olderThanMs && it.delete()) n++ }
        return n
    }

    fun clearAll(ctx: Context) { exportDir(ctx).listFiles()?.forEach { it.delete() } }

    // ---------- Sharing ----------
    fun shareIntent(ctx: Context, files: List<File>): Intent? {
        if (files.isEmpty()) return null
        val uris = ArrayList<Uri>(files.map { FileProvider.getUriForFile(ctx, authority(ctx), it) })
        val intent = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        intent.type = "image/png"
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.putExtra(Intent.EXTRA_SUBJECT, "Floralis")
        val clip = ClipData.newRawUri("Floralis", uris[0])
        uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
        intent.clipData = clip
        return Intent.createChooser(intent, "Share via")
    }

    private val plum = Color.parseColor("#4A2640")
    private val rose = Color.parseColor("#C2506E")
    private val lavender = Color.parseColor("#9B7FD1")
    private val predictedPink = Color.parseColor("#F6D3DE")
    private val follicular = Color.parseColor("#E8A0B8")
    private val luteal = Color.parseColor("#C9B3E8")
    private val fertileOrange = Color.parseColor("#E8943A")
    private val safeGreen = Color.parseColor("#4FA36B")

    private fun background(c: Canvas, w: Int, h: Int) {
        val grad = Paint().apply { shader = LinearGradient(0f, 0f, 0f, h.toFloat(), Color.parseColor("#FFE3EA"), Color.parseColor("#F1EAFB"), Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), grad)
    }

    // ---------- Calendar image ----------
    private fun writeCalendarPng(file: File, d: ExportData) {
        val cal = d.calendar ?: return
        val month = YearMonth.parse(cal.month)
        val w = 1080; val h = 1560
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        background(c, w, h)
        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = rose; textSize = 64f; typeface = Typeface.SERIF }
        val sub = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = plum; textSize = 48f; typeface = Typeface.SERIF }
        val gray = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.GRAY; textSize = 28f }
        c.drawText("Floralis", 60f, 110f, title)
        c.drawText(month.month.getDisplayName(TextStyle.FULL, Locale.getDefault()) + " " + month.year, 60f, 175f, sub)
        d.name?.let { c.drawText(it, 60f, 218f, gray) }

        // Grid card
        val left = 40f; val top = 250f; val cw = (w - 80f) / 7f; val ch = 128f
        val weeks = ((month.atDay(1).dayOfWeek.value - 1) + month.lengthOfMonth() + 6) / 7
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; setShadowLayer(14f, 0f, 6f, Color.parseColor("#22000000")) }
        c.drawRoundRect(RectF(left - 10f, top - 10f, w - left + 10f, top + 60f + weeks * ch + 10f), 40f, 40f, cardPaint)
        val wk = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.GRAY; textSize = 28f; textAlign = Paint.Align.CENTER }
        listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su").forEachIndexed { i, s -> c.drawText(s, left + cw * i + cw / 2, top + 40f, wk) }

        val num = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 38f; textAlign = Paint.Align.CENTER }
        val dot = Paint(Paint.ANTI_ALIAS_FLAG)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        cal.days.forEach { day ->
            val date = LocalDate.parse(day.date)
            val idx = (month.atDay(1).dayOfWeek.value - 1) + date.dayOfMonth - 1
            val x = left + cw * (idx % 7); val y = top + 60f + ch * (idx / 7)
            val r = RectF(x + 4f, y + 4f, x + cw - 4f, y + ch - 4f)
            // Phases are a bar under the number, never a fill, matching the in-app calendar.
            val phaseColor = when (day.phase) { "MENSTRUAL" -> rose; "FOLLICULAR" -> follicular; "LUTEAL" -> luteal; "OVULATION" -> lavender; else -> null }
            var dark = false
            when {
                day.period -> { fill.color = rose; dark = true }
                day.predicted -> fill.color = predictedPink
                day.ovulation -> { fill.color = lavender; dark = true }
                else -> fill.color = Color.TRANSPARENT
            }
            c.drawRoundRect(r, 26f, 26f, fill)
            num.color = if (dark) Color.WHITE else plum
            c.drawText("${date.dayOfMonth}", x + cw / 2, y + 62f, num)
            val dots = listOfNotNull(fertileOrange.takeIf { day.fertile }, safeGreen.takeIf { day.safe })
            dots.forEachIndexed { i, col ->
                dot.color = col
                c.drawCircle(x + cw / 2 + (i - (dots.size - 1) / 2f) * 24f, y + 88f, 8f, dot)
            }
            // No bar on a filled period or ovulation day: the fill already shows the phase.
            if (phaseColor != null && !day.period && !dark) {
                fill.color = phaseColor
                c.drawRoundRect(RectF(x + cw * .18f, y + ch - 26f, x + cw * .82f, y + ch - 16f), 5f, 5f, fill)
            }
        }

        // Legend
        // Circles = day markers; bars = phase.
        val legend = buildList {
            add(Triple(rose, "Period", false)); add(Triple(predictedPink, "Predicted", false)); add(Triple(lavender, "Ovulation day", false))
            if (cal.safeShown) { add(Triple(fertileOrange, "Fertile", false)); add(Triple(safeGreen, "Safe", false)) }
            add(Triple(rose, "Menstrual", true)); add(Triple(follicular, "Follicular", true))
            add(Triple(lavender, "Ovulation", true)); add(Triple(luteal, "Luteal", true))
        }
        val lp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = plum; textSize = 30f }
        val sw = Paint(Paint.ANTI_ALIAS_FLAG)
        var lx = 60f; var ly = top + 60f + weeks * ch + 90f
        var phaseRow = false
        legend.forEach { (col, label, bar) ->
            val need = 44f + lp.measureText(label) + 36f
            if ((bar && !phaseRow) || lx + need > w - 60f) { lx = 60f; ly += 52f; phaseRow = phaseRow || bar }
            sw.color = col
            if (bar) c.drawRoundRect(RectF(lx, ly - 15f, lx + 30f, ly - 5f), 5f, 5f, sw) else c.drawCircle(lx + 14f, ly - 10f, 14f, sw)
            c.drawText(label, lx + 40f, ly, lp)
            lx += need
        }
        if (cal.safeRequested && !cal.safeShown) c.drawText("Safe days: not enough cycle history yet.", 60f, ly + 60f, gray)
        c.drawText("Estimates only. Not contraception. Not medical advice.", 60f, h - 60f, gray)
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
    }

    // ---------- Summary card ----------
    private fun writeSummaryPng(file: File, d: ExportData) {
        val w = 1080; val h = 1350
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        background(c, w, h)
        val petal = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#33C2506E") }
        for (i in 0 until 8) { c.save(); c.rotate(i * 45f, 900f, 180f); c.drawOval(RectF(870f, 80f, 930f, 180f), petal); c.restore() }
        val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = rose; textSize = 72f; typeface = Typeface.SERIF }
        val sub = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = plum; textSize = 40f; typeface = Typeface.SERIF }
        val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = plum; textSize = 36f }
        val gray = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.GRAY; textSize = 28f }
        c.drawText("Floralis", 70f, 150f, t)
        c.drawText(d.report, 70f, 215f, sub)
        c.drawText("${d.from}  →  ${d.to}", 70f, 262f, gray)
        var y = 340f
        val card = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; setShadowLayer(14f, 0f, 6f, Color.parseColor("#22000000")) }
        fun statCard(x: Float, label: String, value: String) {
            c.drawRoundRect(RectF(x, y, x + 440f, y + 200f), 40f, 40f, card)
            c.drawText(value, x + 36f, y + 100f, Paint(t).apply { textSize = 76f })
            c.drawText(label, x + 36f, y + 150f, gray)
        }
        val s = d.stats
        if (s != null) {
            statCard(70f, "avg cycle (days)", s.averageCycleLength?.toString() ?: "—")
            statCard(570f, "avg period (days)", s.averagePeriodLength?.toString() ?: "—")
            y += 240f
            statCard(70f, "shortest cycle", s.shortestCycle?.toString() ?: "—")
            statCard(570f, "longest cycle", s.longestCycle?.toString() ?: "—")
            y += 260f
        }
        s?.moodCounts?.entries?.take(5)?.let { moods ->
            c.drawText("Top moods", 70f, y, sub); y += 60f
            val max = (moods.maxOfOrNull { it.value } ?: 1).coerceAtLeast(1)
            moods.forEach { (k, v) ->
                c.drawText(k, 70f, y + 30f, txt)
                c.drawRoundRect(RectF(330f, y, 330f + 600f * v / max, y + 40f), 20f, 20f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = lavender })
                y += 64f
            }
        }
        d.periods?.takeIf { it.isNotEmpty() && s == null }?.let { list ->
            c.drawText("Periods", 70f, y, sub); y += 60f
            list.takeLast(10).forEach { c.drawText("${it.start} → ${it.end ?: "ongoing"}", 70f, y, txt); y += 52f }
        }
        if (d.isEmpty()) c.drawText("No records for this selection.", 70f, y, txt)
        c.drawText("Your little space to bloom 🌸  ·  Estimates, not medical advice", 70f, h - 60f, gray)
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
    }
}
