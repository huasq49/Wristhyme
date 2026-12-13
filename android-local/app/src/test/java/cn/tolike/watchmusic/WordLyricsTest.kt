package cn.tolike.watchmusic
import org.junit.Assert.*
import org.junit.Test
class WordLyricsTest {
 @Test fun enhanced() {
  val line=WordLyricsParser.parse("[00:01]<00:01.000>你<00:01.500>好<00:02.000>").lines.single()
  assertEquals("你好",line.text)
  assertEquals(0.5f,line.words.first().progress(1250),0.001f)
  assertEquals(0f,line.words[1].progress(1250),0.001f)
 }
 @Test fun yrc() {
  val line=WordLyricsParser.parse("[1000,1000](1000,500,0)你(1500,500,0)好").lines.single()
  assertEquals(listOf(1000L,1500L),line.words.map { it.startMs })
  assertEquals(2000L,line.endMs)
 }
 @Test fun qrc() { assertEquals("你好",WordLyricsParser.parse("[1000,1000]你(1000,500)好(1500,500)").lines.single().text) }
 @Test fun missingEndDoesNotInventDuration() { assertNull(WordLyricsParser.parse("[00:01]<00:01>你").lines.single().words.single().endMs) }
 @Test fun ordinaryLrcHasNoWordTiming() { assertTrue(WordLyricsParser.parse("[00:01]你好").lines.isEmpty()) }
 @Test fun rejectReverseTimeline() { assertTrue(WordLyricsParser.parse("[00:01]<00:02>你<00:01>好").lines.isEmpty()) }
 @Test fun offsets() { val l=WordLyricsParser.parse("[offset:200]\n[00:01]<00:01>你<00:02>"); assertEquals(1000L,l.position(1300,100)) }
 @Test fun seekBackwards() { val w=TimedWord("你",1000,2000); assertEquals(1f,w.progress(2500),0f); assertEquals(0f,w.progress(500),0f) }
}