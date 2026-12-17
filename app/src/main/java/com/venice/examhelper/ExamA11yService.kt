package com.venice.examhelper

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast

class ExamA11yService : AccessibilityService() {

    companion object {
        @Volatile var instance: ExamA11yService? = null
    }

    private val handler = Handler(Looper.getMainLooper())
    private val strip by lazy { AnswerStrip(this) }
    private var pending: Runnable? = null
    private var lastPkg = ""
    private var busy = false
    private var navBarWasPresent = false
    private var pinCooldown = 0L
    private var lastToast = 0L

    override fun onServiceConnected() {
        instance = this
        navBarWasPresent = hasNavBar()
    }

    override fun onInterrupt() {}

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
        if (watch.isNotEmpty() && watch.none { pkg == it }) return

        when (e.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                lastPkg = pkg
                schedule(1000)
            }
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> schedule(800)
        }
    }

    // ---------- deteksi pinning ----------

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
        lastPkg = currentForegroundPackage() ?: lastPkg
        publish("proses…")
        handler.postDelayed({ doRead(force = true) }, 30)
    }

    // ---------- baca tree ----------

    fun manualRead() {
        lastPkg = currentForegroundPackage() ?: lastPkg
        doRead(force = true)
    }

    private fun currentForegroundPackage(): String? = try {
        windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .mapNotNull { it.root?.packageName?.toString() }
            .firstOrNull { it != packageName }
    } catch (t: Throwable) {
        null
    }

    private fun schedule(delay: Long) {
        pending?.let { handler.removeCallbacks(it) }
        val r = Runnable { doRead(force = false) }
        pending = r
        handler.postDelayed(r, delay)
    }

    private fun doRead(force: Boolean) {
        if (busy) {
            if (force) publish("gagal: masih proses")
            return
        }
        val pkg = lastPkg.ifEmpty {
            if (force) publish("gagal: app gak kebaca")
            return
        }
        val root = findRoot(pkg)
        if (root == null) {
            if (force) publish("gagal: tree kosong")
            return
        }
        val text = TreeReader.collect(root)
        if (text.length < 25) {
            if (force) publish("gagal: teks pendek")
            return
        }

        val h = TreeStore.hash(text)
        if (TreeStore.lastHash(this, pkg) == h) {
            if (force) publish("gagal: tree sama")
            return
        }
        TreeStore.setLastHash(this, pkg, h)

        busy = true
        publish("mikir…")

        AiClient.ask(this, text) { res ->
            handler.post {
                busy = false
                res.onSuccess { raw ->
                    val a = AnswerParser.parse(raw)
                    if (a != null) {
                        publish(if (a.text.isEmpty()) a.letter else "${a.letter}. ${a.text}")
                    } else {
                        publish("gagal: jawaban gak kebaca")
                    }
                }.onFailure {
                    publish("gagal: ${it.message?.take(70)}")
                }
            }
        }
    }

    private fun findRoot(pkg: String): AccessibilityNodeInfo? = try {
        val apps = windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        apps.firstOrNull { it.root?.packageName?.toString() == pkg }?.root
            ?: apps.firstNotNullOfOrNull { w -> w.root?.takeIf { it.packageName?.toString() == pkg } }
    } catch (t: Throwable) {
        null
    }

    private fun publish(msg: String) {
        if (!strip.show(msg)) toast(msg)
    }

    private fun toast(msg: String) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastToast < 800) return
        lastToast = now
        Toast.makeText(applicationContext, msg, Toast.LENGTH_SHORT).show()
    }

    override fun onDestroy() {
        instance = null
        handler.removeCallbacksAndMessages(null)
        strip.destroy()
        super.onDestroy()
    }
}
