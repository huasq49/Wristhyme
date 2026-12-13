package cn.tolike.watchmusic

import org.junit.Assert.*
import org.junit.Test

class LyricDisplayPolicyTest {
 private val words=listOf(TimedWord("你",1000,1500),TimedWord("好",1500,2000))
 @Test fun watchDefaultOff(){assertFalse(LyricDisplayPolicy.enabled(null,true))}
 @Test fun phoneDefaultOn(){assertTrue(LyricDisplayPolicy.enabled(null,false))}
 @Test fun explicitOnSurvivesModeSwitch(){assertTrue(LyricDisplayPolicy.enabled(true,true));assertTrue(LyricDisplayPolicy.enabled(true,false))}
 @Test fun explicitOffSurvivesModeSwitch(){assertFalse(LyricDisplayPolicy.enabled(false,true));assertFalse(LyricDisplayPolicy.enabled(false,false))}
 @Test fun missingTimingFallsBack(){assertFalse(LyricDisplayPolicy.supportsWords(DisplayLyricLine(1000,"你好")))}
 @Test fun matchingTextSupportsWords(){assertTrue(LyricDisplayPolicy.supportsWords(DisplayLyricLine(1000,"你好",words)))}
 @Test fun translationNeverDiscarded(){val line=DisplayLyricLine(1000,"你好\nHello",words);assertTrue(LyricDisplayPolicy.supportsWords(line));assertEquals(listOf(0..0,1..1),LyricDisplayPolicy.wordRanges(line));assertEquals("你好\nHello",line.text)}
 @Test fun translationBeforeOriginal(){assertEquals(listOf(6..6,7..7),LyricDisplayPolicy.wordRanges(DisplayLyricLine(1000,"Hello\n你好",words)))}
 @Test fun partialMatchDoesNotHighlightUnrelatedText(){assertFalse(LyricDisplayPolicy.supportsWords(DisplayLyricLine(1000,"你好啊",words)))}
 @Test fun onlyEnabledActiveTaggedLineUpdates(){for(enabled in listOf(false,true))for(active in listOf(false,true))for(supported in listOf(false,true))assertEquals(enabled&&active&&supported,LyricDisplayPolicy.useWords(enabled,active,supported))}
 @Test fun timeBoundaries(){assertEquals(0,LyricDisplayPolicy.reachedWords(words,999));assertEquals(1,LyricDisplayPolicy.reachedWords(words,1000));assertEquals(1,LyricDisplayPolicy.reachedWords(words,1499));assertEquals(2,LyricDisplayPolicy.reachedWords(words,1500))}
 @Test fun rewindDoesNotKeepFutureWords(){assertEquals(2,LyricDisplayPolicy.reachedWords(words,9999));assertEquals(0,LyricDisplayPolicy.reachedWords(words,0));assertEquals(1,LyricDisplayPolicy.reachedWords(words,1200))}
 @Test fun noTimestampsInvented(){assertEquals(0,LyricDisplayPolicy.reachedWords(emptyList(),Long.MAX_VALUE));assertFalse(LyricDisplayPolicy.useWords(true,true,false))}
 @Test fun watchTickRemainsBounded(){assertEquals(125L,LyricDisplayPolicy.tickMs(true,true));assertEquals(200L,LyricDisplayPolicy.tickMs(true,false));assertEquals(100L,LyricDisplayPolicy.tickMs(false,true))}
}
