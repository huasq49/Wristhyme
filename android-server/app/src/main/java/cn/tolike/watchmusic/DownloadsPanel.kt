package cn.tolike.watchmusic

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*

@Composable
fun DownloadsPanel(service: DownloadService?,modifier: Modifier=Modifier,onPlay:(List<DownloadTask>,DownloadTask)->Unit={_,_->}) {
 if(service==null) { Text("下载服务未连接",modifier); return }
 val tasks by service.queue.tasks.collectAsState()
 var message by remember { mutableStateOf("") }
 var busy by remember { mutableStateOf(false) }
 var confirm by remember { mutableStateOf<Pair<DownloadTask,Boolean>?>(null) }
 val scope=rememberCoroutineScope()
 fun act(block: suspend ()->Unit) {
  if(busy) return
  busy=true
  scope.launch { try { block(); message="" } catch(e: CancellationException) { throw e } catch(e: Exception) { message=e.message ?: "操作失败" } finally { busy=false } }
 }
 var menuId by remember { mutableStateOf<String?>(null) }
 val playable=completedDownloads(tasks)
 Column(modifier) {
  Row {
   AppButton(enabled=playable.isNotEmpty(),onClick={onPlay(playable,playable.first())}){Text("播放全部 · ${playable.size}")}
  }
  Text("已完成歌曲组成离线播放列表；未完成任务点开管理。",style=MaterialTheme.typography.labelSmall)
  if(message.isNotBlank()) Text(message,color=MaterialTheme.colorScheme.error)
  LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)) {
   if(tasks.isEmpty())item{Text("暂无下载，在歌曲更多菜单中添加")}
   items(tasks,key={it.id}) { task ->
    val state=when(task.state){ DownloadState.QUEUED->"等待下载";DownloadState.RESOLVING->"解析中";DownloadState.RUNNING->"下载中";DownloadState.PAUSED->"已暂停";DownloadState.FAILED->"下载失败";DownloadState.COMPLETE->"已完成" }
    TrackRow(Track(task.id,task.name,task.artist,"offline"),{
     if(task.state==DownloadState.COMPLETE)onPlay(playable,task)else menuId=task.id
    },{menuId=task.id},"$state · ${task.bytes/1024} KB"+(task.total?.takeIf{it>0}?.let{" · ${task.bytes*100/it}%"} ?: ""),modifier=if(LocalDeviceMode.current==DeviceMode.WATCH)Modifier else Modifier.animateItem())
   }
  }
 }
 tasks.find{it.id==menuId}?.let{task->AlertDialog(onDismissRequest={menuId=null},title={Text(task.name)},text={Column{
  if(task.error.isNotBlank())Text(task.error,style=MaterialTheme.typography.bodySmall)
  if(task.state==DownloadState.COMPLETE)AppButton(onClick={onPlay(playable,task);menuId=null}){Text("从这首开始离线播放")}
  if(task.state==DownloadState.RUNNING || task.state==DownloadState.RESOLVING)AppButton(enabled=!busy,onClick={act{service.queue.pause(task.id)};menuId=null}){Text("暂停")}
  else if(task.state!=DownloadState.COMPLETE)AppButton(enabled=!busy,onClick={act{service.queue.start(task.id)};menuId=null}){Text("开始 / 继续")}
  if(task.state==DownloadState.FAILED || task.state==DownloadState.PAUSED)AppButton(enabled=!busy,onClick={confirm=task to true;menuId=null}){Text("重新下载")}
  AppButton(enabled=!busy,onClick={confirm=task to false;menuId=null}){Text("删除")}
  Text("卸载应用将删除文件；不支持可靠续传时需确认重下。",style=MaterialTheme.typography.labelSmall)
 }},confirmButton={AppButton(onClick={menuId=null}){ActionLabel("关闭",R.drawable.ic_close)}})}
 confirm?.let { (task,restart) -> AlertDialog(onDismissRequest={confirm=null},title={Text(if(restart)"重新下载？" else "删除下载？")},text={Text(if(restart)"放弃该任务的断点进度，重新获取音频。" else "删除该任务及本应用保存的对应音频，不删除歌单。")},confirmButton={AppButton(onClick={confirm=null;act { if(restart) service.queue.start(task.id,true) else service.queue.delete(task.id) }}) { Text("确认") }},dismissButton={AppButton(onClick={confirm=null}) { Text("取消") }}) }
}