package cn.tolike.watchmusic

import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackService : MediaSessionService() {
 private var session: MediaSession? = null
 override fun onCreate() {
  super.onCreate()
  val player = ExoPlayer.Builder(this).setMediaSourceFactory(androidx.media3.exoplayer.source.DefaultMediaSourceFactory(queueDataSource(this))).build().apply {
   setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
   setHandleAudioBecomingNoisy(true)
   PlaybackMode.saved(getSharedPreferences("native-player-v2",android.content.Context.MODE_PRIVATE).getString("playback_mode",null)).apply(this)
  }
  session = MediaSession.Builder(this, player).apply { if(BuildConfig.WATCH_BUILD)setBitmapLoader(NoArtworkBitmapLoader()) }.build()
 }
 override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session
 override fun onDestroy() {
  session?.run { player.release(); release() }; session = null
  super.onDestroy()
 }
}
