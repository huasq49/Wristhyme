package cn.tolike.watchmusic

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class SavedTrack(val source: String, val sourceId: String, val name: String, val artist: String, val signedRef: String)
data class SavedPlaylist(val id: String, val name: String, val tracks: List<SavedTrack>)
/** Small local library with atomic replacement. No expiring playback key is persisted as an identity.
 * Call on Dispatchers.IO. Malformed storage is reported, never silently overwritten with an empty list.
 */
class PlaylistStore(context: Context) {
 private val file=AtomicFile(File(context.filesDir,"wristhyme-playlists-v1.json"))
 fun read(): List<SavedPlaylist> = synchronized(LOCK) {
  if(!file.baseFile.exists() && !File(file.baseFile.path+".bak").exists()) return@synchronized emptyList()
  val bytes=file.openRead().use { input ->
   val output=java.io.ByteArrayOutputStream(); val buffer=ByteArray(8192)
   while(true) { val n=input.read(buffer); if(n<0) break; require(output.size()+n<=4*1024*1024) { "歌单文件过大" }; output.write(buffer,0,n) }
   output.toByteArray()
  }
  decode(String(bytes,Charsets.UTF_8))
 }
 fun create(name: String): SavedPlaylist = synchronized(LOCK) {
  val current=read(); require(current.size<20) { "最多20个歌单" }
  val list=SavedPlaylist(UUID.randomUUID().toString(),name.trim(),emptyList())
  write(current+list); list
 }
 fun rename(id: String,name: String) = synchronized(LOCK) { val lists=read(); require(lists.any { it.id==id }); write(lists.map { if(it.id==id) it.copy(name=name.trim()) else it }) }
 fun delete(id: String) = synchronized(LOCK) { write(read().filterNot { it.id==id }) }
 fun add(id: String,track: SavedTrack) = synchronized(LOCK) {
  val lists=read(); require(lists.any { it.id==id })
  write(lists.map { list -> if(list.id!=id)list else list.copy(tracks=PlaylistEdits.add(list.tracks,track)) })
 }
 fun remove(id: String,source: String,sourceId: String) = synchronized(LOCK) {
  write(read().map { if(it.id==id) it.copy(tracks=it.tracks.filterNot { t -> t.source==source && t.sourceId==sourceId }) else it })
 }
 fun editTracks(id:String,edit:(List<SavedTrack>)->List<SavedTrack>) = synchronized(LOCK) {
  val lists=read();require(lists.any{it.id==id}){"歌单不存在"}
  write(lists.map{if(it.id==id)it.copy(tracks=edit(it.tracks))else it})
 }
 fun duplicate(id:String,name:String) = synchronized(LOCK) {
  val lists=read();val old=lists.first{it.id==id}
  write(lists+old.copy(id=UUID.randomUUID().toString(),name=name.trim()))
 }
 fun favorite(track:SavedTrack):Boolean = synchronized(LOCK) {
  val lists=read();val old=lists.firstOrNull{it.name=="我喜欢"}
  val list=old ?: SavedPlaylist(UUID.randomUUID().toString(),"我喜欢",emptyList())
  val exists=list.tracks.any{it.source==track.source && it.sourceId==track.sourceId}
  val edited=list.copy(tracks=if(exists)list.tracks.filterNot{it.source==track.source && it.sourceId==track.sourceId}else PlaylistEdits.add(list.tracks,track))
  write(if(old==null)lists+edited else lists.map{if(it.id==old.id)edited else it});!exists
 }
 fun createWithTracks(name:String,tracks:List<SavedTrack>) = synchronized(LOCK) {
  val lists=read();val playlist=SavedPlaylist(UUID.randomUUID().toString(),name.trim(),PlaylistEdits.unique(tracks))
  write(lists+playlist)
 }
 fun exportJson(): String = synchronized(LOCK) { encode(read()).toString() }
 /** Imports only this schema. Legacy browser exports require an explicit migration adapter. */
 fun importJson(raw: String) = synchronized(LOCK) {
  require(raw.length<=4*1024*1024)
  val incoming=decode(raw).map { it.copy(id=UUID.randomUUID().toString(),tracks=PlaylistEdits.unique(it.tracks)) }
  write(read()+incoming)
 }
 private fun write(lists: List<SavedPlaylist>) {
  val bytes=encode(lists).toString().toByteArray(Charsets.UTF_8)
  require(bytes.size<=4*1024*1024)
  val stream=file.startWrite()
  try { stream.write(bytes); file.finishWrite(stream) } catch(e: Exception) { file.failWrite(stream); throw e }
 }
 companion object {
  private val LOCK=Any()
  private fun validate(lists: List<SavedPlaylist>) {
   require(lists.size<=20 && lists.map { it.id }.distinct().size==lists.size)
   lists.forEach { list ->
    require(list.id.isNotBlank() && list.id.length<=100 && list.name.isNotBlank() && list.name.length<=50 && list.tracks.size<=500)
    list.tracks.forEach { t -> require(t.source.matches(Regex("[a-z0-9_]{1,32}")) && t.sourceId.isNotBlank() && t.sourceId.length<=256 && t.name.length<=512 && t.artist.length<=512 && t.signedRef.length<=16384) }
   }
  }
  fun encode(lists: List<SavedPlaylist>): JSONObject {
   validate(lists)
   return JSONObject().put("schema",1).put("playlists",JSONArray().apply { lists.forEach { list ->
    put(JSONObject().put("id",list.id).put("name",list.name).put("tracks",JSONArray().apply { list.tracks.forEach { t ->
     put(JSONObject().put("source",t.source).put("sourceId",t.sourceId).put("name",t.name).put("artist",t.artist).put("signedRef",t.signedRef))
    } }))
   } })
  }
  fun decode(raw: String): List<SavedPlaylist> {
   require(raw.length<=4*1024*1024)
   val root=JSONObject(raw); require(root.getInt("schema")==1)
   val array=root.getJSONArray("playlists"); require(array.length()<=20)
   return (0 until array.length()).map { index ->
    val list=array.getJSONObject(index); val tracks=list.getJSONArray("tracks"); require(tracks.length()<=500)
    SavedPlaylist(list.getString("id"),list.getString("name"),(0 until tracks.length()).map { i ->
     val t=tracks.getJSONObject(i); SavedTrack(t.getString("source"),t.getString("sourceId"),t.getString("name"),t.getString("artist"),t.optString("signedRef"))
    }).let{it.copy(tracks=PlaylistEdits.unique(it.tracks))}
   }.also { validate(it) }
  }
 }
}
