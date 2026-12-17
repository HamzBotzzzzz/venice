package com.venice.examhelper

import android.content.Context

private const val NAME = "examhelper"
private fun sp(c: Context) = c.getSharedPreferences(NAME, Context.MODE_PRIVATE)

object Prefs {
    fun watchPackages(c: Context): List<String> =
        sp(c).getString("packages", "")!!
            .split(',').map { it.trim() }.filter { it.isNotEmpty() }

    fun setWatchPackages(c: Context, raw: String) {
        sp(c).edit().putString("packages", raw).apply()
    }

    fun clearCheckpoints(c: Context) {
        val e = sp(c).edit()
        sp(c).all.keys.filter { it.startsWith("tree_") }.forEach { e.remove(it) }
        e.apply()
    }
}
