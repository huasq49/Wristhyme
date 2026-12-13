package cn.tolike.watchmusic

/** A stable alias is resolved by the server for every song, never a persisted user plugin. */
object ManagedResolution {
 const val DEFAULT_ALIAS="0000000000000000"
 val pluginSources=setOf("netease","qq","kugou","kuwo","migu")
 fun plugin(source:String,configured:String):String =
  if(source in pluginSources && configured.isNotBlank())DEFAULT_ALIAS else ""
}
