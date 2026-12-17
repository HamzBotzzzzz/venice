package com.venice.examhelper

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import kotlin.math.abs

class PointerService : Service() {

    companion object {
        @Volatile var running = false
        @Volatile var armed = false
        var instance: PointerService? = null
        private const val CH_ID = "pointer"

        fun start(ctx: Context) {
            val i = Intent(ctx, PointerService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) ctx.startForegroundService(i)
            else ctx.startService(i)
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, PointerService::class.java))
        }

        fun setStatus(s: String) {
            instance?.let { svc ->
                svc.mainHandler.post { svc.statusView?.text = s.take(120) }
            }
        }
    }

    private lateinit var wm: WindowManager
    private var root: View? = null
    private var statusView: TextView? = null
    private lateinit var params: WindowManager.LayoutParams
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var downX = 0f
    private var downY = 0f
    private var startX = 0
    private var startY = 0
    private var moved = false
    private val slop by lazy {
        (resources.displayMetrics.density * 8f).toInt()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        running = true
        startForeground(1, buildNotification())

        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 320
        }

        val v = LayoutInflater.from(this).inflate(R.layout.pointer, null)
        statusView = v.findViewById(R.id.tvStatus)
        val btnClose = v.findViewById<TextView>(R.id.btnClose)
        val btnCheck = v.findViewById<TextView>(R.id.btnCheck)

        v.setOnTouchListener { _, e -> handleTouch(e, btnClose, btnCheck) }

        root = v
        runCatching { wm.addView(v, params) }
    }

    private fun handleTouch(e: MotionEvent, close: View, check: View): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.rawX; downY = e.rawY
                startX = params.x; startY = params.y
                moved = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.rawX - downX
                val dy = e.rawY - downY
                if (abs(dx) > slop || abs(dy) > slop) moved = true
                if (moved) {
                    params.x = startX + dx.toInt()
                    params.y = startY + dy.toInt()
                    root?.let { runCatching { wm.updateViewLayout(it, params) } }
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (!moved) {
                    if (hit(e, close)) {
                        stopSelf()
                    } else if (hit(e, check)) {
                        armed = true
                        statusView?.text = "baca…"
                        ExamA11yService.instance?.manualRead()
                    }
                }
                return true
            }
        }
        return false
    }

    private fun hit(e: MotionEvent, v: View): Boolean {
        val loc = IntArray(2)
        v.getLocationOnScreen(loc)
        return e.rawX >= loc[0] && e.rawX <= loc[0] + v.width &&
            e.rawY >= loc[1] && e.rawY <= loc[1] + v.height
    }

    private fun buildNotification(): android.app.Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CH_ID, "Pointer", NotificationManager.IMPORTANCE_LOW)
            )
        }
        return NotificationCompat.Builder(this, CH_ID)
            .setContentTitle("ExamHelper aktif")
            .setContentText("Pointer siap dipakai")
            .setSmallIcon(R.drawable.ic_launcher)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        running = false
        armed = false
        instance = null
        root?.let { runCatching { wm.removeView(it) } }
        root = null
        super.onDestroy()
    }
}