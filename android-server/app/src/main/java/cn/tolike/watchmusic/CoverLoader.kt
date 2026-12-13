package cn.tolike.watchmusic

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.*
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Shared connections, bounded memory/concurrency. Cancellation cancels the HTTP call. */
object CoverLoader {
 private val client=OkHttpClient.Builder().callTimeout(6,TimeUnit.SECONDS).build()
 private val cache=object:LruCache<String,Bitmap>(WatchPerformance.COVER_CACHE_BYTES){override fun sizeOf(key:String,value:Bitmap)=value.allocationByteCount}
 private val permits=Semaphore(2)
 fun clear(){cache.evictAll()}
 suspend fun load(url:String,target:Int):Bitmap? {
  if(!url.startsWith("https://"))return null
  val key="$target:$url"
  cache.get(key)?.let{return it}
  return permits.withPermit {
   cache.get(key)?.let{return@withPermit it}
   try {
    val raw=fetch(url)
    withContext(Dispatchers.Default) {
     ensureActive()
     val options=BitmapFactory.Options().apply{inJustDecodeBounds=true}
     BitmapFactory.decodeByteArray(raw,0,raw.size,options)
     if(options.outWidth<=0 || options.outHeight<=0)return@withContext null
     options.inSampleSize=WatchPerformance.sampleSize(options.outWidth,options.outHeight,target)
     options.inJustDecodeBounds=false
     BitmapFactory.decodeByteArray(raw,0,raw.size,options)?.also{cache.put(key,it)}
    }
   }catch(e:CancellationException){throw e}catch(e:Exception){null}
  }
 }
 private suspend fun fetch(url:String):ByteArray=suspendCancellableCoroutine { continuation ->
  val call=client.newCall(Request.Builder().url(url).build())
  continuation.invokeOnCancellation{call.cancel()}
  call.enqueue(object:Callback {
   override fun onFailure(call:Call,e:java.io.IOException){if(continuation.isActive)continuation.resumeWithException(e)}
   override fun onResponse(call:Call,response:Response){
    try {
     val raw=response.use { r ->
      check(r.isSuccessful)
      val body=r.body ?: error("Empty image")
      require(body.contentLength()<=1024*1024)
      body.byteStream().use { stream ->
       val out=ByteArrayOutputStream();val buffer=ByteArray(8192)
       while(true){if(call.isCanceled())throw java.io.IOException("Cancelled");val count=stream.read(buffer);if(count<0)break;require(out.size()+count<=1024*1024);out.write(buffer,0,count)}
       out.toByteArray()
      }
     }
     if(continuation.isActive)continuation.resume(raw)
    }catch(e:Exception){if(continuation.isActive)continuation.resumeWithException(e)}
   }
  })
 }
}
