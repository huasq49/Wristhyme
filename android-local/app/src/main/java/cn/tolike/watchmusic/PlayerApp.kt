package cn.tolike.watchmusic

import android.net.Uri
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.*
import androidx.media3.session.MediaController
import kotlinx.coroutines.*

@Composable
fun PlayerApp(player:MediaController?,downloads:DownloadService?,error:String,model:AppModel=viewModel(),experience:ExperienceModel=viewModel(),browse:PhoneBrowseModel=viewModel(),library:LibraryModel=viewModel()) {
 val context=LocalContext.current
 val scope=rememberCoroutineScope()
 val focus=LocalFocusManager.current
 val pager=rememberPagerState(pageCount={3})
 val tab=pager.currentPage
 var navigationJob by remember{mutableStateOf<Job?>(null)}
 fun goTab(index:Int){focus.clearFocus();navigationJob?.cancel();navigationJob=scope.launch{if(BuildConfig.WATCH_BUILD)pager.scrollToPage(index)else pager.animateScrollToPage(index)}}
 val watch=BuildConfig.WATCH_BUILD
 LaunchedEffect(Unit){if(watch)CoverLoader.clear()}
 LaunchedEffect(player){model.syncArtwork(player)}
 LaunchedEffect(pager.currentPage){focus.clearFocus()}
 var page by rememberSaveable{mutableStateOf("")}
 fun navigateBack(){page=if(page=="recommendSongs")"recommend" else ""}
 var query by rememberSaveable{mutableStateOf("")}
 var source by rememberSaveable{mutableStateOf("netease")}
 var sourceMenu by remember{mutableStateOf(false)}
 var actions by remember{mutableStateOf<Track?>(null)}
 var libraryCandidate by remember{mutableStateOf<Track?>(null)}
 var detail by remember{mutableStateOf<String?>(null)}
 var libraryId by rememberSaveable{mutableStateOf<String?>(null)}
 var saveTracks by remember{mutableStateOf(emptyList<Track>())}
 var saveName by remember{mutableStateOf("")}
 var lyricTarget by remember{mutableStateOf<Track?>(null)}
 val lyricPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->val t=lyricTarget;if(uri!=null && t!=null)model.attachLyrics(t,uri);lyricTarget=null}
 val playback by rememberPlaybackUi(player)
 val playing=playback.playing
 val pageStates=rememberSaveableStateHolder()
 val sources=model.sourceCatalog.associate{it.id to it.name}
 LaunchedEffect(model.sourceCatalog){source=AdminCatalog.select(source,model.sourceCatalog);if(model.catalogReady)browse.enforceSources(model.sourceCatalog.map{it.id}.toSet())}
 androidx.lifecycle.compose.LifecycleStartEffect(model){model.setForeground(true);onStopOrDispose{browse.cancelAll();model.setForeground(false)}}
 var statsDialog by remember{mutableStateOf(false)}
 val localPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->if(uri!=null)model.addLocal(uri)}
 val pluginPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()){uri->if(uri!=null)model.importPlugin(uri)}
 var importPluginDialog by rememberSaveable { mutableStateOf(false) }
 var pluginKeyDialog by remember { mutableStateOf(false) }
 var pluginKey by remember { mutableStateOf("") }
 LaunchedEffect(playback.id){if(playback.id.isNotBlank())model.transition(playback.id)}
 LaunchedEffect(page,tab){if(tab==0 || page=="library")model.refreshLists()}
 LaunchedEffect(library.lists){model.refreshLists()}
 BackHandler(page.isNotEmpty()){navigateBack()}
 val activeBrowse=when {page=="hotChart"->"chart";page=="recommend"->"recommend";page=="recommendSongs"->"playlist";page.isEmpty()&&tab==1->"search";else->""}
 DisposableEffect(activeBrowse){onDispose{if(activeBrowse.isNotEmpty())browse.cancel(activeBrowse)}}
 fun submitSearch(){focus.clearFocus();if(source.isNotBlank()&&model.sourceCatalog.any{it.id==source})browse.search(source,query)else model.message("请先刷新并选择已启用音源")}
 fun openRecommendationPlaylist(p:PhoneRecommendedList){browse.openPlaylist(p);page="recommendSongs"}

 fun download(t:Track){scope.launch{try{
  require(t.ref.isNotBlank()){ "此曲目无需网络下载" };val d=downloads ?: kotlin.error("下载服务连接中")
  androidx.core.content.ContextCompat.startForegroundService(context,android.content.Intent(context,DownloadService::class.java))
  val id=d.enqueue(t);try{d.queue.start(id)}catch(e:IllegalStateException){model.message("已加入下载列表，请稍后开始")};page="downloads"
 }catch(e:Exception){detail="下载失败：${e.message}"}}}
 CompositionLocalProvider(LocalDeviceMode provides experience.mode) {
 MaterialTheme(colorScheme=AppColors,shapes=Shapes(medium=RoundedCornerShape(18.dp),large=RoundedCornerShape(24.dp))){
  Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background){
    Column(Modifier.safeDrawingPadding().imePadding().padding(horizontal=if(watch)6.dp else 16.dp)){
    if((!watch || page.isNotEmpty()) && !(watch && page=="player"))Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
     if(page.isNotEmpty()){if(watch)SymbolButton("返回",R.drawable.ic_back,onClick={navigateBack()})else TextButton(onClick={navigateBack()}){Text("返回")}}
     if(page.isEmpty())Image(painterResource(R.drawable.ic_launcher),"Wristhyme",Modifier.padding(end=8.dp).size(26.dp))
     Text(if(page.isEmpty())"Wristhyme" else when(page){"hotChart"->browse.chart.title;"recommend"->browse.recommendations.title;"recommendSongs"->browse.playlist.title;"player"->"正在播放";"plugins"->"音源与插件";"library"->"收藏与歌单";"downloads"->"下载管理";"local"->"本地音乐";else->"播放队列"},style=MaterialTheme.typography.titleMedium,modifier=Modifier.weight(1f).padding(vertical=if(watch)2.dp else 10.dp))
     if(model.busy)CircularProgressIndicator(Modifier.size(18.dp),strokeWidth=2.dp)
    }
    if(!(watch && page=="player") && (error.isNotBlank() || (!watch && model.status.isNotBlank()) || (watch && model.status.contains("失败"))))TextButton(onClick={detail=error.ifBlank{model.status}},modifier=Modifier.fillMaxWidth()){Text(error.ifBlank{model.status},maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelSmall)}
    MotionPage(page,Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(if(watch)8.dp else 16.dp))) { route ->
     pageStates.SaveableStateProvider(route) {
      when(route){
       "hotChart"->PhoneBrowsePanel("chart",browse.chart,{browse.refresh("chart")},{browse.more("chart")},{browse.retry("chart")},{browse.cancel("chart")},{model.playList(browse.chart.songs,it.key,player)},{actions=it},{openRecommendationPlaylist(it)},Modifier.fillMaxSize())
       "recommend"->PhoneBrowsePanel("recommend",browse.recommendations,{browse.refresh("recommend")},{browse.more("recommend")},{browse.retry("recommend")},{browse.cancel("recommend")},{model.play(it,player)},{actions=it},{openRecommendationPlaylist(it)},Modifier.fillMaxSize())
       "recommendSongs"->PhoneBrowsePanel("playlist",browse.playlist,{browse.refresh("playlist")},{browse.more("playlist")},{browse.retry("playlist")},{browse.cancel("playlist")},{model.playList(browse.playlist.songs,it.key,player)},{actions=it},{openRecommendationPlaylist(it)},Modifier.fillMaxSize(),save={saveTracks=browse.playlist.songs;saveName=browse.playlist.title.take(50)})
      "player"->FullPlayer(model,player,playback,experience.wordLyricsEnabled,{page=""},{model.current?.let{model.favorite(it)}},{model.current?.let{download(it)}},{page="queue"},{model.current?.let{lyricTarget=it;lyricPicker.launch(arrayOf("text/*","application/octet-stream"))}})
      "library"->LibraryPanel(libraryCandidate,{tracks,t->model.playSavedList(tracks,t,player)},Modifier.fillMaxSize(),model=library,initialId=libraryId)
      "plugins"->LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp)){
       item{Text(LocalPlugins.BUILT_INS,style=MaterialTheme.typography.bodyMedium)}
       item{AppButton(selected=model.selectedPlugin.isBlank(),onClick={model.selectPlugin("")},modifier=Modifier.fillMaxWidth()){Text("自动 · 网易云 / Jamendo")}}
       items(model.suppliedPlugins,key={it}){name->
        AppButton(selected=model.selectedPlugin==name,onClick={model.selectPlugin(name)},modifier=Modifier.fillMaxWidth()){
         Text(name.removeSuffix(".js"),maxLines=2)
        }
        if(model.selectedPlugin==name && model.pluginNeedsKey(name)){
         TextButton(onClick={pluginKey="";pluginKeyDialog=true}){Text("配置该插件的 API 密钥")}
        }
       }
       item{AppButton(kind=ActionStyle.Primary,enabled=!model.pluginBusy,onClick={importPluginDialog=true},modifier=Modifier.fillMaxWidth()){Text(if(model.pluginImported)"更换 LX 插件" else "导入 LX 插件")}}
       if(model.pluginImported)item{AppButton(enabled=!model.pluginBusy,onClick={model.restoreBuiltInPlugins()},modifier=Modifier.fillMaxWidth()){Text("恢复内置音源")}}
       if(model.pluginBusy)item{LinearProgressIndicator(Modifier.fillMaxWidth());Text("正在处理插件…")}
       if(model.pluginStatus.isNotBlank())item{Text(model.pluginStatus,color=if(model.pluginStatus.startsWith("操作失败"))MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)}
      }
      "downloads"->DownloadsPanel(downloads,Modifier.fillMaxSize(),{tasks,t->
       scope.launch {
        val tracks=withContext(Dispatchers.IO){val store=DownloadTaskStore(context);tasks.mapNotNull { task ->
         val f=store.completed(task.id)
         if(f.isFile)Track(task.id,task.name,task.artist,"offline",uri=Uri.fromFile(f).toString()) else null
        }}
        if(tracks.none{it.key==t.id})model.message("本地文件已丢失，请重新下载")else model.playList(tracks,t.id,player)
       }
      })
      "local"->LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp)){
       item{AppButton(kind=ActionStyle.Primary,onClick={localPicker.launch(arrayOf("audio/*"))},modifier=Modifier.fillMaxWidth()){Text("选择本地音频")}}
       item{Text("只读取你选择的文件，不扫描或上传音乐库。",style=MaterialTheme.typography.bodySmall)}
       items(model.locals,key={it.uri}){t->TrackRow(t,{model.playList(model.locals,t.key,player)},{actions=t},modifier=if(watch)Modifier else Modifier.animateItem())}
      }
      "queue"->LazyColumn{
       item{PlaybackModeSetting(model,player)}
       if(model.queue.isNotEmpty())item{TextButton(onClick={detail="clear-queue"}){ActionLabel("清空队列",R.drawable.ic_close)}}
       if(model.queue.isEmpty())item{Text("队列为空，在歌曲更多菜单中添加")}
       itemsIndexed(model.queue,key={i,t->"$i:${t.key}"}){index,t->Column{
        Row(verticalAlignment=Alignment.CenterVertically){AppButton(onClick={model.selectQueue(index,player)},modifier=Modifier.weight(1f)){Text("${if(t.key==model.current?.key)"▶ " else ""}${index+1}. ${t.name}",maxLines=2)};IconButton(onClick={model.removeQueue(index,player)}){Icon(painterResource(R.drawable.ic_close),"移除")}}
        Row{TextButton(onClick={model.moveQueue(index,index-1,player)},enabled=index>0){Text("上移")};TextButton(onClick={model.moveQueue(index,index+1,player)},enabled=index<model.queue.lastIndex){Text("下移")}}
       }}
      }
      else->HorizontalPager(state=pager,modifier=Modifier.fillMaxSize(),key={it},verticalAlignment=Alignment.Top){mainPage->
       when(mainPage){
        0->LazyColumn(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(if(watch)0.dp else 10.dp)){
         item{Row(verticalAlignment=Alignment.CenterVertically){Text("听你喜欢",style=if(watch)MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall)}}
         if(!watch)item{AppButton(kind=ActionStyle.Primary,onClick={goTab(1)},modifier=Modifier.fillMaxWidth()){Text("搜索歌曲 / 视频音频")}}
          if(!watch){
           item("hot-chart-heading"){Text("热歌榜",style=MaterialTheme.typography.titleSmall)}
           HotChartContract.entries.filter{(id,_)->model.sourceCatalog.any{it.id==id}}.forEach{(id,name)->
            item("hot-chart:"+id){AppButton(kind=ActionStyle.Tonal,onClick={browse.hotChart(id);page="hotChart"},modifier=Modifier.fillMaxWidth()){Column(Modifier.fillMaxWidth()){Text(name);Text("官方公开榜单 · 点开加载10首",style=MaterialTheme.typography.labelSmall)}}}
           }
           item("recommend-heading"){Text("每日推荐歌单",style=MaterialTheme.typography.titleSmall)}
           listOf("qq" to "QQ音乐","netease" to "网易云").filter{(id,_)->model.sourceCatalog.any{it.id==id}}.forEach{(id,name)->
            item("recommend:"+id){AppButton(kind=ActionStyle.Tonal,onClick={browse.recommend(id);page="recommend"},modifier=Modifier.fillMaxWidth()){Column(Modifier.fillMaxWidth()){Text(name+" · 每日推荐歌单");Text("平台公开推荐 · 点开才加载",style=MaterialTheme.typography.labelSmall)}}}
           }
          }
          item{Text("收藏歌单",style=MaterialTheme.typography.titleSmall)}
         if(model.lists.isEmpty())item{Text("还没有歌单，收藏第一首喜欢的歌吧",style=MaterialTheme.typography.bodySmall)}
         items(model.lists.take(3),key={it.id}){list->AppButton(kind=ActionStyle.Tonal,onClick={libraryId=list.id;libraryCandidate=null;page="library"},modifier=Modifier.fillMaxWidth()){Text("${list.name} · ${list.tracks.size} 首")}}
         item{Text("最近播放",style=MaterialTheme.typography.titleSmall)}
         if(model.recent.isEmpty())item{Text("向左滑动，搜索喜欢的歌",style=MaterialTheme.typography.bodySmall)}
         items(model.recent,key={it.key}){t->TrackRow(t,{model.playList(model.recent,t.key,player)},{actions=t},modifier=if(watch)Modifier else Modifier.animateItem())}
        }
        1->Column(Modifier.fillMaxSize()){
         Row(horizontalArrangement=Arrangement.spacedBy(4.dp),verticalAlignment=Alignment.CenterVertically){OutlinedTextField(query,{query=it.take(100)},placeholder={Text(if(source=="bilibili")"视频 / UP主" else "歌曲 / 歌手",maxLines=1)},singleLine=true,shape=RoundedCornerShape(12.dp),colors=OutlinedTextFieldDefaults.colors(focusedContainerColor=MaterialTheme.colorScheme.surface,unfocusedContainerColor=MaterialTheme.colorScheme.surface,unfocusedBorderColor=MaterialTheme.colorScheme.outline),keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(imeAction=androidx.compose.ui.text.input.ImeAction.Search),keyboardActions=KeyboardActions(onSearch={submitSearch()}),modifier=Modifier.weight(1f));AppButton(kind=ActionStyle.Primary,onClick={submitSearch()},enabled=query.isNotBlank()){ActionLabel("搜索",R.drawable.ic_search)}}
         Row(verticalAlignment=Alignment.CenterVertically){Box{TextButton(onClick={sourceMenu=true}){Text((sources[source] ?: "暂无音源")+" ▾",maxLines=1)};DropdownMenu(sourceMenu,{sourceMenu=false}){DropdownMenuItem(text={Text("刷新音源目录")},onClick={model.refreshSources();sourceMenu=false});sources.forEach{(id,name)->DropdownMenuItem(text={Text(name)},onClick={source=id;browse.selectSource(id);sourceMenu=false})}}};if(model.busy)CircularProgressIndicator(Modifier.size(16.dp),strokeWidth=2.dp)}
         TextButton(onClick={model.refreshSources()},enabled=!model.catalogBusy){Text(model.catalogStatus,style=MaterialTheme.typography.labelSmall)}
          if(watch && model.status.isNotBlank())Text(model.status,maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelSmall,modifier=Modifier.padding(bottom=3.dp))
          PhoneBrowsePanel("search",browse.search,{browse.refresh("search")},{browse.more("search")},{browse.retry("search")},{browse.cancel("search")},{model.playList(browse.search.songs,it.key,player)},{actions=it},{openRecommendationPlaylist(it)},Modifier.weight(1f).fillMaxWidth())
        }
        else->LazyColumn(Modifier.fillMaxSize(),verticalArrangement=Arrangement.spacedBy(if(watch)3.dp else 10.dp)){
         item{Text("我的音乐",style=if(watch)MaterialTheme.typography.titleMedium else MaterialTheme.typography.headlineSmall)}
         item{Text("Wristhyme · ${experience.mode.title}",style=MaterialTheme.typography.labelSmall)}
item{WordLyricsSetting(experience)}
         item{PlaybackModeSetting(model,player)}
         item{AppButton(onClick={page="plugins"},modifier=Modifier.fillMaxWidth()){Text("本地解析插件")}}
          item{AppButton(onClick={statsDialog=true},enabled=!model.deviceBusy,modifier=Modifier.fillMaxWidth()){Text("匿名设备统计："+if(model.deviceEnabled)"已开启" else "已关闭")}}
          if(model.deviceStatus.isNotBlank())item{Text(model.deviceStatus,style=MaterialTheme.typography.bodySmall)}
         listOf("library" to "收藏 / 歌单","local" to "本地音乐","downloads" to "下载管理").forEach{(id,title)->item{AppButton(kind=ActionStyle.Tonal,onClick={libraryId=null;libraryCandidate=null;page=id},modifier=Modifier.fillMaxWidth()){Text(title)}}}
         item{Text("Wristhyme 本地解析版 ${BuildConfig.VERSION_NAME}",style=MaterialTheme.typography.labelSmall)}
        }
       }
      }
     }
     }
    }
    if(page!="player" && (!watch || model.current!=null))MiniPlayer(model.current?.name ?: "尚未播放",playing,playback.count>0,{page="player"},{if(playing)player?.pause()else player?.play()})
    if(page.isEmpty())MainNavigation(tab){goTab(it)}
   }
  }
  actions?.let{t->AlertDialog(onDismissRequest={actions=null},title={Text(t.name,maxLines=2)},text={Column{
   AppButton(onClick={model.play(t,player,true);actions=null}){Text("加入播放队列")}
   if(t.ref.isNotBlank()){
    AppButton(onClick={model.favorite(t);actions=null}){ActionLabel(if(model.isFavorite(t))"取消收藏" else "收藏到我喜欢",R.drawable.ic_heart)}
    AppButton(onClick={libraryCandidate=t;libraryId=null;page="library";actions=null}){Text("加入指定歌单")}
    AppButton(onClick={download(t);actions=null}){ActionLabel("下载",R.drawable.ic_download)}
    AppButton(onClick={query=t.name;goTab(1);page="";actions=null}){Text("搜索同名换源")}
   }
   if(t.source=="local")AppButton(onClick={model.removeLocal(t);actions=null}){Text("从列表移除（保留原文件）")}
  }},confirmButton={AppButton(onClick={actions=null}){ActionLabel("关闭",R.drawable.ic_close)}})}
  if(saveTracks.isNotEmpty())AlertDialog(onDismissRequest={saveTracks=emptyList()},title={Text("保存已加载的 ${saveTracks.size} 首")},text={Column{OutlinedTextField(saveName,{saveName=it.take(50)},singleLine=true,label={Text("歌单名称")});if(library.status.startsWith("操作失败"))Text(library.status,color=MaterialTheme.colorScheme.error)}},confirmButton={TextButton(enabled=!library.busy && saveName.isNotBlank(),onClick={library.createFrom(saveName,saveTracks)}){Text("保存")}},dismissButton={TextButton(onClick={saveTracks=emptyList()}){Text("关闭")}})
  LaunchedEffect(library.busy,library.status){if(saveTracks.isNotEmpty() && !library.busy && library.status=="已保存于本机"){saveTracks=emptyList();libraryId=null;page="library"}}
  detail?.let{message->AlertDialog(onDismissRequest={detail=null},title={Text(if(message=="clear-queue")"清空播放队列？" else "详情")},text={Text(if(message=="clear-queue")"停止播放，不删除歌单或下载。" else message)},confirmButton={AppButton(onClick={if(message=="clear-queue")model.clearQueue(player);detail=null}){Text(if(message=="clear-queue")"清空" else "知道了")}},dismissButton={if(message=="clear-queue")TextButton(onClick={detail=null}){Text("取消")}})}
  if(statsDialog)AlertDialog(onDismissRequest={statsDialog=false},title={Text("匿名设备统计")},text={Text(DeviceIdentity.NOTICE)},confirmButton={AppButton(enabled=!model.deviceBusy,onClick={model.setDeviceStatistics(!model.deviceEnabled);statsDialog=false}){Text(if(model.deviceEnabled)"关闭并清除" else "同意并开启")}},dismissButton={Column{AppButton(onClick={statsDialog=false}){Text("取消")};AppButton(enabled=!model.deviceBusy,onClick={model.setDeviceStatistics(false);statsDialog=false}){Text("关闭 / 重试清除")}}})
  if(importPluginDialog)AlertDialog(
   onDismissRequest={importPluginDialog=false},title={Text("导入 LX 插件")},
   text={Text("插件可以向公开第三方服务发起网络请求。请选择你信任的 .js 文件。")},
   confirmButton={TextButton(onClick={importPluginDialog=false;pluginPicker.launch(arrayOf("*/*"))}){Text("选择文件")}},
   dismissButton={TextButton(onClick={importPluginDialog=false}){Text("取消")}}
  )
  if(pluginKeyDialog)AlertDialog(
   onDismissRequest={pluginKeyDialog=false;pluginKey=""},title={Text("插件 API 密钥")},
   text={OutlinedTextField(pluginKey,{pluginKey=it.take(512)},singleLine=true,label={Text("API 密钥")},
    visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation())},
   confirmButton={TextButton(onClick={model.savePluginKey(pluginKey.trim());pluginKeyDialog=false;pluginKey=""}){Text("保存")}},
   dismissButton={TextButton(onClick={pluginKeyDialog=false;pluginKey=""}){Text("取消")}}
  )
   ExperienceDialogs(experience){release->
  try{context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,Uri.parse(release.apkUrl)));experience.dismissUpdate()}
  catch(e:Exception){detail="无法打开下载，请在浏览器访问 wristhyme.tolike.cn"}
 }
 }
 }
}
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable fun TrackRow(t:Track,onPlay:()->Unit,onMore:()->Unit,status:String="",modifier:Modifier=Modifier){
 val watch=LocalDeviceMode.current==DeviceMode.WATCH
 if(watch){
  Column(modifier.fillMaxWidth()){
   Column(Modifier.fillMaxWidth().heightIn(min=52.dp).combinedClickable(onClick=onPlay,onLongClick=onMore,onLongClickLabel="更多操作",role=Role.Button).padding(horizontal=4.dp,vertical=7.dp)){
    Text(t.name,maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.titleSmall)
    if(t.artist.isNotBlank())Text(t.artist,maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    if(status.isNotBlank())Text(status,maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary)
   }
   HorizontalDivider(thickness=.5.dp,color=MaterialTheme.colorScheme.outlineVariant.copy(alpha=.35f))
  }
  return
 }
 val interaction=remember{MutableInteractionSource()}
 val pressed by interaction.collectIsPressedAsState()
 val scale=if(watch)1f else animateFloatAsState(if(pressed).985f else 1f,tween(AppMotion.PRESS),label="rowPress").value
 val target=if(pressed)MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surface
 val fill=if(watch)target else animateColorAsState(target,tween(AppMotion.COLOR),label="rowSurface").value
 Surface(modifier.fillMaxWidth().then(if(watch)Modifier else Modifier.graphicsLayer{scaleX=scale;scaleY=scale}),shape=RoundedCornerShape(if(watch)10.dp else 18.dp),color=fill,border=if(watch)null else BorderStroke(1.dp,MaterialTheme.colorScheme.outlineVariant)){
  Row(verticalAlignment=Alignment.CenterVertically){
   Row(Modifier.weight(1f).heightIn(min=56.dp).clickable(interactionSource=interaction,indication=androidx.compose.material3.ripple(),onClick=onPlay).padding(if(watch)6.dp else 10.dp),verticalAlignment=Alignment.CenterVertically){
   if(ArtworkPolicy.enabled(watch)){Cover(t.cover,Modifier.size(44.dp));Spacer(Modifier.width(10.dp))};Column(Modifier.weight(1f)){
    Text(t.name,maxLines=if(watch)1 else 2,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.titleSmall)
    Text(t.artist,style=if(watch)MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant,maxLines=1,overflow=TextOverflow.Ellipsis)
    if(status.isNotBlank())Text(status,style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.primary,maxLines=1,overflow=TextOverflow.Ellipsis)
   }
  }
  IconButton(onClick=onMore,modifier=Modifier.size(48.dp).semantics{contentDescription="更多：${t.name}"}){Text("⋮")}
  }
 }
}
@Composable fun Cover(url:String,modifier:Modifier=Modifier){
 val watch=LocalDeviceMode.current==DeviceMode.WATCH
 // Guard before state/effects: no bitmap work or placeholder space on watches.
 if(!ArtworkPolicy.enabled(watch))return
 val target=400
 val bitmap by produceState<android.graphics.Bitmap?>(null,url,target){value=null;value=CoverLoader.load(url,target)}
 Surface(modifier,shape=RoundedCornerShape(if(watch)6.dp else 12.dp),color=MaterialTheme.colorScheme.surfaceVariant){
  if(watch)CoverImage(bitmap)else Crossfade(bitmap,animationSpec=tween(AppMotion.PAGE),label="coverFade"){CoverImage(it)}
 }
}
@Composable private fun CoverImage(image:android.graphics.Bitmap?){
 if(image!=null)Image(image.asImageBitmap(),"封面",Modifier.fillMaxSize(),contentScale=ContentScale.Crop)
 else Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center){Text("♪",style=MaterialTheme.typography.titleMedium)}
}

@Composable fun FullPlayer(m:AppModel,p:MediaController?,playback:PlaybackUi,wordLyrics:Boolean,back:()->Unit,favorite:()->Unit,download:()->Unit,queue:()->Unit,importLyrics:()->Unit={}){
 val watch=LocalDeviceMode.current==DeviceMode.WATCH
 var more by remember{mutableStateOf(false)}
 var lyrics by rememberSaveable{mutableStateOf(false)}
 val adjustment=m.lyricDelay
 Column(Modifier.fillMaxSize()){
  // Watch lyrics reserve only ONE 48dp row; no duplicate header, slider or calibration bar.
  MotionPage(lyrics,Modifier.weight(1f).fillMaxWidth()){showLyrics->
   if(showLyrics)Column(Modifier.fillMaxSize()){
    Row{TextButton(onClick={m.retryLyrics()},enabled=!m.lyricLoading){ActionLabel("刷新歌词",R.drawable.ic_refresh)};TextButton(onClick=importLyrics,enabled=m.current!=null){ActionLabel("导入歌词",R.drawable.ic_folder)}}
    if(m.lyricError.isNotBlank())Text(m.lyricError,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.labelSmall)
    key(m.current?.key){LyricsPanel(m.lyric,p,Modifier.weight(1f).fillMaxWidth(),adjustment,wordLyrics)}
   }
   else Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),horizontalAlignment=Alignment.CenterHorizontally){
    if(ArtworkPolicy.enabled(watch))Cover(m.current?.cover ?: "",Modifier.size(160.dp))
    Text(m.current?.name ?: "选择一首喜欢的歌",style=if(watch)MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,maxLines=2,overflow=TextOverflow.Ellipsis,modifier=Modifier.padding(top=4.dp))
    Text(m.current?.artist ?: "",maxLines=1,style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
    if(m.status.contains("失败"))Text(m.status,style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.error)
   }
  }
  if(!(watch && lyrics))PlayerProgress(p,watch)
  if(watch){
   Row(Modifier.fillMaxWidth().height(48.dp),horizontalArrangement=Arrangement.SpaceEvenly,verticalAlignment=Alignment.CenterVertically){
    PlayerIconAction("返回",R.drawable.ic_back,true,back)
    PlayerIconAction(if(lyrics)"歌曲信息" else "歌词",if(lyrics)R.drawable.ic_info else R.drawable.ic_lyrics,true){lyrics=!lyrics}
    PlayerIconAction(if(playback.playing)"暂停" else "播放",if(playback.playing)R.drawable.ic_pause else R.drawable.ic_play,playback.count>0){if(playback.playing)p?.pause()else p?.play()}
    PlayerIconAction("更多",R.drawable.ic_more,true){more=true}
   }
  }else{
   PlaybackModeSetting(m,p)
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
    PlayerIconAction("上一首",R.drawable.ic_previous,playback.previous){p?.seekToPreviousMediaItem()}
    FilledIconButton(onClick={if(playback.playing)p?.pause()else p?.play()},enabled=playback.count>0,modifier=Modifier.size(56.dp)){Icon(painterResource(if(playback.playing)R.drawable.ic_pause else R.drawable.ic_play),if(playback.playing)"暂停" else "播放")}
    PlayerIconAction("下一首",R.drawable.ic_next,playback.next){p?.seekToNextMediaItem()}
   }
   Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly){
    TextButton(onClick={lyrics=!lyrics}){Text(if(lyrics)"封面" else "歌词")}
    TextButton(onClick=favorite,enabled=m.current?.ref?.isNotBlank()==true){ActionLabel("收藏",R.drawable.ic_heart)}
    TextButton(onClick=queue){ActionLabel("队列",R.drawable.ic_queue)}
    TextButton(onClick={more=true}){Text("更多")}
   }
  }
 }
 if(more)AlertDialog(onDismissRequest={more=false},title={Text("播放与歌词")},text={Column(Modifier.verticalScroll(rememberScrollState())){
  Text(m.current?.name ?: "尚未播放",maxLines=2,style=MaterialTheme.typography.titleSmall)
  if(m.current!=null)TextButton(onClick={m.selectQueue(p?.currentMediaItemIndex ?: 0,p);more=false}){Text("重新播放")}
  PlayerProgress(p,watch)
  Row{AppButton(onClick={p?.seekToPreviousMediaItem()},enabled=playback.previous,modifier=Modifier.weight(1f)){ActionLabel("上一首",R.drawable.ic_previous)};AppButton(onClick={p?.seekToNextMediaItem()},enabled=playback.next,modifier=Modifier.weight(1f)){ActionLabel("下一首",R.drawable.ic_next)}}
  AppButton(onClick={more=false;queue()},modifier=Modifier.fillMaxWidth()){ActionLabel("队列",R.drawable.ic_queue)}
  AppButton(onClick={favorite();more=false},enabled=m.current?.ref?.isNotBlank()==true,modifier=Modifier.fillMaxWidth()){ActionLabel("收藏",R.drawable.ic_heart)}
  AppButton(onClick={download();more=false},enabled=m.current?.ref?.isNotBlank()==true,modifier=Modifier.fillMaxWidth()){ActionLabel("下载",R.drawable.ic_download)}
  Text("歌词校准 ${adjustment}ms",style=MaterialTheme.typography.labelSmall)
  Row{AppButton(onClick={m.adjustLyrics(adjustment-100)},modifier=Modifier.weight(1f)){ActionLabel("提前",R.drawable.ic_minus)};AppButton(onClick={m.adjustLyrics(adjustment+100)},modifier=Modifier.weight(1f)){ActionLabel("延后",R.drawable.ic_plus)}}
  TextButton(onClick={m.adjustLyrics(0)}){Text("重置校准")}
  AppButton(onClick={m.retryLyrics()},enabled=!m.lyricLoading){ActionLabel("刷新歌词",R.drawable.ic_refresh)}
  AppButton(onClick={more=false;importLyrics()},enabled=m.current!=null){ActionLabel("导入歌词",R.drawable.ic_folder)}
  if(watch)Text(if(wordLyrics)"逐字歌词已开启 · 无时间标签则逐行显示" else "轻量逐行同步 · 可在「我的」开启逐字歌词",style=MaterialTheme.typography.labelSmall)
 }},confirmButton={TextButton(onClick={more=false}){ActionLabel("关闭",R.drawable.ic_close)}})
}
@Composable private fun PlayerIconAction(label:String,icon:Int,enabled:Boolean,onClick:()->Unit){
 IconButton(onClick=onClick,enabled=enabled,modifier=Modifier.size(48.dp)){Icon(painterResource(icon),label,Modifier.size(22.dp))}
}
@Composable private fun PlayerProgress(player:Player?,watch:Boolean){
 val position by rememberPlaybackPosition(player,if(watch)WatchPerformance.PROGRESS_TICK_MS else 250L)
 val events by rememberPlaybackUi(player)
 val duration=events.duration
 var drag by remember(player){mutableStateOf<Float?>(null)}
 Column{
  Slider(value=drag ?: if(duration>0)(position.toFloat()/duration).coerceIn(0f,1f)else 0f,onValueChange={drag=it},onValueChangeFinished={drag?.let{player?.seekTo((it*duration).toLong())};drag=null},enabled=duration>0,modifier=Modifier.semantics{contentDescription="播放进度"})
  Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text(timeText(position),style=MaterialTheme.typography.labelSmall);Text(timeText(duration),style=MaterialTheme.typography.labelSmall)}
 }
}
fun timeText(ms:Long):String="${ms.coerceAtLeast(0)/60000}:"+(ms.coerceAtLeast(0)/1000%60).toString().padStart(2,'0')
