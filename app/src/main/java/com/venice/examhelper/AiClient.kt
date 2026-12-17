package com.venice.examhelper

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import android.webkit.WebViewClient
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

object AiClient {

    private const val PREFIX =
        "Ini soal pilihan ganda dari layar ujian. Jawab satu soal yang paling menonjol.\n" +
            "Balas HANYA satu baris dengan format: HURUF. isi opsi persis seperti di teks.\n" +
            "Tanpa penjelasan.\n\nTeks layar:\n"

    fun ask(ctx: Context, treeText: String, cb: (Result<String>) -> Unit) {
        GoogleAi.ask(ctx, PREFIX + treeText.take(3000)) { g ->
            val v = g.getOrNull()
            if (g.isSuccess && !v.isNullOrBlank()) cb(Result.success(v))
            else Pollinations.ask(PREFIX + treeText.take(10000), cb)
        }
    }
}

private object GoogleAi {

    private const val TIMEOUT = 14_000L

    fun ask(ctx: Context, query: String, cb: (Result<String>) -> Unit) {
        val h = Handler(Looper.getMainLooper())
        var done = false
        var wv: WebView? = null

        fun finish(r: Result<String>) {
            if (done) return
            done = true
            h.removeCallbacksAndMessages(null)
            runCatching { wv?.stopLoading(); wv?.destroy() }
            cb(r)
        }

        h.post {
            try {
                val w = WebView(ctx.applicationContext)
                wv = w
                w.settings.javaScriptEnabled = true
                w.settings.domStorageEnabled = true
                w.settings.userAgentString =
                    "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                        "(KHTML, like Gecko) Chrome/122.0.0.0 Mobile Safari/537.36"

                w.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String) {
                        poll(view, h, 0) { text ->
                            if (text != null) finish(Result.success(text))
                        }
                    }
                }

                val q = URLEncoder.encode(query, "UTF-8")
                w.loadUrl("https://www.google.com/search?udm=50&hl=id&q=$q")

                h.postDelayed({ finish(Result.failure(IOException("google timeout"))) }, TIMEOUT)
            } catch (t: Throwable) {
                finish(Result.failure(t))
            }
        }
    }

    private fun poll(w: WebView, h: Handler, n: Int, done: (String?) -> Unit) {
        if (n > 8) return
        w.evaluateJavascript("document.body ? document.body.innerText : ''") { raw ->
            val text = raw?.trim()?.trim('"')
                ?.replace("\\n", "\n")
                ?.replace("\\u003C", "<")
                .orEmpty()
            val hit = AnswerParser.parse(text)
            if (hit != null) done(if (hit.text.isEmpty()) hit.letter else "${hit.letter}. ${hit.text}")
            else h.postDelayed({ poll(w, h, n + 1, done) }, 1200)
        }
    }
}

private object Pollinations {

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    fun ask(query: String, cb: (Result<String>) -> Unit) {
        val body = JSONObject().apply {
            put("model", "openai")
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", query)
                })
            })
        }

        val req = Request.Builder()
            .url("https://text.pollinations.ai/openai")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

        http.newCall(req).enqueue(object : okhttp3.Callback {
            override fun onFailure(call: okhttp3.Call, e: IOException) = cb(Result.failure(e))

            override fun onResponse(call: okhttp3.Call, r: okhttp3.Response) {
                r.use {
                    val txt = it.body?.string().orEmpty()
                    if (!it.isSuccessful) {
                        cb(Result.failure(IOException("pollinations ${it.code}")))
                        return
                    }
                    val content = runCatching {
                        JSONObject(txt).getJSONArray("choices").getJSONObject(0)
                            .getJSONObject("message").getString("content")
                    }.getOrNull()
                    if (content.isNullOrBlank()) cb(Result.failure(IOException("kosong")))
                    else cb(Result.success(content))
                }
            }
        })
    }
}
