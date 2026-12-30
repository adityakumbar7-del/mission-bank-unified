package com.aditya.missionbank

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class OverlayTimerService : Service() {

    private lateinit var windowManager: WindowManager
    private var overlayView: View? = null
    private lateinit var tvTime: TextView
    private lateinit var btnToggle: Button
    private lateinit var btnReset: Button
    private lateinit var btnClose: Button

    private val handler = Handler(Looper.getMainLooper())
    private var isRunning = true
    private var baseElapsedMs = 0L
    private var runStartRealtime = SystemClock.elapsedRealtime()

    private val ticker = object : Runnable {
        override fun run() {
            tvTime.text = formatTime(currentElapsedMs())
            handler.postDelayed(this, 33L)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(2027, buildNotification())
        initOverlay()
        handler.post(ticker)
    }

    private fun currentElapsedMs(): Long {
        return if (isRunning) {
            baseElapsedMs + (SystemClock.elapsedRealtime() - runStartRealtime)
        } else {
            baseElapsedMs
        }
    }

    private fun initOverlay() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(22, 12, 16, 12)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E60B1018"))
                cornerRadius = 36f
                setStroke(3, Color.parseColor("#38BDF8"))
            }
        }

        tvTime = TextView(this).apply {
            text = "00:00:00"
            setTextColor(Color.parseColor("#34D399"))
            textSize = 14f
            typeface = android.graphics.Typeface.MONOSPACE
            setPadding(0, 0, 14, 0)
        }

        btnToggle = makeBtn("⏸", "#331E3A5F", "#E0F2FE").apply {
            setOnClickListener {
                if (isRunning) {
                    baseElapsedMs = currentElapsedMs()
                    isRunning = false
                    text = "▶"
                } else {
                    runStartRealtime = SystemClock.elapsedRealtime()
                    isRunning = true
                    text = "⏸"
                }
            }
        }

        btnReset = makeBtn("↺", "#33452A00", "#FDE68A").apply {
            setOnClickListener {
                val msToSave = currentElapsedMs()
                isRunning = false
                baseElapsedMs = 0L
                btnToggle.text = "▶"
                tvTime.text = "00:00:00"
                if (msToSave > 0L) {
                    saveOverlayLog(msToSave)
                    Toast.makeText(
                        this@OverlayTimerService,
                        "Saved: ${formatTime(msToSave)}",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        btnClose = makeBtn("✕", "#33450A0A", "#FECACA").apply {
            setOnClickListener { stopSelf() }
        }

        container.addView(tvTime)
        container.addView(btnToggle)
        container.addView(space(6))
        container.addView(btnReset)
        container.addView(space(6))
        container.addView(btnClose)

        val layoutFlag = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            layoutFlag,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 24
            y = 180
        }

        var initialX = 0
        var initialY = 0
        var touchX = 0f
        var touchY = 0f

        container.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    touchX = event.rawX
                    touchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX - (event.rawX - touchX).toInt()
                    params.y = initialY + (event.rawY - touchY).toInt()
                    windowManager.updateViewLayout(container, params)
                    true
                }
                else -> false
            }
        }

        overlayView = container
        windowManager.addView(container, params)
    }

    private fun saveOverlayLog(ms: Long) {
        val prefs = getSharedPreferences("mission_bank_overlay_prefs", Context.MODE_PRIVATE)
        val arr = try {
            JSONArray(prefs.getString("pending_logs", "[]"))
        } catch (_: Exception) {
            JSONArray()
        }
        val now = Date()
        val entry = JSONObject().apply {
            put("id", System.currentTimeMillis())
            put("date", SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(now))
            put("time", SimpleDateFormat("hh:mm a", Locale.getDefault()).format(now))
            put("mode", "stopwatch")
            put("section", "Reasoning")
            put("ms", ms)
        }
        arr.put(entry)
        prefs.edit().putString("pending_logs", arr.toString()).commit()
    }

    private fun makeBtn(label: String, bgHex: String, fgHex: String): Button {
        return Button(this).apply {
            text = label
            textSize = 13f
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            setPadding(16, 8, 16, 8)
            setTextColor(Color.parseColor(fgHex))
            background = GradientDrawable().apply {
                setColor(Color.parseColor(bgHex))
                cornerRadius = 18f
            }
        }
    }

    private fun space(dp: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(dp, 1)
    }

    private fun formatTime(ms: Long): String {
        val safe = if (ms < 0) 0L else ms
        val totalSec = safe / 1000
        val cs = (safe % 1000) / 10
        val h = totalSec / 3600
        val m = (totalSec % 3600) / 60
        val s = totalSec % 60
        return if (h > 0) {
            String.format(Locale.getDefault(), "%02d:%02d:%02d:%02d", h, m, s, cs)
        } else {
            String.format(Locale.getDefault(), "%02d:%02d:%02d", m, s, cs)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "overlay_timer_channel",
                "Overlay Timer",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        return NotificationCompat.Builder(this, "overlay_timer_channel")
            .setContentTitle("Study Tracker Timer")
            .setContentText("Floating timer running")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        handler.removeCallbacks(ticker)
        overlayView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
        }
        super.onDestroy()
    }
}
