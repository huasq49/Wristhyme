package cn.tolike.watchmusic

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment

/** Interim system-managed downloads. No claim of app-controlled pause/resume. */
object SystemDownloads {
 fun enqueue(context: Context,track: Track,api: MusicApi): Long {
  val manager=context.getSystemService(Context.DOWNLOAD_SERVICE) as? DownloadManager ?: error("系统下载服务不可用")
  val uri=Uri.parse(api.media(track)).buildUpon().appendQueryParameter("download","1").build()
  require(uri.scheme=="https" && uri.host=="wristhyme.tolike.cn")
  val request=DownloadManager.Request(uri).setTitle("${track.name} · ${track.artist}")
   .setDescription("Wristhyme · 原格式音频")
   .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
   .setDestinationInExternalFilesDir(context,Environment.DIRECTORY_MUSIC,"${System.currentTimeMillis()}-${java.util.UUID.randomUUID()}.audio")
  return manager.enqueue(request)
 }
}