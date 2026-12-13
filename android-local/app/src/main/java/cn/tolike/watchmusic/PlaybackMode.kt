package cn.tolike.watchmusic

import androidx.media3.common.Player

enum class PlaybackMode(val title:String,val repeat:Int,val shuffle:Boolean) {
 ORDERED("顺序播放",Player.REPEAT_MODE_OFF,false),
 LOOP("列表循环",Player.REPEAT_MODE_ALL,false),
 SINGLE("单曲循环",Player.REPEAT_MODE_ONE,false),
 SHUFFLE("随机播放",Player.REPEAT_MODE_ALL,true);
 fun apply(player:Player){player.repeatMode=repeat;player.shuffleModeEnabled=shuffle}
 companion object {
  fun saved(value:String?)=entries.firstOrNull{it.name==value} ?: ORDERED
 }
}
