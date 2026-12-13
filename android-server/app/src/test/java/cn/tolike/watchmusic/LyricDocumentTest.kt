package cn.tolike.watchmusic
import org.junit.Assert.*
import org.junit.Test
class LyricDocumentTest {
 @Test fun actualQingtianResponse(){val raw=javaClass.getResource("/qingtian-qq.lrc")!!.readText();val d=LyricDocument.parse(raw);assertTrue(d.lines.size in 50..75);assertEquals(1,d.lines.count{it.text.contains("晴天 -")});assertTrue(d.lines.any{it.text.contains("故事的小黄花")});assertTrue(d.lines.count{it.words.isNotEmpty()}>40);assertTrue(d.indexAt(60000)>5)}
 @Test fun squareKaraokeDoesNotDuplicateTitle(){val d=LyricDocument.parse("[00:00.000]晴[00:00.100]天 - [00:00.200]周杰伦 Jay Chou[00:00.500]\n[00:28.000]正[00:28.500]文[00:29.000]");assertEquals(2,d.lines.size);assertEquals("晴天 - 周杰伦 Jay Chou",d.lines[0].text);assertEquals("正文",d.lines[1].text);assertEquals(1,d.indexAt(29000))}
 @Test fun repeatLineStampsStillRepeat(){val d=LyricDocument.parse("[00:01.00][00:03.00]重复行");assertEquals(listOf(1000L,3000L),d.lines.map{it.timeMs})}
 @Test fun mixedPlainAndWordTimedLinesSurvive(){val d=LyricDocument.parse("[00:01.000]<00:01.000>词<00:02.000>\n[00:03.000]普通行");assertEquals(listOf("词","普通行"),d.lines.map{it.text})}
 @Test fun translatedLinesNotDiscarded(){val d=LyricDocument.parse("[00:01.000]<00:01.000>Hello<00:02.000>\n[00:01.000]你好");assertTrue(d.lines.single().text.contains("你好"));assertTrue(d.lines.single().text.contains("Hello"))}
 @Test fun normalizerIdempotent(){val s="[00:01.000]a[00:02.000]b[00:03.000]";assertEquals(LyricNormalizer.normalize(s),LyricNormalizer.normalize(LyricNormalizer.normalize(s)))}
 @Test fun seekBackAndBeforeFirstLine(){val d=LyricDocument.parse("[00:02.000]a\n[00:04.000]b");assertEquals(-1,d.indexAt(0));assertEquals(1,d.indexAt(9000));assertEquals(0,d.indexAt(2000))}
}