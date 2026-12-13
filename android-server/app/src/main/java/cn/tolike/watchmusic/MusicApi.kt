package cn.tolike.watchmusic
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class Track(val key:String,val name:String,val artist:String,val source:String,val ref:String="",val original:Boolean=false,val uri:String="",val cover:String="",val searchSignals:SearchSignals?=null)
class MusicApi(context:android.content.Context?=null,clientOverride:OkHttpClient?=null) {
 private val identity=context?.let{DeviceIdentity(it)}
 private val base="https://wristhyme.tolike.cn/".toHttpUrl()
 private val client=clientOverride ?: OkHttpClient.Builder().connectTimeout(10,TimeUnit.SECONDS).readTimeout(38,TimeUnit.SECONDS).callTimeout(42,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()
 suspend fun get(path:String,parameters:Map<String,String> = emptyMap()):JSONObject {
  val url=base.newBuilder().addPathSegments(path).apply { parameters.forEach { (k,v)->addQueryParameter(k,v) } }.build()
  return execute(Request.Builder().url(url).build())
 }
 suspend fun post(path:String,data:JSONObject):JSONObject {
  require(path in setOf("api/device/register","api/device/heartbeat"))
  val request=Request.Builder().url(base.newBuilder().addPathSegments(path).build()).post(data.toString().toRequestBody("application/json".toMediaType())).build()
  return execute(request)
 }
 suspend fun forgetDevice(token:String):JSONObject {
  require(DeviceIdentity.valid(token))
  return execute(Request.Builder().url(base.resolve("api/device/forget")!!).header("X-Wristhyme-Device",token).post("{}".toRequestBody("application/json".toMediaType())).build())
 }
 private suspend fun execute(request:Request):JSONObject = withContext(Dispatchers.IO) {
  require(DeviceIdentity.official(request.url)){"仅允许本站API"}
  val builder=request.newBuilder()
  identity?.headers(request.url)?.forEach{(k,v)->if(request.header(k)==null)builder.header(k,v)}
  suspendCancellableCoroutine { c ->
   val call=client.newCall(builder.build());c.invokeOnCancellation { call.cancel() }
   call.enqueue(object:Callback {
    override fun onFailure(call:Call,e:IOException) { if(c.isActive)c.resumeWithException(e) }
    override fun onResponse(call:Call,response:Response) {
     try { response.use { r ->
      val b=okio.Buffer();val input=r.body?.source() ?: throw IOException("空响应")
      while(true) { if(input.read(b,8192)==-1L)break;if(b.size>2*1024*1024)throw IOException("响应过大") }
      val result=try { JSONObject(b.readUtf8()) } catch(e:Exception) { throw IOException("接口响应无效 (${r.code})") }
      if(!r.isSuccessful)throw IOException(result.optString("error",result.optString("detail","接口返回 ${r.code}")))
      if(c.isActive)c.resume(result)
     }} catch(e:Exception) { if(c.isActive)c.resumeWithException(e) }
    }
   })
  }
 }
 private fun signals(j:JSONObject,source:String,query:String?):SearchSignals? {
  if(source!="netease" || query==null)return null
  val s=j.optJSONObject("search_signals") ?: return null
  val versions=s.optJSONObject("version")?.optJSONArray("kinds")
  val kinds=if(versions==null) emptyList() else (0 until minOf(versions.length(),20)).mapNotNull { versions.opt(it) as? String }
  return SearchSignals.from(s.optString("policy"),query,s.optJSONObject("original_recording")?.optString("status") ?: "",s.optJSONObject("popularity")?.optString("status") ?: "",kinds,s.optJSONObject("ranking")!=null)
 }
 fun track(j:JSONObject,source:String="",searchQuery:String?=null):Track {
  val actualSource=j.optString("source",source)
  return Track(j.getString("key"),j.optString("name"),j.optString("artist"),actualSource,j.optString("ref"),j.opt("original")==true,cover=j.optString("cover"),searchSignals=signals(j,actualSource,searchQuery))
 }
 suspend fun search(source:String,query:String,backend:String=source):List<Track> {
  val response=get("api/search",mapOf("source" to source,"q" to query))
  val a=response.getJSONArray("songs")
  val rankedQuery=if(backend=="netease" && response.optString("search_adapter")==SearchSignals.POLICY && response.optString("query")==query.trim() && response.optString("source")==backend) query else null
  return withContext(Dispatchers.Default){
    val tracks=(0 until a.length()).map { ensureActive();track(a.getJSONObject(it),backend,rankedQuery) }
    ensureActive();SearchRanking.sort(tracks,query)
   }
 }
 suspend fun restore(ref:String):Track { require(ref.isNotBlank()){ "歌曲引用缺失，请重新搜索" };return track(get("api/restore",mapOf("ref" to ref))) }
 suspend fun resolve(t:Track):String {
  if(t.uri.isNotBlank())return t.uri
  // Both variants resolve backend policy at playback/download time.
  val managed=if(t.source in ManagedResolution.pluginSources) {
   val catalog=get("api/sources")
   ManagedResolution.plugin(t.source,catalog.optString("default_plugin"))
  } else ""
  if(managed.isBlank())return media(t)
  val path=get("api/plugin_resolve",mapOf("key" to t.key,"plugin" to managed,"consent" to "1","quality" to "128k")).getString("url")
  require(path.startsWith("/api/plugin_media?ticket=")){"播放地址不属于受信任网关"}
  return base.resolve(path)!!.toString()
 }
 suspend fun lyrics(t:Track):String=get("api/lyric",mapOf("key" to t.key)).optString("lyric")
 fun media(t:Track):String=base.newBuilder().addPathSegments("api/media").addQueryParameter("key",t.key).build().toString()
}
