package cn.tolike.watchmusic

import android.content.Context

/** Built-in API adapters, not a JavaScript execution engine. */
data class SourceAdapter(val id: String,val name: String,val version: String="1",val capabilities: String="搜索 / 播放请求 / 歌词请求")
class SourceRegistry(context: Context) {
 private val preferences=context.getSharedPreferences("wristhyme-adapters",Context.MODE_PRIVATE)
 fun enabled(id: String): Boolean = adapters.any { it.id==id } && preferences.getBoolean(id,true)
 /** Call on IO dispatcher; commit failure must be surfaced to the user. */
 fun setEnabled(id: String,value: Boolean) {
  require(adapters.any { it.id==id })
  check(preferences.edit().putBoolean(id,value).commit()) { "音源设置保存失败" }
 }
 companion object {
  val adapters=listOf(SourceAdapter("qq","QQ音乐"),SourceAdapter("netease","网易云"),SourceAdapter("kugou","酷狗"),SourceAdapter("kuwo","酷我"),SourceAdapter("migu","咪咕"),SourceAdapter("soda","汽水"))
 }
}