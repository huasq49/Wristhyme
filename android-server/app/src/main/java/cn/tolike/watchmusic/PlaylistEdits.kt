package cn.tolike.watchmusic

enum class PlaylistOrder(val title:String) { TITLE("按歌名排序"), ARTIST("按歌手排序"), REVERSE("反转顺序") }
object PlaylistEdits {
 fun unique(tracks:List<SavedTrack>)=tracks.distinctBy{it.source to it.sourceId}
 fun add(tracks:List<SavedTrack>,track:SavedTrack):List<SavedTrack> {
  val index=tracks.indexOfFirst{it.source==track.source && it.sourceId==track.sourceId}
  return if(index<0)tracks+track else tracks.mapIndexed{i,t->if(i==index)track else t}
 }
 fun move(tracks:List<SavedTrack>,source:String,id:String,to:Int):List<SavedTrack> {
  val from=tracks.indexOfFirst{it.source==source && it.sourceId==id}
  require(from>=0 && to in tracks.indices){"歌曲或目标位置不存在"}
  return tracks.toMutableList().apply{add(to,removeAt(from))}
 }
 fun sort(tracks:List<SavedTrack>,order:PlaylistOrder)=when(order){
  PlaylistOrder.TITLE->tracks.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER){it.name})
  PlaylistOrder.ARTIST->tracks.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER){it.artist})
  PlaylistOrder.REVERSE->tracks.reversed()
 }
}
