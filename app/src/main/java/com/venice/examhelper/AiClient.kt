package com.venice.examhelper

import android.content.Context
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.io.InterruptedIOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

object AiClient {

    private const val FAA_URL = "https://api-faa.my.id/faa/bard-google"

    private const val PREFIX =
        "Jawab soal pilihan ganda ini. Balas HANYA satu baris: HURUF. isi opsi. Soal:\n"

    private val http = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(22, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    fun ask(ctx: Context, treeText: String, cb: (Result<String>) -> Unit): Call {
        val prompt = PREFIX + treeText.take(1500)
        val url = try {
            FAA_URL + "?query=" + URLEncoder.encode(prompt, "UTF-8")
        } catch (t: Throwable) {
            cb(Result.failure(IOException("encode")))
            // dummy call yang sudah cancelled — jangan dipakai
            return http.newCall(Request.Builder().url(FAA_URL).build()).apply { cancel() }
        }

        val req = Request.Builder()
            .url(url)
            .get()
            .build()

        val call = http.newCall(req)
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = cb(fail(e))

            override fun onResponse(call: Call, r: Response) {
                r.use {
                    if (!it.isSuccessful) {
                        cb(Result.failure(IOException("http ${it.code}")))
                        return
                    }
                    val body = it.body?.string().orEmpty()
                    cb(parse(body))
                }
            }
        })
        return call
    }

    private fun parse(body: String): Result<String> {
        val root = runCatching { JSONObject(body) }.getOrNull()
            ?: return Result.failure(IOException("parse"))
        if (!root.optBoolean("status", false)) {
            return Result.failure(IOException("status false"))
        }
        val result = root.optString("result", "").trim()
        if (result.isEmpty()) {
            return Result.failure(IOException("kosong"))
        }
        return Result.success(result)
    }

    private fun fail(e: IOException): Result<String> =
        Result.failure(IOException(if (e is InterruptedIOException) "timeout" else (e.message ?: "io").take(60)))
}
