package cn.tolike.watchmusic

/** Only a query-bound response from the audited gateway may bypass legacy client sorting. */
data class SearchSignals private constructor(
 val query:String,
 val originalStatus:String,
 val popularityStatus:String,
 val versionKinds:List<String>
) {
 companion object {
  const val POLICY="netease-signals-221"
  private val names=linkedMapOf("live" to "现场", "cover" to "翻唱", "remix" to "混音", "instrumental" to "伴奏", "piano" to "钢琴", "sped_up" to "加速", "slowed" to "减速", "acoustic" to "不插电", "remaster" to "重制", "interlude" to "间奏", "rnb" to "R&B")
  fun from(policy:String,query:String?,originalStatus:String,popularityStatus:String,kinds:List<String>,hasRanking:Boolean):SearchSignals? {
   if(policy!=POLICY || query.isNullOrBlank() || !hasRanking)return null
   // This schema has no audited original/heat metric. Do not upgrade a new status to a fact.
   if(originalStatus!="unknown" || popularityStatus!="unknown")return null
   return SearchSignals(query,"unknown","unknown",kinds.filter{it in names}.distinct().take(names.size))
  }
  fun labels(signals:SearchSignals):List<String> = signals.versionKinds.mapNotNull{names[it]?.let{label->"$label·元数据线索"}}
 }
}
