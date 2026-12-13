package cn.tolike.watchmusic

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.animation.core.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

/** Parse off main; watch recomposes on line changes, not on every clock sample. */
@Composable fun LyricsPanel(raw:String,player:Player?,modifier:Modifier=Modifier,adjustment:Long=0L,wordLyrics:Boolean=false) {
 val watch=LocalDeviceMode.current==DeviceMode.WATCH
 // Key prevents one-frame display/seek of the previous song while parsing.
 val holder=remember(raw){mutableStateOf<LyricDocument?>(null)}
 LaunchedEffect(raw){holder.value=withContext(Dispatchers.Default){LyricDocument.parse(raw)}}
 val document=holder.value
 if(document==null){Box(modifier){Text("读取歌词…",style=MaterialTheme.typography.bodySmall)};return}
 val supportsWords=remember(document){document.lines.map{LyricDisplayPolicy.supportsWords(it)}}
 val useWordTiming=wordLyrics && supportsWords.any{it}
 val listState=key(raw){rememberLazyListState()}
 val lifecycle=LocalLifecycleOwner.current.lifecycle
 val previousActive=remember(raw){intArrayOf(-1)}
 val dragging by listState.interactionSource.collectIsDraggedAsState()
 var follow by remember(raw){mutableStateOf(true)}
 val scrolling by remember(listState){derivedStateOf{listState.isScrollInProgress}}
 LaunchedEffect(dragging,scrolling){if(dragging)follow=false else if(!scrolling && !follow){delay(4000);follow=true}}
 val position=rememberPlaybackPosition(player,LyricDisplayPolicy.tickMs(watch,useWordTiming))
 val active by remember(document,adjustment,position){derivedStateOf{document.indexAt(position.value-adjustment)}}
 LaunchedEffect(raw,active,follow,dragging,watch,lifecycle){
  if(follow && !dragging && document.lines.isNotEmpty())lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED){
   snapshotFlow{listState.layoutInfo.totalItemsCount}.first{it>0}
   val target=WatchPerformance.followTarget(active)
   val layout=listState.layoutInfo
   val item=layout.visibleItemsInfo.firstOrNull{it.index==target}
   val distance=item?.offset?.toFloat() ?: 0f
   val smooth=LyricFollowPolicy.shouldAnimate(previousActive[0],active,item!=null,distance,layout.viewportEndOffset-layout.viewportStartOffset)
   previousActive[0]=active
   if(smooth){
    if(kotlin.math.abs(distance)>.5f)listState.animateScrollBy(distance,tween(LyricFollowPolicy.duration(watch),easing=FastOutSlowInEasing))
   }else listState.scrollToItem(target)
   awaitCancellation()
  }
 }
 LazyColumn(modifier.semantics{contentDescription=if(useWordTiming)"逐字同步歌词" else if(watch)"轻量逐行歌词" else "同步歌词"},state=listState,verticalArrangement=Arrangement.spacedBy(if(watch)2.dp else 8.dp),contentPadding=PaddingValues(top=4.dp,bottom=24.dp)) {
  if(document.lines.isNotEmpty())itemsIndexed(document.lines,key={_,line->line.timeMs},contentType={_,_->"lyric"}){index,line->
   LyricRow(line,index==active,wordLyrics,supportsWords[index],position,adjustment,player!=null){player?.seekTo((line.timeMs+adjustment).coerceAtLeast(0));follow=true}
  }else item{Text(document.plain.ifBlank{raw.ifBlank{"请先选择歌曲"}},modifier=Modifier.padding(8.dp))}
 }
}

@Composable private fun LyricRow(line:DisplayLyricLine,active:Boolean,wordLyrics:Boolean,hasWords:Boolean,position:State<Long>,adjustment:Long,enabled:Boolean,onSeek:()->Unit) {
 val colors=MaterialTheme.colorScheme
 val highlight=animateFloatAsState(if(active)1f else 0f,tween(LyricFollowPolicy.HIGHLIGHT_MS),label="lyricLineHighlight")
 val fill=colors.primaryContainer
 val modifier=Modifier.fillMaxWidth().drawBehind{drawRoundRect(fill.copy(alpha=highlight.value),cornerRadius=CornerRadius(8.dp.toPx()))}.heightIn(min=48.dp).clickable(enabled=enabled,onClick=onSeek).padding(horizontal=8.dp,vertical=10.dp)
 // Disabled/inactive rows never read the playback clock; no color animation.
 if(!LyricDisplayPolicy.useWords(wordLyrics,active,hasWords)){
  Text(line.text,color=if(active)colors.primary else colors.onSurfaceVariant,style=MaterialTheme.typography.titleMedium,modifier=modifier)
 }else{
  val reached by remember(line,position,adjustment){derivedStateOf{LyricDisplayPolicy.reachedWords(line.words,position.value-adjustment-line.wordOffsetMs)}}
  val text=remember(line,reached,colors.primary,colors.onSurfaceVariant){buildAnnotatedString{
   append(line.text)
   LyricDisplayPolicy.wordRanges(line).forEachIndexed{i,range->addStyle(SpanStyle(color=if(i<reached)colors.primary else colors.onSurfaceVariant),range.first,range.last+1)}
  }}
  Text(text,style=MaterialTheme.typography.titleMedium,modifier=modifier)
 }
}
