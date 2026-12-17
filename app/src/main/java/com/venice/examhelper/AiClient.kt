package com.venice.examhelper

import android.content.Context
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

object AiClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private const val SYSTEM = """Kamu mesin penjawab soal pilihan ganda.
Kamu dikasih dump teks dari layar sebuah apk ujian.
Tentukan satu jawaban paling benar.
Balas HANYA satu baris dengan format persis:
<HURUF>. <isi opsi persis seperti tertulis di teks>
Tanpa penjelasan, tanpa markdown."""

    fun ask(ctx: Context, treeText: String, cb: (Result<String>) -> Unit) {
        val base = ctx.baseUrl
        val key = ctx.apiKey
        val model = ctx.model

        if (key.isEmpty()) {
            cb(Result.failure(IOException("API key kosong")))
            return
        }

        val payload = JSONObject().apply {
            put("model", model)
            put("temperature", 0)
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "system"); put("content", SYSTEM)
                })
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", "Teks layar:\n\n" + treeText.take(12000))
                })
            })
        }

        val req = Request.Builder()
            .url("$base/chat/completions")
            .addHeader("Authorization", "Bearer $key")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        http.newCall(req).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = cb(Result.failure(e))

            override fun onResponse(call: Call, response: okhttp3.Response) {
                response.use { r ->
                    val body = r.body?.string().orEmpty()
                    if (!r.isSuccessful) {
                        cb(Result.failure(IOException("HTTP ${r.code}: ${body.take(180)}")))
                        return
                    }
                    val content = runCatching {
                        JSONObject(body)
                            .getJSONArray("choices")
                            .getJSONObject(0)
                            .getJSONObject("message")
                            .getString("content")
                    }.getOrNull()
                    if (content.isNullOrBlank()) cb(Result.failure(IOException("respons kosong")))
                    else cb(Result.success(content))
                }
            }
        })
    }
}