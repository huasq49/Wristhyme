package cn.tolike.watchmusic

import org.junit.Assert.*
import org.junit.Test

class PlaylistEditsTest {
 private fun t(id:String,name:String=id,artist:String=id)=SavedTrack("qq",id,name,artist,"signed-$id")
 @Test fun dedupKeepsOriginalOrder(){assertEquals(listOf(t("b"),t("a")),PlaylistEdits.unique(listOf(t("b"),t("a"),t("b"))))}
 @Test fun sameIdDifferentSourcesSurvive(){assertEquals(2,PlaylistEdits.unique(listOf(t("1"),t("1").copy(source="netease"))).size)}
 @Test fun addNewAppends(){assertEquals(listOf(t("a"),t("b")),PlaylistEdits.add(listOf(t("a")),t("b")))}
 @Test fun duplicateRefreshesReferenceWithoutMoving(){val fresh=t("a").copy(signedRef="fresh");assertEquals(listOf(fresh,t("b")),PlaylistEdits.add(listOf(t("a"),t("b")),fresh))}
 @Test fun moveForward(){assertEquals(listOf(t("b"),t("c"),t("a")),PlaylistEdits.move(listOf(t("a"),t("b"),t("c")),"qq","a",2))}
 @Test fun moveBackward(){assertEquals(listOf(t("c"),t("a"),t("b")),PlaylistEdits.move(listOf(t("a"),t("b"),t("c")),"qq","c",0))}
 @Test fun unchangedPosition(){assertEquals(listOf(t("a")),PlaylistEdits.move(listOf(t("a")),"qq","a",0))}
 @Test fun missingSongFails(){assertThrows(IllegalArgumentException::class.java){PlaylistEdits.move(listOf(t("a")),"qq","b",0)}}
 @Test fun outOfBoundsFails(){assertThrows(IllegalArgumentException::class.java){PlaylistEdits.move(listOf(t("a")),"qq","a",1)}}
 @Test fun titleSort(){assertEquals(listOf("a","b"),PlaylistEdits.sort(listOf(t("b","Beta"),t("a","alpha")),PlaylistOrder.TITLE).map{it.sourceId})}
 @Test fun artistSort(){assertEquals(listOf("a","b"),PlaylistEdits.sort(listOf(t("b",artist="Z"),t("a",artist="A")),PlaylistOrder.ARTIST).map{it.sourceId})}
 @Test fun reversePreservesAllSongs(){assertEquals(listOf(t("c"),t("b"),t("a")),PlaylistEdits.sort(listOf(t("a"),t("b"),t("c")),PlaylistOrder.REVERSE))}
 @Test fun stableTies(){assertEquals(listOf("b","a"),PlaylistEdits.sort(listOf(t("b","same"),t("a","same")),PlaylistOrder.TITLE).map{it.sourceId})}
}
