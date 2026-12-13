package cn.tolike.watchmusic

/** Intervals are milliseconds in the original recording's timeline. */
data class TimedWord(val text: String, val startMs: Long, val endMs: Long?) {
 fun progress(positionMs: Long): Float {
  if(positionMs < startMs) return 0f
  val end = endMs ?: return 0f // unknown duration: never invent a sweep
  if(end <= startMs) return 1f
  return ((positionMs-startMs).toDouble()/(end-startMs)).coerceIn(0.0,1.0).toFloat()
 }
}
data class WordLine(val startMs: Long, val endMs: Long?, val words: List<TimedWord>) {
 val text: String get() = words.joinToString("") { it.text }
}
data class WordLyrics(val lines: List<WordLine>, val offsetMs: Long) {
 /** Positive user adjustment delays highlighting; LRC offset shifts timestamps. */
 fun position(playerMs: Long, userDelayMs: Long = 0): Long = playerMs-userDelayMs-offsetMs
}
object WordLyricsParser {
 private val offset = Regex("\\[offset:([+-]?\\d+)]",RegexOption.IGNORE_CASE)
 private val lineTime = Regex("^\\[(\\d+):(\\d{2})(?:[.:](\\d{1,3}))?]")
 private val enhanced = Regex("<(\\d+):(\\d{2})(?:[.:](\\d{1,3}))?>")
 private val integerLine = Regex("^\\[(\\d+),(\\d+)]")
 private val yrcWord = Regex("\\((\\d+),(\\d+),(\\d+)\\)")
 private val qrcWord = Regex("\\((\\d+),(\\d+)\\)")
 private fun time(m: MatchResult): Long? {
  val minutes=m.groupValues[1].toLongOrNull() ?: return null
  val seconds=m.groupValues[2].toLongOrNull() ?: return null
  if(seconds>59 || minutes>999) return null
  return minutes*60000+seconds*1000+m.groupValues[3].padEnd(3,'0').take(3).toLong()
 }
 /** Enhanced LRC uses absolute <mm:ss.xxx> markers; YRC prefixes and QRC suffixes use absolute milliseconds.
  * Accepts decoded text only, not encrypted/compressed QRC or KRC containers.
  */
 fun parse(raw: String): WordLyrics {
  val bounded=raw.take(131072)
  val shift=offset.find(bounded)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
  val lines=mutableListOf<WordLine>()
  bounded.lineSequence().forEach { row ->
   val header=integerLine.find(row)
   if(header!=null) {
    val start=header.groupValues[1].toLongOrNull() ?: return@forEach
    val duration=header.groupValues[2].toLongOrNull() ?: return@forEach
    if(start>86400000 || duration>86400000) return@forEach
    val end=start+duration
    val body=row.substring(header.range.last+1)
    val prefixes=yrcWord.findAll(body).toList()
    val words=mutableListOf<TimedWord>()
    if(prefixes.isNotEmpty()) prefixes.forEachIndexed { i,m ->
     val s=m.groupValues[1].toLongOrNull(); val d=m.groupValues[2].toLongOrNull()
     val text=body.substring(m.range.last+1,prefixes.getOrNull(i+1)?.range?.first ?: body.length)
     if(s!=null && d!=null && s>=start && s<=end && d<=end-s && text.isNotEmpty()) words.add(TimedWord(text,s,s+d))
    } else {
     var previous=0
     qrcWord.findAll(body).forEach { m ->
      val text=body.substring(previous,m.range.first); previous=m.range.last+1
      val s=m.groupValues[1].toLongOrNull(); val d=m.groupValues[2].toLongOrNull()
      if(s!=null && d!=null && s>=start && s<=end && d<=end-s && text.isNotEmpty()) words.add(TimedWord(text,s,s+d))
     }
    }
    if(words.isNotEmpty() && words.zipWithNext().all { it.first.startMs<=it.second.startMs }) lines.add(WordLine(start,end,words))
   } else {
    val headerTime=lineTime.find(row) ?: return@forEach
    val start=time(headerTime) ?: return@forEach
    val body=row.substring(headerTime.range.last+1)
    val tags=enhanced.findAll(body).toList()
    if(tags.isEmpty() || body.substring(0,tags.first().range.first).isNotBlank()) return@forEach
    val times=tags.map { time(it) }
    if(times.any { it==null } || times.filterNotNull().zipWithNext().any { it.first>it.second } || times.first()!!<start) return@forEach
    val words=tags.mapIndexedNotNull { i,m ->
     val text=body.substring(m.range.last+1,tags.getOrNull(i+1)?.range?.first ?: body.length)
     if(text.isEmpty()) null else TimedWord(text,times[i]!!,times.getOrNull(i+1))
    }
    if(words.isNotEmpty()) lines.add(WordLine(start,if(body.endsWith(">")) times.last() else null,words))
   }
  }
  return WordLyrics(lines.sortedBy { it.startMs },shift)
 }
}
