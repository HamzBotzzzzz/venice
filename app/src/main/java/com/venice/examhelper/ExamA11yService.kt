package com.venice.examhelper

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast
import okhttp3.Call

class ExamA11yService : AccessibilityService() {

    companion object {
        @Volatile var instance: ExamA11yService? = null

        private const val WATCHDOG_MS = 30_000L
        private const val STAGE_10_MS = 10_000L
        private const val STAGE_20_MS = 20_000L
        private const val CACHE_MAX = 8

        private const val VIBE_NONE = 0
        private const val VIBE_READY = 1
        private const val VIBE_PROGRESS = 2
        private const val VIBE_ANSWER = 3
        private const val VIBE_FAIL = 4
    }

    private val handler = Handler(Looper.getMainLooper())
    private val strip by lazy { AnswerStrip(this) }

    private val cache = object : LinkedHashMap<String, String>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > CACHE_MAX
    }

    private var vibrator: Vibrator? = null

    private var lastPkg = ""
    private var armed = false
    private var consumeUp = false
    private var consumeDown = false

    private var inFlight = false
    private var gen = 0
    private var currentCall: Call? = null

    private var watchdog: Runnable? = null
    private var stage10: Runnable? = null
    private var stage20: Runnable? = null

    private var navBarWasPresent = false
    private var pinCooldown = 0L
    private var lastToast = 0L

    override fun onServiceConnected() {
        instance = this
        initVibrator()
        navBarWasPresent = hasNavBar()
    }

    override fun onInterrupt() {}

    // ---------- vibrator ----------

    private fun initVibrator() {
        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            (getSystemService(VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(VIBRATOR_SERVICE) as? Vibrator
        }
    }

    private fun vibe(code: Int) {
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        val pattern = when (code) {
            VIBE_READY -> longArrayOf(0, 50)
            VIBE_PROGRESS -> longArrayOf(0, 100)
            VIBE_ANSWER -> longArrayOf(0, 100, 120, 100)
            VIBE_FAIL -> longArrayOf(0, 50, 100, 50, 100, 50)
            else -> return
        }
        runCatching { v.vibrate(VibrationEffect.createWaveform(pattern, -1)) }
    }

    // ---------- tombol ----------

    override fun onKeyEvent(event: KeyEvent): Boolean {
        when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    if (event.repeatCount > 0) return consumeUp
                    if (!armed) return false
                    consumeUp = true
                    lastPkg = currentForegroundPackage() ?: lastPkg
                    doRead()
                    return true
                }
                if (event.action == KeyEvent.ACTION_UP && consumeUp) {
                    consumeUp = false
                    return true
                }
            }
            KeyEvent.KEYCODE_VOLUME_DOWN -> {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    if (event.repeatCount > 0) return consumeDown
                    if (!inFlight) return false
                    consumeDown = true
                    cancel()
                    return true
                }
                if (event.action == KeyEvent.ACTION_UP && consumeDown) {
                    consumeDown = false
                    return true
                }
            }
        }
        return false
    }

    private fun cancel() {
        if (!inFlight) return
        gen++
        inFlight = false
        clearTimers()
        currentCall?.cancel()
        currentCall = null
        publish("batal", VIBE_FAIL)
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        val pkg = e.packageName?.toString() ?: return
        if (pkg == packageName) return
        if (pkg.startsWith("com.google.android.inputmethod")) return

        if (pkg == "com.android.systemui" && isPinningSignal(e) && targetForeground()) {
            onPinningDetected()
            return
        }

        if (e.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            val now = hasNavBar()
            if (navBarWasPresent && !now && targetForeground()) onPinningDetected()
            navBarWasPresent = now
        }

        if (pkg == "com.android.systemui") return

        val watch = Prefs.watchPackages(this)
        val isTarget = watch.isEmpty() || watch.contains(pkg)

        if (e.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            if (isTarget) {
                lastPkg = pkg
                if (!armed) {
                    armed = true
                    publish("siap · vol atas jawab", VIBE_READY)
                }
            } else if (watch.isNotEmpty()) {
                armed = false
                consumeUp = false
                consumeDown = false
                gen++
                inFlight = false
                clearTimers()
                currentCall?.cancel()
                currentCall = null
                strip.hide()
            }
        }
    }

    // ---------- pinning ----------

    private fun isPinningSignal(e: AccessibilityEvent): Boolean {
        val cls = e.className?.toString()?.lowercase().orEmpty()
        if (cls.contains("screenpin") || cls.contains("pinnedstack")) return true
        val text = e.text?.joinToString(" ")?.lowercase().orEmpty()
        return text.contains("sematkan") || text.contains("disematkan") ||
            text.contains("pinned") || text.contains("pinning")
    }

    private fun targetForeground(): Boolean {
        val p = currentForegroundPackage() ?: return false
        if (p == packageName) return false
        val watch = Prefs.watchPackages(this)
        return watch.isEmpty() || watch.contains(p)
    }

    private fun hasNavBar(): Boolean {
        val dm = resources.displayMetrics
        val maxH = (dm.density * 120).toInt()
        return try {
            windows.any { w ->
                if (w.type != AccessibilityWindowInfo.TYPE_SYSTEM) return@any false
                val r = Rect()
                w.getBoundsInScreen(r)
                r.height() in 1..maxH && r.bottom >= dm.heightPixels - 6
            }
        } catch (t: Throwable) {
            false
        }
    }

    private fun onPinningDetected() {
        val now = SystemClock.elapsedRealtime()
        if (now - pinCooldown < 6000) return
        pinCooldown = now
        armed = true
        lastPkg = currentForegroundPackage() ?: lastPkg
        publish("siap · vol atas jawab", VIBE_READY)
    }

    // ---------- baca ----------

    private fun currentForegroundPackage(): String? = try {
        windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .mapNotNull { it.root?.packageName?.toString() }
            .firstOrNull { it != packageName }
    } catch (t: Throwable) {
        null
    }

    private fun doRead() {
        if (inFlight) {
            publish("masih proses · vol bawah batal", VIBE_PROGRESS)
            return
        }
        val pkg = lastPkg.ifEmpty {
            publish("gagal: app gak kebaca", VIBE_FAIL)
            return
        }
        val root = findRoot(pkg)
        if (root == null) {
            publish("gagal: tree kosong", VIBE_FAIL)
            return
        }
        val text = try {
            TreeReader.collect(root)
        } catch (t: Throwable) {
            publish("gagal: baca layar", VIBE_FAIL)
            return
        }
        if (text.length < 25) {
            publish("gagal: teks pendek", VIBE_FAIL)
            return
        }

        val h = try {
            TreeStore.hash(text)
        } catch (t: Throwable) {
            "h${SystemClock.elapsedRealtime()}"
        }

        val cached = cache[h]
        if (cached != null) {
            publish(cached, VIBE_ANSWER)
            return
        }

        val myGen = ++gen
        inFlight = true
        publish("proses…", VIBE_PROGRESS)

        watchdog?.let { handler.removeCallbacks(it) }
        stage10?.let { handler.removeCallbacks(it) }
        stage20?.let { handler.removeCallbacks(it) }

        val w = Runnable {
            if (gen == myGen) {
                inFlight = false
                clearTimers()
                currentCall?.cancel()
                currentCall = null
                publish("gagal: timeout", VIBE_FAIL)
            }
        }
        watchdog = w
        handler.postDelayed(w, WATCHDOG_MS)

        val s10 = Runnable {
            if (gen == myGen && inFlight) publish("proses… (10s)", VIBE_PROGRESS)
        }
        stage10 = s10
        handler.postDelayed(s10, STAGE_10_MS)

        val s20 = Runnable {
            if (gen == myGen && inFlight) publish("proses… (20s) · vol bawah batal", VIBE_PROGRESS)
        }
        stage20 = s20
        handler.postDelayed(s20, STAGE_20_MS)

        currentCall = AiClient.ask(this, text) { res ->
            handler.post {
                if (gen != myGen) return@post
                inFlight = false
                clearTimers()
                currentCall = null
                res.onSuccess { raw ->
                    val a = AnswerParser.parse(raw)
                    if (a != null) {
                        val label = if (a.text.isEmpty()) a.letter else "${a.letter}. ${a.text}"
                        cache[h] = label
                        publish(label, VIBE_ANSWER)
                    } else {
                        publish("gagal: jawaban gak kebaca", VIBE_FAIL)
                    }
                }.onFailure {
                    publish("gagal: ${it.message?.take(60)}", VIBE_FAIL)
                }
            }
        }
    }

    private fun clearTimers() {
        watchdog?.let { handler.removeCallbacks(it) }
        stage10?.let { handler.removeCallbacks(it) }
        stage20?.let { handler.removeCallbacks(it) }
        watchdog = null
        stage10 = null
        stage20 = null
    }

    private fun findRoot(pkg: String): AccessibilityNodeInfo? = try {
        val apps = windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        apps.firstOrNull { it.root?.packageName?.toString() == pkg }?.root
            ?: apps.firstNotNullOfOrNull { w -> w.root?.takeIf { it.packageName?.toString() == pkg } }
    } catch (t: Throwable) {
        null
    }

    private fun publish(msg: String, vibeCode: Int) {
        strip.show(msg)
        toast(msg)
        vibe(vibeCode)
    }

    private fun toast(msg: String) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastToast < 800) return
        lastToast = now
        Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show()
    }

    override fun onDestroy() {
        instance = null
        gen++
        inFlight = false
        clearTimers()
        currentCall?.cancel()
        currentCall = null
        handler.removeCallbacksAndMessages(null)
        strip.destroy()
        vibrator = null
        super.onDestroy()
    }
}
