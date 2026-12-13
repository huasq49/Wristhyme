package cn.tolike.watchmusic

import kotlin.math.abs

/** Only short, measured movement is animated. Long seeks must not traverse a whole song. */
object LyricFollowPolicy {
 const val WATCH_DURATION_MS=260
 const val PHONE_DURATION_MS=300
 const val HIGHLIGHT_MS=160
 fun shouldAnimate(previous:Int,current:Int,targetVisible:Boolean,distancePx:Float,viewportPx:Int):Boolean =
  previous>=0 && current>=0 && abs(current.toLong()-previous.toLong())<=3 && targetVisible && viewportPx>0 && distancePx.isFinite() && abs(distancePx)<=viewportPx*1.25f
 fun duration(watch:Boolean)=if(watch)WATCH_DURATION_MS else PHONE_DURATION_MS
}

object ArtworkPolicy {
 fun enabled(watch:Boolean)=!watch
 fun requestAllowed(watch:Boolean,url:String)=enabled(watch) && url.startsWith("https://")
}