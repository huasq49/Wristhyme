package cn.tolike.watchmusic
import org.junit.Assert.*
import org.junit.Test
class HotChartContractTest {
 @Test fun onlyTwoOfficialSources(){assertEquals(setOf("qq","netease"),HotChartContract.entries.map{it.first}.toSet())}
 @Test fun distinctEndpoint(){assertEquals("api/charts/hot",HotChartContract.PATH)}
 @Test fun qqTitle(){assertEquals("QQ音乐热歌榜",HotChartContract.title("qq"))}
 @Test fun neteaseTitle(){assertEquals("网易云热歌榜",HotChartContract.title("netease"))}
 @Test fun unknownSourceRejected(){assertNull(HotChartContract.title("other"))}
 @Test fun blankSourceRejected(){assertNull(HotChartContract.title(""))}
 @Test fun noHomeRequest(){val s=PhoneBrowseState();assertFalse(s.started);assertFalse(s.busy);assertTrue(s.songs.isEmpty())}
 @Test fun tenPerBatch(){assertEquals(10,PhonePaging.SIZE);assertEquals(10,PhonePaging.append(emptyList<Int>(),(1..50).toList()){it.toString()}.size)}
 @Test fun rankOrderRetained(){assertEquals(listOf(9,2,7,1),PhonePaging.append(listOf(9,2),listOf(7,1)){it.toString()})}
 @Test fun sourceSwitchInvalidatesOldRequest(){val g=PhonePageGeneration();val old=g.next();val next=g.next();assertFalse(g.current(old));assertTrue(g.current(next))}
}
