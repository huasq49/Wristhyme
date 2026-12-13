package cn.tolike.watchmusic
import org.junit.Assert.*
import org.junit.Test
class SearchRankingTest {
 private fun song(id: String,title: String,artist: String="歌手",original: Boolean=false)=Track(id,title,artist,"qq",original=original)
 @Test fun exactBeforeCover() { val exact=song("1","晴天"); val cover=song("2","晴天 翻唱"); assertEquals(exact,SearchRanking.sort(listOf(cover,exact),"晴天").first()) }
 @Test fun explicitLiveQuery() { val studio=song("1","Hello"); val live=song("2","Hello Live"); assertEquals(live,SearchRanking.sort(listOf(studio,live),"Hello Live").first()) }
 @Test fun artistAndTitle() { val other=song("1","晴天","别人"); val match=song("2","晴天","周杰伦"); assertEquals(match,SearchRanking.sort(listOf(other,match),"周杰伦 晴天").first()) }
 @Test fun noInventedOriginal() { assertFalse(SearchRanking.labels(song("1","原唱精选")).any { it=="原唱·平台标注" }) }
 @Test fun declaredOriginal() { assertTrue(SearchRanking.labels(song("1","晴天",original=true)).contains("原唱·平台标注")) }
 @Test fun stableOrder() { val songs=listOf(song("b","晴天"),song("a","晴天")); assertEquals(SearchRanking.sort(songs,"晴天"),SearchRanking.sort(songs.reversed(),"晴天")) }
}