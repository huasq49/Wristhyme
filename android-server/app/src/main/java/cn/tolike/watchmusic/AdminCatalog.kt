package cn.tolike.watchmusic

import org.json.JSONObject

data class AdminSource(val id:String,val name:String,val backend:String,val plugin:String)
object AdminCatalog {
 private val backends=setOf("qq","netease","kugou","kuwo","migu","soda","bilibili","qianqian","joox","jamendo","fivesing","apple")
 fun parse(json:JSONObject):List<AdminSource> {
  val rows=json.getJSONArray("sources")
  require(rows.length()<=100){"音源目录过大"}
  val result=(0 until rows.length()).map { i ->
   val row=rows.getJSONObject(i)
   val id=row.getString("id");val name=row.getString("name");val backend=row.getString("backend");val plugin=row.optString("plugin","")
   require(id.matches(Regex("[a-z0-9_]{1,48}")) && name.isNotBlank() && name.length<=80 && name.none{it.code<32}){"音源目录格式无效"}
   require(backend in backends && (plugin.isEmpty() || plugin.matches(Regex("[a-f0-9]{16}")))){"音源适配器无效"}
   AdminSource(id,name,backend,plugin)
  }
  require(result.map{it.id}.distinct().size==result.size){"音源ID重复"}
  return result
 }
 fun select(current:String,rows:List<AdminSource>):String=rows.firstOrNull{it.id==current}?.id ?: rows.firstOrNull()?.id.orEmpty()
}
