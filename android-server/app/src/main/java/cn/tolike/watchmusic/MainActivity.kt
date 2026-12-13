package cn.tolike.watchmusic

import android.content.*
import android.os.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.media3.common.*
import androidx.media3.session.*

class MainActivity:ComponentActivity() {
 private var controller by mutableStateOf<MediaController?>(null)
 private var download by mutableStateOf<DownloadService?>(null)
 private var error by mutableStateOf("")
 private var future:com.google.common.util.concurrent.ListenableFuture<MediaController>?=null
 private var bound=false
 private val connection=object:ServiceConnection {
  override fun onServiceConnected(name:ComponentName?,binder:IBinder?){download=(binder as DownloadService.LocalBinder).service()}
  override fun onServiceDisconnected(name:ComponentName?){download=null}
 }
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);setContent{PlayerApp(controller,download,error)}}
 override fun onStart(){
  super.onStart()
  val pending=MediaController.Builder(this,SessionToken(this,ComponentName(this,PlaybackService::class.java))).buildAsync();future=pending
  pending.addListener({if(future===pending)try{controller=pending.get().also{it.addListener(object:Player.Listener{
   override fun onPlayerError(e:PlaybackException){error="播放失败：${e.errorCodeName}"}
   override fun onMediaItemTransition(item:MediaItem?,reason:Int){error=""}
  })}}catch(e:Exception){error="播放器连接失败"}},androidx.core.content.ContextCompat.getMainExecutor(this))
  bound=bindService(Intent(this,DownloadService::class.java),connection,Context.BIND_AUTO_CREATE)
 }
 override fun onStop(){if(bound){unbindService(connection);bound=false;download=null};future?.let{MediaController.releaseFuture(it)};future=null;controller=null;super.onStop()}
}