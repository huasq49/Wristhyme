package cn.tolike.watchmusic

import android.content.Context
import android.net.Uri
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import kotlinx.coroutines.runBlocking
import java.io.IOException

/** Resolve each song when ExoPlayer opens it, not hundreds of URLs before playback. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
fun queueDataSource(context:Context):DataSource.Factory {
 val upstream=DefaultDataSource.Factory(context,DataSource.Factory{GatewayDataSource(context)})
 return DataSource.Factory {
  var original:Uri?=null
  var resolved:Uri?=null
  var resolvedAt=0L
  ResolvingDataSource(upstream.createDataSource()) { spec ->
   val uri=spec.uri
   if(uri.scheme!="wristhyme") spec else {
    try {
     // Cache only this data source's short-lived seek/reopen; next song resolves independently.
     if(original!=uri || resolved==null || android.os.SystemClock.elapsedRealtime()-resolvedAt>60000L) {
      val api=MusicApi(context)
      val url=runBlocking {
       val ref=uri.getQueryParameter("ref").orEmpty()
       val track=if(ref.isNotBlank())api.restore(ref) else Track(uri.getQueryParameter("key").orEmpty(),uri.getQueryParameter("name").orEmpty(),uri.getQueryParameter("artist").orEmpty(),uri.getQueryParameter("source").orEmpty())
       api.resolve(track)
      }
      original=uri;resolved=Uri.parse(url);resolvedAt=android.os.SystemClock.elapsedRealtime()
     }
     spec.withUri(resolved!!)
    } catch(e:Exception) { throw IOException("歌曲解析失败：${e.message}",e) }
   }
  }
 }
}
