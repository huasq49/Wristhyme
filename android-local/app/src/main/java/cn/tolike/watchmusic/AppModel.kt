package cn.tolike.watchmusic

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.compose.runtime.*
import androidx.media3.common.*
import androidx.media3.session.MediaController
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import org.json.JSONArray
import org.json.JSONObject
import cn.tolike.watchmusic.LyricStore.Companion.readBytesBounded

class AppModel(app:Application):AndroidViewModel(app) {
 val api=MusicApi(app)
 private val prefs=app.getSharedPreferences("native-player-v2",Context.MODE_PRIVATE)
 private val library=PlaylistStore(app)
 private val lyricStore=LyricStore(app)
 private fun artworkAllowed(url:String)=ArtworkPolicy.requestAllowed(BuildConfig.WATCH_BUILD,url)
 var songs by mutableStateOf(emptyList<Track>());private set
 var recent by mutableStateOf(emptyList<Track>());private set
 var locals by mutableStateOf(emptyList<Track>());private set
 var queue by mutableStateOf(emptyList<Track>());private set
 var current by mutableStateOf<Track?>(null);private set
 var lyric by mutableStateOf("");private set
 var lyricLoading by mutableStateOf(false);private set
 var lyricError by mutableStateOf("");private set
 var lyricDelay by mutableStateOf(0L);private set
 var playbackMode by mutableStateOf(PlaybackMode.saved(prefs.getString("playback_mode",null)));private set
 var status by mutableStateOf("");private set
 var busy by mutableStateOf(false);private set
 private val plugins=LocalPlugins(app)
 var pluginImported by mutableStateOf(plugins.hasImport());private set
 val suppliedPlugins=plugins.supplied()
 var selectedPlugin by mutableStateOf(plugins.selected());private set
 var pluginBusy by mutableStateOf(false);private set
 var pluginStatus by mutableStateOf("");private set
 var lists by mutableStateOf(emptyList<SavedPlaylist>());private set
 // Server-controlled catalog. Never silently restore disabled hard-coded entries.
 var sourceCatalog by mutableStateOf(emptyList<AdminSource>());private set
 var catalogStatus by mutableStateOf("音源目录尚未读取");private set
 var catalogReady by mutableStateOf(false);private set
 var catalogBusy by mutableStateOf(false);private set
 private val identity=DeviceIdentity(app)
 var deviceEnabled by mutableStateOf(identity.enabled);private set
 var deviceBusy by mutableStateOf(false);private set
 var deviceStatus by mutableStateOf(if(identity.pendingForget)"已关闭；服务端删除待重试" else "");private set
 private var heartbeatJob:Job?=null
 private var foreground=false
 fun refreshSources() {
  if(catalogBusy)return
  catalogBusy=true
  viewModelScope.launch {
   try { val data=api.get("api/sources");sourceCatalog=AdminCatalog.parse(data);catalogReady=true;catalogStatus=if(sourceCatalog.isEmpty())"暂无可搜索的音源" else "音源目录已更新" }
   catch(e:CancellationException){throw e}
   catch(e:Exception){catalogStatus="目录读取失败，请刷新：${e.message}"}
   finally{catalogBusy=false}
  }
 }
 fun importPlugin(uri:Uri)=editPlugin("已安装，支持的歌曲将优先使用此插件") {
  plugins.importScript(uri)
  selectPlugin("")
 }
 fun restoreBuiltInPlugins()=editPlugin("已恢复内置音源") { plugins.restoreBuiltIns() }
 fun selectPlugin(name:String){plugins.select(name);selectedPlugin=name}
 fun pluginNeedsKey(name:String)=plugins.needsKey(name)
 fun savePluginKey(value:String){plugins.saveKey(selectedPlugin,value);pluginStatus="已保存此设备上的插件密钥"}

 private fun editPlugin(completed:String,operation:suspend ()->Unit) {
  if(pluginBusy)return
  pluginBusy=true
  pluginStatus=""
  viewModelScope.launch {
   try {
    operation()
    pluginImported=plugins.hasImport()
    pluginStatus=completed
   } catch (error:CancellationException) {
    throw error
   } catch (error:Exception) {
    pluginStatus="操作失败：${error.message ?: "请检查 JS 文件"}"
   } finally {
    pluginBusy=false
   }
  }
 }
 fun setForeground(active:Boolean) {
  foreground=active;heartbeatJob?.cancel();heartbeatJob=null
  if(active) {
   refreshSources()
   heartbeatJob=viewModelScope.launch {
    while(isActive) {
     if(identity.enabled && !deviceBusy) {
      try { api.post("api/device/heartbeat",JSONObject());deviceStatus="统计已开启 · 最近5分钟API活动计在线" }
      catch(e:CancellationException){throw e}
      catch(e:Exception){deviceStatus="活动上报失败：${e.message}"}
     }
     delay(120000)
    }
   }
  }
 }
 fun setDeviceStatistics(enable:Boolean) {
  if(deviceBusy)return
  deviceBusy=true
  viewModelScope.launch {
   try {
    if(enable) {
     if(identity.pendingForget) { api.forgetDevice(identity.pendingToken);identity.forgotten() }
     if(!identity.enabled) {
      val result=api.post("api/device/register",JSONObject().put("consent",true).put("version",BuildConfig.VERSION_NAME).put("variant",if(BuildConfig.WATCH_BUILD)"watch" else "phone"))
      identity.save(result.getString("token"))
     }
     deviceStatus="匿名设备统计已开启"
    } else {
     // Stop new identity headers before waiting for deletion. Never auto re-register on 401/403.
     heartbeatJob?.cancel();heartbeatJob=null
     identity.disable();deviceEnabled=false
     if(identity.pendingForget) { api.forgetDevice(identity.pendingToken);identity.forgotten() }
     deviceStatus="已关闭并请求清除设备统计；普通访问IP统计仍保留"
    }
   } catch(e:CancellationException){throw e}
   catch(e:Exception){deviceStatus=if(!identity.enabled && identity.pendingForget)"已关闭；服务端删除未确认，点击重试：${e.message}" else "设置未完成：${e.message}"}
   finally {deviceEnabled=identity.enabled;deviceBusy=false;if(foreground && deviceEnabled)setForeground(true)}
  }
 }

 private var searchJob:Job?=null
  private var playJob:Job?=null
  private var playGeneration=0L
  private val pendingSaves=java.util.concurrent.ConcurrentHashMap<String,List<Track>>()
  private val saves=Channel<Unit>(Channel.CONFLATED)
 private var lyricJob:Job?=null
  init {
   prefs.edit().remove("plugin").remove("quality").apply()
   viewModelScope.launch(Dispatchers.IO){for(signal in saves){for(key in pendingSaves.keys.toList()){val tracks=pendingSaves.remove(key) ?: continue;val raw=JSONArray().apply{tracks.forEach{put(encode(it))}}.toString();prefs.edit().putString(key,raw).apply()}}}
   viewModelScope.launch {val loaded=withContext(Dispatchers.IO){Triple(readTracks("recent"),readTracks("queue"),readTracks("locals"))};recent=loaded.first;queue=loaded.second;locals=loaded.third;refreshLists()}
  }
 private fun encode(t:Track)=JSONObject().put("key",t.key).put("name",t.name).put("artist",t.artist).put("source",t.source).put("ref",t.ref).put("uri",t.uri).put("cover",t.cover)
 private fun readTracks(key:String):List<Track> = try { val a=JSONArray(prefs.getString(key,"[]"));(0 until a.length()).map { val o=a.getJSONObject(it);Track(o.optString("key"),o.optString("name"),o.optString("artist"),o.optString("source"),o.optString("ref"),uri=o.optString("uri"),cover=o.optString("cover")) } } catch(e:Exception){ emptyList() }
  private fun save(key:String,tracks:List<Track>) { pendingSaves[key]=tracks.toList();saves.trySend(Unit) }
 fun message(text:String){status=text}
 fun search(source:String,q:String) {
  if(q.isBlank())return
  val selected=sourceCatalog.firstOrNull{it.id==source}
  if(!catalogReady || selected==null){status="请先刷新并选择已启用音源";return}
  searchJob?.cancel();searchJob=viewModelScope.launch {busy=true;status="搜索中…";songs=emptyList()
   try {songs=api.search(source,q.trim(),selected.backend);status=if(songs.isEmpty())"没有结果，可换音源或关键词" else "找到 ${songs.size} 首"}
   catch(e:CancellationException){throw e} catch(e:Exception){status="搜索失败：${e.message}"} finally {busy=false}
  }
 }
 fun refreshLists(){viewModelScope.launch {try{lists=withContext(Dispatchers.IO){library.read()}}catch(e:Exception){status="歌单读取失败：${e.message}"}}}
 fun favorite(t:Track){viewModelScope.launch {
  try {withContext(Dispatchers.IO){
   require(t.ref.isNotBlank()){ "本地曲目请在本地音乐中管理" }
   val o=JSONObject(String(android.util.Base64.decode(t.ref.substringBefore('.'),android.util.Base64.URL_SAFE),Charsets.UTF_8))
   require(o.getString("source")==t.source){"歌曲来源不一致"}
   library.favorite(SavedTrack(t.source,o.getString("id"),t.name,t.artist,t.ref))
  }.let{added->refreshLists();status=if(added)"已收藏到我喜欢" else "已取消收藏"}}catch(e:Exception){status="收藏失败：${e.message}"}
 }}
 fun isFavorite(t:Track):Boolean {
  if(t.ref.isBlank())return false
  return lists.any{it.name=="我喜欢" && it.tracks.any{s->s.signedRef.substringBefore('.')==t.ref.substringBefore('.')}}
 }
 fun setPlaybackMode(mode:PlaybackMode,p:MediaController?){playbackMode=mode;prefs.edit().putString("playback_mode",mode.name).apply();p?.let{mode.apply(it)}}
  fun playSaved(t:SavedTrack,p:MediaController?){play(t.asTrack(),p)}
  fun playSavedList(tracks:List<SavedTrack>,selected:SavedTrack,p:MediaController?)=playList(tracks.map{it.asTrack()},selected.asTrack().key,p)
  private fun queuedItem(t:Track):MediaItem {
   val uri=if(t.uri.isNotBlank()) t.uri else Uri.Builder().scheme("wristhyme").authority("play")
    .appendQueryParameter("ref",t.ref).appendQueryParameter("key",t.key).appendQueryParameter("name",t.name)
    .appendQueryParameter("artist",t.artist).appendQueryParameter("source",t.source)
    .build().toString()
   val meta=MediaMetadata.Builder().setTitle(t.name).setArtist(t.artist).apply { if(artworkAllowed(t.cover))setArtworkUri(Uri.parse(t.cover)) }.build()
   return MediaItem.Builder().setMediaId(t.key).setUri(uri).setMediaMetadata(meta).build()
  }
  fun playList(tracks:List<Track>,selectedKey:String,p:MediaController?) {
   if(p==null){status="播放器连接中，请稍后";return}
   val plan=PlaybackQueue.from(tracks,selectedKey) ?: return
   playGeneration++;playJob?.cancel();busy=false
   queue=plan.tracks
   playbackMode.apply(p)
   p.setMediaItems(queue.map{queuedItem(it)},plan.startIndex,0L)
   p.prepare();p.play();save("queue",queue);transition(queue[plan.startIndex].key);status=""
  }
  fun cancelParsing(){playGeneration++;playJob?.cancel();playJob=null;busy=false;status="已取消解析"}
  fun play(t:Track,p:MediaController?,append:Boolean=false){
  if(p==null){status="播放器连接中，请稍后";return}
   if(append){
    if(queue.any{it.key==t.key}){status="歌曲已在队列中";return}
    playGeneration++;playJob?.cancel();busy=false
    if(p.mediaItemCount==0){queue=queue+t;p.setMediaItems(queue.map{queuedItem(it)});p.prepare()}else{queue=queue+t;p.addMediaItem(queuedItem(t))}
    save("queue",queue);status="已加入播放队列";return
   }
   val generation=++playGeneration;playJob?.cancel();playJob=viewModelScope.launch {
   busy=true;status=if(append)"加入队列…" else "解析歌曲…"
   try {
    val resolved=withTimeout(48000){t to api.resolve(t)}
    ensureActive();if(generation!=playGeneration)return@launch
    val fresh=resolved.first;val url=resolved.second
    val meta=MediaMetadata.Builder().setTitle(fresh.name).setArtist(fresh.artist).apply { if(artworkAllowed(fresh.cover))setArtworkUri(Uri.parse(fresh.cover)) }.build()
    val item=MediaItem.Builder().setMediaId(fresh.key).setUri(url).setMediaMetadata(meta).build()
    playbackMode.apply(p)
    queue=listOf(fresh);p.setMediaItem(item);p.prepare();p.play();transition(fresh.key);status=""
    save("queue",queue)
   }catch(e:TimeoutCancellationException){if(generation==playGeneration)status="播放解析超时，请重试"}catch(e:CancellationException){throw e}catch(e:Exception){if(generation==playGeneration)status="播放解析失败：${e.message}"}finally{if(generation==playGeneration)busy=false}
  }
 }
 fun transition(key:String){
  val t=queue.find{it.key==key} ?: return
  if(current==t)return // Avoid duplicate transition work from explicit play + listener
   current=t;recent=(listOf(t)+recent.filterNot{it.key==t.key}).take(30);save("recent",recent)
  lyricDelay=lyricStore.delay(t);loadLyrics(t,false)
 }
 fun retryLyrics(){current?.let{loadLyrics(it,true)}}
 private fun loadLyrics(t:Track,refresh:Boolean){
  lyricJob?.cancel();lyric="读取歌词…";lyricLoading=true;lyricError=""
  lyricJob=viewModelScope.launch {
   try {
    val raw=withContext(Dispatchers.IO){
     val cached=runCatching{lyricStore.read(t)}.getOrNull()
     if(cached!=null && (!refresh || t.uri.isNotBlank()))cached
     else if(t.uri.isNotBlank()){
      val uri=Uri.parse(t.uri);val f=if(uri.scheme=="file")java.io.File(uri.path.orEmpty()+".lrc")else null
      if(t.source=="offline" && f?.isFile==true)f.inputStream().use{it.readBytesBounded().toString(Charsets.UTF_8)}else "本地文件未提供歌词"
     }else api.lyrics(if(t.ref.isNotBlank())api.restore(t.ref)else t).also{if(it.isNotBlank())runCatching{lyricStore.write(t,it)}}
    }
    ensureActive();if(current?.key==t.key)lyric=raw.ifBlank{"本曲未提供歌词"}
   }catch(e:CancellationException){throw e}catch(e:Exception){if(current?.key==t.key){lyric="歌词暂不可用";lyricError=e.message ?: "读取失败"}}
   finally{if(current?.key==t.key && coroutineContext.isActive)lyricLoading=false}
  }
 }
 fun adjustLyrics(value:Long){val t=current ?: return;lyricDelay=value.coerceIn(-10000L,10000L);lyricStore.delay(t,lyricDelay)}
 fun attachLyrics(t:Track,uri:Uri){
  viewModelScope.launch{try{
   val raw=withContext(Dispatchers.IO){getApplication<Application>().contentResolver.openInputStream(uri)?.use{it.readBytesBounded().toString(Charsets.UTF_8)} ?: error("无法读取歌词")}
   require(raw.isNotBlank()){"歌词为空"}
   withContext(Dispatchers.IO){lyricStore.write(t,raw)}
   if(current?.key==t.key){lyricJob?.cancel();lyric=raw;lyricError="";lyricLoading=false}
   status="歌词已保存于本机"
  }catch(e:CancellationException){throw e}catch(e:Exception){status="歌词导入失败：${e.message}"}}
 }
  @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
  fun syncArtwork(p:MediaController?){
   if(p==null)return
   val covers=queue.associate{it.key to it.cover}
   for(i in 0 until p.mediaItemCount){
    val item=p.getMediaItemAt(i);val cover=covers[item.mediaId] ?: ""
    val uri=cover.takeIf{artworkAllowed(it)}?.let{Uri.parse(it)}
    if(item.mediaMetadata.artworkUri!=uri){
     p.replaceMediaItem(i,item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setArtworkUri(uri).setArtworkData(null).build()).build())
    }
   }
  }
  fun selectQueue(index:Int,p:MediaController?){if(index !in queue.indices)return;if(p!=null && index<p.mediaItemCount){p.seekTo(index,0);p.prepare();p.play()}else queue.getOrNull(index)?.let{playList(queue,it.key,p)}}
 fun removeQueue(index:Int,p:MediaController?){
  if(index !in queue.indices)return
  queue=queue.filterIndexed{i,_->i!=index}
  if(p!=null && index<p.mediaItemCount)p.removeMediaItem(index)
  if(queue.isEmpty()){current=null;lyricJob?.cancel();lyric="";lyricError="";lyricLoading=false}
  else p?.currentMediaItem?.let{transition(it.mediaId)}
  save("queue",queue)
 }
 fun moveQueue(from:Int,to:Int,p:MediaController?){
  if(from !in queue.indices || to !in queue.indices || from==to)return
  if(p==null || p.mediaItemCount!=queue.size){status="播放器连接中，请稍后";return}
  p.moveMediaItem(from,to);queue=queue.toMutableList().apply{add(to,removeAt(from))};save("queue",queue)
 }
 fun clearQueue(p:MediaController?){
  playGeneration++;playJob?.cancel();busy=false;p?.clearMediaItems();queue=emptyList();current=null;lyricJob?.cancel();lyric="";lyricError="";lyricLoading=false;save("queue",queue)
 }
 fun addLocal(uri:Uri){viewModelScope.launch {
  try{val t=withContext(Dispatchers.IO){
   val resolver=getApplication<Application>().contentResolver
   resolver.takePersistableUriPermission(uri,android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
   var name="本地音频";resolver.query(uri,arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),null,null,null)?.use{if(it.moveToFirst())name=it.getString(0)}
   Track(uri.toString(),name,"本地文件","local",uri=uri.toString())
  };locals=(locals.filterNot{it.uri==t.uri}+t).takeLast(500);save("locals",locals);status="已添加到本地音乐，文件不会上传"}catch(e:Exception){status="本地文件读取失败：${e.message}"}
 }}
 fun removeLocal(t:Track){locals=locals.filterNot{it.uri==t.uri};save("locals",locals)}
}
