// SPDX-License-Identifier: AGPL-3.0-or-later
package cn.tolike.watchmusic

import android.util.Base64
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LocalPluginsTest {
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext
    private fun asset(name: String) = app.assets.open("lx/$name").use { it.readBytes() }

    @Test fun eachBuiltInRegistersWithTheDeviceEngine() {
        for (name in listOf("netease-public.js", "jamendo-public.js")) {
            val result = LxEngine.run(asset("runtime.js").decodeToString(), name, asset(name), "", JSONObject())
            assertTrue(name, result.getJSONArray("supported").length() > 0)
        }
        assertEquals(10, LocalPlugins(app).supplied().size)
    }

    @Test fun resolvesUsingTrackMetadataAndPluginWithoutCallingTheGateway() = runBlocking {
        val file = File(app.filesDir, "wristhyme-local-plugin.js")
        check(!file.exists())
        file.writeText("""
            lx.on(lx.EVENT_NAMES.request, ({source, info}) => Promise.resolve(
                source === 'tx' && info.musicInfo.name === '样例' && info.musicInfo.songmid === 'id-001'
                  ? 'https://example.org/audio.mp3' : null
            ));
            lx.send(lx.EVENT_NAMES.inited, {
                sources: { tx: { actions: ['musicUrl'], qualitys: ['128k'] } }
            });
        """.trimIndent())
        try {
            val data = """{"source":"qq","id":"id-001","name":"样例","artist":"测试"}""".toByteArray()
            val ref = Base64.encodeToString(data, Base64.URL_SAFE or Base64.NO_WRAP) + ".test"
            val failOnGateway = OkHttpClient.Builder().addInterceptor { error("Gateway used in local resolution") }.build()
            val api = MusicApi(app, failOnGateway)
            assertEquals("https://example.org/audio.mp3", api.resolve(Track("key", "样例", "测试", "qq", ref)))
            val local = "content://chosen/audio"
            assertEquals(local, api.resolve(Track("local", "", "", "local", uri = local)))
        } finally {
            file.delete()
        }
    }

    @Test fun pluginUrlsExcludeLocalAddressesAndGatewayApi() {
        for (url in listOf("ftp://example.org/a", "https://127.0.0.1/a",
            "https://[::1]/a", "https://192.168.1.1/a", "https://example.org:444/a",
            "https://wristhyme.tolike.cn/api/media?key=1")) {
            assertThrows(url, IllegalArgumentException::class.java) { LxNetwork.url(url) }
        }
        assertEquals("example.org", LxNetwork.url("https://example.org/a").host)
    }
}
