package com.venice.examhelper

import android.content.Context

object Prefs {
    private const val NAME = "examhelper"

    private fun sp(c: Context) = c.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    var Context.baseUrl: String
        get() = sp(this).getString("base_url", "https://generativelanguage.googleapis.com/v1beta/openai")!!
        set(v) { sp(this).edit().putString("base_url", v.trim().trimEnd('/')).apply() }

    var Context.apiKey: String
        get() = sp(this).getString("api_key", "")!!
        set(v) { sp(this).edit().putString("api_key", v.trim()).apply() }

    var Context.model: String
        get() = sp(this).getString("model", "gemini-2.5-flash")!!
        set(v) { sp(this).edit().putString("model", v.trim()).apply() }

    fun watchPackages(c: Context): List<String> =
        sp(c).getString("packages", "")!!
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }

    fun setWatchPackages(c: Context, raw: String) {
        sp(c).edit().putString("packages", raw).apply()
    }

    fun clearCheckpoints(c: Context) {
        val e = sp(c).edit()
        sp(c).all.keys.filter { it.startsWith("tree_") }.forEach { e.remove(it) }
        e.apply()
    }
}