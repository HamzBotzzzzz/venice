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

        // --- lapis 1 & 2: sinyal dari systemui (dialog pinning / teks "disematkan")
        if (pkg == "com.android.systemui" && isPinningSignal(e) && targetForeground()) {
            onPinningDetected()
            return
        }

        // --- lapis 3: navbar hilang = pinning beneran aktif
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
                if (!PointerService.running) runCatching { PointerService.start(this) }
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
        PointerService.armed = true
        toast("proses…")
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
        if (!force && !PointerService.armed) return
        if (busy) {
            if (force) toast("gagal: masih proses")
            return
        }
        val pkg = lastPkg.ifEmpty {
            if (force) toast("gagal: app gak kebaca")
            return
        }
        val root = findRoot(pkg)
        if (root == null) {
            if (force) toast("gagal: tree kosong")
            return
        }
        val text = TreeReader.collect(root)
        if (text.length < 25) {
            if (force) toast("gagal: teks pendek")
            return
        }

        val h = TreeStore.hash(text)
        if (TreeStore.lastHash(this, pkg) == h) {
            if (force) toast("gagal: tree sama")
            PointerService.setStatus("tree sama · skip")
            return
        }
        TreeStore.setLastHash(this, pkg, h)

        busy = true
        PointerService.setStatus("mikir…")

        AiClient.ask(this, text) { res ->
            handler.post {
                busy = false
                res.onSuccess { raw ->
                    val a = AnswerParser.parse(raw)
                    if (a != null) {
                        val label = if (a.text.isEmpty()) a.letter else "${a.letter}. ${a.text}"
                        PointerService.setStatus(label)
                        toast("Jawaban: $label")
                    } else {
                        toast("gagal: jawaban gak kebaca")
                        PointerService.setStatus("gagal parse")
                    }
                }.onFailure {
                    toast("gagal: ${it.message?.take(70)}")
                    PointerService.setStatus("gagal ai")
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

    private fun toast(msg: String) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastToast < 800) return
        lastToast = now
        Toast.makeText(applicationContext, msg, Toast.LENGTH_LONG).show()
    }

    override fun onDestroy() {
        instance = null
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}