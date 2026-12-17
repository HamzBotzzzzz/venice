package com.venice.examhelper

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import kotlin.math.abs

class A11yBubble(private val svc: AccessibilityService) {

    private val wm = svc.getSystemService(AccessibilityService.WINDOW_SERVICE) as WindowManager
    private var root: View? = null
    private var status: TextView? = null
    private lateinit var params: WindowManager.LayoutParams

    private var downX = 0f
    private var downY = 0f
    private var startX = 0
    private var startY = 0
    private var moved = false
    private val slop = (svc.resources.displayMetrics.density * 8f).toInt()

    val visible: Boolean get() = root != null

    fun show(): Boolean {
        if (root != null) return true
        params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 28
            y = 240
        }

        val v = LayoutInflater.from(svc).inflate(R.layout.pointer, null)
        status = v.findViewById(R.id.tvStatus)
        val btnClose = v.findViewById<TextView>(R.id.btnClose)
        val btnCheck = v.findViewById<TextView>(R.id.btnCheck)

        btnClose.text = "✕"
        btnCheck.text = "⟳"

        v.setOnTouchListener { _, e -> onTouch(e, btnClose, btnCheck) }

        return try {
            wm.addView(v, params)
            root = v
            true
        } catch (t: Throwable) {
            root = null
            status = null
            false
        }
    }

    fun hide() {
        root?.let { runCatching { wm.removeView(it) } }
        root = null
        status = null
    }

    fun setText(s: String) {
        status?.text = s.take(160)
    }

    private fun onTouch(e: MotionEvent, close: View, check: View): Boolean {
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
                    if (hit(e, close)) hide()
                    else if (hit(e, check)) svc.let { (it as? ExamA11yService)?.manualRead() }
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
}