package cn.tolike.watchmusic

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.security.MessageDigest

/** Private bounded cache; local content is never sent to the music gateway. */
class LyricStore(context:Context) {
 private val dir=File(context.filesDir,"lyrics-v1")
 private val prefs=context.getSharedPreferences("lyric-calibration-v1",Context.MODE_PRIVATE)
 fun id(track:Track):String {
  val identity=if(track.uri.isNotBlank())track.uri else track.ref.substringBefore('.').ifBlank{track.source+":"+track.key}
  return MessageDigest.getInstance("SHA-256").digest(identity.toByteArray()).joinToString(""){"%02x".format(it)}
 }
 fun read(track:Track):String?=synchronized(LOCK) {
  val file=AtomicFile(File(dir,id(track)+".lrc"))
  if(!file.baseFile.exists() && !File(file.baseFile.path+".bak").exists())null
  else file.openRead().use{input->val raw=input.readBytesBounded();raw.toString(Charsets.UTF_8)}
 }
 fun write(track:Track,raw:String)=synchronized(LOCK) {
  val bytes=raw.toByteArray(Charsets.UTF_8);require(bytes.size<=MAX_BYTES){"歌词文件超过256KB"}
  dir.mkdirs();val file=AtomicFile(File(dir,id(track)+".lrc"));val out=file.startWrite()
  try{out.write(bytes);file.finishWrite(out)}catch(e:Exception){file.failWrite(out);throw e}
  dir.listFiles()?.filter{it.extension=="lrc"}?.sortedByDescending{it.lastModified()}?.drop(200)?.forEach{it.delete()}
 }
 fun delay(track:Track)=prefs.getLong(id(track),0L).coerceIn(-10000L,10000L)
 fun delay(track:Track,value:Long){prefs.edit().putLong(id(track),value.coerceIn(-10000L,10000L)).apply()}
 companion object {
  const val MAX_BYTES=256*1024
  private val LOCK=Any()
  fun java.io.InputStream.readBytesBounded():ByteArray {
   val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(8192)
   while(true){val n=read(buffer);if(n<0)break;require(out.size()+n<=MAX_BYTES){"歌词文件超过256KB"};out.write(buffer,0,n)}
   return out.toByteArray()
  }
 }
}
