package com.venice.examhelper

import android.content.Context
import java.security.MessageDigest

object TreeStore {
    private const val NAME = "examhelper"

    private fun sp(c: Context) = c.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun hash(text: String): String {
        val norm = text.replace(Regex("\\s+"), " ").trim()
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(norm.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    fun lastHash(c: Context, pkg: String): String? = sp(c).getString("tree_$pkg", null)

    fun setLastHash(c: Context, pkg: String, h: String) {
        sp(c).edit().putString("tree_$pkg", h).apply()
    }
}