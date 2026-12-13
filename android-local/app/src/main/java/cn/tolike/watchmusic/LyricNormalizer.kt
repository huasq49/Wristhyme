package cn.tolike.watchmusic

/** Keeps original words and times. Inline square tags are karaoke, not repeat-line tags. */
object LyricNormalizer {
 private val stamp=Regex("\\[(\\d{1,3}:\\d{2}(?:[.:]\\d{1,3})?)\\]")
 fun normalize(raw:String):String = raw.take(131072).removePrefix("\uFEFF").replace("\r\n","\n").replace('\r','\n').lineSequence().joinToString("\n") { line ->
  val row=line.trimStart('\uFEFF',' ','\t')
  val tags=stamp.findAll(row).toList()
  if(tags.size<2 || tags.first().range.first!=0) line else {
   var prefix=1
   while(prefix<tags.size && row.substring(tags[prefix-1].range.last+1,tags[prefix].range.first).isBlank())prefix++
   if(prefix!=1 || prefix==tags.size) line else tags.first().value+stamp.replace(row){"<${it.groupValues[1]}>"}
  }
 }
}

data class DisplayLyricLine(val timeMs:Long,val text:String,val words:List<TimedWord> = emptyList(),val wordOffsetMs:Long=0)
data class LyricDocument(val lines:List<DisplayLyricLine>,val plain:String) {
 fun indexAt(positionMs:Long):Int {
  var lo=0;var hi=lines.lastIndex;var result=-1
  while(lo<=hi){val mid=(lo+hi) ushr 1;if(lines[mid].timeMs<=positionMs){result=mid;lo=mid+1}else hi=mid-1}
  return result
 }
 companion object {
  fun parse(raw:String):LyricDocument {
   val normalized=LyricNormalizer.normalize(raw)
   val ordinary=Lyrics.parse(normalized)
   val word=WordLyricsParser.parse(normalized)
   val entries=sortedMapOf<Long,DisplayLyricLine>()
   ordinary.lines.forEach { entries[it.timeMs]=DisplayLyricLine(it.timeMs,it.text) }
   word.lines.forEach { line ->
    val timestamp=(line.startMs+word.offsetMs).coerceAtLeast(0)
    val old=entries[timestamp]
    // Keep translations/plain-only lines. Avoid silently discarding them just
    // because some other line has karaoke timing.
    val combined=if(old==null || old.text.isBlank() || old.text==line.text)line.text else old.text
    entries[timestamp]=DisplayLyricLine(timestamp,combined,line.words,word.offsetMs)
   }
   return LyricDocument(entries.values.toList(),ordinary.plain)
  }
 }
}