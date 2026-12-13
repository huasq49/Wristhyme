package cn.tolike.watchmusic

import android.content.Context
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

/** Single active transfer. A foreground-service owner must hold this object and close it on shutdown.
 * Public suspend methods may be invoked from the main thread; disk/network work runs on IO.
 */
class DownloadQueue(context: Context) {
 private val store=DownloadTaskStore(context.applicationContext)
 private val api=MusicApi(context)
 private val deviceIdentity=DeviceIdentity(context)
 private val scope=CoroutineScope(SupervisorJob()+Dispatchers.IO)
 private val lock=Mutex()
 private val mutable=MutableStateFlow<List<DownloadTask>>(emptyList())
 val tasks=mutable.asStateFlow()
 private var initialized=false
 private var activeId: String?=null
 private var transfer: ResumableTransfer?=null
 private var worker: Job?=null
 private var closing=false
 private var pauseRequested=false
 private suspend fun initialize() { if(!initialized) { mutable.value=store.recover(); initialized=true } }
 private fun persist(list: List<DownloadTask>) { store.save(list); mutable.value=list }
 suspend fun load()=withContext(Dispatchers.IO) { lock.withLock { initialize() } }
 suspend fun enqueue(track: Track): String=withContext(Dispatchers.IO) {
  lock.withLock {
   check(!closing); initialize(); require(track.ref.isNotBlank())
   val existing=mutable.value.find { it.ref==track.ref && it.state!=DownloadState.COMPLETE }
   if(existing!=null) return@withLock existing.id
   val task=DownloadTask(UUID.randomUUID().toString(),track.ref,track.name,track.artist,plugin="",quality="128k")
   persist(mutable.value+task); task.id
  }
 }
 suspend fun start(id: String,restartConfirmed: Boolean=false)=withContext(Dispatchers.IO) {
  lock.withLock {
   check(!closing); initialize(); check(activeId==null) { "请先暂停当前下载" }
   val task=mutable.value.single { it.id==id }; check(task.state!=DownloadState.COMPLETE)
   persist(mutable.value.map { if(it.id==id) it.copy(state=DownloadState.RESOLVING,error="") else it })
   val engine=ResumableTransfer { url->deviceIdentity.headers(url) }; transfer=engine; activeId=id; pauseRequested=false
   worker=scope.launch {
    try {
     val fresh=api.restore(task.ref)
     lock.withLock { persist(mutable.value.map { if(it.id==id) it.copy(state=DownloadState.RUNNING) else it }) }
     store.partial(id).parentFile?.mkdirs()
      val previous=ResumableTransfer.Checkpoint(task.bytes,task.etag,task.total)
     try { java.io.File(store.completed(id).path+".lrc").writeText(api.lyrics(fresh)) } catch(e:Exception) { }
      val result=engine.transfer(api.resolve(fresh),store.partial(id),previous,restartConfirmed) { checkpoint ->
      // Serializes checkpoints with task edits without allowing two owners to rewrite the index.
      runBlocking { lock.withLock {
       persist(mutable.value.map { if(it.id==id) it.copy(bytes=checkpoint.bytes,total=checkpoint.total,etag=checkpoint.etag) else it })
      } }
     }
     lock.withLock {
      when(result) {
       is ResumableTransfer.Result.Complete -> { store.finish(id,result.checkpoint); mutable.value=store.read() }
       is ResumableTransfer.Result.Paused -> persist(mutable.value.map { if(it.id==id) it.copy(state=DownloadState.PAUSED) else it })
      }
     }
    } catch(e: Exception) {
     withContext(NonCancellable) { lock.withLock {
      persist(mutable.value.map { if(it.id==id) it.copy(state=if(pauseRequested) DownloadState.PAUSED else DownloadState.FAILED,error=if(pauseRequested) "" else (e.message ?: "下载失败").take(1024)) else it })
     } }
    } finally {
     withContext(NonCancellable) { lock.withLock { activeId=null; transfer=null; worker=null } }
    }
   }
  }
 }
 suspend fun pause(id: String) {
  val job=lock.withLock { if(activeId!=id) return; pauseRequested=true; transfer?.pause(); worker }
  // Do not cancel the worker: let it fsync and commit its final checkpoint first.
  job?.join()
 }
 suspend fun delete(id: String)=withContext(Dispatchers.IO) {
  pause(id)
  lock.withLock {
   initialize(); check(activeId!=id)
   val remaining=mutable.value.filterNot { it.id==id }
   check(!store.partial(id).exists() || store.partial(id).delete()) { "临时文件删除失败" }
   check(!store.completed(id).exists() || store.completed(id).delete()) { "音频删除失败" }
   java.io.File(store.completed(id).path+".lrc").delete()
    persist(remaining)
  }
 }
 suspend fun close() {
  val id=lock.withLock { closing=true; activeId }
  if(id!=null) pause(id)
  scope.cancel()
 }
}
