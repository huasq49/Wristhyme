package cn.tolike.watchmusic

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Call
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.concurrent.TimeUnit

/** Blocking transfer primitive. Invoke on IO. One instance per task, never concurrently.
 * Persist checkpoints before starting/after pausing in the queue owner.
 * This class does not itself provide a foreground service or persistent scheduler.
 */
class ResumableTransfer(private val deviceHeaders:(okhttp3.HttpUrl)->Map<String,String> = {emptyMap()}) {
 data class Checkpoint(val bytes: Long,val etag: String?,val total: Long?)
 sealed class Result {
  data class Complete(val checkpoint: Checkpoint): Result()
  data class Paused(val checkpoint: Checkpoint): Result()
 }
 private val client=OkHttpClient.Builder().connectTimeout(15,TimeUnit.SECONDS).readTimeout(30,TimeUnit.SECONDS).followRedirects(false).build()
 @Volatile private var paused=false
 @Volatile private var call: Call?=null
 fun pause() { paused=true; call?.cancel() }
 fun transfer(url: String,part: File,previous: Checkpoint?,allowRestart: Boolean = false,onCheckpoint: (Checkpoint)->Unit): Result {
  check(call==null) { "下载已在运行" }
  if(paused) return Result.Paused(previous ?: Checkpoint(part.length(),null,null))
  val request=Request.Builder().url(url).header("Accept-Encoding","identity")
  if(DeviceIdentity.official(request.build().url))deviceHeaders(request.build().url).forEach{(k,v)->request.header(k,v)}
  require(request.build().url.scheme=="https" && request.build().url.host=="wristhyme.tolike.cn")
  var saved=previous ?: Checkpoint(0,null,null)
  val diskBytes=if(part.exists()) part.length() else 0L
  val canResume=!allowRestart && diskBytes>0 && saved.bytes==diskBytes && ResumePolicy.strongEtag(saved.etag)
  if(diskBytes>0 && !canResume && !allowRestart) throw IOException("源未提供可靠续传信息，需要确认重新下载")
  if(canResume) request.header("Range","bytes=$diskBytes-").header("If-Range",saved.etag!!)
  val task=client.newCall(request.build()); call=task
  try {
   if(paused) return Result.Paused(saved)
   task.execute().use { response ->
    val body=response.body ?: throw IOException("空下载响应")
    val mime=response.header("Content-Type","")!!.substringBefore(';').lowercase()
    if(!mime.startsWith("audio/")) throw IOException("接口未返回音频，已保留原临时文件")
    val length=body.contentLength().takeIf { it>=0 }
    val etag=response.header("ETag")
    val append=if(canResume) {
     when(ResumePolicy.decide(diskBytes,saved.etag,response.code,etag,response.header("Content-Range"),length,saved.total)) {
      ResumePolicy.Decision.APPEND -> true
      ResumePolicy.Decision.RESTART -> if(allowRestart) false else throw IOException("服务器忽略续传请求，需要确认重新下载")
      ResumePolicy.Decision.REJECT -> throw IOException("续传响应不一致，需用户确认重新下载")
     }
    } else {
     if(response.code!=200) throw IOException("下载响应异常：${response.code}")
     false
    }
    val total=if(append) response.header("Content-Range")!!.substringAfterLast('/').toLong() else length
    var bytes=if(append) diskBytes else 0L
    saved=Checkpoint(bytes,etag.takeIf { ResumePolicy.strongEtag(it) },total)
    part.parentFile?.mkdirs()
    RandomAccessFile(part,"rw").use { output ->
     if(!append) output.setLength(0)
     output.seek(bytes)
     output.fd.sync(); onCheckpoint(saved)
     var lastSave=bytes
     body.byteStream().use { input ->
      val buffer=ByteArray(32768)
      while(!paused) {
       val n=input.read(buffer); if(n<0) break
       if(total!=null && n>total-bytes) throw IOException("响应超过声明文件长度")
       output.write(buffer,0,n); bytes+=n
       saved=Checkpoint(bytes,saved.etag,total)
       if(bytes-lastSave>=1024*1024) { output.fd.sync(); onCheckpoint(saved); lastSave=bytes }
      }
     }
     output.fd.sync()
    }
    onCheckpoint(saved)
    if(paused) return Result.Paused(saved)
    if(total==null || saved.bytes!=total) throw IOException("文件长度未确认，不能标记下载完成")
    return Result.Complete(saved)
   }
  } catch(e: IOException) {
   // Writes are synchronous; checkpoint only the successfully written bytes.
   if(part.exists()) RandomAccessFile(part,"rw").use { it.fd.sync() }
   onCheckpoint(saved)
   if(paused) return Result.Paused(saved)
   throw e
  } finally { call=null }
 }
}