package cn.tolike.wristhyme
import org.junit.Assert.*
import org.junit.Test
class WatchPagingTest {
 @Test fun batchSizeIsTen(){assertEquals(10,WatchPaging.SIZE)}
 @Test fun appendNeverAddsMoreThanTen(){assertEquals(10,WatchPaging.append(emptyList<Int>(),(1..30).toList()){it.toString()}.size)}
 @Test fun appendRetainsExisting(){assertEquals((1..20).toList(),WatchPaging.append((1..10).toList(),(11..20).toList()){it.toString()})}
 @Test fun duplicatePagesDoNotDuplicateRows(){assertEquals((1..10).toList(),WatchPaging.append((1..10).toList(),(1..10).toList()){it.toString()})}
 @Test fun memoryIsBounded(){assertEquals(200,WatchPaging.append((1..195).toList(),(196..220).toList()){it.toString()}.size)}
 @Test fun orderIsStable(){assertEquals(listOf(3,1,2,4),WatchPaging.append(listOf(3,1),listOf(1,2,4)){it.toString()})}
 @Test fun oldRequestCannotWin(){val g=PageGeneration();val a=g.next();val b=g.next();assertFalse(g.current(a));assertTrue(g.current(b))}
 @Test fun cancelInvalidatesOldToken(){val g=PageGeneration();val a=g.next();g.next();assertFalse(g.current(a))}
 @Test fun endStopsLoading(){assertFalse(WatchPaging.canContinue(false,10))}
 @Test fun capStopsLoading(){assertFalse(WatchPaging.canContinue(true,200))}
 @Test fun nextPageAllowed(){assertTrue(WatchPaging.canContinue(true,10))}
 @Test fun homeStartsWithoutFetch(){val s=BrowseState();assertFalse(s.started);assertFalse(s.busy);assertEquals(0,s.page)}
}