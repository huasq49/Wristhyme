package cn.tolike.watchmusic
/** Official hot charts only; recommendation/playlist IDs cannot be substituted. */
internal object HotChartContract {
 const val PATH="api/charts/hot"
 val entries=listOf("netease" to "网易云热歌榜","qq" to "QQ音乐热歌榜")
 fun title(source:String):String?=entries.firstOrNull{it.first==source}?.second
}
