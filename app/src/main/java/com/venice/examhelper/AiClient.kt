package com.venice.examhelper

import android.content.Context
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.TimeUnit

object AiClient {

    private const val GEMINI_URL = "https://generativelanguage.googleapis.com/v1beta/interactions"
    private const val GEMINI_MODEL = "gemini-4-hydrogen"
    private const val GROQ_URL = "https://api.groq.com/openai/v1/chat/completions"
    private const val GROQ_MODEL = "openai/gpt-oss-20b"

    private const val PREFIX =
        "Jawab soal pilihan ganda ini. Balas HANYA satu baris: HURUF. isi opsi. Soal:\n"

    private val JSON: MediaType = "application/json".toMediaType()

    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(18, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun ask(ctx: Context, treeText: String, cb: (Result<String>) -> Unit): Call {
        return askGemini(treeText) { g ->
            if (g.isSuccess) {
                cb(g)
            } else {
                askGroq(treeText) { q ->
                    if (q.isSuccess) {
                        cb(q)
                    } else {
                        val e1 = short(g.exceptionOrNull())
                        val e2 = short(q.exceptionOrNull())
                        cb(Result.failure(IOException("gemini=$e1 groq=$e2")))
                    }
                }
            }
        }
    }

    private fun short(t: Throwable?): String = (t?.message ?: "?").take(22)

    private fun fail(e: IOException): Result<String> =
        Result.failure(IOException(if (e is InterruptedIOException) "timeout" else (e.message ?: "io").take(20)))

    // ---------- primary ----------

    private fun askGemini(treeText: String, cb: (Result<String>) -> Unit): Call {
        val key = BuildConfig.GEMINI_API_KEY
        if (key.isEmpty()) {
            cb(Result.failure(IOException("nokey")))
        }

        val payload = JSONObject().apply {
            put("model", GEMINI_MODEL)
            put("input", PREFIX + treeText.take(2000))
        }

        val req = Request.Builder()
            .url(GEMINI_URL)
            .addHeader("x-goog-api-key", key)
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(JSON))
            .build()

        val call = http.newCall(req)
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = cb(fail(e))

            override fun onResponse(call: Call, r: Response) {
                r.use {
                    val body = it.body?.string().orEmpty()
                    if (!it.isSuccessful) {
                        cb(Result.failure(IOException("http ${it.code}")))
                        return
                    }
                    when (val out = extractGemini(body)) {
                        is Out.Ok -> cb(Result.success(out.text))
                        Out.Empty -> cb(Result.failure(IOException("kosong")))
                        Out.Bad -> cb(Result.failure(IOException("parse")))
                    }
                }
            }
        })
        return call
    }

    // ---------- fallback ----------

    private fun askGroq(treeText: String, cb: (Result<String>) -> Unit): Call {
        val key = BuildConfig.GROQ_API_KEY
        if (key.isEmpty()) {
            cb(Result.failure(IOException("nokey")))
        }

        val payload = JSONObject().apply {
            put("model", GROQ_MODEL)
            put("temperature", 0.3)
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", PREFIX + treeText.take(2000))
                })
            })
        }

        val req = Request.Builder()
            .url(GROQ_URL)
            .addHeader("Authorization", "Bearer $key")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(JSON))
            .build()

        val call = http.newCall(req)
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = cb(fail(e))

            override fun onResponse(call: Call, r: Response) {
                r.use {
                    val body = it.body?.string().orEmpty()
                    if (!it.isSuccessful) {
                        cb(Result.failure(IOException("http ${it.code}")))
                        return
                    }
                    val content = runCatching {
                        JSONObject(body).getJSONArray("choices").getJSONObject(0)
                            .getJSONObject("message").getString("content")
                    }.getOrNull()
                    if (content.isNullOrBlank()) cb(Result.failure(IOException("kosong")))
                    else cb(Result.success(content))
                }
            }
        })
        return call
    }

    // ---------- parsing ----------

    private sealed class Out {
        class Ok(val text: String) : Out()
        object Empty : Out()
        object Bad : Out()
    }

    private fun extractGemini(body: String): Out {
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
