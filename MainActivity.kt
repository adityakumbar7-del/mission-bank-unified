package com.aditya.missionbank

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private val overlayReqCode = 1001

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        webView = WebView(this)
        setContentView(webView)

        webView.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView?, url: String?) {
                triggerLogSync()
            }
        }
        webView.webChromeClient = WebChromeClient()

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
            cacheMode = WebSettings.LOAD_DEFAULT
        }

        webView.addJavascriptInterface(NativeBridge(), "Android")
        webView.loadUrl("file:///android_asset/index.html")
    }

    override fun onResume() {
        super.onResume()
        if (::webView.isInitialized) {
            triggerLogSync()
        }
    }

    private fun triggerLogSync() {
        webView.post {
            webView.evaluateJavascript(
                "if (window.syncPendingOverlayLogs) window.syncPendingOverlayLogs();",
                null
            )
        }
    }

    private fun saveTablePdfToDownloads(reportJson: String, fileName: String) {
        try {
            val root = JSONObject(reportJson)
            val title = root.optString("title", "MISSION BANK 2027 - REPORT")
            val profileLine = root.optString("profileLine", "")
            val overallLine = root.optString("overallLine", "")
            val months = root.optJSONArray("months") ?: JSONArray()

            val doc = PdfDocument()
            val pageW = 595
            val pageH = 842
            val margin = 28f
            val contentW = pageW - margin * 2

            val colWidths = floatArrayOf(
                contentW * 0.16f, // Date
                contentW * 0.17f, // Reason
                contentW * 0.17f, // Maths
                contentW * 0.17f, // English
                contentW * 0.21f, // GA/Mock
                contentW * 0.12f  // Hrs
            )

            val pTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0F172A")
                textSize = 15f
                isFakeBoldText = true
            }
            val pSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#64748B")
                textSize = 8.5f
            }
            val pBoxFill = Paint().apply { color = Color.parseColor("#F8FAFC") }
            val pBoxStroke = Paint().apply {
                color = Color.parseColor("#CBD5E1")
                style = Paint.Style.STROKE
                strokeWidth = 0.8f
            }
            val pMonth = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0F172A")
                textSize = 12f
                isFakeBoldText = true
            }
            val pAccentLine = Paint().apply {
                color = Color.parseColor("#0284C7")
                strokeWidth = 1.6f
            }
            val pWeekTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0F172A")
                textSize = 10f
                isFakeBoldText = true
            }
            val pWeekStatus = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#059669")
                textSize = 9.5f
                isFakeBoldText = true
                textAlign = Paint.Align.RIGHT
            }
            val pHdrFill = Paint().apply { color = Color.parseColor("#1E293B") }
            val pHdrTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 8.5f
                isFakeBoldText = true
            }
            val pRowAlt = Paint().apply { color = Color.parseColor("#F8FAFC") }
            val pCellTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1E293B")
                textSize = 8.3f
            }
            val pCellBold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0F172A")
                textSize = 8.3f
                isFakeBoldText = true
            }
            val pAnalysisLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0369A1")
                textSize = 8.8f
                isFakeBoldText = true
            }
            val pMockLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0F766E")
                textSize = 8.5f
                isFakeBoldText = true
            }
            val pWm = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(24, 148, 163, 184)
                textSize = 22f
                isFakeBoldText = true
            }

            var pageNum = 1
            var page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum++).create())
            var canvas = page.canvas
            var y = margin

            fun drawWatermark(c: Canvas) {
                c.save()
                c.rotate(-26f, pageW / 2f, pageH / 2f)
                for (wy in 120..760 step 190) {
                    c.drawText("Created by Aditya", 60f, wy.toFloat(), pWm)
                    c.drawText("Created by Aditya", 310f, wy.toFloat() + 65f, pWm)
                }
                c.restore()
            }

            fun newPage() {
                doc.finishPage(page)
                page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum++).create())
                canvas = page.canvas
                drawWatermark(canvas)
                y = margin + 8f
            }

            fun ensureSpace(needed: Float) {
                if (y + needed > pageH - margin) newPage()
            }

            // Page 1 Header
            drawWatermark(canvas)
            canvas.drawText(title, margin, y + 12f, pTitle)
            y += 22f
            canvas.drawText("Created by Aditya", margin, y + 4f, pSub)
            y += 14f

            // Summary Card
            val cardRect = RectF(margin, y, pageW - margin, y + 36f)
            canvas.drawRoundRect(cardRect, 6f, 6f, pBoxFill)
            canvas.drawRoundRect(cardRect, 6f, 6f, pBoxStroke)
            canvas.drawText(profileLine, margin + 10f, y + 14f, pCellBold)
            canvas.drawText(overallLine, margin + 10f, y + 28f, pCellTxt)
            y += 50f

            for (mi in 0 until months.length()) {
                val mo = months.optJSONObject(mi) ?: continue
                ensureSpace(64f)
                canvas.drawText(mo.optString("title", ""), margin, y + 10f, pMonth)
                y += 15f
                canvas.drawLine(margin, y, pageW - margin, y, pAccentLine)
                y += 12f

                val weeks = mo.optJSONArray("weeks") ?: JSONArray()
                for (wi in 0 until weeks.length()) {
                    val wk = weeks.optJSONObject(wi) ?: continue
                    val rows = wk.optJSONArray("rows") ?: JSONArray()
                    val needed = 20f + 18f + (rows.length() * 18f) + 38f
                    ensureSpace(needed.coerceAtMost(220f))

                    // Week header bar
                    canvas.drawRect(margin, y, pageW - margin, y + 18f, pBoxFill)
                    canvas.drawRect(margin, y, pageW - margin, y + 18f, pBoxStroke)
                    canvas.drawText(wk.optString("title", ""), margin + 8f, y + 12f, pWeekTitle)
                    canvas.drawText(wk.optString("status", ""), pageW - margin - 8f, y + 12f, pWeekStatus)
                    y += 18f

                    // Table header
                    val headers = arrayOf("Date", "Reason", "Maths", "English", "GA/Mock", "Hrs")
                    canvas.drawRect(margin, y, pageW - margin, y + 18f, pHdrFill)
                    var cx = margin
                    for (ci in headers.indices) {
                        canvas.drawText(headers[ci], cx + 5f, y + 12f, pHdrTxt)
                        cx += colWidths[ci]
                    }
                    y += 18f

                    // Rows
                    for (ri in 0 until rows.length()) {
                        ensureSpace(20f)
                        val r = rows.optJSONArray(ri) ?: continue
                        if (ri % 2 == 1) canvas.drawRect(margin, y, pageW - margin, y + 18f, pRowAlt)
                        canvas.drawRect(margin, y, pageW - margin, y + 18f, pBoxStroke)
                        cx = margin
                        for (ci in 0 until 6) {
                            val valStr = r.optString(ci, "")
                            val p = if (ci == 5) pCellBold else pCellTxt
                            canvas.drawText(valStr, cx + 5f, y + 12f, p)
                            cx += colWidths[ci]
                        }
                        y += 18f
                    }

                    // Week Analysis
                    val wAnalysis = wk.optString("analysis", "")
                    val wMock = wk.optString("mockAnalysis", "")
                    ensureSpace(34f)
                    val aRect = RectF(margin, y, pageW - margin, y + if (wMock.isNotEmpty()) 30f else 18f)
                    canvas.drawRect(aRect, pBoxFill)
                    canvas.drawRect(aRect, pBoxStroke)
                    canvas.drawText(wAnalysis, margin + 8f, y + 12f, pAnalysisLabel)
                    if (wMock.isNotEmpty()) {
                        canvas.drawText(wMock, margin + 8f, y + 24f, pMockLabel)
                    }
                    y += aRect.height() + 12f
                }

                // Month Overall Analysis
                val mAnalysis = mo.optString("analysis", "")
                if (mAnalysis.isNotEmpty()) {
                    ensureSpace(26f)
                    val mRect = RectF(margin, y, pageW - margin, y + 20f)
                    canvas.drawRect(mRect, pHdrFill)
                    canvas.drawText(mAnalysis, margin + 8f, y + 13f, pHdrTxt)
                    y += 30f
                }
            }

            doc.finishPage(page)

            val out = ByteArrayOutputStream()
            doc.writeTo(out)
            doc.close()
            val bytes = out.toByteArray()

            val safeName = if (fileName.endsWith(".pdf", true)) fileName else "$fileName.pdf"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, safeName)
                    put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (uri != null) {
                    contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    contentResolver.update(uri, values, null, null)
                }
            } else {
                val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                if (!dir.exists()) dir.mkdirs()
                FileOutputStream(File(dir, safeName)).use { it.write(bytes) }
            }

            runOnUiThread {
                Toast.makeText(this, "Saved: Downloads/$safeName", Toast.LENGTH_LONG).show()
            }
        } catch (e: Exception) {
            runOnUiThread {
                Toast.makeText(this, "PDF failed: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    fun requestOverlayAndStart() {
        if (!Settings.canDrawOverlays(this)) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            @Suppress("DEPRECATION")
            startActivityForResult(intent, overlayReqCode)
        } else {
            ContextCompat.startForegroundService(this, Intent(this, OverlayTimerService::class.java))
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == overlayReqCode && Settings.canDrawOverlays(this)) {
            ContextCompat.startForegroundService(this, Intent(this, OverlayTimerService::class.java))
        }
    }

    inner class NativeBridge {
        @JavascriptInterface
        fun startOverlayTimer() {
            runOnUiThread { requestOverlayAndStart() }
        }

        @JavascriptInterface
        fun stopOverlayTimer() {
            runOnUiThread { stopService(Intent(this@MainActivity, OverlayTimerService::class.java)) }
        }

        @JavascriptInterface
        fun getPendingOverlayLogs(): String {
            val prefs = getSharedPreferences("mission_bank_overlay_prefs", Context.MODE_PRIVATE)
            return prefs.getString("pending_logs", "[]") ?: "[]"
        }

        @JavascriptInterface
        fun clearPendingOverlayLogs() {
            val prefs = getSharedPreferences("mission_bank_overlay_prefs", Context.MODE_PRIVATE)
            prefs.edit().remove("pending_logs").commit()
        }

        @JavascriptInterface
        fun saveTablePdf(reportJson: String, fileName: String) {
            saveTablePdfToDownloads(reportJson, fileName)
        }
    }
}
