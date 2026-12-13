package cn.tolike.watchmusic

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

enum class DownloadState { QUEUED, RESOLVING, RUNNING, PAUSED, FAILED, COMPLETE }
data class DownloadTask(
 val id: String, val ref: String, val name: String, val artist: String,
 val state: DownloadState = DownloadState.QUEUED,
 val bytes: Long = 0, val total: Long? = null, val etag: String? = null,
 val error: String = "", val plugin: String = "", val quality: String = "128k"
)
/** One queue owner per process. All calls must run on IO; no paths are accepted from imported data. */
class DownloadTaskStore(context: Context) {
 private val root=File(context.filesDir,"native-downloads")
 private val metadata=AtomicFile(File(context.filesDir,"native-downloads-v1.json"))
 private fun validateId(id: String) { require(UUID.fromString(id).toString()==id) }
 fun partial(id: String): File { validateId(id); return File(root,"$id.part") }
 fun completed(id: String): File { validateId(id); return File(root,"$id.audio") }
 @Synchronized fun read(): List<DownloadTask> {
  if(!metadata.baseFile.exists() && !File(metadata.baseFile.path+".bak").exists()) return emptyList()
  val raw=metadata.openRead().use { input ->
   val out=java.io.ByteArrayOutputStream(); val buffer=ByteArray(8192)
   while(true) { val n=input.read(buffer); if(n<0) break; require(out.size()+n<=8*1024*1024); out.write(buffer,0,n) }
   out.toString("UTF-8")
  }
  val data=JSONObject(raw); require(data.getInt("schema")==1)
  val tasks=data.getJSONArray("tasks"); require(tasks.length()<=200)
  return (0 until tasks.length()).map { i ->
   val t=tasks.getJSONObject(i)
   DownloadTask(t.getString("id"),t.getString("ref"),t.getString("name"),t.getString("artist"),DownloadState.valueOf(t.getString("state")),t.getLong("bytes"),if(t.isNull("total")) null else t.getLong("total"),if(t.isNull("etag")) null else t.getString("etag"),t.optString("error"),t.optString("plugin"),t.optString("quality","128k"))
  }.also { validate(it) }
 }
 private fun validate(tasks: List<DownloadTask>) {
  require(tasks.size<=200 && tasks.map { it.id }.distinct().size==tasks.size)
  tasks.forEach { t ->
   validateId(t.id); require(t.ref.length in 1..12000 && t.name.length<=512 && t.artist.length<=512 && t.error.length<=1024)
   require(t.bytes>=0 && (t.total==null || t.total>=t.bytes))
   require(t.etag==null || ResumePolicy.strongEtag(t.etag))
  }
 }
 @Synchronized fun save(tasks: List<DownloadTask>) {
  validate(tasks)
  val array=JSONArray()
  tasks.forEach { t -> array.put(JSONObject().put("id",t.id).put("ref",t.ref).put("name",t.name).put("artist",t.artist).put("state",t.state.name).put("bytes",t.bytes).put("total",t.total ?: JSONObject.NULL).put("etag",t.etag ?: JSONObject.NULL).put("error",t.error).put("plugin",t.plugin).put("quality",t.quality)) }
  val bytes=JSONObject().put("schema",1).put("tasks",array).toString().toByteArray(Charsets.UTF_8)
  require(bytes.size<=8*1024*1024)
  val stream=metadata.startWrite()
  try { stream.write(bytes); metadata.finishWrite(stream) } catch(e: Exception) { metadata.failWrite(stream); throw e }
 }
 /** Only call at startup, before any worker starts. Never truncate a crash-recovered partial. */
 @Synchronized fun recover(): List<DownloadTask> {
  val recovered=read().map { t ->
   if(t.state!=DownloadState.COMPLETE && t.total!=null && t.bytes==t.total && completed(t.id).isFile && completed(t.id).length()==t.bytes) {
    t.copy(state=DownloadState.COMPLETE,error="")
   } else if(t.state==DownloadState.COMPLETE) {
    if(completed(t.id).isFile && completed(t.id).length()==t.bytes) t else t.copy(state=DownloadState.FAILED,error="已完成文件丢失或长度变化")
   } else {
    val length=partial(t.id).length()
    val consistent=length==t.bytes
    t.copy(state=DownloadState.PAUSED,bytes=length,total=t.total?.takeIf { it>=length },etag=if(consistent) t.etag else null,error=if(consistent) "等待手动继续" else "文件与检查点不一致，需确认重新下载")
   }
  }
  save(recovered); return recovered
 }
 /** Queue owner must first await worker termination. Rename precedes completed metadata. */
 @Synchronized fun finish(id: String,checkpoint: ResumableTransfer.Checkpoint) {
  val tasks=read(); val task=tasks.single { it.id==id }
  require(checkpoint.total!=null && checkpoint.bytes==checkpoint.total && partial(id).length()==checkpoint.bytes)
  check(!completed(id).exists() && partial(id).renameTo(completed(id))) { "完成文件重命名失败" }
  save(tasks.map { if(it.id==id) task.copy(state=DownloadState.COMPLETE,bytes=checkpoint.bytes,total=checkpoint.total,etag=checkpoint.etag,error="") else it })
 }
}