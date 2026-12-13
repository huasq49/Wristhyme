package cn.tolike.watchmusic

/** Pure parser: preserves original text; never substitutes another recording's lyrics. */
data class LyricLine(val timeMs: Long, val text: String)
data class Lyrics(val lines: List<LyricLine>, val plain: String) {
 fun indexAt(positionMs: Long): Int {
  var low=0; var high=lines.lastIndex; var found=-1
  while(low<=high) { val middle=(low+high) ushr 1
   if(lines[middle].timeMs<=positionMs) { found=middle; low=middle+1 } else high=middle-1
  }
  return found
 }
 companion object {
  private val stamp=Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]")
  private val offset=Regex("\\[offset:([+-]?\\d+)]",RegexOption.IGNORE_CASE)
  private val metadata=Regex("\\[(?:ar|al|ti|by|re|ve|length|offset):[^]]*]",RegexOption.IGNORE_CASE)
  private val wordStamp=Regex("<\\d{1,3}:\\d{2}(?:[.:]\\d{1,3})?>|<\\d+,\\d+(?:,\\d+)?>")
  fun parse(raw: String): Lyrics {
   val bounded=raw.take(131072)
   val shift=offset.find(bounded)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
   val entries=sortedMapOf<Long,MutableList<String>>()
   val plain=mutableListOf<String>()
   bounded.lineSequence().forEach { row ->
    val text=wordStamp.replace(metadata.replace(stamp.replace(row,""),""),"").trim()
    val tags=stamp.findAll(row).toList()
    if(tags.isEmpty()) { if(text.isNotEmpty()) plain.add(text) }
    else tags.forEach { tag ->
     val seconds=tag.groupValues[2].toInt()
     if(seconds<60) {
      val millis=tag.groupValues[3].padEnd(3,'0').take(3).toLong()
      val time=(tag.groupValues[1].toLong()*60000+seconds*1000+millis+shift).coerceAtLeast(0)
      val group=entries.getOrPut(time) { mutableListOf() }
      if(text.isNotEmpty() && text !in group) group.add(text)
     }
    }
   }
   return Lyrics(entries.map { LyricLine(it.key,it.value.joinToString("\n")) },plain.joinToString("\n"))
  }
 }
}