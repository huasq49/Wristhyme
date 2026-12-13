package cn.tolike.wristhyme

import android.app.AlertDialog
import android.content.*
import android.net.Uri
import android.os.*
import android.view.*
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.core.content.ContextCompat
import androidx.core.view.*
import androidx.lifecycle.*
import androidx.media3.common.*
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import cn.tolike.watchmusic.R
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import cn.tolike.watchmusic.*
import kotlinx.coroutines.*

/** Views only. Compose runtime bridges shared model state; no Compose UI/composition is created. */
class WatchActivity:ComponentActivity() {
  internal lateinit var browse:WatchBrowseModel
  internal lateinit var model:AppModel
 internal lateinit var library:LibraryModel
 internal lateinit var experience:ExperienceModel
 internal var player:MediaController?=null
 internal var download:DownloadService?=null
 internal var tasks:List<DownloadTask> = emptyList()
 internal var source="netease"
 internal var query=""
 internal var selectedList:String?=null
 internal var candidate:Track?=null
 private var route=""
 private var bound=false
 private var future:com.google.common.util.concurrent.ListenableFuture<MediaController>?=null
 private var downloadJob:Job?=null
 private val handler=Handler(Looper.getMainLooper())
 private var snapshotHandle:androidx.compose.runtime.snapshots.ObserverHandle?=null
 private var error=""
 private var dialog:AlertDialog?=null
 private lateinit var body:FrameLayout
 private lateinit var pager:ViewPager2
 private lateinit var dots:WatchDots
 private lateinit var header:LinearLayout
 private lateinit var heading:TextView
 private lateinit var status:TextView
 private lateinit var mini:LinearLayout
 private lateinit var miniTitle:TextView
 private lateinit var miniPlay:ImageButton
 private lateinit var pages:WatchPages
 private var full:WatchPlayerPage?=null
 private val routeRows=WatchRows()
 private lateinit var routeList:RecyclerView
 private val flush=Runnable{Snapshot.sendApplyNotifications()}
 private var clock:Job?=null
 private var focused=false
 private val listener=object:Player.Listener {
  override fun onMediaItemTransition(item:MediaItem?,reason:Int){error="";item?.let{model.transition(it.mediaId)}}
  override fun onPlayerError(e:PlaybackException){error="播放失败：${e.errorCodeName}"}
  override fun onEvents(p:Player,e:Player.Events){renderPlayback();restartClock()}
 }
 private val connection=object:ServiceConnection {
  override fun onServiceConnected(n:ComponentName?,b:IBinder?){download=(b as DownloadService.LocalBinder).service();downloadJob?.cancel();downloadJob=lifecycleScope.launch {
   repeatOnLifecycle(Lifecycle.State.STARTED){download?.queue?.tasks?.collect{tasks=it;if(route=="downloads")renderRoute()}}
  };render()}
  override fun onServiceDisconnected(n:ComponentName?){downloadJob?.cancel();download=null;render()}
 }
 private val localPicker=registerForActivityResult(ActivityResultContracts.OpenDocument()){it?.let(model::addLocal)}
 private val pluginPicker=registerForActivityResult(ActivityResultContracts.OpenDocument()){it?.let(model::importPlugin)}
 private var lyricTarget:Track?=null
 private val lyricPicker=registerForActivityResult(ActivityResultContracts.OpenDocument()){uri->val t=lyricTarget;if(uri!=null && t!=null)model.attachLyrics(t,uri);lyricTarget=null}
 internal fun pickLyrics(){model.current?.let{lyricTarget=it;lyricPicker.launch(arrayOf("text/*","application/octet-stream"))}}
 internal fun playbackModes(){menu("播放顺序",PlaybackMode.entries.map{mode->(if(mode==model.playbackMode)"✓ " else "")+mode.title to {model.setPlaybackMode(mode,player)}})}
 private val importer=registerForActivityResult(ActivityResultContracts.OpenDocument()){it?.let(library::importFile)}
 private val exporter=registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")){it?.let(library::exportFile)}
 internal fun pickLocal()=localPicker.launch(arrayOf("audio/*"))
 internal fun importLists()=importer.launch(arrayOf("application/json","text/plain"))
 internal fun exportLists()=exporter.launch("Wristhyme-playlists.json")

 override fun onCreate(state:Bundle?){super.onCreate(state)
   browse=ViewModelProvider(this)[WatchBrowseModel::class.java]
   model=ViewModelProvider(this)[AppModel::class.java];library=ViewModelProvider(this)[LibraryModel::class.java];experience=ViewModelProvider(this)[ExperienceModel::class.java]
  source=state?.getString("source") ?: "qq";query=state?.getString("query") ?: "";selectedList=state?.getString("list")
  val root=column(this);root.setBackgroundColor(WatchColors.BACKGROUND)
  ViewCompat.setOnApplyWindowInsetsListener(root){v,insets->val i=insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime() or WindowInsetsCompat.Type.displayCutout());v.setPadding(i.left+dp(this,6),i.top,i.right+dp(this,6),i.bottom);insets}
  header=row(this);header.addView(symbolButton(this,R.drawable.ic_back,"返回"){back()});heading=textView(this);heading.maxLines=1;heading.ellipsize=android.text.TextUtils.TruncateAt.END;header.addView(heading,LinearLayout.LayoutParams(0,-2,1f));root.addView(header)
   status=textView(this,size=11f);status.maxLines=1;status.ellipsize=android.text.TextUtils.TruncateAt.END;status.setTextColor(WatchColors.ERROR);status.setOnClickListener{detail(error.ifBlank{model.status})};root.addView(status)
  body=FrameLayout(this);root.addView(body,LinearLayout.LayoutParams(-1,0,1f))
   mini=row(this);mini.setPadding(dp(this,18),0,dp(this,18),0);miniTitle=textView(this);miniTitle.maxLines=1;miniTitle.ellipsize=android.text.TextUtils.TruncateAt.END;miniTitle.minimumHeight=dp(this,48);miniTitle.gravity=Gravity.CENTER;miniTitle.setOnClickListener{open("player")};mini.addView(miniTitle,LinearLayout.LayoutParams(0,-2,1f))
  miniPlay=symbolButton(this,R.drawable.ic_play,"播放"){toggle()};mini.addView(miniPlay);root.addView(mini)
  dots=WatchDots(this);root.addView(dots,LinearLayout.LayoutParams(-1,dp(this,12)))
  pages=WatchPages(this);pager=ViewPager2(this);pager.offscreenPageLimit=1;pager.adapter=object:RecyclerView.Adapter<PagerHolder>(){
   override fun getItemCount()=3
   override fun getItemViewType(position:Int)=position
   override fun onCreateViewHolder(p:ViewGroup,type:Int)=PagerHolder(FrameLayout(p.context).apply{layoutParams=RecyclerView.LayoutParams(-1,-1)})
   override fun onBindViewHolder(h:PagerHolder,i:Int){val v=pages.views[i];(v.parent as? ViewGroup)?.removeView(v);h.box.removeAllViews();h.box.addView(v,FrameLayout.LayoutParams(-1,-1))}
  }
  pager.registerOnPageChangeCallback(object:ViewPager2.OnPageChangeCallback(){override fun onPageSelected(i:Int){dots.select(i);hideKeyboard();if(i!=1)browse.cancel("search");pages.render(i)}})
   routeList=listView(this,routeRows);pagingGestures(routeList,{if(route in listOf("recommend","playlist","chart"))browse.refresh(route)},{if(route in listOf("recommend","playlist","chart"))browse.more(route)});setContentView(root)
  pager.setCurrentItem(state?.getInt("tab",0) ?: 0,false)
  open(state?.getString("route") ?: "")
  onBackPressedDispatcher.addCallback(this,object:OnBackPressedCallback(true){override fun handleOnBackPressed(){back()}})
  lifecycleScope.launch {repeatOnLifecycle(Lifecycle.State.STARTED){
   // Library edits may finish after navigating home; synchronize only on changed lists.
   launch {snapshotFlow {library.lists}.collect{model.refreshLists()}}
   // Non-rendering state bridge. No idle model polling and no per-row coroutine.
   snapshotFlow {listOf(browse.search,browse.recommendations,browse.playlist,browse.chart,model.sourceCatalog,model.catalogStatus,model.deviceEnabled,model.deviceBusy,model.deviceStatus,model.songs,model.recent,model.locals,model.queue,model.current,model.lyric,model.lyricDelay,model.lyricLoading,model.lyricError,model.playbackMode,model.pluginBusy,model.pluginStatus,model.pluginImported,model.selectedPlugin,model.status,model.busy,model.lists,library.lists,library.status,library.busy,experience.wordLyricsEnabled,experience.lyricSaving,experience.lyricSettingsError)}.collect{render()}
  }}
 }
 private class PagerHolder(val box:FrameLayout):RecyclerView.ViewHolder(box)
 override fun onStart(){super.onStart();model.setForeground(true)
  snapshotHandle=Snapshot.registerGlobalWriteObserver{handler.removeCallbacks(flush);handler.post(flush)};Snapshot.sendApplyNotifications()
  val f=MediaController.Builder(this,SessionToken(this,ComponentName(this,PlaybackService::class.java))).buildAsync();future=f
  f.addListener({if(future===f){try{player=f.get().also{it.addListener(listener)};player?.currentMediaItem?.let{model.transition(it.mediaId)}}catch(e:Exception){error="播放器连接失败"};render();restartClock()}},ContextCompat.getMainExecutor(this))
  bound=bindService(Intent(this,DownloadService::class.java),connection,Context.BIND_AUTO_CREATE)
 }
 override fun onResume(){super.onResume();restartClock()}
 override fun onPause(){clock?.cancel();clock=null;super.onPause()}
 override fun onWindowFocusChanged(hasFocus:Boolean){super.onWindowFocusChanged(hasFocus);focused=hasFocus;if(::pages.isInitialized)restartClock()}
 override fun onStop(){browse.cancelAll();model.setForeground(false);clock?.cancel();clock=null;downloadJob?.cancel();downloadJob=null;if(bound){unbindService(connection);bound=false};download=null
  player?.removeListener(listener);player=null;future?.let{MediaController.releaseFuture(it)};future=null
  snapshotHandle?.dispose();snapshotHandle=null;handler.removeCallbacks(flush);super.onStop()
 }
 override fun onDestroy(){dialog?.dismiss();full?.dispose();super.onDestroy()}
 override fun onSaveInstanceState(out:Bundle){out.putString("source",source);out.putString("query",query);out.putString("list",selectedList);out.putString("route",route);out.putInt("tab",pager.currentItem);super.onSaveInstanceState(out)}
 internal fun hideKeyboard(){currentFocus?.clearFocus();(getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(body.windowToken,0)}
 internal fun toggle(){player?.let{if(it.isPlaying)it.pause()else it.play()}}
  internal fun currentTab()=if(::pager.isInitialized)pager.currentItem else 0
  internal fun openHotChart(source:String){browse.hotChart(source);open("chart")}
  internal fun openRecommendations(source:String){browse.recommend(source);open("recommend")}
  internal fun openPlaylist(p:RecommendedList){browse.openPlaylist(p);open("playlist")}
  internal fun open(next:String){if(route!=next && route in listOf("recommend","playlist","chart"))browse.cancel(route);if(next.isNotEmpty())browse.cancel("search");hideKeyboard();full?.dispose();full=null;route=next;body.removeAllViews()
  val v=when(next){""->pager;"player"->WatchPlayerPage(this).also{full=it};else->routeList}
  body.addView(v,FrameLayout.LayoutParams(-1,-1))
  if(v===routeList){pages.invalidateRoute();routeRows.submitList(emptyList());routeList.scrollToPosition(0)}
  when(next){"library"->library.refresh();""->{model.refreshLists();library.refresh()}}
  render();restartClock()
 }
 internal fun back(){if(route=="playlist"){open("recommend");return};if(route=="library" && selectedList!=null){selectedList=null;render()}else if(route.isNotEmpty())open("")else finish()}
 internal fun render(){if(!::pages.isInitialized)return
  player?.currentMediaItem?.let{model.transition(it.mediaId)}
   if(route.isEmpty())pages.render(currentTab());header.isVisible=route.isNotBlank() && route!="player";heading.text=when(route){"chart"->browse.chart.title;"recommend"->browse.recommendations.title;"playlist"->browse.playlist.title;"library"->"收藏与歌单";"downloads"->"下载管理";"local"->"本地音乐";else->"播放队列"}
  dots.isVisible=route.isEmpty();dots.select(pager.currentItem)
  renderRoute();renderPlayback();if(dialog==null)experience.prompt?.let{showUpdate(it)}
 }
 private fun renderRoute(){if(route.isNotEmpty() && route!="player" && pages.routeChanged(route))routeRows.submitList(pages.routeRows(route))}
 private fun renderPlayback(){if(!::pages.isInitialized)return
  player?.currentMediaItem?.let{model.transition(it.mediaId)}
  val msg=error.ifBlank{model.status.takeIf{it.contains("失败")} ?: ""};status.text=msg;status.isVisible=msg.isNotBlank()
  mini.isVisible=route!="player" && model.current!=null;miniTitle.text=model.current?.name ?: ""
  miniPlay.setImageResource(if(player?.isPlaying==true)R.drawable.ic_pause else R.drawable.ic_play);miniPlay.contentDescription=if(player?.isPlaying==true)"暂停" else "播放";miniPlay.isEnabled=(player?.mediaItemCount ?: 0)>0
  full?.render()
 }
 internal fun restartClock(){
  if(!focused || !lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) || player?.isPlaying!=true || full==null){clock?.cancel();clock=null;return}
  if(clock?.isActive==true)return
  clock=lifecycleScope.launch{while(isActive){full?.tick();delay(full?.interval() ?: 500L)}}
 }
 internal fun act(block:suspend ()->Unit){lifecycleScope.launch{try{block()}catch(e:CancellationException){throw e}catch(e:Exception){detail(e.message ?: "操作失败")}}}
 internal fun menu(title:String,items:List<Pair<String,()->Unit>>){dialog?.dismiss();dialog=AlertDialog.Builder(this).setTitle(title).setItems(items.map{it.first}.toTypedArray()){_,i->items[i].second()}.setNegativeButton("关闭",null).create();showDialog()}
 internal fun pluginMenu(){
  menu("本地解析插件",buildList {
   add("查看内置音源" to { detail(LocalPlugins.BUILT_INS) })
   add("切换内置音源" to {
    val names=listOf("")+model.suppliedPlugins
    menu("切换内置音源",names.map { name ->
     val label=name.removeSuffix(".js").ifBlank{"自动 · 网易云 / Jamendo"}
     (if(model.selectedPlugin==name)"✓ $label" else label) to { model.selectPlugin(name) }
    })
   })
   if(model.pluginNeedsKey(model.selectedPlugin))add("配置该插件的 API 密钥" to { editPluginKey() })
   add("导入 LX 插件" to {
    confirm("导入插件？","插件可发起第三方网络请求。请选择你信任的 .js 文件。"){
     try { pluginPicker.launch(arrayOf("*/*")) }
     catch (_:ActivityNotFoundException) { detail("设备没有文件选择器，仍可使用内置音源。") }
    }
   })
   if(model.pluginImported)add("恢复内置音源" to { model.restoreBuiltInPlugins() })
  })
 }
 private fun editPluginKey(){
  val input=EditText(this).apply{
   hint="API 密钥"
   inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
   filters=arrayOf(android.text.InputFilter.LengthFilter(512))
  }
  dialog?.dismiss()
  dialog=AlertDialog.Builder(this).setTitle("配置插件 API 密钥").setView(input)
   .setPositiveButton("保存"){_,_->model.savePluginKey(input.text.toString().trim())}
   .setNegativeButton("取消",null).create()
  showDialog()
 }
 internal fun detail(text:String){dialog?.dismiss();dialog=AlertDialog.Builder(this).setTitle("详情").setMessage(text).setPositiveButton("知道了",null).create();showDialog()}
 internal fun confirm(title:String,text:String,run:()->Unit){dialog?.dismiss();dialog=AlertDialog.Builder(this).setTitle(title).setMessage(text).setPositiveButton("确认"){_,_->run()}.setNegativeButton("取消",null).create();showDialog()}
 internal fun input(title:String,initial:String="",run:(String)->Unit){val edit=EditText(this).apply{setSingleLine(true);setText(initial);filters=arrayOf(android.text.InputFilter.LengthFilter(50))};dialog?.dismiss();val d=AlertDialog.Builder(this).setTitle(title).setView(edit).setPositiveButton("保存",null).setNegativeButton("取消",null).create();dialog=d;showDialog();d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener{val name=edit.text.toString().trim();if(name.isBlank())edit.error="名称不能为空" else{d.dismiss();run(name)}}}
 private fun showDialog(){val shown=dialog ?: return;shown.setOnDismissListener{if(dialog===shown)dialog=null};shown.show()}
 private fun showUpdate(r:ReleaseInfo){experience.dismissUpdate();confirm("发现新版本 ${r.versionName}",r.notes+"\n前往官网下载，不会自动安装。"){try{startActivity(Intent(Intent.ACTION_VIEW,Uri.parse(r.apkUrl)))}catch(e:Exception){detail("无法打开浏览器，请访问 wristhyme.tolike.cn")}}}
 internal fun downloadTrack(t:Track)=act{val service=download ?: error("下载服务连接中");require(t.ref.isNotBlank()){ "本地曲目无需下载" };ContextCompat.startForegroundService(this,Intent(this,DownloadService::class.java));val id=service.enqueue(t);try{service.queue.start(id)}catch(e:IllegalStateException){model.message("已加入下载列表：${e.message}")};open("downloads")}
 internal fun playOffline(t:DownloadTask)=act{val tracks=withContext(Dispatchers.IO){val store=DownloadTaskStore(this@WatchActivity);completedDownloads(tasks).mapNotNull{d->val f=store.completed(d.id);if(f.isFile)Track(d.id,d.name,d.artist,"offline",uri=Uri.fromFile(f).toString())else null}};check(tracks.any{it.key==t.id}){"文件已丢失，请重新下载"};model.playList(tracks,t.id,player)}
 internal fun taskMenu(t:DownloadTask){menu(t.name,buildList {
  if(t.error.isNotBlank())add("错误详情" to {detail(t.error)})
  if(t.state==DownloadState.COMPLETE)add("离线播放" to {playOffline(t)})
  else if(t.state==DownloadState.RUNNING || t.state==DownloadState.RESOLVING)add("暂停" to {act{(download ?: error("服务未连接")).queue.pause(t.id)}})
  else add("开始 / 继续" to {act{val d=download ?: error("服务未连接");ContextCompat.startForegroundService(this@WatchActivity,Intent(this@WatchActivity,DownloadService::class.java));d.queue.start(t.id)}})
  if(t.state==DownloadState.FAILED || t.state==DownloadState.PAUSED)add("重新下载" to {confirm("重新下载？","放弃已下载的断点进度。"){act{val d=download ?: error("服务未连接");ContextCompat.startForegroundService(this@WatchActivity,Intent(this@WatchActivity,DownloadService::class.java));d.queue.start(t.id,true)}}})
  add("删除" to {confirm("删除下载？","删除任务及本应用保存的音频，不删除歌单。"){act{(download ?: error("服务未连接")).queue.delete(t.id)}}})
 })}
 internal fun searchFor(t:Track){query=t.name;pages.setQuery(query);open("");pager.setCurrentItem(1,false)}
 internal fun trackMenu(t:Track){menu(t.name,buildList {
  add("加入播放队列" to {model.play(t,player,true)})
  if(t.ref.isNotBlank()){
   add((if(model.isFavorite(t))"取消收藏" else "收藏到我喜欢") to {model.favorite(t)})
   add("加入指定歌单" to {candidate=t;selectedList=null;open("library")})
   add("下载" to {downloadTrack(t)})
   add("搜索同名换源" to {searchFor(t)})
  }
  if(t.source=="local")add("从列表移除（保留原文件）" to {model.removeLocal(t)})
 })}
}
