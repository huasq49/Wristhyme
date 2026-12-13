package cn.tolike.watchmusic
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp

/** Only a deliberate drag past the bottom loads another batch; never idle/fling-prefetch. */
internal class PhoneLoadGesture(private val threshold:Float) {
 private var distance=0f
 private var fired=false
 fun drag(dy:Float,eligible:Boolean):Boolean {
  if(!eligible){distance=0f;return false}
  if(fired)return false
  if(dy>=0){distance=0f;return false}
  distance-=dy
  if(distance<threshold)return false
  fired=true;return true
 }
 fun reset(){distance=0f;fired=false}
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun PhoneBrowsePanel(kind:String,state:PhoneBrowseState,refresh:()->Unit,more:()->Unit,retry:()->Unit,cancel:()->Unit,play:(Track)->Unit,actions:(Track)->Unit,openPlaylist:(PhoneRecommendedList)->Unit,modifier:Modifier=Modifier,save:(()->Unit)?=null){
 val identity=state.source+":"+state.query+":"+state.id
 val listState=key(kind,identity){rememberLazyListState()}
 val latestState by rememberUpdatedState(state)
 val latestMore by rememberUpdatedState(more)
 val threshold=with(LocalDensity.current){40.dp.toPx()}
 val gesture=remember(kind,identity,threshold){PhoneLoadGesture(threshold)}
 val connection=remember(listState,gesture){object:NestedScrollConnection {
  override fun onPostScroll(consumed:Offset,available:Offset,source:NestedScrollSource):Offset {
   val s=latestState
   if(source==NestedScrollSource.UserInput && gesture.drag(available.y,!listState.canScrollForward&&s.more&&!s.busy&&s.error.isBlank()))latestMore()
   return Offset.Zero
  }
  override suspend fun onPostFling(consumed:Velocity,available:Velocity):Velocity {gesture.reset();return Velocity.Zero}
 }}
 val refreshing=state.busy&&state.page==0
 PullToRefreshBox(isRefreshing=refreshing,onRefresh={if(state.started&&!state.busy)refresh()},modifier=modifier.nestedScroll(connection)){
  LazyColumn(state=listState,modifier=Modifier.fillMaxSize(),contentPadding=PaddingValues(bottom=12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
   if(!state.started){item("idle"){Text(if(kind=="search")"输入关键词开始搜索" else "点击刷新加载歌单",style=MaterialTheme.typography.bodyMedium)} }
   else {
    item("controls"){
     Column {
      Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween){
       Text(if(kind=="recommend")"平台公开推荐歌单" else "已加载 ${state.songs.size} 首",style=MaterialTheme.typography.titleSmall)
       if(state.busy)TextButton(onClick=cancel){Text("取消加载")}
       else TextButton(onClick=refresh){Text("刷新")}
      }
      if(kind=="chart"&&state.note.isNotBlank())Text(state.note,style=MaterialTheme.typography.labelSmall)
      if(save!=null && state.songs.isNotEmpty())TextButton(onClick=save){ActionLabel("保存到本机歌单",R.drawable.ic_plus)}
      Text(if(kind=="recommend")"非账号个性化日推 · 点开歌单后才获取歌曲" else "每批10首 · 下拉刷新 · 上拉到底加载更多",style=MaterialTheme.typography.labelSmall)
     }
    }
    if(state.busy)item("loading"){Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically){CircularProgressIndicator(Modifier.size(20.dp),strokeWidth=2.dp);Spacer(Modifier.width(8.dp));Text("加载中…",style=MaterialTheme.typography.bodySmall)}}
    if(state.error.isNotBlank())item("error"){OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){Text(state.error,color=MaterialTheme.colorScheme.error);TextButton(onClick=retry){Text("重试（保留已加载内容）")}}}}
    if(kind=="recommend")items(state.lists,key={"playlist:"+it.source+":"+it.id}){p->
     AppButton(kind=ActionStyle.Tonal,onClick={openPlaylist(p)},modifier=Modifier.fillMaxWidth()){
      Column(Modifier.fillMaxWidth()){Text(p.name,style=MaterialTheme.typography.titleSmall);if(p.creator.isNotBlank())Text(p.creator,style=MaterialTheme.typography.labelSmall,maxLines=2)}
     }
    }
    else items(state.songs,key={"song:"+it.key}){t->TrackRow(t,{play(t)},{actions(t)})}
    if(!state.busy&&state.error.isBlank())item("footer"){
     when {
      state.page==0->TextButton(onClick=retry,modifier=Modifier.fillMaxWidth()){Text("继续加载")}
      state.more->TextButton(onClick=more,modifier=Modifier.fillMaxWidth()){Text(if(kind=="recommend")"上拉 / 点击加载更多歌单" else "上拉 / 点击加载下10首")}
      else->Text(if(maxOf(state.songs.size,state.lists.size)>=PhonePaging.MAX_ITEMS)"已加载200项，可刷新或缩小搜索范围" else if(state.songs.isEmpty()&&state.lists.isEmpty())"暂无结果" else "已加载完毕",style=MaterialTheme.typography.labelMedium,modifier=Modifier.fillMaxWidth().padding(12.dp))
     }
    }
   }
  }
 }
}
