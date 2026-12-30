package com.aditya.missionbank

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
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
                syncPendingOverlayLogs()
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
            syncPendingOverlayLogs()
        }
    }

    private fun syncPendingOverlayLogs() {
        val prefs = getSharedPreferences("mission_bank_overlay_prefs", Context.MODE_PRIVATE)
        val raw = prefs.getString("pending_logs", null) ?: return
        if (raw == "[]" || raw.isBlank()) return
        val escaped = raw.replace("\\", "\\\\").replace("'", "\\'")
        webView.post {
            webView.evaluateJavascript(
                "if (window.importNativeOverlayLogs) window.importNativeOverlayLogs('$escaped');",
                null
            )
        }
        prefs.edit().remove("pending_logs").apply()
    }

    private fun saveReportPdfToDownloads(title: String, linesJson: String, fileName: String) {
        try {
            val lines = org.json.JSONArray(linesJson)
            val doc = PdfDocument()
            val pageWidth = 595
            val pageHeight = 842
            val margin = 36f

            val titlePaint = Paint().apply {
                color = Color.parseColor("#0F172A")
                textSize = 16f
                isFakeBoldText = true
            }
            val subPaint = Paint().apply {
                color = Color.parseColor("#64748B")
                textSize = 10f
            }
            val bodyPaint = Paint().apply {
                color = Color.parseColor("#1E293B")
                textSize = 10.5f
            }
            val boldPaint = Paint().apply {
                color = Color.parseColor("#0F172A")
                textSize = 11f
                isFakeBoldText = true
            }
            val wmPaint = Paint().apply {
                color = Color.argb(26, 148, 163, 184)
                textSize = 24f
                isFakeBoldText = true
            }

            var pageNum = 1
            var y = margin

            fun startPage(): Canvas {
                val page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum++).create())
                val canvas = page.canvas
                canvas.save()
                canvas.rotate(-28f, pageWidth / 2f, pageHeight / 2f)
                for (wy in 120..760 step 180) {
                    canvas.drawText("Created by Aditya", 90f, wy.toFloat(), wmPaint)
                    canvas.drawText("Created by Aditya", 330f, wy.toFloat() + 60f, wmPaint)
                }
                canvas.restore()

                canvas.drawText(title, margin, margin + 8f, titlePaint)
                canvas.drawText("Created by Aditya", margin, margin + 24f, subPaint)
                y = margin + 48f
                return canvas
            }

            var pageInfo = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum++).create())
            var canvas = pageInfo.canvas
            canvas.save()
            canvas.rotate(-28f, pageWidth / 2f, pageHeight / 2f)
            for (wy in 120..760 step 180) {
                canvas.drawText("Created by Aditya", 90f, wy.toFloat(), wmPaint)
                canvas.drawText("Created by Aditya", 330f, wy.toFloat() + 60f, wmPaint)
            }
            canvas.restore()
            canvas.drawText(title, margin, margin + 8f, titlePaint)
            canvas.drawText("Created by Aditya", margin, margin + 24f, subPaint)
            y = margin + 48f

            for (i in 0 until lines.length()) {
                val item = lines.optJSONObject(i) ?: continue
                val type = item.optString("type", "row")
                val text = item.optString("text", "")
                val step = if (type == "heading") 22f else 15f
                if (y + step > pageHeight - margin) {
                    doc.finishPage(pageInfo)
                    pageInfo = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum++).create())
                    canvas = pageInfo.canvas
                    canvas.save()
                    canvas.rotate(-28f, pageWidth / 2f, pageHeight / 2f)
                    for (wy in 120..760 step 180) {
                        canvas.drawText("Created by Aditya", 90f, wy.toFloat(), wmPaint)
                        canvas.drawText("Created by Aditya", 330f, wy.toFloat() + 60f, wmPaint)
                    }
                    canvas.restore()
                    y = margin + 12f
                }
                val paint = if (type == "heading" || type == "analysis") boldPaint else bodyPaint
                canvas.drawText(text, margin, y, paint)
                y += step
            }
            doc.finishPage(pageInfo)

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
            startOverlayService()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == overlayReqCode && Settings.canDrawOverlays(this)) {
            startOverlayService()
        }
    }

    private fun startOverlayService() {
        ContextCompat.startForegroundService(this, Intent(this, OverlayTimerService::class.java))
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
        fun saveReportPdf(title: String, linesJson: String, fileName: String) {
            saveReportPdfToDownloads(title, linesJson, fileName)
        }
    }
}
