package cn.tolike.watchmusic

/** Fail closed before appending any network bytes to an existing partial file. */
object ResumePolicy {
 enum class Decision { APPEND, RESTART, REJECT }
 private val range=Regex("bytes (\\d+)-(\\d+)/(\\d+)")
 fun strongEtag(value: String?): Boolean = value!=null && value.startsWith("\"") && value.endsWith("\"") && !value.startsWith("W/") && !value.contains('\n') && !value.contains('\r')
 fun decide(localBytes: Long, savedEtag: String?, responseCode: Int, etag: String?, contentRange: String?, contentLength: Long?, expectedTotal: Long?): Decision {
  if(localBytes<0) return Decision.REJECT
  if(responseCode==200) return Decision.RESTART
  if(responseCode!=206 || !strongEtag(savedEtag) || savedEtag!=etag) return Decision.REJECT
  val match=range.matchEntire(contentRange ?: "") ?: return Decision.REJECT
  val start=match.groupValues[1].toLongOrNull() ?: return Decision.REJECT
  val end=match.groupValues[2].toLongOrNull() ?: return Decision.REJECT
  val total=match.groupValues[3].toLongOrNull() ?: return Decision.REJECT
  if(start!=localBytes || end<start || total<=end) return Decision.REJECT
  if(expectedTotal!=null && expectedTotal!=total) return Decision.REJECT
  if(contentLength!=null && contentLength!=end-start+1) return Decision.REJECT
  return Decision.APPEND
 }
}