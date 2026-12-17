package com.venice.examhelper

import android.view.accessibility.AccessibilityNodeInfo

object TreeReader {
    private const val MAX_DEPTH = 40

    fun collect(root: AccessibilityNodeInfo?): String {
        if (root == null) return ""
        val sb = StringBuilder()
        walk(root, sb, 0)
        return sb.toString().trim()
    }

    private fun walk(n: AccessibilityNodeInfo, sb: StringBuilder, depth: Int) {
        if (depth > MAX_DEPTH) return
        val t = n.text?.toString()?.trim()
        val d = n.contentDescription?.toString()?.trim()
        if (!t.isNullOrEmpty()) sb.append(t).append('\n')
        if (!d.isNullOrEmpty() && d != t) sb.append(d).append('\n')
        for (i in 0 until n.childCount) {
            val c = n.getChild(i) ?: continue
            walk(c, sb, depth + 1)
        }
    }
}