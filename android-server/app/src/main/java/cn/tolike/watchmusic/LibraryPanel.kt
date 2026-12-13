package cn.tolike.watchmusic

import android.app.Application
import android.util.Base64
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.json.JSONObject

class LibraryModel(app: Application): AndroidViewModel(app) {
 private val store=PlaylistStore(app)
 var lists by mutableStateOf(emptyList<SavedPlaylist>()); private set
 var busy by mutableStateOf(false); private set
 var status by mutableStateOf(""); private set
 init { run { } }
 private fun run(action: () -> Unit) {
  if(busy) return
  busy=true
  viewModelScope.launch {
   try { lists=withContext(Dispatchers.IO) { action(); store.read() }; status="已保存于本机" }
   catch(e: CancellationException) { throw e }
   catch(e: Exception) { status="操作失败：${e.message ?: "存储异常"}" }
   finally { busy=false }
  }
 }
 fun importFile(uri: android.net.Uri) = run {
  val resolver=getApplication<Application>().contentResolver
  val raw=resolver.openInputStream(uri)?.use { input ->
   val output=java.io.ByteArrayOutputStream(); val buffer=ByteArray(8192)
   while(true) { val n=input.read(buffer); if(n<0) break; require(output.size()+n<=4*1024*1024) { "文件超过4MB" }; output.write(buffer,0,n) }
   output.toString("UTF-8")
  } ?: error("无法读取文件")
  store.importJson(if(raw.trimStart().startsWith("[")) LegacyPlaylists.convert(raw) else raw)
 }
 fun exportFile(uri: android.net.Uri) = run {
  val raw=store.exportJson()
  getApplication<Application>().contentResolver.openOutputStream(uri,"wt")?.use { it.write(raw.toByteArray(Charsets.UTF_8)) } ?: error("无法写入文件")
 }
 fun refresh() = run { }
 fun create(name: String) = run { store.create(name) }
 fun rename(id: String,name: String) = run { store.rename(id,name) }
 fun delete(id: String) = run { store.delete(id) }
 fun remove(id: String,t: SavedTrack) = run { store.remove(id,t.source,t.sourceId) }
 fun add(id: String,t: Track) = run {
  require(t.ref.isNotBlank() && t.ref.length<=12000) { "缺少有效歌曲引用" }
  // Extract identity for local deduplication only. Server verifies the signature on restore.
  val payload=JSONObject(String(Base64.decode(t.ref.substringBefore('.'),Base64.URL_SAFE or Base64.NO_WRAP),Charsets.UTF_8))
  require(payload.getString("source")==t.source)
  store.add(id,SavedTrack(t.source,payload.getString("id"),t.name,t.artist,t.ref))
 }
 fun move(id:String,t:SavedTrack,to:Int)=run{store.editTracks(id){PlaylistEdits.move(it,t.source,t.sourceId,to)}}
 fun sort(id:String,order:PlaylistOrder)=run{store.editTracks(id){PlaylistEdits.sort(it,order)}}
 fun clear(id:String)=run{store.editTracks(id){emptyList()}}
 fun duplicate(id:String,name:String)=run{store.duplicate(id,name)}
 fun createFrom(name:String,tracks:List<Track>)=run{
  val saved=tracks.mapNotNull{t->
   if(t.ref.isBlank())null else {
    require(t.ref.length<=12000)
    val p=JSONObject(String(Base64.decode(t.ref.substringBefore('.'),Base64.URL_SAFE or Base64.NO_WRAP),Charsets.UTF_8))
    require(p.getString("source")==t.source)
    SavedTrack(t.source,p.getString("id"),t.name,t.artist,t.ref)
   }
  }
  require(saved.isNotEmpty()){"没有可保存的在线歌曲"}
  store.createWithTracks(name,saved)
 }
}
@Composable
fun LibraryPanel(candidate: Track?, onPlay: (List<SavedTrack>,SavedTrack)->Unit, modifier: Modifier=Modifier, model: LibraryModel=viewModel(),initialId:String?=null) {
 val importer=androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri -> if(uri!=null) model.importFile(uri) }
 val exporter=androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")) { uri -> if(uri!=null) model.exportFile(uri) }
 var name by remember { mutableStateOf("") }
 var selected by androidx.compose.runtime.saveable.rememberSaveable(initialId) { mutableStateOf(initialId) }
 var deletion by remember { mutableStateOf<SavedPlaylist?>(null) }
 var listMenu by remember { mutableStateOf<SavedPlaylist?>(null) }
 var trackMenu by remember { mutableStateOf<SavedTrack?>(null) }
 var editing by remember { mutableStateOf(false) }
 var clearing by remember { mutableStateOf<SavedPlaylist?>(null) }
 val list=model.lists.find { it.id==selected }
 androidx.activity.compose.BackHandler(selected!=null){selected=null}
 LaunchedEffect(Unit){model.refresh()}
 Column(modifier) {
  Row {
   if(list==null) {
    AppButton(onClick={name="";editing=true}){ActionLabel("新建",R.drawable.ic_plus)}
    AppButton(enabled=!model.busy,onClick={importer.launch(arrayOf("application/json","text/plain"))}) { ActionLabel("导入",R.drawable.ic_folder) }
    AppButton(enabled=!model.busy,onClick={exporter.launch("Wristhyme-playlists.json")}) { ActionLabel("导出",R.drawable.ic_download) }
   } else {
    AppButton(onClick={selected=null}){Text("歌单列表")}
    AppButton(enabled=list.tracks.isNotEmpty(),onClick={onPlay(list.tracks,list.tracks.first())}){Text("播放全部 · ${list.tracks.size}")}
   }
  }
  if(list!=null){
   Text(list.name,style=MaterialTheme.typography.titleMedium)
   TextButton(onClick={listMenu=list}){Text("管理歌单")}
   if(candidate?.ref?.isNotBlank()==true)TextButton(onClick={model.add(list.id,candidate)},enabled=!model.busy){Text("添加：${candidate.name}",maxLines=1)}
  }
  if(model.status.startsWith("操作失败"))Text(model.status,style=MaterialTheme.typography.labelSmall)
  MotionPage(list,Modifier.weight(1f).fillMaxWidth()){shownList->
   LazyColumn(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(8.dp)) {
   if(shownList==null) {
    if(model.lists.isEmpty())item{Text("还没有歌单，先收藏歌曲或新建歌单")}
    items(model.lists,key={it.id}) { p ->
     TrackRow(Track(p.id,p.name,"${p.tracks.size} 首 · 播放列表","playlist"),{selected=p.id},{listMenu=p},modifier=if(LocalDeviceMode.current==DeviceMode.WATCH)Modifier else Modifier.animateItem())
    }
   } else {
    if(shownList.tracks.isEmpty())item{Text("歌单为空，在歌曲更多菜单中添加")}
    items(shownList.tracks,key={it.source+":"+it.sourceId}) { t ->
     TrackRow(t.asTrack(),{onPlay(shownList.tracks,t)},{trackMenu=t},modifier=if(LocalDeviceMode.current==DeviceMode.WATCH)Modifier else Modifier.animateItem())
    }
   }
  }
 }
 }
 listMenu?.let { p -> AlertDialog(onDismissRequest={listMenu=null},title={Text(p.name)},text={Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())){
  AppButton(enabled=p.tracks.isNotEmpty(),onClick={onPlay(p.tracks,p.tracks.first());listMenu=null}){Text("播放全部")}
  if(candidate!=null && candidate.ref.isNotBlank())AppButton(enabled=!model.busy,onClick={model.add(p.id,candidate);listMenu=null}){Text("添加所选歌曲")}
  AppButton(onClick={selected=p.id;name=p.name;editing=true;listMenu=null}){Text("重命名")}
  AppButton(enabled=!model.busy,onClick={model.duplicate(p.id,(p.name.take(47)+" 副本"));listMenu=null}){Text("复制歌单")}
  PlaylistOrder.entries.forEach{order->TextButton(enabled=!model.busy && p.tracks.size>1,onClick={model.sort(p.id,order);listMenu=null}){Text(order.title)}}
  TextButton(enabled=!model.busy && p.tracks.isNotEmpty(),onClick={clearing=p;listMenu=null}){Text("清空歌曲")}
  AppButton(onClick={deletion=p;listMenu=null}){Text("删除歌单")}
 }},confirmButton={AppButton(onClick={listMenu=null}){ActionLabel("关闭",R.drawable.ic_close)}}) }
 trackMenu?.let { t -> AlertDialog(onDismissRequest={trackMenu=null},title={Text(t.name)},text={Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())){
  AppButton(onClick={list?.let{onPlay(it.tracks,t)};trackMenu=null}){Text("从这首开始播放")}
  AppButton(enabled=!model.busy,onClick={list?.let{model.remove(it.id,t)};trackMenu=null}){Text("移出歌单")}
  val index=list?.tracks?.indexOfFirst{it.source==t.source && it.sourceId==t.sourceId} ?: -1
  AppButton(enabled=!model.busy && index>0,onClick={list?.let{model.move(it.id,t,index-1)};trackMenu=null}){Text("上移")}
  AppButton(enabled=!model.busy && index>=0 && index<(list?.tracks?.lastIndex ?: -1),onClick={list?.let{model.move(it.id,t,index+1)};trackMenu=null}){Text("下移")}
 }},confirmButton={AppButton(onClick={trackMenu=null}){ActionLabel("关闭",R.drawable.ic_close)}}) }
 if(editing)AlertDialog(onDismissRequest={editing=false},title={Text(if(list==null)"新建歌单" else "重命名")},text={OutlinedTextField(name,{name=it.take(50)},singleLine=true,label={Text("歌单名称")})},confirmButton={AppButton(enabled=!model.busy && name.isNotBlank(),onClick={if(list==null)model.create(name)else model.rename(list.id,name);editing=false}){Text("保存")}},dismissButton={AppButton(onClick={editing=false}){Text("取消")}})
 deletion?.let { p -> AlertDialog(onDismissRequest={deletion=null},title={Text("删除 ${p.name}？")},text={Text("仅删除本机歌单，不删除已下载音频。")},confirmButton={AppButton(enabled=!model.busy,onClick={model.delete(p.id);if(selected==p.id)selected=null;deletion=null}) { Text("删除") }},dismissButton={AppButton(onClick={deletion=null}) { Text("保留") }}) }
 clearing?.let{p->AlertDialog(onDismissRequest={clearing=null},title={Text("清空 ${p.name}？")},text={Text("只移除歌单中的歌曲，不删除下载音频。")},confirmButton={TextButton(enabled=!model.busy,onClick={model.clear(p.id);clearing=null}){Text("清空")}},dismissButton={TextButton(onClick={clearing=null}){Text("取消")}})}
}
