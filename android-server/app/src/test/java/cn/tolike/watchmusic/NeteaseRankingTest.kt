package cn.tolike.watchmusic
import org.junit.Assert.*
import org.junit.Test

class NeteaseRankingTest {
 private fun song(id:String,title:String="阴天",artist:String="歌手",original:Boolean=false,source:String="netease")=Track(id,title,artist,source,original=original)
 private fun sorted(tracks:List<Track>,q:String="阴天")=SearchRanking.sort(tracks,q)
 @Test fun keepsPlatformOrderNotArtistAlphabet() {
  val original=song("108640",artist="莫文蔚");val dj=song("3387035394",artist="DJ大大怪");val cover=song("3394070572",artist="en（王翊恩）")
  assertEquals(listOf(original,dj,cover),sorted(listOf(original,dj,cover)))
 }
 @Test fun tiedPopularityUsesServerOrderNotId() {val a=song("z");val b=song("a");assertEquals(listOf(a,b),sorted(listOf(a,b)))}
 @Test fun serverOrderIsQuerySpecific() {val a=song("z");val b=song("a");assertEquals(listOf(b,a),sorted(listOf(b,a)))}
 @Test fun certifiedOriginalBonus() {val cover=song("cover");val original=song("original",original=true);assertEquals(original,sorted(listOf(cover,original)).first())}
 @Test fun noOriginalGuessFromArtistOrTitle() {val a=song("x",artist="原唱歌手");assertFalse(a.original);assertFalse(SearchRanking.labels(a).any{it.contains("原唱")})}
 @Test fun exactArtistOverridesOriginal() {val original=song("original",artist="莫文蔚",original=true);val cover=song("cover",artist="en");assertEquals(cover,sorted(listOf(original,cover),"阴天 en").first())}
 @Test fun artistFirstQuery() {val target=song("a",artist="莫文蔚");assertEquals(target,sorted(listOf(song("b",artist="DJ"),target),"莫文蔚 阴天").first())}
 @Test fun joinedChineseQuery() {val target=song("a",artist="莫文蔚");assertEquals(target,sorted(listOf(song("b",artist="DJ"),target),"莫文蔚阴天").first())}
 @Test fun exactTitleBeatsPrefix() {val target=song("a");assertEquals(target,sorted(listOf(song("b","阴天快乐"),target)).first())}
 @Test fun liveExplicitOverridesOriginal() {val original=song("a",original=true);val live=song("b","阴天 (Live)");assertEquals(live,sorted(listOf(original,live),"阴天 live").first())}
 @Test fun chineseLiveQuery() {val original=song("a",original=true);val live=song("b","阴天 (Live)");assertEquals(live,sorted(listOf(original,live),"阴天 现场版").first())}
 @Test fun instrumentalExplicit() {val backing=song("b","阴天 (伴奏)");assertEquals(backing,sorted(listOf(song("a",original=true),backing),"阴天 伴奏").first())}
 @Test fun remixExplicit() {val remix=song("b","阴天 (Remix)");assertEquals(remix,sorted(listOf(song("a",original=true),remix),"阴天 remix").first())}
 @Test fun artistAndLiveBothHonored() {val a=song("a",artist="莫文蔚",original=true);val b=song("b","阴天 (Live)","莫文蔚");val c=song("c","阴天 (Live)","其他人");assertEquals(b,sorted(listOf(a,c,b),"莫文蔚 阴天 现场").first())}
 @Test fun popularLiveNotBuriedBehindEveryExactTitle() {val live=song("live","阴天 (Live)");val obscure=song("last");val rows=listOf(live)+(1..10).map{song(it.toString())}+obscure;assertTrue(sorted(rows).indexOf(live)<sorted(rows).indexOf(obscure))}
 @Test fun normalStudioBeforeSimilarRankInstrumental() {val backing=song("b","阴天 (伴奏)");val studio=song("a");assertEquals(studio,sorted(listOf(backing,studio)).first())}
 @Test fun noVersionInferenceFromDJArtistName() {val a=song("a",artist="DJ大大怪");val b=song("b",artist="en");assertEquals(a,sorted(listOf(a,b)).first())}
 @Test fun irrelevantOriginalCannotWin() {val wrong=song("bad","不相关",original=true);val right=song("a");assertEquals(right,sorted(listOf(wrong,right)).first())}
 @Test fun unicodeNormalization() {val a=song("a","Ｈｅｌｌｏ","A");val b=song("b","Hello world","B");assertEquals(a,sorted(listOf(b,a),"hello").first())}
 @Test fun englishTitleContainsVersionWord() {val a=song("a","Live Forever");val b=song("b","Forever");assertEquals(a,sorted(listOf(b,a),"Live Forever").first())}
 @Test fun missingMetadataStays() {val a=song("a",artist="");val b=song("b");assertEquals(2,sorted(listOf(a,b)).size)}
 @Test fun duplicateKeysOnly() {val a=song("a");val b=song("b");assertEquals(listOf(a,b),sorted(listOf(a,a,b)))}
 @Test fun editionsNotDeleted() {val a=song("a");val b=song("b","阴天 (Live)");val c=song("c","阴天 (伴奏)");assertEquals(setOf(a,b,c),sorted(listOf(a,b,c)).toSet())}
 @Test fun emptyQueryPreservesInput() {val a=song("z");val b=song("a");assertEquals(listOf(a,b),sorted(listOf(a,b),""))}
 @Test fun emptyResults() {assertTrue(sorted(emptyList()).isEmpty())}
 @Test fun otherSourceRankingUnchanged() {val a=song("b",artist="Z",source="qq");val b=song("a",artist="A",source="qq");assertEquals(listOf(b,a),sorted(listOf(a,b)))}
 @Test fun mixedSourceFallbackDeterministic() {val a=song("b",source="qq");val b=song("a");assertEquals(sorted(listOf(a,b)),sorted(listOf(b,a)))}
 @Test fun unrelatedQueryDoesNotDelete() {val rows=listOf(song("a"),song("b","晴天"));assertEquals(rows.toSet(),sorted(rows,"不存在").toSet())}
}
