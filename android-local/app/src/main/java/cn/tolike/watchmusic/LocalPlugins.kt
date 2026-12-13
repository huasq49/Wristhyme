// SPDX-License-Identifier: AGPL-3.0-or-later
package cn.tolike.watchmusic

import android.content.Context
import android.net.Uri
import android.util.AtomicFile
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream

internal class LocalPlugins(context: Context) {
    private val app = context.applicationContext
    private val custom = AtomicFile(File(app.filesDir, "wristhyme-local-plugin.js"))
    private val preferences = app.getSharedPreferences("lx-preferences", Context.MODE_PRIVATE)
    private val runtime by lazy {
        app.assets.open("lx/runtime.js").use { it.bufferedReader(Charsets.UTF_8).readText() }
    }

    fun hasImport(): Boolean = custom.baseFile.isFile
    fun supplied(): List<String> = app.assets.list("lx/supplied").orEmpty()
        .filter { it.endsWith(".js") }.sorted()
    fun selected(): String = preferences.getString("plugin", "").orEmpty()
    fun needsKey(name: String): Boolean = name.startsWith("墨澜") || name.startsWith("K×H")
    fun select(name: String) {
        require(name.isEmpty() || name in supplied())
        preferences.edit().putString("plugin", name).apply()
    }
    fun saveKey(name: String, key: String) {
        require(needsKey(name) && name in supplied() && key.length <= 512)
        preferences.edit().putString("key:$name", key).apply()
    }

    suspend fun importScript(uri: Uri) = withContext(Dispatchers.IO) {
        limit.withPermit {
            val script = app.contentResolver.openInputStream(uri)?.use { it.readScript() }
                ?: throw IOException("无法读取插件文件")
            val result = LxEngine.run(runtime, "已导入插件", script, "", JSONObject())
            require((result.optJSONArray("supported")?.length() ?: 0) > 0) { "插件未声明可用音源" }
            val output = custom.startWrite()
            try {
                output.write(script)
                custom.finishWrite(output)
            } catch (error: Exception) {
                custom.failWrite(output)
                throw error
            }
        }
    }

    suspend fun restoreBuiltIns() = withContext(Dispatchers.IO) {
        limit.withPermit { custom.delete() }
    }

    suspend fun resolve(track: Track): String = withContext(Dispatchers.IO) {
        limit.withPermit {
            val song = musicInfo(track)
            val source = sourceNames[track.source] ?: track.source
            val imported = if (hasImport()) {
                runCatching { listOf("已导入插件" to custom.openRead().use { it.readScript() }) }.getOrDefault(emptyList())
            } else emptyList()
            val choices = when (source) {
                "wy" -> listOf("netease-public.js")
                "jamendo" -> listOf("jamendo-public.js")
                else -> emptyList()
            }
            val selected = selected().takeIf { it in supplied() }
            val bundled = selected?.let { name ->
                listOf(name to app.assets.open("lx/supplied/$name").use { it.readScript() })
            }.orEmpty()
            for ((name, script) in bundled + imported + choices.map { it to app.assets.open("lx/$it").use { file -> file.readScript() } }) {
                val address = runCatching {
                    val key = if (needsKey(name)) preferences.getString("key:$name", "").orEmpty() else ""
                    val result = LxEngine.run(runtime, name, script, source, song, key)
                    LxNetwork.url(result.optString("url")).toString()
                }.getOrNull()
                if (address != null) return@withPermit address
            }
            throw IOException("本地插件没有可播放地址。可以尝试其他曲目或在「我的 → 本地解析插件」导入音源。")
        }
    }

    private fun musicInfo(track: Track): JSONObject {
        val payload = track.ref.substringBefore('.')
        require(payload.isNotBlank() && payload.length <= 12000) { "曲目信息缺失，请重新搜索" }
        val raw = Base64.decode(payload, Base64.URL_SAFE or Base64.NO_WRAP)
        val song = JSONObject(raw.toString(Charsets.UTF_8))
        val id = song.optString("id")
        require(id.isNotBlank() && song.optString("source") == track.source) { "曲目信息不完整，请重新搜索" }
        val info = JSONObject().put("name", song.optString("name", track.name))
            .put("singer", song.optString("artist", track.artist)).put("songmid", id).put("id", id)
            .put("albumName", song.optString("album")).put("interval", song.optString("duration"))
        if (track.source == "kugou") info.put("hash", id)
        if (track.source == "migu") info.put("copyrightId", id)
        val extra = song.optJSONObject("extra")
            ?: runCatching { JSONObject(song.optString("extra")) }.getOrDefault(JSONObject())
        for (key in extraFields) {
            if (extra.has(key)) info.put(key, extra.get(key))
        }
        return info
    }

    private fun InputStream.readScript(): ByteArray {
        val buffer = okio.Buffer()
        val bytes = ByteArray(8192)
        while (true) {
            val count = read(bytes)
            if (count == -1) break
            buffer.write(bytes, 0, count)
            require(buffer.size <= 512 * 1024) { "插件不能超过 512 KB" }
        }
        require(buffer.size > 0) { "插件文件为空" }
        val input = buffer.readByteArray().toString(Charsets.UTF_8).removePrefix("\uFEFF")
        return input.toByteArray()
    }

    companion object {
        const val BUILT_INS = "自动模式使用网易云和 Jamendo 公开音频。也可以直接切换到其他内置音源。"
        private val limit = Semaphore(1)
        private val sourceNames = mapOf("netease" to "wy", "qq" to "tx", "kugou" to "kg",
            "kuwo" to "kw", "migu" to "mg")
        private val extraFields = listOf("albumId", "albumMid", "strMediaMid", "albumAudioId",
            "_types", "types", "hash", "songmid", "copyrightId")
    }
}
