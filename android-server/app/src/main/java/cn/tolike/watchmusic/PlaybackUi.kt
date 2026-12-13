package cn.tolike.watchmusic

import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.Player
import kotlinx.coroutines.*

/** No app-wide clock. Only discrete media events invalidate navigation/list UI. */
data class PlaybackUi(val playing:Boolean=false,val id:String="",val count:Int=0,val previous:Boolean=false,val next:Boolean=false,val duration:Long=0L)
@Composable fun rememberPlaybackUi(player:Player?):State<PlaybackUi> {
 val lifecycle=LocalLifecycleOwner.current.lifecycle
 return produceState(PlaybackUi(),player,lifecycle) {
  value=PlaybackUi()
  if(player==null)return@produceState
  lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
   fun update(){value=PlaybackUi(player.isPlaying,player.currentMediaItem?.mediaId ?: "",player.mediaItemCount,player.hasPreviousMediaItem(),player.hasNextMediaItem(),player.duration.coerceAtLeast(0))}
   val listener=object:Player.Listener{override fun onEvents(p:Player,events:Player.Events){update()}}
   player.addListener(listener);update()
   try{awaitCancellation()}finally{player.removeListener(listener)}
  }
 }
}

/** Exists only inside visible progress/lyrics. Stops on pause, screen-off and disposal.
 * Player events update seeks immediately, including while paused. Player is read on main. */
@Composable fun rememberPlaybackPosition(player:Player?,intervalMs:Long):State<Long> {
 val lifecycle=LocalLifecycleOwner.current.lifecycle
 return produceState(0L,player,lifecycle,intervalMs) {
  value=0L
  if(player==null)return@produceState
  lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
   coroutineScope {
    var ticker:Job?=null
    fun update(){
     value=player.currentPosition.coerceAtLeast(0)
     if(player.isPlaying && ticker?.isActive!=true) ticker=launch {
      while(isActive){delay(intervalMs);value=player.currentPosition.coerceAtLeast(0)}
     }
     if(!player.isPlaying){ticker?.cancel();ticker=null}
    }
    val listener=object:Player.Listener{override fun onEvents(p:Player,events:Player.Events){update()}}
    player.addListener(listener);update()
    try{awaitCancellation()}finally{ticker?.cancel();player.removeListener(listener)}
   }
  }
 }
}

/** Pure policy shared by UI and tests; these are sampling limits, not FPS claims. */
object WatchPerformance {
 const val LYRIC_TICK_MS=200L
 const val PROGRESS_TICK_MS=500L
 const val COVER_CACHE_BYTES=4*1024*1024
 fun sampleSize(width:Int,height:Int,target:Int):Int {
  require(target>0)
  var sample=1
  while(maxOf(width,height)/sample>target && sample<(1 shl 29))sample*=2
  return sample
 }
 fun followTarget(active:Int)= (active-1).coerceAtLeast(0)
}
