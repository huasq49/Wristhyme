package cn.tolike.wristhyme

import android.text.InputFilter
import android.view.View
import android.view.Gravity
import android.text.TextUtils
import android.view.inputmethod.EditorInfo
import android.widget.*
import androidx.core.widget.doAfterTextChanged
import cn.tolike.watchmusic.*

/** Stable page Views; asynchronous list diffs never rebuild EditText or reset its focus. */
internal class WatchPages(private val a:WatchActivity) {
 private val home=WatchRows()
 private val search=WatchRows()
 private val mine=WatchRows()
 private val homeGate=WatchRenderGate()
 private val searchGate=WatchRenderGate()
 private val mineGate=WatchRenderGate()
 private val searchHeaderGate=WatchRenderGate()
 private val routeGate=WatchRenderGate()
 private val input=EditText(a).apply {hint="歌曲 / 歌手";setSingleLine(true);textSize=14f;setTextColor(WatchColors.ON_SURFACE);setHintTextColor(WatchColors.ON_SURFACE_VARIANT);imeOptions=EditorInfo.IME_ACTION_SEARCH;filters=arrayOf(InputFilter.LengthFilter(100));setText(a.query);contentDescription="搜索关键词"}
 private val sourceButton=Button(a).apply {isAllCaps=false;setTextColor(WatchColors.PRIMARY);background=ripple();minHeight=0;minimumHeight=0;minWidth=0;minimumWidth=0;textSize=12f;maxWidth=dp(a,110);setPadding(dp(a,8),0,dp(a,8),0);maxLines=1;ellipsize=TextUtils.TruncateAt.END}
 private val status=textView(a,size=11f).apply{maxLines=1;ellipsize=TextUtils.TruncateAt.END;minimumHeight=dp(a,18)}
 private val searchList=listView(a,search)
 private val cancel=symbolButton(a,R.drawable.ic_close,"取消搜索或解析"){a.browse.cancel("search");a.model.cancelParsing()}
 private val sources get()=a.model.sourceCatalog.associate{it.id to it.name}
 val views:List<View>
 init {
  input.doAfterTextChanged{a.query=it?.toString() ?: ""}
  input.setOnEditorActionListener{_,action,_->if(action==EditorInfo.IME_ACTION_SEARCH){submit();true}else false}
  sourceButton.setOnClickListener{a.menu("选择音源",sources.map{(id,name)->name to {a.source=id;a.browse.selectSource(id);render()}}+listOf("刷新音源目录" to {a.model.refreshSources()}))}
   val bar=row(a);bar.setPadding(dp(a,8),dp(a,8),dp(a,8),0);bar.addView(input,LinearLayout.LayoutParams(0,dp(a,48),1f));bar.addView(symbolButton(a,R.drawable.ic_search,"搜索"){submit()})
   val tools=row(a);tools.setPadding(dp(a,8),0,dp(a,8),0);tools.addView(sourceButton,LinearLayout.LayoutParams(-2,dp(a,36)));tools.addView(status,LinearLayout.LayoutParams(0,-2,1f));tools.addView(cancel)
   val searchPage=column(a);searchPage.addView(bar);searchPage.addView(tools);searchPage.addView(searchList,LinearLayout.LayoutParams(-1,0,1f))
   pagingGestures(searchList,{a.browse.refresh("search")},{a.browse.more("search")})
  views=listOf(listView(a,home),searchPage,listView(a,mine))
 }
 fun setQuery(q:String){input.setText(q);input.setSelection(input.length())}
 private fun submit(){a.hideKeyboard();if(a.model.sourceCatalog.none{it.id==a.source}){a.detail("请先选择已启用音源");return};a.browse.search(a.source,a.query);searchList.scrollToPosition(0)}
 private fun heading(id:String,title:String)=WatchRow(id,title,heading=true)
 private fun action(id:String,title:String,sub:String="",enabled:Boolean=true,run:()->Unit)=WatchRow(id,title,sub,enabled=enabled,click=run)
 private fun track(t:Track,play:(()->Unit)?=null)=WatchRow(t.key,t.name,t.artist,click=play ?: {a.model.play(t,a.player)},more={a.trackMenu(t)})
 fun render(tab:Int=a.currentTab()){val m=a.model;val e=a.experience;val state=a.browse.search
  a.source=AdminCatalog.select(a.source,m.sourceCatalog)
   if(tab==1 && searchHeaderGate.changed(a.source,m.status,m.busy,m.sourceCatalog,state.busy,state.error,state.songs.size)){sourceButton.text=(sources[a.source] ?: "暂无音源")+" ▾";input.hint=if(a.source=="bilibili")"视频 / UP主" else "歌曲 / 歌手";status.text=if(state.busy)"加载10首…" else if(m.busy)m.status else if(state.error.isNotBlank())"加载失败 · 点下方重试" else "已加载 ${state.songs.size} 首";cancel.visibility=if(state.busy||m.busy)View.VISIBLE else View.GONE}
  if(tab==0 && homeGate.changed(m.lists,m.recent,m.sourceCatalog))home.submitList(buildList {
   add(heading("home","听你喜欢"))
   add(heading("hot-chart-heading","热歌榜"))
   for((src,name) in HotChartContract.entries)if(m.sourceCatalog.any{it.id==src})add(action("hot-chart:$src",name,"官方公开榜单 · 点开加载10首"){a.openHotChart(src)})
   add(heading("recommend-heading","每日推荐歌单"))
    for((src,name) in listOf("qq" to "QQ音乐每日推荐歌单","netease" to "网易云每日推荐歌单"))if(m.sourceCatalog.any{it.id==src})add(action("recommend:$src",name,"平台公开推荐 · 点开加载"){a.openRecommendations(src)})
    add(heading("saved","收藏歌单"))
   if(m.lists.isEmpty())add(WatchRow("empty-saved","还没有歌单，收藏第一首喜欢的歌吧"))
   m.lists.take(3).forEach{p->add(action("list:${p.id}",p.name,"${p.tracks.size} 首"){a.selectedList=p.id;a.open("library")})}
   add(heading("recent","最近播放"));if(m.recent.isEmpty())add(WatchRow("empty-recent","向左滑动，搜索喜欢的歌"));m.recent.forEach{t->add(track(t){m.playList(m.recent,t.key,a.player)})}
  })
  if(tab==1 && searchGate.changed(state,m.busy))search.submitList(browseRows("search",state))
  if(tab==2 && mineGate.changed(m.playbackMode,m.resolutionStatus,m.deviceEnabled,m.deviceBusy,m.deviceStatus,e.wordLyricsEnabled,e.lyricSaving,e.lyricSettingsError,e.checking,e.updateStatus,e.available))mine.submitList(buildList {
   add(action("statistics","匿名设备统计："+if(m.deviceEnabled)"已开启" else "已关闭",m.deviceStatus,!m.deviceBusy){a.menu("匿名设备统计",listOf("隐私说明" to {a.detail(DeviceIdentity.NOTICE)},"同意并开启" to {a.confirm("匿名设备统计",DeviceIdentity.NOTICE){m.setDeviceStatistics(true)}},"关闭 / 重试清除" to {a.confirm("关闭统计？",DeviceIdentity.NOTICE){m.setDeviceStatistics(false)}}))})
   add(heading("mine","我的音乐"));add(action("words","逐字歌词",if(e.lyricSaving)"正在保存…" else if(e.wordLyricsEnabled)"已开启 · 仅高亮当前行" else "已关闭 · 轻量逐行同步",!e.lyricSaving){e.setWordLyrics(!e.wordLyricsEnabled)})
   add(WatchRow("word-note","需音源提供逐字时间标签；低性能手表建议关闭。",e.lyricSettingsError))
   add(action("playback-mode",m.playbackMode.title){a.playbackModes()})
   add(WatchRow("resolution",m.resolutionStatus,"在线歌曲信息用于服务器端第三方解析；本地音乐库不会上传。"))
   for((id,title) in listOf("library" to "收藏 / 歌单","local" to "本地音乐","downloads" to "下载管理"))add(action(id,title){if(id=="library"){a.selectedList=null;a.candidate=null};a.open(id)})
   add(action("update",if(e.checking)"正在检查…" else "检查更新",e.updateStatus,!e.checking){e.checkUpdates(true)})
   if(e.available?.compatible(android.os.Build.VERSION.SDK_INT)==true)add(action("release","查看新版本"){e.showUpdate()})
   add(WatchRow("version","Wristhyme 手表版 ${BuildConfig.VERSION_NAME}","Android View 界面"))
  })
 }
 fun invalidateRoute(){routeGate.reset()}
 fun routeChanged(route:String):Boolean {val m=a.model;val l=a.library
  return when(route){
    "chart"->routeGate.changed(route,a.browse.chart,m.busy)
    "recommend"->routeGate.changed(route,a.browse.recommendations,m.busy)
    "playlist"->routeGate.changed(route,a.browse.playlist,m.busy,l.busy,l.status)
    "local"->routeGate.changed(route,m.locals)
   "queue"->routeGate.changed(route,m.queue,m.current,m.playbackMode)
   "downloads"->routeGate.changed(route,a.tasks,a.download!=null,a.download?.loadError)
   "library"->routeGate.changed(route,l.lists,l.status,l.busy,a.selectedList,a.candidate)
   else->false
  }
 }
 fun routeRows(route:String):List<WatchRow> {val m=a.model;val l=a.library
  return when(route){
    "chart"->browseRows("chart",a.browse.chart)
    "recommend"->browseRows("recommend",a.browse.recommendations)
    "playlist"->browseRows("playlist",a.browse.playlist)
    "local"->buildList{add(action("pick","选择本地音频"){a.pickLocal()});add(WatchRow("note","只读取你选择的文件，不扫描或上传音乐库。"));m.locals.forEach{t->add(track(t){m.playList(m.locals,t.key,a.player)})}}
   "queue"->buildList{
    add(action("mode",m.playbackMode.title){a.playbackModes()})
    if(m.queue.isEmpty())add(WatchRow("empty","队列为空，在歌曲更多菜单中添加"))else{
     add(action("clear","清空队列"){a.confirm("清空播放队列？","停止播放，不删除歌单或下载。"){m.clearQueue(a.player)}})
     m.queue.forEachIndexed{i,t->add(WatchRow("queue:$i", "${if(t.key==m.current?.key)"▶ " else ""}${i+1}. ${t.name}",t.artist,click={m.selectQueue(i,a.player)},more={a.menu(t.name,buildList{
      if(i>0)add("上移" to {m.moveQueue(i,i-1,a.player)})
      if(i<m.queue.lastIndex)add("下移" to {m.moveQueue(i,i+1,a.player)})
      add("移除" to {m.removeQueue(i,a.player)})
     })}))}
    }
   }
   "downloads"->buildList {
    val complete=completedDownloads(a.tasks);add(action("all","播放全部 · ${complete.size}",enabled=complete.isNotEmpty()){a.playOffline(complete.first())})
    add(WatchRow("notice",a.download?.loadError ?: if(a.download==null)"下载服务连接中…" else "未完成任务点开管理；已完成歌曲长按管理。"))
    if(a.tasks.isEmpty())add(WatchRow("empty","暂无下载，在歌曲更多菜单中添加"))
    a.tasks.forEach{t->val state=when(t.state){DownloadState.QUEUED->"等待下载";DownloadState.RESOLVING->"解析中";DownloadState.RUNNING->"下载中";DownloadState.PAUSED->"已暂停";DownloadState.FAILED->"下载失败";DownloadState.COMPLETE->"已完成"};add(WatchRow(t.id,t.name,"$state · ${t.bytes/1024} KB"+(t.total?.takeIf{it>0}?.let{" · ${t.bytes*100/it}%"} ?: ""),click={if(t.state==DownloadState.COMPLETE)a.playOffline(t)else a.taskMenu(t)},more={a.taskMenu(t)}))}
   }
   "library"->buildList {
    if(l.status.startsWith("操作失败"))add(WatchRow("error",l.status))
    val p=l.lists.find{it.id==a.selectedList}
    if(p==null){
     add(action("new","新建歌单",enabled=!l.busy){a.input("新建歌单"){l.create(it)}})
     add(action("import","导入歌单",enabled=!l.busy){a.importLists()});add(action("export","导出歌单",enabled=!l.busy){a.exportLists()})
     if(l.lists.isEmpty())add(WatchRow("empty","还没有歌单，先收藏歌曲或新建歌单"))
     l.lists.forEach{p0->add(WatchRow(p0.id,p0.name,"${p0.tracks.size} 首",click={a.selectedList=p0.id;a.render()},more={playlistMenu(p0)}))}
    }else {
     add(heading("name",p.name));add(action("all","播放全部 · ${p.tracks.size}",enabled=p.tracks.isNotEmpty()){m.playSavedList(p.tracks,p.tracks.first(),a.player)})
     a.candidate?.takeIf{it.ref.isNotBlank()}?.let{t->add(action("add","添加所选歌曲：${t.name}",enabled=!l.busy){l.add(p.id,t);a.candidate=null})}
     add(action("manage","管理歌单"){playlistMenu(p)})
     if(p.tracks.isEmpty())add(WatchRow("empty","歌单为空，在歌曲更多菜单中添加"))
     p.tracks.forEachIndexed{i,t->add(WatchRow(t.source+":"+t.sourceId,"${i+1}. ${t.name}",t.artist,click={m.playSavedList(p.tracks,t,a.player)},more={a.menu(t.name,buildList{
      add("更多歌曲操作" to {a.trackMenu(t.asTrack())})
      if(i>0)add("上移" to {l.move(p.id,t,i-1)})
      if(i<p.tracks.lastIndex)add("下移" to {l.move(p.id,t,i+1)})
      add("移出歌单" to {l.remove(p.id,t)})
     })}))}
    }
   }
   else->emptyList()
  }
 }
  private fun browseRows(kind:String,state:BrowseState):List<WatchRow> = buildList {
   if(!state.started && state.page==0){add(WatchRow("browse:idle",if(kind=="search")"输入关键词开始搜索" else "点刷新加载","每批10首 · 上拉到底加载更多"));if(kind=="search")return@buildList}
   add(action("browse:refresh","刷新首批10"+(if(kind=="recommend")"个歌单" else "首"),if(kind=="recommend")"公开推荐，非账号个性化日推" else "下拉刷新 · 上拉到底加载更多",!state.busy){a.browse.refresh(kind)})
   if(kind=="chart"&&state.note.isNotBlank())add(WatchRow("browse:chart-note",state.note))
   if(kind=="playlist" && state.songs.isNotEmpty())add(action("browse:save","保存已加载的 ${state.songs.size} 首",a.library.status,!a.library.busy){a.input("本机歌单名称",state.title.take(50)){a.library.createFrom(it,state.songs)}})
   if(a.model.busy)add(action("browse:parse","正在解析歌曲 · 点击取消"){a.model.cancelParsing()})
   if(state.busy)add(action("browse:loading","正在加载… · 点击取消"){a.browse.cancel(kind)})
   if(state.error.isNotBlank())add(action("browse:error",state.error,"点击重试，保留已加载结果"){a.browse.retry(kind)})
   if(kind=="recommend")state.lists.forEach{p->add(action("playlist:"+p.id,p.name,p.creator){a.openPlaylist(p)})}
   else state.songs.forEach{t->add(track(t){a.model.playList(state.songs,t.key,a.player)})}
   if(!state.busy&&state.error.isBlank()) {
    if(state.more)add(action("browse:more","上拉 / 点击加载下一批10"+(if(kind=="recommend")"个" else "首")){a.browse.more(kind)})
    else if(state.page>0)add(WatchRow("browse:end",if(state.songs.isEmpty()&&state.lists.isEmpty())"暂无结果" else if(maxOf(state.songs.size,state.lists.size)>=WatchPaging.MAX_ITEMS)"已加载200项，请刷新或缩小搜索范围" else "已加载完毕"))
    else add(action("browse:retry","继续加载"){a.browse.retry(kind)})
   }
  }
 private fun playlistMenu(p:SavedPlaylist){val l=a.library;a.menu(p.name,buildList {
  if(p.tracks.isNotEmpty())add("播放全部" to {a.model.playSavedList(p.tracks,p.tracks.first(),a.player)})
  a.candidate?.takeIf{it.ref.isNotBlank()}?.let{t->add("添加所选歌曲" to {l.add(p.id,t);a.candidate=null})}
  add("重命名" to {a.input("重命名",p.name){l.rename(p.id,it)}})
  add("复制歌单" to {a.input("复制歌单",p.name.take(47)+" 副本"){l.duplicate(p.id,it)}})
  if(p.tracks.size>1)add("歌曲排序" to {a.menu("歌曲排序",PlaylistOrder.entries.map{order->order.title to {l.sort(p.id,order)}})})
  if(p.tracks.isNotEmpty())add("清空歌曲" to {a.confirm("清空 ${p.name}？","只移除歌单歌曲，不删除下载音频。"){l.clear(p.id)}})
  add("删除歌单" to {a.confirm("删除 ${p.name}？","仅删除本机歌单，不删除下载音频。"){l.delete(p.id);if(a.selectedList==p.id)a.selectedList=null}})
 })}
}
