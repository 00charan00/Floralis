package com.floralis.app.data.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream

object ExportEngine {
    private val json = Json { prettyPrint = true; encodeDefaults = true; explicitNulls = false }
    private const val MAX_AGE_MS = 60 * 60 * 1000L

    fun exportDir(ctx: Context) = File(ctx.cacheDir, "exports").also { it.mkdirs() }
    fun authority(ctx: Context) = "${ctx.packageName}.fileprovider"

    // ---------- CSV ----------
    /** Escapes quotes/commas/newlines and neutralises spreadsheet formula injection. */
    fun csvCell(v: String?): String {
        var s = v ?: ""
        if (s.isNotEmpty() && s[0] in "=+-@\t\r") s = "'$s"
        return if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
    }

    private fun row(vararg c: String?) = c.joinToString(",") { csvCell(it) } + "\r\n"

    /** One CSV per non-empty category (period history, moods, symptoms). */
    fun csvFiles(d: ExportData): Map<String, String> {
        val out = linkedMapOf<String, String>()
        d.periods?.takeIf { it.isNotEmpty() }?.let { list ->
            out["periods"] = row("start", "end", "cycle_length_days", "flow", "spotting", "notes") +
                list.joinToString("") { row(it.start, it.end, it.cycleLength?.toString(), it.flow, it.spotting?.toString(), it.notes) }
        }
        d.predictions?.takeIf { it.isNotEmpty() }?.let { list ->
            out["predicted_periods"] = row("predicted_start", "predicted_end", "type") + list.joinToString("") { row(it.start, it.end, "estimate") }
        }
        d.moods?.takeIf { it.isNotEmpty() }?.let { list ->
            out["moods"] = row("date", "mood", "emoji", "intensity", "phase", "notes") +
                list.joinToString("") { row(it.date, it.name, it.emoji, it.intensity.toString(), it.phase, it.notes) }
        }
        d.symptoms?.takeIf { it.isNotEmpty() }?.let { list ->
            out["symptoms"] = row("date", "symptom", "severity", "phase", "notes") +
                list.joinToString("") { row(it.date, it.name, it.severity, it.phase, it.notes) }
        }
        return out
    }

    fun jsonString(d: ExportData): String = json.encodeToString(ExportData.serializer(), d)

    // ---------- File generation ----------
    /** Generates all requested files into the cache export directory. */
    fun generate(ctx: Context, d: ExportData, o: ExportOptions): List<File> {
        cleanup(ctx)
        val dir = exportDir(ctx)
        val stamp = "${o.type.name.lowercase()}_${d.generatedOn}"
        val files = mutableListOf<File>()
        for (f in o.formats) when (f) {
            ExportFormat.PDF -> files += File(dir, "Floralis_$stamp.pdf").also { writePdf(it, d, o) }
            ExportFormat.PNG -> files += File(dir, "Floralis_$stamp.png").also { writePng(it, d, o) }
            ExportFormat.JSON -> files += File(dir, "Floralis_$stamp.json").also { it.writeText(jsonString(d)) }
            ExportFormat.CSV -> csvFiles(d).forEach { (name, text) -> files += File(dir, "Floralis_${name}_${d.generatedOn}.csv").also { it.writeText(text) } }
        }
        return files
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
        val mimes = files.map { mimeOf(it) }.distinct()
        val mime = if (mimes.size == 1) mimes[0] else "*/*"
        val intent = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        intent.type = mime
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        intent.putExtra(Intent.EXTRA_SUBJECT, "Floralis report")
        val clip = ClipData.newRawUri("Floralis", uris[0])
        uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
        intent.clipData = clip
        return Intent.createChooser(intent, "Share via")
    }

    fun mimeOf(f: File) = when (f.extension.lowercase()) {
        "pdf" -> "application/pdf"; "png" -> "image/png"; "json" -> "application/json"; "csv" -> "text/csv"
        "jpg", "jpeg" -> "image/jpeg"; else -> "application/octet-stream"
    }

    // ---------- PDF ----------
    private val plum = Color.parseColor("#4A2640")
    private val rose = Color.parseColor("#C2506E")
    private val blush = Color.parseColor("#FFEEF2")
    private val lavender = Color.parseColor("#9B7FD1")

    private class PdfCursor(val doc: PdfDocument) {
        val w = 595; val h = 842; val margin = 40f
        var page: PdfDocument.Page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, 1).create())
        var pageNo = 1
        var y = margin + 10
        val canvas get() = page.canvas
        fun ensure(space: Float) { if (y + space > h - margin) newPage() }
        fun newPage() {
            drawFooter(); doc.finishPage(page); pageNo++
            page = doc.startPage(PdfDocument.PageInfo.Builder(w, h, pageNo).create()); y = margin + 10
        }
        fun drawFooter() {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.GRAY; textSize = 9f }
            canvas.drawText("Floralis — Your little space to bloom.  ·  Page $pageNo  ·  Estimates are not medical advice.", margin, h - 20f, p)
        }
        fun finish() { drawFooter(); doc.finishPage(page) }
    }

    private fun writePdf(file: File, d: ExportData, o: ExportOptions) {
        val doc = PdfDocument()
        val c = PdfCursor(doc)
        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = rose; textSize = 26f; typeface = Typeface.SERIF }
        val h2 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = plum; textSize = 15f; typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD) }
        val body = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = plum; textSize = 11f }
        val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.GRAY; textSize = 10f }

        c.canvas.drawRect(0f, 0f, c.w.toFloat(), 90f, Paint().apply { color = blush })
        c.canvas.drawText("✿ Floralis", c.margin, 48f, title)
        c.canvas.drawText(d.report, c.margin, 70f, Paint(body).apply { textSize = 13f })
        c.y = 112f
        fun line(t: String, p: Paint = body, gap: Float = 16f) { c.ensure(gap); c.canvas.drawText(t, c.margin, c.y, p); c.y += gap }
        fun heading(t: String) { c.ensure(40f); c.y += 8f; c.canvas.drawText(t, c.margin, c.y, h2); c.y += 20f }

        line("Date range: ${d.from} to ${d.to}", small)
        line("Generated: ${d.generatedOn}", small)
        d.name?.let { line("Name: $it") }
        d.dateOfBirth?.let { line("Date of birth: $it") }
        if (d.isEmpty()) {
            c.y += 20f; line("There are no records to show for this selection.", h2, 24f)
            line("Try widening the date range or including more categories.", body)
        }

        d.stats?.let { s ->
            heading("Statistics")
            s.averageCycleLength?.let { line("Average cycle length: $it days") }
            s.averagePeriodLength?.let { line("Average period length: $it days") }
            if (s.shortestCycle != null) line("Shortest / longest cycle: ${s.shortestCycle} / ${s.longestCycle} days")
            s.cyclesRecorded?.let { line("Completed cycles recorded: $it") }
            s.confidence?.let { line("Prediction confidence: $it", small) }
            s.moodCounts?.takeIf { it.isNotEmpty() }?.let { barChart(c, "Mood frequency", it, lavender) }
            s.symptomCounts?.takeIf { it.isNotEmpty() }?.let { barChart(c, "Symptom frequency", it, rose) }
        }
        d.periods?.takeIf { it.isNotEmpty() }?.let { list ->
            val lens = list.mapNotNull { it.cycleLength }
            if (lens.size >= 2) barChart(c, "Cycle length (days)", list.filter { it.cycleLength != null }.associate { it.start.substring(2) to it.cycleLength!! }, rose)
            heading("Period history (actual)")
            list.forEach { p ->
                line("${p.start} → ${p.end ?: "ongoing"}" + (p.cycleLength?.let { "   cycle: $it d" } ?: "") + (p.flow?.let { "   flow: ${it.lowercase()}" } ?: "") +
                    (if (p.spotting == true) "   spotting" else ""))
                p.notes?.let { line("   “$it”", small, 14f) }
            }
        }
        d.predictions?.takeIf { it.isNotEmpty() }?.let { list ->
            heading("Predicted periods (estimates)")
            list.forEach { line("${it.start} → ${it.end}   (prediction)") }
        }
        d.moods?.takeIf { it.isNotEmpty() }?.let { list ->
            heading("Moods")
            list.forEach { line("${it.date}  ${it.name} (intensity ${it.intensity})" + (it.phase?.let { p -> " · $p" } ?: "")) ; it.notes?.let { n -> line("   “$n”", small, 14f) } }
        }
        d.symptoms?.takeIf { it.isNotEmpty() }?.let { list ->
            heading("Symptoms")
            list.forEach { line("${it.date}  ${it.name} — ${it.severity.lowercase()}" + (it.phase?.let { p -> " · $p" } ?: "")) }
        }
        c.finish()
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
    }

    private fun barChart(c: PdfCursor, title: String, values: Map<String, Int>, color: Int) {
        val items = values.entries.take(10)
        val rowH = 16f
        c.ensure(items.size * rowH + 36f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = plum; textSize = 12f; typeface = Typeface.DEFAULT_BOLD }
        c.y += 8f; c.canvas.drawText(title, c.margin, c.y, p); c.y += 14f
        val max = (items.maxOfOrNull { it.value } ?: 1).coerceAtLeast(1)
        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = plum; textSize = 10f }
        val bar = Paint().apply { this.color = color }
        items.forEach { (k, v) ->
            c.canvas.drawText(k.take(18), c.margin, c.y + 9f, label)
            val bw = 260f * v / max
            c.canvas.drawRoundRect(c.margin + 110f, c.y, c.margin + 110f + bw.coerceAtLeast(3f), c.y + 11f, 4f, 4f, bar)
            c.canvas.drawText(v.toString(), c.margin + 118f + bw, c.y + 9f, label)
            c.y += rowH
        }
        c.y += 6f
    }

    // ---------- PNG summary card ----------
    private fun writePng(file: File, d: ExportData, o: ExportOptions) {
        val w = 1080; val h = 1350
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val grad = Paint().apply { shader = LinearGradient(0f, 0f, 0f, h.toFloat(), Color.parseColor("#FFE3EA"), Color.parseColor("#F1EAFB"), Shader.TileMode.CLAMP) }
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), grad)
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
