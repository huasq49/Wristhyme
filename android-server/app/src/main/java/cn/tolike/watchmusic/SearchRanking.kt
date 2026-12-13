package cn.tolike.watchmusic

import java.text.Normalizer
import java.util.Locale

/** Query intent first; platform catalogue order is a recommendation signal, not a play count. */
object SearchRanking {
 private val whitespace=Regex("\\s+")
 private fun normalize(s: String) = Normalizer.normalize(s,Normalizer.Form.NFKC).lowercase(Locale.ROOT).replace(whitespace," ").trim()
 private val versionPatterns = linkedMapOf(
  "翻唱" to Regex("翻唱|cover",RegexOption.IGNORE_CASE),
  "现场" to Regex("现场|\\blive\\b",RegexOption.IGNORE_CASE),
  "伴奏" to Regex("伴奏|instrumental|karaoke",RegexOption.IGNORE_CASE),
  "混音" to Regex("remix|混音|\\bdj\\b",RegexOption.IGNORE_CASE),
  "加速" to Regex("加速|sped[ -]?up",RegexOption.IGNORE_CASE)
 )
 fun labels(t: Track): List<String> = buildList {
  if(t.source=="netease" && t.searchSignals!=null) { addAll(SearchSignals.labels(t.searchSignals)); return@buildList }
  if(t.original) add("原唱·平台标注")
  versionPatterns.forEach { (label,pattern) -> if(pattern.containsMatchIn(t.name)) add("$label·标题标注") }
 }
 private fun normalizedScore(t:Track,q:String,title:String,artist:String):Int {
  if(q.isEmpty())return 0
  var score=when { title==q -> 1000; "$title $artist"==q || "$artist $title"==q -> 950; title.startsWith(q) -> 650; title.contains(q) -> 500; else -> 0 }
  if(artist==q)score+=700 else if(artist.contains(q))score+=250
  val tokens=q.split(' ').filter{it.isNotBlank()}
  if(tokens.all{title.contains(it)||artist.contains(it)})score+=200
  score+=tokens.count{title.contains(it)}*40+tokens.count{artist.contains(it)}*30
  versionPatterns.values.forEach{pattern->if(pattern.containsMatchIn(title)&&!pattern.containsMatchIn(q))score-=120}
  return score
 }
 fun score(t:Track,query:String):Int=normalizedScore(t,normalize(query),normalize(t.name),normalize(t.artist))
 private data class Ranked(val track:Track,val score:Int,val title:String,val artist:String)

 // A known version suffix is not part of the song's identity. Keep other parenthetical titles intact.
 private val brackets=Regex("\\([^)]*\\)|\\[[^]]*\\]")
 private val suffix=Regex("(?:\\s+|[-–—]\\s*)(live|cover|instrumental|karaoke|remix|dj|sped[ -]?up|现场(?:版)?|翻唱(?:版)?|伴奏(?:版)?|混音(?:版)?|加速(?:版)?)$",RegexOption.IGNORE_CASE)
 private fun baseTitle(title:String):String {
  val clean=brackets.replace(title){m->if(versionPatterns.values.any{it.containsMatchIn(m.value)}) " " else m.value}
  return normalize(suffix.replace(clean,""))
 }
 private fun queryCore(q:String,requested:Set<String>):String {
  var clean=q
  requested.forEach{label->clean=versionPatterns.getValue(label).replace(clean," ")}
  clean=clean.replace(Regex("[()\\[\\]]")," ").replace(Regex("(?:^|\\s)版(?=\\s|$)")," ")
  return normalize(clean).ifBlank{q}
 }
 private fun relevance(q:String,title:String,artist:String):Int {
  if(q.isBlank())return 0
  fun compact(s:String)=s.replace(" ","")
  val qc=compact(q);val tc=compact(title);val ac=compact(artist)
  // Exact title+performer beats a coincidental prefix, including Chinese queries without a space.
  if(qc==tc+ac || qc==ac+tc)return 1100
  if(title==q || tc==qc)return 1000
  if(artist==q || ac==qc)return 950
  val tokens=q.split(' ').filter{it.isNotBlank()}
  if(tokens.size>1 && tokens.all{title.contains(it)||artist.contains(it)})return 900
  if(title.startsWith(q))return 700
  if(title.contains(q))return 600
  if(artist.contains(q))return 400
  return tokens.count{title.contains(it)||artist.contains(it)}*50
 }
 private data class NeteaseRanked(val track:Track,val relevance:Int,val versionMisses:Int,val original:Boolean,val cost:Int,val index:Int)
 private fun netease(tracks:List<Track>,query:String):List<Track> {
  val q=normalize(query)
  if(q.isEmpty())return tracks
  val requested=versionPatterns.filterValues{it.containsMatchIn(q)}.keys
  val core=queryCore(q,requested)
  return tracks.mapIndexed{index,t->
   val title=normalize(t.name);val artist=normalize(t.artist)
   val versions=versionPatterns.filterValues{it.containsMatchIn(title)}.keys
   val rel=maxOf(relevance(core,baseTitle(title),artist),relevance(q,title,artist))
   val missing=requested.count{it !in versions}
   // Small, bounded edition penalties: a highly ranked live version can still beat an obscure cover.
   // Do not infer a remix from the artist's name; do not infer original status from spelling or popularity.
   val editionCost=versions.filter{it !in requested}.fold(0){total,label->total+when(label){"现场"->3;"翻唱"->6;else->8}}
   NeteaseRanked(t,rel,missing,t.original,index+editionCost,index)
  }.sortedWith(compareByDescending<NeteaseRanked>{it.relevance}
   .thenBy{it.versionMisses}
   .thenByDescending{it.original}
   .thenBy{it.cost}.thenBy{it.index}).map{it.track}
 }
 fun sort(tracks:List<Track>,query:String):List<Track>{
  val unique=tracks.distinctBy{it.source+":"+it.key}
  if(unique.isNotEmpty() && unique.all{it.source=="netease"}) {
   // Server already separated relevance, explicit intent, version and unknown heat/original.
   // Never re-sort a fully recognised query response by title, artist, ID or platform position.
   if(unique.all{it.searchSignals?.query==query})return unique
   return netease(unique,query) // Older gateway, mixed schema or restored/non-search tracks.
  }
  // Keep other platforms' existing deterministic ranking unchanged.
  val q=normalize(query)
  return unique.map{t->val title=normalize(t.name);val artist=normalize(t.artist);Ranked(t,normalizedScore(t,q,title,artist),title,artist)}
   .sortedWith(compareByDescending<Ranked>{it.score}.thenBy{it.title}.thenBy{it.artist}.thenBy{it.track.source}.thenBy{it.track.key}).map{it.track}
 }
}