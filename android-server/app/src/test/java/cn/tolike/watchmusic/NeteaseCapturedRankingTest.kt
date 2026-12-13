package cn.tolike.watchmusic
import org.junit.Assert.*
import org.junit.Test
class NeteaseCapturedRankingTest {
 private fun fixture()=listOf(
   Track("108640","阴天","莫文蔚","netease"),
   Track("142445","阴天(Live)","莫文蔚","netease"),
   Track("3383959812","阴天","林知微","netease"),
   Track("3425553494","阴天","提米FM","netease"),
   Track("277722","阴天(Live)","莫文蔚","netease"),
   Track("3398333323","阴天 (Live)","王菀之","netease"),
   Track("3390882690","阴天（抖音热门版）","叮夕文","netease"),
   Track("108149","阴天 (Live)","李宗盛","netease"),
   Track("3401100909","阴天 (Live版)","周笔畅、杨宗纬","netease"),
   Track("3389076369","阴天","雷米克斯","netease"),
   Track("3339554844","阴天","江越","netease"),
   Track("3317109603","阴天","吉米的猜想","netease"),
   Track("3389012346","阴天","裤裤","netease"),
   Track("1452464514","阴天","楊雪婧","netease"),
   Track("1967119424","阴天 (Live)","TOP登陆少年-苏新皓、余宇涵","netease"),
   Track("3392145881","阴天","DJ金木","netease"),
   Track("422427768","阴天（Cover 莫文蔚）","杨亚茹Triste","netease"),
   Track("2752701084","阴天（间奏）","荣6呀","netease"),
   Track("3345357654","阴天","少羽","netease"),
   Track("2745297891","阴天","晕","netease"),
   Track("2660437565","阴天 (Live)","陈嘉桦、李霄云","netease"),
   Track("3353551552","阴天","大碗小面","netease"),
   Track("434052447","阴天","王天阳","netease"),
   Track("3402812127","阴天","落日微醺","netease"),
   Track("1859399086","阴天","河北吴孟达、百川","netease"),
   Track("3387035394","阴天","DJ大大怪","netease"),
   Track("568736422","阴天（Cover 莫文蔚）","李欣龙啊","netease"),
   Track("1392761359","阴天（TZ House Live版）","余超颖","netease"),
   Track("2679784132","京东街头的雾","阴天","netease"),
   Track("3394070572","阴天","en（王翊恩）","netease"),
   Track("1969578306","阴天","血男孩、claire rousay、More Eaze","netease"),
   Track("3357985017","阴天","悲哀","netease"),
   Track("1901929174","阴天","无妄合作社","netease"),
   Track("3438736870","别丢下我好不好","阴天","netease"),
   Track("2752325379","阴天（间奏）","polaristears","netease"),
   Track("2674516617","天真有罪","阴天","netease"),
   Track("445886208","阴天（翻自 莫文蔚）","佐佐子","netease"),
   Track("2727962658","阴天","东京","netease"),
   Track("28563317","阴天快乐","陈奕迅","netease"),
   Track("1319079665","阴天","张卓含威","netease"),
   Track("2679784585","抑郁的农村人66","阴天","netease"),
   Track("1999346026","阴天 (唯美钢琴)","一宁","netease"),
   Track("2679000058","幻想被爱是我最大的悲哀","阴天","netease"),
   Track("3381850469","阴天(R&B节奏版)","阿卷","netease"),
   Track("1396939161","阴天 (Live)","Faye 詹雯婷、关喆","netease"),
   Track("3385809056","阴天","Lie.","netease"),
   Track("3436377303","阴天","宅","netease"),
   Track("3387993500","阴天","DJ大大怪","netease"),
   Track("3408240984","阴天","杜甫","netease"),
   Track("1487238074","阴天","胡南丁","netease"),
   Track("33517679","阴天","祁紫檀","netease"),
   Track("3437882607","阴天","缪斯爱音乐","netease"),
   Track("3387437343","阴天","天冷冷","netease")
 )
 @Test fun capturedYintianOriginalFirst() {
  val rows=fixture();val sorted=SearchRanking.sort(rows,"阴天")
  assertEquals("108640",sorted.first().key)
  assertEquals("莫文蔚",sorted.first().artist)
  assertEquals(rows.size,sorted.size)
  assertFalse(sorted.first().original) // Upstream position is not proof of original status.
 }
 @Test fun capturedArtistChoiceWins() {
  assertEquals("en（王翊恩）",SearchRanking.sort(fixture(),"阴天 en").first().artist)
 }
 @Test fun capturedLiveIntentWins() {
  assertTrue(SearchRanking.sort(fixture(),"阴天 现场").first().name.contains("Live"))
 }
 @Test fun capturedRankingDoesNotChangeTrackIdentity() {
  val rows=fixture();assertEquals(rows.toSet(),SearchRanking.sort(rows,"阴天").toSet())
 }
}
