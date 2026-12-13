package cn.tolike.watchmusic

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Converts an explicit wm_playlists_v1 export; does not open or execute the old WebView. */
object LegacyPlaylists {
 fun convert(raw: String): String {
  require(raw.length<=4*1024*1024) { "导入文件超过4MB" }
  val array=JSONArray(raw); require(array.length()<=20) { "最多20个歌单" }
  val lists=(0 until array.length()).map { i ->
   val list=array.getJSONObject(i); val songs=list.getJSONArray("songs"); require(songs.length()<=500)
   val tracks=(0 until songs.length()).map { j ->
    val song=songs.getJSONObject(j); val ref=song.getString("ref")
    require(ref.length in 1..12000) { "旧歌曲缺少恢复凭据，不能按歌名猜测替换" }
    val payload=JSONObject(String(Base64.decode(ref.substringBefore('.'),Base64.URL_SAFE or Base64.NO_WRAP),Charsets.UTF_8))
    val source=song.getString("source"); require(source==payload.getString("source"))
    SavedTrack(source,payload.getString("id"),song.optString("name"),song.optString("artist"),ref)
   }.distinctBy { it.source+":"+it.sourceId }
   SavedPlaylist(UUID.randomUUID().toString(),list.getString("name"),tracks)
  }
  return PlaylistStore.encode(lists).toString()
 }
}