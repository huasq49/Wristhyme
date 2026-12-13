package cn.tolike.watchmusic

/** A visible list is a playback queue, not a collection of unrelated single-song buttons. */
data class PlaybackQueue(val tracks: List<Track>, val startIndex: Int) {
 companion object {
  fun from(tracks: List<Track>, selectedKey: String): PlaybackQueue? {
   val unique=tracks.distinctBy { it.key }
   val index=unique.indexOfFirst { it.key==selectedKey }
   return if(index<0) null else PlaybackQueue(unique,index)
  }
 }
}
fun SavedTrack.asTrack()=Track(source+":"+sourceId,name,artist,source,signedRef)
fun completedDownloads(tasks:List<DownloadTask>)=tasks.filter { it.state==DownloadState.COMPLETE }
