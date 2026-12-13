package cn.tolike.watchmusic

/** An explicit choice follows the user across modes. Unset watches prefer lower work. */
object LyricDisplayPolicy {
 const val PREFERENCE_KEY="word_lyrics_enabled"
 fun enabled(saved:Boolean?,watch:Boolean):Boolean=saved ?: !watch
 fun supportsWords(line:DisplayLyricLine):Boolean=wordRanges(line).isNotEmpty()
 fun wordRanges(line:DisplayLyricLine):List<IntRange> {
  if(line.words.isEmpty())return emptyList()
  val original=line.words.joinToString(""){it.text}
  val start=line.text.split('\n').runningFold(0){offset,text->offset+text.length+1}.dropLast(1)
   .firstOrNull{offset->line.text.substring(offset).substringBefore('\n')==original} ?: return emptyList()
  var offset=start
  return line.words.map{word->val range=offset until offset+word.text.length;offset+=word.text.length;range}
 }
 fun useWords(enabled:Boolean,active:Boolean,supported:Boolean):Boolean=enabled && active && supported
 fun tickMs(watch:Boolean,wordTiming:Boolean):Long=if(wordTiming){if(watch)125L else 100L}else WatchPerformance.LYRIC_TICK_MS
 /** Original timestamps are monotonic. Rewind/seek must not retain future highlights. */
 fun reachedWords(words:List<TimedWord>,positionMs:Long):Int {
  var low=0;var high=words.size
  while(low<high){val mid=(low+high) ushr 1;if(words[mid].startMs<=positionMs)low=mid+1 else high=mid}
  return low
 }
}
