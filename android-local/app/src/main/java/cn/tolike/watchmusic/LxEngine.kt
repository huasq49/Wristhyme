// SPDX-License-Identifier: AGPL-3.0-or-later
package cn.tolike.watchmusic

import android.util.Base64
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

internal object LxEngine {
    init { System.loadLibrary("wristhyme_lx") }

    private external fun execute(host: Host, bootstrap: ByteArray, script: ByteArray, command: ByteArray): ByteArray?

    fun run(bootstrap: String, name: String, script: ByteArray, source: String, song: JSONObject, apiKey: String = ""): JSONObject {
        val scriptInfo = JSONObject().put("name", name).put("rawScript", script.toString(Charsets.UTF_8))
            .put("settings", JSONObject().put("apiKey", apiKey))
        val setup = "$bootstrap\nlx.currentScriptInfo = $scriptInfo;"
        val command = "__wristhymeRun(${JSONObject.quote(source)}, $song);"
        val output = execute(Host(), setup.toByteArray(), script, command.toByteArray())
            ?: throw IOException("插件运行超时或脚本不兼容")
        return JSONObject(output.toString(Charsets.UTF_8))
    }

    @androidx.annotation.Keep
    internal class Host {
        private var requestCount = 0

        @androidx.annotation.Keep
        fun dispatch(input: ByteArray, remainingMillis: Int): ByteArray {
            return try {
                val args = JSONArray(input.toString(Charsets.UTF_8))
                val result = when (args.getString(0)) {
                    "http" -> http(args.getString(1), args.optJSONObject(2) ?: JSONObject(), remainingMillis)
                    "from" -> JSONArray(bytes(args.get(1), args.optString(2)).map { it.toInt() and 255 })
                    "string" -> JSONObject.quote(format(bytes(args.get(1)), args.optString(2)))
                    "md5" -> JSONObject.quote(digest("MD5", bytes(args.get(1))))
                    "sha256" -> JSONObject.quote(digest("SHA-256", bytes(args.get(1))))
                    "aes" -> {
                        val key = SecretKeySpec(bytes(args.get(3)), "AES")
                        val mode = args.getString(2).lowercase().substringAfterLast('-')
                        require(mode == "cbc" || mode == "ecb")
                        val cipher = Cipher.getInstance("AES/${mode.uppercase()}/PKCS5Padding")
                        if (mode == "cbc") cipher.init(Cipher.ENCRYPT_MODE, key, IvParameterSpec(bytes(args.get(4))))
                        else cipher.init(Cipher.ENCRYPT_MODE, key)
                        JSONArray(cipher.doFinal(bytes(args.get(1))).map { it.toInt() and 255 })
                    }
                    "random" -> {
                        val buffer = ByteArray(args.getInt(1).coerceIn(0, 4096))
                        random.nextBytes(buffer)
                        JSONArray(buffer.map { it.toInt() and 255 })
                    }
                    else -> throw IOException("Unsupported plugin operation")
                }
                result.toString().toByteArray()
            } catch (_: Exception) {
                """{"error":"第三方请求失败或超出插件运行限制"}""".toByteArray()
            }
        }

        private fun http(url: String, options: JSONObject, remainingMillis: Int): JSONObject {
            require(++requestCount <= 12 && remainingMillis > 0)
            val method = options.optString("method", "GET").uppercase()
            require(method in setOf("GET", "HEAD", "POST"))
            val builder = Request.Builder().url(LxNetwork.url(url))
            val headers = options.optJSONObject("headers") ?: JSONObject()
            headers.keys().forEach { key ->
                if (key.lowercase() !in blockedHeaders && !key.startsWith("X-Wristhyme-", true)) {
                    builder.header(key, headers.getString(key))
                }
            }
            val form = options.optJSONObject("form")
            val value = options.opt("body")
            val body = when {
                method != "POST" -> null
                form != null -> FormBody.Builder().apply {
                    form.keys().forEach { key -> add(key, form.optString(key)) }
                }.build()
                else -> {
                    val contentType = builder.build().header("Content-Type")
                        ?: if (value is JSONObject || value is JSONArray) "application/json" else "text/plain"
                    (value?.takeUnless { it == JSONObject.NULL }?.toString() ?: "")
                        .toRequestBody(contentType.toMediaType())
                }
            }
            require(body == null || body.contentLength() <= 128 * 1024)
            val client = if (options.optBoolean("followRedirects", true)) LxNetwork.client else LxNetwork.withoutRedirects
            val call = client.newCall(builder.method(method, body).build())
            val timeout = options.optInt("timeout", 5000).coerceIn(500, 6500)
            call.timeout().timeout(minOf(timeout, remainingMillis).toLong(), TimeUnit.MILLISECONDS)
            return call.execute().use { response ->
                val buffer = Buffer()
                val input = response.body?.source()
                if (input != null) {
                    while (input.read(buffer, 8192) != -1L) {
                        require(buffer.size <= 2 * 1024 * 1024) { "Plugin response is too large" }
                    }
                }
                val raw = buffer.readUtf8()
                val parsed = runCatching { JSONTokener(raw).nextValue() }.getOrDefault(raw)
                val responseHeaders = JSONObject()
                response.headers.forEach { (name, headerValue) -> responseHeaders.put(name.lowercase(), headerValue) }
                JSONObject().put("statusCode", response.code).put("headers", responseHeaders).put("body", parsed)
            }
        }
    }

    private val random = SecureRandom()
    private val blockedHeaders = setOf("host", "content-length", "connection", "transfer-encoding", "cookie",
        "proxy-authorization", "upgrade")

    private fun bytes(value: Any, encoding: String = ""): ByteArray = when (value) {
        is JSONArray -> ByteArray(value.length()) { value.getInt(it).toByte() }
        else -> when (encoding.lowercase()) {
            "base64" -> Base64.decode(value.toString(), Base64.DEFAULT)
            "hex" -> value.toString().chunked(2).map { it.toInt(16).toByte() }.toByteArray()
            "binary", "latin1" -> value.toString().toByteArray(Charsets.ISO_8859_1)
            else -> value.toString().toByteArray()
        }
    }

    private fun format(value: ByteArray, encoding: String): String = when (encoding.lowercase()) {
        "base64" -> Base64.encodeToString(value, Base64.NO_WRAP)
        "hex" -> value.toHex()
        "binary", "latin1" -> value.toString(Charsets.ISO_8859_1)
        else -> value.toString(Charsets.UTF_8)
    }

    private fun digest(algorithm: String, input: ByteArray): String =
        MessageDigest.getInstance(algorithm).digest(input).toHex()

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it.toInt() and 255) }
}
