package com.example.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.content.FileProvider
import com.example.data.model.AttendanceRecord
import com.example.data.model.Student
import com.example.data.model.TermConfig
import com.example.data.model.WeeklyReportData
import java.io.File
import java.util.Locale

object ExportHelper {

    fun writeTextToUri(context: Context, uri: Uri, content: String): Boolean {
        return try {
            context.contentResolver.openOutputStream(uri)?.use { os ->
                os.write(content.toByteArray(Charsets.UTF_8))
                os.flush()
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun readTextFromUri(context: Context, uri: Uri): String? {
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                input.bufferedReader(Charsets.UTF_8).readText()
            }
        } catch (_: Exception) {
            null
        }
    }

    fun shareText(context: Context, title: String, text: String): Boolean {
        return try {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, title)
                putExtra(Intent.EXTRA_TEXT, text)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: Exception) {
            false
        }
    }

    fun shareFile(context: Context, filename: String, content: String, mimeType: String): Boolean {
        return try {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(dir, filename)
            file.writeText(content, Charsets.UTF_8)
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Share $filename").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun esc(s: String?): String {
        return (s ?: "")
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
    }

    fun printHtmlReport(context: Context, jobName: String, html: String) {
        val webView = WebView(context)
        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = false
            override fun onPageFinished(view: WebView?, url: String?) {
                val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
                val adapter = webView.createPrintDocumentAdapter(jobName)
                printManager.print(jobName, adapter, PrintAttributes.Builder().build())
            }
        }
        webView.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
    }

    fun buildPrintableReportHtml(
        viewMode: String,
        config: TermConfig,
        isSandbox: Boolean,
        termRate: Double,
        totalDays: Int,
        totalSessions: Int,
        defaultersCount: Int,
        boysAttended: Int,
        girlsAttended: Int,
        grandTotalAttended: Int,
        termRankings: List<Triple<String, Int, String>>,
        selectedWeek: WeeklyReportData?,
        dailyDate: String,
        dailyAmPresent: Int,
        dailyAmAbsent: Int,
        dailyPmPresent: Int,
        dailyPmAbsent: Int,
        dailyRate: Double,
        dailyRows: List<List<String>>
    ): String {
        val sandboxHtml = if (isSandbox) {
            """<div class="sandbox-banner">Sandbox mode — reports reflect simulated attendance only.</div>"""
        } else ""

        val bodyHtml = when (viewMode) {
            "termly" -> buildString {
                append("""
                    <div class="summary-grid">
                      <div class="card"><div class="val">${String.format(Locale.US, "%.1f%%", termRate)}</div><div class="lbl">Term Average</div></div>
                      <div class="card"><div class="val">$totalDays</div><div class="lbl">Days Marked</div></div>
                      <div class="card"><div class="val">$totalSessions</div><div class="lbl">Sessions</div></div>
                      <div class="card"><div class="val">$defaultersCount</div><div class="lbl">Below 60%</div></div>
                    </div>
                    <h4>Attendance Sessions by Gender</h4>
                    <div class="summary-grid" style="grid-template-columns:repeat(3,1fr);">
                      <div class="card"><div class="val">$boysAttended</div><div class="lbl">Boys attended</div></div>
                      <div class="card"><div class="val">$girlsAttended</div><div class="lbl">Girls attended</div></div>
                      <div class="card"><div class="val">$grandTotalAttended</div><div class="lbl">Grand total</div></div>
                    </div>
                    <h4>Student Rankings</h4>
                    <table><thead><tr><th>#</th><th>Name</th><th>Sessions Present</th><th>Rate</th></tr></thead><tbody>
                """.trimIndent())
                termRankings.forEachIndexed { idx, (name, present, rateStr) ->
                    append("<tr><td>${idx + 1}</td><td>${esc(name)}</td><td>$present</td><td>${esc(rateStr)}</td></tr>")
                }
                append("</tbody></table>")
            }
            "weekly" -> if (selectedWeek != null) buildString {
                append("""
                    <h4>Week ${selectedWeek.weekNumber} (${esc(selectedWeek.startDate)} to ${esc(selectedWeek.endDate)})</h4>
                    <div class="summary-grid">
                      <div class="card"><div class="val">${String.format(Locale.US, "%.1f%%", selectedWeek.rate)}</div><div class="lbl">Week Average</div></div>
                      <div class="card"><div class="val">${selectedWeek.daysMarked}</div><div class="lbl">Days Marked</div></div>
                      <div class="card"><div class="val">${selectedWeek.totalPresent}</div><div class="lbl">Present</div></div>
                      <div class="card"><div class="val">${selectedWeek.totalAbsent}</div><div class="lbl">Absent</div></div>
                    </div>
                    <h4>Daily Present Summary</h4>
                    <table><thead><tr><th>Day</th><th>AM Present</th><th>PM Present</th><th>Total Present</th></tr></thead><tbody>
                """.trimIndent())
                selectedWeek.dailySummaries.forEach { d ->
                    append("<tr><td>${esc(d.dayName)}</td><td>${d.amPresent}</td><td>${d.pmPresent}</td><td>${d.totalPresent}</td></tr>")
                }
                append("<tr><td><strong>Weekly Total</strong></td><td><strong>${selectedWeek.weekTotalAm}</strong></td><td><strong>${selectedWeek.weekTotalPm}</strong></td><td><strong>${selectedWeek.weekTotalAll}</strong></td></tr>")
                append("</tbody></table>")
            } else "<p>No weekly data</p>"
            else -> buildString {
                append("""
                    <h4>Daily Attendance — ${esc(dailyDate)} (Rate: ${String.format(Locale.US, "%.1f%%", dailyRate)})</h4>
                    <div class="summary-grid">
                      <div class="card"><div class="val">$dailyAmPresent</div><div class="lbl">AM Present</div></div>
                      <div class="card"><div class="val">$dailyAmAbsent</div><div class="lbl">AM Absent</div></div>
                      <div class="card"><div class="val">$dailyPmPresent</div><div class="lbl">PM Present</div></div>
                      <div class="card"><div class="val">$dailyPmAbsent</div><div class="lbl">PM Absent</div></div>
                    </div>
                    <table><thead><tr><th>Name</th><th>AM</th><th>PM</th><th>Term Rate</th></tr></thead><tbody>
                """.trimIndent())
                dailyRows.forEach { row ->
                    append("<tr><td>${esc(row.getOrNull(0))}</td><td>${esc(row.getOrNull(1))}</td><td>${esc(row.getOrNull(2))}</td><td>${esc(row.getOrNull(3))}</td></tr>")
                }
                append("</tbody></table>")
            }
        }

        return """
            <!DOCTYPE html><html><head><meta charset="utf-8"><title>Attendance Report</title>
            <style>
              body { font-family: sans-serif; padding: 20px; color: #1C1C1E; }
              h1 { font-size: 20px; margin-bottom: 4px; }
              h4 { font-size: 14px; margin: 16px 0 8px; }
              .meta { color: #666; font-size: 12px; margin-bottom: 14px; }
              .sandbox-banner { border: 1px solid #F59E0B; background: #FEF3C7; color: #92400E; padding: 8px 12px; border-radius: 8px; margin-bottom: 12px; font-size: 12px; }
              .summary-grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 10px; margin-bottom: 16px; }
              .card { border: 1px solid #ddd; border-radius: 8px; padding: 10px; text-align: center; }
              .val { font-size: 18px; font-weight: 700; }
              .lbl { font-size: 11px; color: #666; }
              table { width: 100%; border-collapse: collapse; font-size: 12px; margin-top: 8px; }
              th, td { padding: 8px; border-bottom: 1px solid #eee; text-align: left; }
              th { background: #f4f4f4; font-weight: 700; }
            </style></head><body>
            <h1>Attendance Report — ${esc(config.className)}</h1>
            <div class="meta">${esc(config.schoolName)} · ${esc(config.term)} · Generated ${esc(DateUtils.todayIso())}</div>
            $sandboxHtml
            $bodyHtml
            </body></html>
        """.trimIndent()
    }
}
