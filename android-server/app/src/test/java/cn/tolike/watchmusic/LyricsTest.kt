package cn.tolike.watchmusic
import org.junit.Assert.*
import org.junit.Test
class LyricsTest {
 @Test fun precision() { assertEquals(listOf(1200L,1230L,1234L),Lyrics.parse("[00:01.2]A\n[00:01.23]B\n[00:01.234]C").lines.map { it.timeMs }) }
 @Test fun multipleTags() { assertEquals(2,Lyrics.parse("[00:01][00:02]A").lines.size) }
 @Test fun translation() { assertEquals("Hello\n你好",Lyrics.parse("[00:01]Hello\n[00:01]你好\n[00:01]Hello").lines.single().text) }
 @Test fun offsetAndBoundary() { val l=Lyrics.parse("[offset:-500]\n[00:01]A"); assertEquals(500L,l.lines.single().timeMs); assertEquals(-1,l.indexAt(499)); assertEquals(0,l.indexAt(500)) }
 @Test fun plainAndMetadata() { assertEquals("hello",Lyrics.parse("[ti:Song]\nhello").plain) }
 @Test fun wordTiming() { assertEquals("你好",Lyrics.parse("[00:01]<00:01.00>你<00:01.50>好").lines.single().text) }
 @Test fun empty() { assertEquals(-1,Lyrics.parse("").indexAt(0)) }
 @Test fun invalidSeconds() { assertTrue(Lyrics.parse("[00:99]invalid").lines.isEmpty()) }
}