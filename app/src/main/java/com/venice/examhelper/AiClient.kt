package com.venice.examhelper

import android.content.Context
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit

object AiClient {

    private val KEY: String get() = BuildConfig.GEMINI_API_KEY
    private const val MODEL = "gemini-4-hydrogen"
    private const val URL = "https://generativelanguage.googleapis.com/v1beta/interactions"

    private const val PREFIX =
        "Jawab soal pilihan ganda ini. Balas HANYA satu baris: HURUF. isi opsi. Soal:\n"

    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun ask(ctx: Context, treeText: String, cb: (Result<String>) -> Unit): Call {
        val payload = JSONObject().apply {
            put("model", MODEL)
            put("input", PREFIX + treeText.take(2000))
        }

        val req = Request.Builder()
            .url(URL)
            .addHeader("x-goog-api-key", KEY)
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        val call = http.newCall(req)
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                val msg = if (e is InterruptedIOException) "timeout" else "timeout"
                cb(Result.failure(IOException(msg)))
            }

            override fun onResponse(call: Call, r: Response) {
                r.use {
                    val body = it.body?.string().orEmpty()
                    if (!it.isSuccessful) {
                        cb(Result.failure(IOException("http ${it.code}")))
                        return
                    }
                    when (val out = extract(body)) {
                        is Out.Ok -> cb(Result.success(out.text))
                        Out.Empty -> cb(Result.failure(IOException("kosong")))
                        Out.Bad -> cb(Result.failure(IOException("parse")))
                    }
                }
            }
        })
        return call
    }

    private sealed class Out {
        class Ok(val text: String) : Out()
        object Empty : Out()
        object Bad : Out()
    }

    private fun extract(body: String): Out {
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return Out.Bad

        val direct = root.optString("output_text")
        if (direct.isNotBlank()) return Out.Ok(direct.trim())

        val steps = root.optJSONArray("steps")
        val sb = StringBuilder()
        if (steps != null) {
            for (i in 0 until steps.length()) {
                val st = steps.optJSONObject(i) ?: continue
                if (st.optString("type") != "model_output") continue
                val content = st.optJSONArray("content") ?: continue
                for (j in 0 until content.length()) {
                    val t = content.optJSONObject(j)?.optString("text").orEmpty()
                    if (t.isNotBlank()) sb.append(t).append('\n')
                }
            }
        }

        val joined = sb.toString().trim()
        return if (joined.isEmpty()) Out.Empty else Out.Ok(joined)
    }
}
