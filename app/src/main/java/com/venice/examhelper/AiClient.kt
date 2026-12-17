package com.venice.examhelper

import android.content.Context
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

object AiClient {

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
            put("model", "openai")
            put("messages", JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", PREFIX + treeText.take(2000))
                })
            })
        }

        val req = Request.Builder()
            .url("https://text.pollinations.ai/openai")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        val call = http.newCall(req)
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = cb(Result.failure(e))

            override fun onResponse(call: Call, r: Response) {
                r.use {
                    val body = it.body?.string().orEmpty().trim()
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
}
