package com.venice.examhelper

import android.view.accessibility.AccessibilityNodeInfo

object TreeReader {
    private const val MAX_DEPTH = 40
    private const val MAX_NODES = 1200
    private const val MAX_CHARS = 12000

    fun collect(root: AccessibilityNodeInfo?): String {
        if (root == null) return ""
        val sb = StringBuilder()
        try {
            walk(root, sb, 0, intArrayOf(0))
        } catch (t: Throwable) {
            // tree aneh / node invalid — pakai apa yang sudah terkumpul
        }
        return sb.toString().trim()
    }

    private fun walk(n: AccessibilityNodeInfo, sb: StringBuilder, depth: Int, counter: IntArray) {
        if (depth > MAX_DEPTH) return
        if (counter[0]++ > MAX_NODES) return
        if (sb.length > MAX_CHARS) return

        val t = try { n.text?.toString()?.trim() } catch (t: Throwable) { null }
        val d = try { n.contentDescription?.toString()?.trim() } catch (t: Throwable) { null }
        if (!t.isNullOrEmpty()) append(sb, t)
        if (!d.isNullOrEmpty() && d != t) append(sb, d)

        val childCount = try { n.childCount } catch (t: Throwable) { 0 }
        for (i in 0 until childCount) {
            if (counter[0] > MAX_NODES || sb.length > MAX_CHARS) return
            val c = try { n.getChild(i) } catch (t: Throwable) { null } ?: continue
            walk(c, sb, depth + 1, counter)
        }
    }

    private fun append(sb: StringBuilder, s: String) {
        // buang duplikat baris berurutan (umum di tree chat/webview)
        val len = sb.length
        if (len >= s.length + 1 && sb[len - s.length - 1] == '\n' &&
            sb.endsWith(s)
        ) return
        sb.append(s).append('\n')
    }
}
