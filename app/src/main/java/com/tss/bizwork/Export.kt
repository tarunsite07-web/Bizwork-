package com.tss.bizwork

import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import java.io.File
import java.util.Calendar

enum class Period(val label: String) { DAILY("Daily"), WEEKLY("Weekly"), MONTHLY("Monthly") }

enum class Fmt(val ext: String, val label: String) {
    CSV("csv", "Excel (CSV)"),
    PDF("pdf", "PDF"),
    TXT("txt", "Text")
}

data class PeriodRange(val startMs: Long, val endMs: Long, val startKey: String, val endKey: String)

data class Section(val title: String, val headers: List<String>, val rows: List<List<String>>)

object Exporter {

    /** Daily = today, Weekly = last 7 days, Monthly = from the 1st of this month. */
    fun range(p: Period): PeriodRange {
        val start = Calendar.getInstance().apply { timeInMillis = startOfToday() }
        when (p) {
            Period.DAILY -> Unit
            Period.WEEKLY -> start.add(Calendar.DAY_OF_YEAR, -6)
            Period.MONTHLY -> start.set(Calendar.DAY_OF_MONTH, 1)
        }
        val endMs = startOfToday() + DAY_MS - 1
        return PeriodRange(start.timeInMillis, endMs, dayKey(start.timeInMillis), dayKey(endMs))
    }

    fun hours(a: Attendance): String =
        if (a.checkIn != null && a.checkOut != null)
            "%.2f".format((a.checkOut - a.checkIn) / 3_600_000.0)
        else "-"

    /** Writes the sections to a file in the chosen format, in the app cache folder. */
    fun write(ctx: Context, baseName: String, heading: String, sections: List<Section>, fmt: Fmt): File {
        val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "$baseName.${fmt.ext}")
        when (fmt) {
            Fmt.CSV -> file.writeText(buildString {
                append('\uFEFF') // BOM so Excel reads UTF-8 correctly
                appendLine(csvLine(listOf(heading)))
                for (s in sections) {
                    appendLine()
                    appendLine(csvLine(listOf(s.title)))
                    appendLine(csvLine(s.headers))
                    s.rows.forEach { appendLine(csvLine(it)) }
                }
            })
            Fmt.TXT -> file.writeText(buildString {
                appendLine(heading)
                appendLine("=".repeat(heading.length.coerceAtLeast(10)))
                for (s in sections) {
                    appendLine()
                    appendLine(s.title)
                    appendLine(s.headers.joinToString(" | "))
                    s.rows.forEach { appendLine(it.joinToString(" | ")) }
                }
            })
            Fmt.PDF -> writePdf(file, heading, sections)
        }
        return file
    }

    private fun csvLine(cells: List<String>): String =
        cells.joinToString(",") { "\"" + it.replace("\"", "\"\"") + "\"" }

    private fun writePdf(file: File, heading: String, sections: List<Section>) {
        val doc = PdfDocument()
        val body = Paint().apply { textSize = 9f; isAntiAlias = true }
        val bold = Paint(body).apply { isFakeBoldText = true }
        val big = Paint(body).apply { textSize = 14f; isFakeBoldText = true }

        var pageNo = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNo).create())
        var y = 40f

        fun line(text: String, paint: Paint, gap: Float = 13f) {
            if (y > 800f) {
                doc.finishPage(page)
                pageNo++
                page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, pageNo).create())
                y = 40f
            }
            page.canvas.drawText(text.take(120), 30f, y, paint)
            y += gap
        }

        line(heading, big, 22f)
        for (s in sections) {
            y += 8f
            line(s.title, bold)
            line(s.headers.joinToString(" | "), bold)
            s.rows.forEach { line(it.joinToString(" | "), body) }
        }
        doc.finishPage(page)
        file.outputStream().use { doc.writeTo(it) }
        doc.close()
    }

    /** Opens the Android share sheet (WhatsApp, Gmail, Drive, Excel, etc.). */
    fun share(ctx: Context, file: File, pkg: String? = null) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        val mime = when (file.extension) {
            "pdf" -> "application/pdf"
            "csv" -> "text/csv"
            else -> "text/plain"
        }
        val send = Intent(Intent.ACTION_SEND)
            .setType(mime)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        if (pkg != null) {
            send.setPackage(pkg)
            try {
                ctx.startActivity(send.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (e: android.content.ActivityNotFoundException) {
                // WhatsApp not installed: fall back to the normal share sheet
            }
        }
        ctx.startActivity(Intent.createChooser(send, "Share report").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
