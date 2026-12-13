package cn.tolike.watchmusic

import kotlinx.coroutines.runBlocking
import okhttp3.*
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],manifest=Config.NONE)
class ManagedApiTest {
 private val track=Track("song-key","song","artist","qq")
 private fun api(requests:MutableList<Request>,handler:(Request)->Pair<Int,String>):MusicApi {
  val client=OkHttpClient.Builder().addInterceptor{chain->
   val request=chain.request();requests.add(request);val (code,body)=handler(request)
   Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code).message("fixture").body(body.toResponseBody()).build()
  }.build()
  return MusicApi(clientOverride=client)
 }
 @Test fun configuredDefaultUsesAliasWithoutUserSelection()=runBlocking {
  val requests=mutableListOf<Request>();val api=api(requests){r->200 to if(r.url.encodedPath=="/api/sources")"{\"default_plugin\":\"aaaaaaaaaaaaaaaa\"}"else "{\"url\":\"/api/plugin_media?ticket=fixture\"}"}
  assertEquals("https://wristhyme.tolike.cn/api/plugin_media?ticket=fixture",api.resolve(track))
  assertEquals(listOf("/api/sources","/api/plugin_resolve"),requests.map{it.url.encodedPath})
  assertEquals(ManagedResolution.DEFAULT_ALIAS,requests.last().url.queryParameter("plugin"))
  assertEquals("1",requests.last().url.queryParameter("consent"))
 }
 @Test fun nextSongReadsNewBackendConfiguration()=runBlocking {
  val requests=mutableListOf<Request>();var configured="aaaaaaaaaaaaaaaa"
  val api=api(requests){r->200 to if(r.url.encodedPath=="/api/sources")"{\"default_plugin\":\"$configured\"}"else "{\"url\":\"/api/plugin_media?ticket=$configured\"}"}
  assertTrue(api.resolve(track).endsWith("a".repeat(16)));configured="b".repeat(16);assertTrue(api.resolve(track.copy(key="next")).endsWith(configured))
  assertEquals(2,requests.count{it.url.encodedPath=="/api/sources"})
 }
 @Test fun noDefaultUsesOriginalPlatform()=runBlocking {
  val requests=mutableListOf<Request>();val api=api(requests){200 to "{\"default_plugin\":\"\"}"}
  assertEquals("https://wristhyme.tolike.cn/api/media?key=song-key",api.resolve(track));assertEquals(1,requests.size)
 }
 @Test fun localContentDoesNotCallServer()=runBlocking {
  val requests=mutableListOf<Request>();val api=api(requests){error("No request expected")}
  assertEquals("content://chosen/audio",api.resolve(track.copy(uri="content://chosen/audio",source="local")));assertTrue(requests.isEmpty())
 }
 @Test fun unsupportedPluginSourceUsesPlatform()=runBlocking {
  val requests=mutableListOf<Request>();val api=api(requests){error("No request expected")}
  assertTrue(api.resolve(track.copy(source="bilibili")).contains("/api/media?"));assertTrue(requests.isEmpty())
 }
 @Test fun policyFailureDoesNotSilentlyUseAnotherResolver(){
  val requests=mutableListOf<Request>();val api=api(requests){503 to "{\"error\":\"policy unavailable\"}"}
  assertThrows(java.io.IOException::class.java){runBlocking{api.resolve(track)}};assertEquals(1,requests.size)
 }
 @Test fun resolverFailureDoesNotAutomaticallyChangeSource(){
  val requests=mutableListOf<Request>();val api=api(requests){r->if(r.url.encodedPath=="/api/sources")200 to "{\"default_plugin\":\"aaaaaaaaaaaaaaaa\"}"else 503 to "{\"error\":\"disabled\"}"}
  assertThrows(java.io.IOException::class.java){runBlocking{api.resolve(track)}};assertEquals(2,requests.size)
 }
 @Test fun externalMediaAddressIsRejected(){
  val requests=mutableListOf<Request>();val api=api(requests){r->200 to if(r.url.encodedPath=="/api/sources")"{\"default_plugin\":\"aaaaaaaaaaaaaaaa\"}"else "{\"url\":\"https://evil.example/audio\"}"}
  assertThrows(IllegalArgumentException::class.java){runBlocking{api.resolve(track)}}
 }
}
