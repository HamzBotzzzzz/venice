package com.venice.examhelper

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.TextView

class AnswerStrip(private val svc: AccessibilityService) {

    private val wm = svc.getSystemService(AccessibilityService.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var root: View? = null
    private var label: TextView? = null
    private var params: WindowManager.LayoutParams? = null

    private val hideTask = Runnable { hide() }

    fun show(msg: String): Boolean {
        if (root == null) {
            val p = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.BOTTOM
                y = 160
            }
            val v = LayoutInflater.from(svc).inflate(R.layout.strip, null)
            label = v.findViewById(R.id.tvAnswer)
            val ok = try {
                wm.addView(v, p); true
            } catch (t: Throwable) {
                false
            }
            if (!ok) return false
            root = v
            params = p
        }
        label?.text = msg.take(400)
        handler.removeCallbacks(hideTask)
        handler.postDelayed(hideTask, 9000)
        return true
    }

    fun hide() {
        handler.removeCallbacks(hideTask)
        root?.let { runCatching { wm.removeView(it) } }
        root = null
        label = null
        params = null
    }

    fun destroy() {
        handler.removeCallbacksAndMessages(null)
        hide()
    }
}
