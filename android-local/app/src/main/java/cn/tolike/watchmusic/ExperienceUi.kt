package cn.tolike.watchmusic

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable fun MainNavigation(selected:Int,onSelect:(Int)->Unit) {
 val titles=listOf("首页","搜索","我的")
 if(LocalDeviceMode.current==DeviceMode.WATCH) {
  // Display-only indicator: no selectable/clickable modifier, no 48dp targets.
  Row(Modifier.fillMaxWidth().height(12.dp).semantics(mergeDescendants=true){contentDescription="页面指示";stateDescription="${titles[selected.coerceIn(0,2)]}，${selected+1}/3，左右滑动切换"},horizontalArrangement=Arrangement.spacedBy(6.dp,Alignment.CenterHorizontally),verticalAlignment=Alignment.CenterVertically){
   repeat(3){i->Box(Modifier.size(5.dp).background(if(selected==i)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,CircleShape))}
  }
 } else {
  val icons=listOf(R.drawable.ic_home,R.drawable.ic_search,R.drawable.ic_person)
  Surface(Modifier.fillMaxWidth().padding(vertical=8.dp),shape=RoundedCornerShape(22.dp),color=MaterialTheme.colorScheme.surface,tonalElevation=0.dp){
   Row(Modifier.padding(4.dp),horizontalArrangement=Arrangement.spacedBy(4.dp)){
    titles.forEachIndexed{i,title->
     val chosen=selected==i
     val ink=if(chosen)MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
     Row(Modifier.weight(1f).heightIn(min=52.dp).background(if(chosen)MaterialTheme.colorScheme.primaryContainer else androidx.compose.ui.graphics.Color.Transparent,RoundedCornerShape(18.dp)).selectable(chosen,role=Role.Tab,onClick={onSelect(i)}).semantics{contentDescription=title},horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically){
      Icon(painterResource(icons[i]),null,Modifier.size(22.dp),tint=ink)
      Spacer(Modifier.width(6.dp));Text(title,color=ink,style=MaterialTheme.typography.labelMedium,maxLines=1)
     }
    }
   }
  }
 }
}

@Composable fun MiniPlayer(title:String,playing:Boolean,enabled:Boolean,onOpen:()->Unit,onPlay:()->Unit) {
 val watch=BuildConfig.WATCH_BUILD
 Row(Modifier.fillMaxWidth().heightIn(min=48.dp).background(if(watch)MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.surface,RoundedCornerShape(if(watch)0.dp else 10.dp)),verticalAlignment=Alignment.CenterVertically) {
  Row(Modifier.weight(1f).heightIn(min=48.dp).clickable(onClick=onOpen).padding(horizontal=10.dp),verticalAlignment=Alignment.CenterVertically) {
   Text("♪",color=MaterialTheme.colorScheme.primary);Spacer(Modifier.width(8.dp));Text(title,maxLines=1,overflow=TextOverflow.Ellipsis,style=MaterialTheme.typography.bodyMedium)
  }
  if(watch)SymbolButton(if(playing)"暂停" else "播放",if(playing)R.drawable.ic_pause else R.drawable.ic_play,enabled=enabled,onClick=onPlay) else TextButton(onClick=onPlay,enabled=enabled,modifier=Modifier.heightIn(min=48.dp)){Text(if(playing)"暂停" else "播放")}
 }
}

@Composable fun ExperienceDialogs(experience:ExperienceModel,onOpenUpdate:(ReleaseInfo)->Unit) {
 experience.prompt?.let { release ->AlertDialog(onDismissRequest={experience.dismissUpdate()},title={Text("发现新版本 ${release.versionName}")},text={Column(Modifier.heightIn(max=200.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
  Text(release.notes,style=MaterialTheme.typography.bodySmall)
  Text("前往官网下载，覆盖安装保留数据。不会自动下载或安装。",style=MaterialTheme.typography.bodySmall)
  TextButton(onClick={experience.dismissUpdate(true)}){Text("忽略此版本")}
 }},confirmButton={TextButton(onClick={onOpenUpdate(release)}){Text("前往更新")}},dismissButton={TextButton(onClick={experience.dismissUpdate()}){Text("稍后")}}) }
}

/** One merged 48dp+ toggle target; the switch is visual, not a second conflicting click. */
@Composable fun WordLyricsSetting(experience:ExperienceModel) {
 val enabled=experience.wordLyricsEnabled
 Column {
  Row(Modifier.fillMaxWidth().heightIn(min=56.dp).background(if(BuildConfig.WATCH_BUILD)MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.surface,RoundedCornerShape(10.dp)).toggleable(value=enabled,enabled=!experience.lyricSaving,role=Role.Switch,onValueChange=experience::setWordLyrics).semantics{contentDescription="逐字歌词";stateDescription=if(experience.lyricSaving)"保存中" else if(enabled)"已开启" else "已关闭"}.padding(horizontal=10.dp,vertical=4.dp),verticalAlignment=Alignment.CenterVertically){
   Column(Modifier.weight(1f)){
    Text("逐字歌词",style=MaterialTheme.typography.titleSmall)
    Text(if(experience.lyricSaving)"正在保存…" else if(enabled)"开启 · 仅高亮当前行" else "关闭 · 轻量逐行显示",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
   }
   Switch(checked=enabled,onCheckedChange=null,enabled=!experience.lyricSaving)
  }
  Text("需音源提供逐字时间标签；低性能手表建议关闭。",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(horizontal=4.dp,vertical=4.dp))
  if(experience.lyricSettingsError.isNotBlank())Text(experience.lyricSettingsError,color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.labelSmall)
 }
}
