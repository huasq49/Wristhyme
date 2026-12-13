package cn.tolike.watchmusic
import org.junit.Assert.*
import org.junit.Test
class SignalsRankingTest {
 private fun sig(q:String="阴天",k:List<String> = emptyList())=SearchSignals.from(SearchSignals.POLICY,q,"unknown","unknown",k,true)!!
 private fun t(id:String="1",q:String="阴天",kind:String="",source:String="netease")=Track(id,"阴天","歌手",source,searchSignals=sig(q,if(kind.isEmpty())emptyList() else listOf(kind)))
 @Test fun labelsAreMetadataHints(){assertEquals(listOf("混音·元数据线索"),SearchRanking.labels(t(kind="remix")))}
 @Test fun unknownNeverBecomesOriginal(){assertFalse(SearchRanking.labels(t().copy(original=true)).any{it.contains("原唱")})}
 @Test fun unknownNeverBecomesPopular(){assertFalse(SearchRanking.labels(t()).any{it.contains("热门")})}
 @Test fun preserveCompleteServerOrder(){val a=t("z",kind="remix");val b=t("a");assertEquals(listOf(a,b),SearchRanking.sort(listOf(a,b),"阴天"))}
 @Test fun preserveArtistIntentOrder(){val a=t("z","阴天 en").copy(artist="en");val b=t("a","阴天 en").copy(artist="莫文蔚");assertEquals(listOf(a,b),SearchRanking.sort(listOf(a,b),"阴天 en"))}
 @Test fun preserveDjIntentOrder(){val a=t("z","阴天 DJ","remix");val b=t("a","阴天 DJ");assertEquals(listOf(a,b),SearchRanking.sort(listOf(a,b),"阴天 DJ"))}
 @Test fun queryBound(){val a=t("a").copy(artist="莫文蔚");val b=t("b").copy(artist="en");assertEquals(b,SearchRanking.sort(listOf(a,b),"阴天 en").first())}
 @Test fun partialMetadataFallsBack(){val a=t("a").copy(name="阴天 (伴奏)");val b=t("b").copy(searchSignals=null);assertEquals(b,SearchRanking.sort(listOf(a,b),"阴天").first())}
 @Test fun otherPlatformUnchanged(){val a=t("z",source="qq").copy(artist="Z");val b=t("a",source="qq").copy(artist="A");assertEquals(listOf(b,a),SearchRanking.sort(listOf(a,b),"阴天"))}
 @Test fun duplicatesStillRemoved(){val a=t();assertEquals(listOf(a),SearchRanking.sort(listOf(a,a),"阴天"))}
 @Test fun recordingVersionsRetained(){val a=t("a");val b=t("b",kind="live");assertEquals(2,SearchRanking.sort(listOf(a,b),"阴天").size)}
 @Test fun invalidPolicyRejected(){assertNull(SearchSignals.from("future", "阴天","unknown","unknown", emptyList(),true))}
 @Test fun missingQueryRejected(){assertNull(SearchSignals.from(SearchSignals.POLICY,null,"unknown","unknown",emptyList(),true))}
 @Test fun missingRankRejected(){assertNull(SearchSignals.from(SearchSignals.POLICY,"阴天","unknown","unknown",emptyList(),false))}
 @Test fun unknownFutureStatusRejected(){assertNull(SearchSignals.from(SearchSignals.POLICY,"阴天","certified","verified",emptyList(),true))}
 @Test fun unfamiliarKindsIgnored(){assertEquals(listOf("live"),sig(k=listOf("live","fake","live")).versionKinds)}
 @Test fun emptyQueryStillStable(){val rows=listOf(t("z"),t("a"));assertEquals(rows,SearchRanking.sort(rows,""))}
 @Test fun trackIdentityPreserved(){val a=t().copy(ref="signed",cover="cover",uri="uri");val b=SearchRanking.sort(listOf(a),"阴天").single();assertSame(a,b)}
}
