package cn.tolike.watchmusic

import android.content.Context
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit

/** Direct plugin streams use the restricted HTTP client. Gateway credentials stay on the gateway. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class GatewayDataSource(context:Context):BaseDataSource(true) {
 private val identity=DeviceIdentity(context)
 private var response:Response?=null
 private var input:InputStream?=null
 private var uri:Uri?=null
 private var remaining=C.LENGTH_UNSET.toLong()
 private var opened=false
 override fun open(spec:DataSpec):Long {
  transferInitializing(spec)
  val url=spec.uri.toString().toHttpUrlOrNull() ?: throw IOException("播放地址无效")
  val gateway=DeviceIdentity.official(url)
  if(!gateway)LxNetwork.url(url.toString())
  if(spec.httpMethod!=DataSpec.HTTP_METHOD_GET)throw IOException("仅支持音频GET")
  val request=Request.Builder().url(url).header("Accept-Encoding","identity")
  spec.httpRequestHeaders.forEach{(k,v)->if(!k.startsWith("X-Wristhyme-",true))request.header(k,v)}
  if(gateway)identity.headers(url).forEach{(k,v)->request.header(k,v)}
  if(spec.position>0 || spec.length!=C.LENGTH_UNSET.toLong()) {
   val end=if(spec.length==C.LENGTH_UNSET.toLong())"" else (spec.position+spec.length-1).toString()
   request.header("Range","bytes=${spec.position}-$end")
  }
  try {
   val r=(if(gateway)client else LxNetwork.client).newCall(request.build()).execute();response=r
   if(!r.isSuccessful)throw IOException(if(r.code==403)"设备、IP或音源已被限制访问" else "音频接口返回 ${r.code}")
   val body=r.body ?: throw IOException("音频响应为空")
   if(r.code==206) {
    val start=Regex("bytes (\\d+)-\\d+/(?:\\d+|\\*)").matchEntire(r.header("Content-Range").orEmpty())?.groupValues?.get(1)?.toLongOrNull()
    if(start!=spec.position)throw IOException("音频续传位置不一致")
   }
   input=body.byteStream();uri=spec.uri
   val skip=if(r.code==200)spec.position else 0L
   var left=skip
   val buffer=ByteArray(8192)
   while(left>0){val n=input!!.read(buffer,0,minOf(left,buffer.size.toLong()).toInt());if(n<0)throw IOException("音频定位超出长度");left-=n}
   remaining=if(spec.length!=C.LENGTH_UNSET.toLong())spec.length else body.contentLength().let{if(it<0)C.LENGTH_UNSET.toLong() else (it-skip).coerceAtLeast(0)}
   opened=true;transferStarted(spec);return remaining
  } catch(e:Exception){close();throw if(e is IOException)e else IOException("打开音频失败",e)}
 }
 override fun read(buffer:ByteArray,offset:Int,length:Int):Int {
  if(length==0)return 0
  if(remaining==0L)return C.RESULT_END_OF_INPUT
  val wanted=if(remaining==C.LENGTH_UNSET.toLong())length else minOf(length.toLong(),remaining).toInt()
  val n=input?.read(buffer,offset,wanted) ?: throw IOException("音频未打开")
  if(n<0){if(remaining>0)throw IOException("音频流提前结束");return C.RESULT_END_OF_INPUT}
  if(remaining!=C.LENGTH_UNSET.toLong())remaining-=n
  bytesTransferred(n);return n
 }
 override fun getUri():Uri?=uri
 override fun getResponseHeaders():Map<String,List<String>> = response?.headers?.toMultimap() ?: emptyMap()
 override fun close(){try{response?.close()}finally{response=null;input=null;uri=null;if(opened){opened=false;transferEnded()}}}
 companion object { private val client=OkHttpClient.Builder().connectTimeout(10,TimeUnit.SECONDS).readTimeout(38,TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build() }
}
