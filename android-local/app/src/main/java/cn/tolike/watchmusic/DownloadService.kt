package cn.tolike.watchmusic

import android.app.*
import android.content.Intent
import android.os.*
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*

/** Bound owner of the persistent queue; start from a visible activity before issuing commands. */
class DownloadService: Service() {
 inner class LocalBinder: Binder() { fun service()=this@DownloadService }
 private val binder=LocalBinder()
 private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
 lateinit var queue: DownloadQueue; private set
 var loadError: String?=null; private set
 private var ready=false
 override fun onCreate() {
  super.onCreate()
  if(Build.VERSION.SDK_INT>=26) (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(NotificationChannel("downloads","音乐下载",NotificationManager.IMPORTANCE_LOW))
  queue=DownloadQueue(applicationContext)
  startForeground(210,notification("正在读取下载任务"))
  scope.launch {
   try {
    queue.load(); ready=true
    queue.tasks.collect { tasks ->
     val active=tasks.firstOrNull { it.state==DownloadState.RUNNING || it.state==DownloadState.RESOLVING }
     (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(210,notification(active?.let { "${it.name} · ${it.bytes/1024} KB" } ?: "下载就绪，暂无传输"))
    }
   } catch(e: CancellationException) { throw e }
   catch(e: Exception) { loadError=e.message ?: "下载记录读取失败" }
  }
 }
 private fun notification(text: String): Notification {
  val intent=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
  return NotificationCompat.Builder(this,"downloads").setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle("Wristhyme 下载").setContentText(text).setContentIntent(intent).setOnlyAlertOnce(true).setOngoing(true).build()
 }
 suspend fun enqueue(track: Track): String { check(ready) { loadError ?: "下载服务初始化中" }; val id=queue.enqueue(track); return id }
 override fun onBind(intent: Intent)=binder
 override fun onStartCommand(intent: Intent?,flags: Int,startId: Int): Int { startForeground(210,notification("音乐下载")); return START_NOT_STICKY }
 override fun onDestroy() {
  // Closing prevents new work and lets the active transfer checkpoint before its scope ends.
  scope.launch { try { queue.close() } finally { scope.cancel() } }
  super.onDestroy()
 }
}