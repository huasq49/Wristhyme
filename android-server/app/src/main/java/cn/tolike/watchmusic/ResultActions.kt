package cn.tolike.watchmusic

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel

@Composable
fun ResultActions(track: Track, onDownload: (Track)->Unit, library: LibraryModel=viewModel()) {
 var saving by remember(track.key) { mutableStateOf(false) }
 Column {
  val labels=SearchRanking.labels(track)
  if(labels.isNotEmpty()) Text(labels.joinToString(" · "),style=MaterialTheme.typography.labelSmall)
  Row {
   AppButton(onClick={saving=true}) { Text("收藏") }
   AppButton(onClick={onDownload(track)}) { Text("下载") }
  }
 }
 if(saving) AlertDialog(onDismissRequest={saving=false},title={Text("收藏 ${track.name}")},text={
  Column {
   Text(library.status)
   if(library.lists.isEmpty()) Text("请先在歌单页创建歌单")
   library.lists.take(20).forEach { list -> AppButton(enabled=!library.busy,onClick={library.add(list.id,track)}) { Text(list.name) } }
  }
 },confirmButton={AppButton(onClick={saving=false}) { Text("关闭") }})
}