package cn.tolike.watchmusic

import org.junit.Assert.*
import org.junit.Test

class WatchPerformanceTest {
 @Test fun coverIsNotUpscaled(){assertEquals(1,WatchPerformance.sampleSize(32,32,128))}
 @Test fun giantCoverIsBounded(){val s=WatchPerformance.sampleSize(8192,4096,128);assertEquals(64,s);assertTrue(8192/s<=128)}
 @Test fun oddCoverUsesPowerOfTwo(){assertEquals(8,WatchPerformance.sampleSize(1000,777,128))}
 @Test fun invalidImageBoundsAreSafe(){assertEquals(1,WatchPerformance.sampleSize(-1,-1,128))}
 @Test(expected=IllegalArgumentException::class) fun invalidTargetRejected(){WatchPerformance.sampleSize(100,100,0)}
 @Test fun memoryBudgetBounded(){assertEquals(4*1024*1024,WatchPerformance.COVER_CACHE_BYTES)}
 @Test fun followNeverNegative(){assertEquals(0,WatchPerformance.followTarget(-1));assertEquals(0,WatchPerformance.followTarget(0));assertEquals(8,WatchPerformance.followTarget(9))}
 @Test fun watchSamplingBudget(){assertTrue(WatchPerformance.LYRIC_TICK_MS>=200);assertTrue(WatchPerformance.PROGRESS_TICK_MS>=500)}
 @Test fun longTimelineSeekAndBoundaries(){
  val d=LyricDocument((0..9999).map{DisplayLyricLine(it*1000L,"歌词$it")},"")
  assertEquals(-1,d.indexAt(-1));assertEquals(5000,d.indexAt(5000999));assertEquals(4,d.indexAt(4000));assertEquals(9999,d.indexAt(Long.MAX_VALUE))
 }
 @Test fun lineStateOnlyChangesAtBoundary(){val d=LyricDocument.parse("[00:01]A\n[00:03]B");assertEquals(0,d.indexAt(1000));assertEquals(0,d.indexAt(2999));assertEquals(1,d.indexAt(3000))}
 @Test fun adjustmentUsesSameClockForSeek(){val d=LyricDocument.parse("[00:01]A");assertEquals(-1,d.indexAt(1099-100));assertEquals(0,d.indexAt(1100-100))}
 @Test fun duplicateLinesHaveStableUniqueKeys(){val d=LyricDocument.parse("[00:01]A\n[00:01]翻译\n[00:02]B");assertEquals(d.lines.size,d.lines.map{it.timeMs}.distinct().size);assertTrue(d.lines.first().text.contains("翻译"))}
}
