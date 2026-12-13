package cn.tolike.watchmusic
import org.junit.Assert.*
import org.junit.Test
class PlaylistQueueTest {
 private fun t(id:String)=Track(id,id,"artist","qq")
 @Test fun selectedMiddlePreservesBothDirections(){val q=PlaybackQueue.from(listOf(t("a"),t("b"),t("c")),"b")!!;assertEquals(1,q.startIndex);assertEquals(listOf("a","b","c"),q.tracks.map{it.key})}
 @Test fun emptyListDoesNotReplacePlayback(){assertNull(PlaybackQueue.from(emptyList(),"a"))}
 @Test fun missingSelectionDoesNotPlayAnotherSong(){assertNull(PlaybackQueue.from(listOf(t("a")),"b"))}
 @Test fun duplicatesKeepFirstOccurrence(){val q=PlaybackQueue.from(listOf(t("a"),t("a"),t("b")),"b")!!;assertEquals(2,q.tracks.size);assertEquals(1,q.startIndex)}
 @Test fun savedTrackKeepsIdentityAndReference(){val t=SavedTrack("qq","123","name","artist","signed").asTrack();assertEquals("qq:123",t.key);assertEquals("signed",t.ref)}
 @Test fun downloadsExcludeIncompleteAndKeepVisibleOrder(){val ts=DownloadState.values().mapIndexed{i,s->DownloadTask("$i","r","n","a",s)};assertEquals(listOf(DownloadState.COMPLETE),completedDownloads(ts).map{it.state})}
 @Test fun offlineUriIsPreserved(){val t=t("a").copy(source="offline",uri="file:///local.audio");assertEquals(t,PlaybackQueue.from(listOf(t),"a")!!.tracks.single())}
}
