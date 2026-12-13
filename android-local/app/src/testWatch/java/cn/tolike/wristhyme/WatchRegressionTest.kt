package cn.tolike.wristhyme

import cn.tolike.watchmusic.LyricDocument
import cn.tolike.watchmusic.LyricFollowPolicy
import org.junit.Assert.*
import org.junit.Test

/** Watch flavor only. JVM policy checks, not a substitute for Android UI regression. */
class WatchRegressionTest {
 private data class Playlist(val name:String,val tracks:List<String>)
 @Test fun firstEmptyPageStillRenders(){assertTrue(WatchRenderGate().changed(emptyList<String>()))}
 @Test fun equalSnapshotsDoNotResubmit(){val g=WatchRenderGate();assertTrue(g.changed(listOf("song")));assertFalse(g.changed(listOf("song")))}
 @Test fun favoriteCountChangeRendersHome(){val g=WatchRenderGate();val before=listOf(Playlist("我喜欢",listOf("a")));assertTrue(g.changed(before,emptyList<String>()));assertTrue(g.changed(listOf(before[0].copy(tracks=listOf("a","b"))),emptyList<String>()))}
 @Test fun sameSizeRenameStillRenders(){val g=WatchRenderGate();g.changed(listOf(Playlist("old",listOf("a"))));assertTrue(g.changed(listOf(Playlist("new",listOf("a")))))}
 @Test fun replacedSongWithSameCountStillRenders(){val g=WatchRenderGate();g.changed(listOf(Playlist("saved",listOf("a"))));assertTrue(g.changed(listOf(Playlist("saved",listOf("b")))))}
 @Test fun playbackEventsWithUnchangedPageInputsDoNotDiff(){val g=WatchRenderGate();g.changed(listOf("saved"),listOf("recent"));repeat(1000){assertFalse(g.changed(listOf("saved"),listOf("recent")))}}
 @Test fun downloadTicksDoNotInvalidateOtherGates(){val home=WatchRenderGate();val download=WatchRenderGate();home.changed(listOf("saved"));repeat(1000){assertTrue(download.changed("downloads",it));assertFalse(home.changed(listOf("saved")))}}
 @Test fun pagesHaveIndependentInputs(){val home=WatchRenderGate();val search=WatchRenderGate();home.changed("home");search.changed("query");assertTrue(search.changed("new"));assertFalse(home.changed("home"))}
 @Test fun returningToClearedRouteForcesSubmission(){val g=WatchRenderGate();g.changed("queue",listOf("song"));assertFalse(g.changed("queue",listOf("song")));g.reset();assertTrue(g.changed("queue",listOf("song")))}
 @Test fun routeAndSelectionChangesInvalidate(){val g=WatchRenderGate();g.changed("library","first");assertTrue(g.changed("library","second"));assertTrue(g.changed("queue","second"))}
 @Test fun missingDownloadServiceIsAnInput(){val g=WatchRenderGate();g.changed("downloads",emptyList<String>(),false,null);assertTrue(g.changed("downloads",emptyList<String>(),true,null));assertTrue(g.changed("downloads",emptyList<String>(),true,"读取失败"))}
 @Test fun noTimedLyricsHasNoScrollTarget(){assertNull(WatchLyricNavigation.followTarget(-1,0))}
 @Test fun beforeFirstLineReturnsToStart(){assertEquals(0,WatchLyricNavigation.followTarget(-1,60))}
 @Test fun firstTwoLinesKeepFirstRowVisible(){assertEquals(0,WatchLyricNavigation.followTarget(0,60));assertEquals(0,WatchLyricNavigation.followTarget(1,60))}
 @Test fun laterLineKeepsOneContextRow(){assertEquals(28,WatchLyricNavigation.followTarget(29,60))}
 @Test fun extremeTargetsRemainInBounds(){assertEquals(0,WatchLyricNavigation.followTarget(Int.MIN_VALUE,60));assertEquals(59,WatchLyricNavigation.followTarget(Int.MAX_VALUE,60))}
 @Test fun actualDocumentSeekBackBeforeIntro(){val d=LyricDocument.parse("[00:05.000]intro\n[00:10.000]second\n[00:15.000]third");assertEquals(2,d.indexAt(20000));assertEquals(1,WatchLyricNavigation.followTarget(d.indexAt(20000),d.lines.size));assertEquals(-1,d.indexAt(0));assertEquals(0,WatchLyricNavigation.followTarget(d.indexAt(0),d.lines.size));assertFalse(LyricFollowPolicy.shouldAnimate(2,-1,true,40f,200))}
}
