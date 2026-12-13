package cn.tolike.wristhyme

import android.graphics.Color
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.*
import android.widget.*
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import cn.tolike.watchmusic.*
import kotlinx.coroutines.*

/** Position sampling touches only visible progress or changed lyric rows, never the page lists. */
internal class WatchPlayerPage(private val a:WatchActivity):LinearLayout(a) {
 private val title=textView(a,size=16f)
 private val artist=textView(a,size=12f)
 private val info=column(a)
 private val lyricList=RecyclerView(a)
 private val lyricAdapter=LyricAdapter()
 private val seek=SeekBar(a)
 private val time=textView(a,size=11f)
 private val progress=column(a)
 private val toggle=symbolButton(a,R.drawable.ic_lyrics,"歌词"){lyrics=!lyrics;if(lyrics){followAt=0;followPending=true};panes();tick();a.restartClock()}
 private val play=symbolButton(a,R.drawable.ic_play,"播放"){a.toggle()}
 private var lyrics=false
 private var dragging=false
 private var adjustment=0L
 private var key:String?=null
 private var raw:String?=null
 private var document:LyricDocument?=null
 private var parseJob:Job?=null
 private var followAt=0L
 private var followPending=false
 private var active=-1
 private var wordCount=-1
 private var lastWordEnabled=false
 private var hasWords=false
 init {
  orientation=VERTICAL
  title.gravity=Gravity.CENTER;title.maxLines=3;artist.gravity=Gravity.CENTER;info.gravity=Gravity.CENTER
  info.addView(title);info.addView(artist);addView(info,LayoutParams(-1,0,1f))
  lyricList.layoutManager=LinearLayoutManager(a);lyricList.adapter=lyricAdapter;lyricList.itemAnimator=null;lyricList.clipToPadding=false;lyricList.setPadding(0,dp(a,4),0,dp(a,24));lyricList.contentDescription="同步歌词"
  lyricList.addOnScrollListener(object:RecyclerView.OnScrollListener(){override fun onScrollStateChanged(v:RecyclerView,state:Int){if(state==RecyclerView.SCROLL_STATE_DRAGGING){followAt=Long.MAX_VALUE;followPending=true}else if(state==RecyclerView.SCROLL_STATE_IDLE && followPending)followAt=SystemClock.uptimeMillis()+4000}})
  addView(lyricList,LayoutParams(-1,0,1f))
  seek.max=1000;seek.contentDescription="播放进度";seek.minimumHeight=dp(a,48)
  seek.setOnSeekBarChangeListener(object:SeekBar.OnSeekBarChangeListener{
   override fun onStartTrackingTouch(b:SeekBar){dragging=true}
   override fun onProgressChanged(b:SeekBar,v:Int,user:Boolean){}
   override fun onStopTrackingTouch(b:SeekBar){val d=a.player?.duration ?: 0;if(d>0)a.player?.seekTo(d*b.progress/1000);dragging=false;tick()}
  });progress.addView(seek);progress.addView(time);addView(progress)
  val controls=row(a);controls.gravity=Gravity.CENTER
  listOf(symbolButton(a,R.drawable.ic_back,"返回"){a.back()},toggle,play,symbolButton(a,R.drawable.ic_more,"更多"){more()}).forEach{controls.addView(it,LayoutParams(0,dp(a,48),1f))};addView(controls);panes()
 }
 private fun panes(){info.isVisible=!lyrics;lyricList.isVisible=lyrics;progress.isVisible=!lyrics;toggle.setImageResource(if(lyrics)R.drawable.ic_info else R.drawable.ic_lyrics);toggle.contentDescription=if(lyrics)"歌曲信息" else "歌词"}
 fun render(){val m=a.model
  if(key!=m.current?.key){key=m.current?.key;raw=null;document=null;active=-1;wordCount=-1;followAt=0;followPending=true}
  adjustment=m.lyricDelay
  title.text=m.current?.name ?: "选择一首喜欢的歌";artist.text=m.current?.artist ?: ""
  play.setImageResource(if(a.player?.isPlaying==true)R.drawable.ic_pause else R.drawable.ic_play);play.contentDescription=if(a.player?.isPlaying==true)"暂停" else "播放";play.isEnabled=(a.player?.mediaItemCount ?: 0)>0
  if(raw!=m.lyric){raw=m.lyric;document=null;active=-1;wordCount=-1;hasWords=false;followAt=0;followPending=true;lyricAdapter.notifyDataSetChanged();parseJob?.cancel();val token=m.lyric
   parseJob=a.lifecycleScope.launch{val parsed=withContext(Dispatchers.Default){LyricDocument.parse(token)};if(raw==token){document=parsed;hasWords=parsed.lines.any{LyricDisplayPolicy.supportsWords(it)};lyricAdapter.notifyDataSetChanged();tick();a.restartClock()}}
  };tick()
 }
 fun interval()=if(lyrics)LyricDisplayPolicy.tickMs(true,a.experience.wordLyricsEnabled && hasWords)else 500L
 fun tick(){val p=a.player;val pos=(p?.currentPosition ?: 0).coerceAtLeast(0);val duration=(p?.duration ?: 0).coerceAtLeast(0)
  if(!lyrics){seek.isEnabled=duration>0;if(!dragging)seek.progress=if(duration>0)(pos.coerceAtMost(duration)*1000/duration).toInt()else 0;val t=timeText(pos)+" / "+timeText(duration);if(time.text.toString()!=t)time.text=t;return}
  val doc=document ?: return;val next=doc.indexAt(pos-adjustment);val words=a.experience.wordLyricsEnabled
  val reached=doc.lines.getOrNull(next)?.takeIf{words && LyricDisplayPolicy.supportsWords(it)}?.let{LyricDisplayPolicy.reachedWords(it.words,pos-adjustment-it.wordOffsetMs)} ?: -1
  val changed=next!=active;val old=active;val modeChanged=words!=lastWordEnabled;val rebind=changed || reached!=wordCount || modeChanged
  // The running clock reads interval() each tick; never recursively restart it here.
  active=next;wordCount=reached;lastWordEnabled=words
  if(rebind){if(changed && old in doc.lines.indices)lyricAdapter.notifyItemChanged(old);if(next in doc.lines.indices)lyricAdapter.notifyItemChanged(next)}
  val target=WatchLyricNavigation.followTarget(next,doc.lines.size)
  if((changed || followPending) && target!=null && SystemClock.uptimeMillis()>=followAt && lyricList.scrollState!=RecyclerView.SCROLL_STATE_DRAGGING){followPending=false;val lm=lyricList.layoutManager as LinearLayoutManager;val v=lm.findViewByPosition(target);val distance=(v?.top ?: 0)-lyricList.paddingTop
   if(LyricFollowPolicy.shouldAnimate(old,next,v!=null,distance.toFloat(),lyricList.height))lyricList.smoothScrollBy(0,distance)else lm.scrollToPositionWithOffset(target,0)
  }
 }
 fun dispose(){parseJob?.cancel();lyricList.stopScroll()}
 private fun more(){a.menu("播放与歌词",buildList {
  if(a.model.current!=null)add("重新播放" to {a.model.selectQueue(a.player?.currentMediaItemIndex ?: 0,a.player)})
  if(a.player?.hasPreviousMediaItem()==true)add("上一首" to {a.player?.seekToPreviousMediaItem()})
  if(a.player?.hasNextMediaItem()==true)add("下一首" to {a.player?.seekToNextMediaItem()})
  add("队列" to {a.open("queue")})
  add(a.model.playbackMode.title to {a.playbackModes()})
  a.model.current?.takeIf{it.ref.isNotBlank()}?.let{t->add("收藏" to {a.model.favorite(t)});add("下载" to {a.downloadTrack(t)})}
  add("歌词校准 ${adjustment}ms" to {a.menu("歌词校准",listOf("提前100ms" to {a.model.adjustLyrics(adjustment-100)},"延后100ms" to {a.model.adjustLyrics(adjustment+100)},"重置" to {a.model.adjustLyrics(0)}))})
  if(!a.model.lyricLoading)add("刷新歌词" to {a.model.retryLyrics()})
  if(a.model.lyricError.isNotBlank())add("歌词错误详情" to {a.detail(a.model.lyricError)})
  if(a.model.current!=null)add("导入歌词" to {a.pickLyrics()})
  add("恢复歌词跟随" to {followAt=0;followPending=true;tick()})
  add("定位进度" to {val bar=SeekBar(a).apply{max=1000;val p=a.player;val duration=(p?.duration ?: 0).coerceAtLeast(0);progress=if(duration>0)((p?.currentPosition ?: 0).coerceIn(0,duration)*1000/duration).toInt() else 0;minimumHeight=dp(a,48)};android.app.AlertDialog.Builder(a).setTitle("播放进度").setView(bar).setPositiveButton("跳转"){_,_->val d=a.player?.duration ?: 0;if(d>0)a.player?.seekTo(d*bar.progress/1000)}.setNegativeButton("取消",null).show()})
 })}
 private inner class LyricAdapter:RecyclerView.Adapter<LyricHolder>() {
  override fun getItemCount()=document?.lines?.size?.takeIf{it>0} ?: 1
  override fun onCreateViewHolder(p:ViewGroup,t:Int)=LyricHolder(textView(p.context,size=16f).apply{minimumHeight=dp(a,48);setPadding(dp(a,8),dp(a,10),dp(a,8),dp(a,10));layoutParams=RecyclerView.LayoutParams(-1,-2)})
  override fun onBindViewHolder(h:LyricHolder,i:Int){val line=document?.lines?.getOrNull(i);val selected=line!=null && i==active
   h.text.setTextColor(if(selected)WatchColors.PRIMARY else WatchColors.ON_SURFACE_VARIANT);h.text.setBackgroundColor(if(selected)WatchColors.PRIMARY_CONTAINER else Color.TRANSPARENT)
   h.text.text=if(line==null)document?.plain?.ifBlank{raw.orEmpty().ifBlank{"请先选择歌曲"}} ?: "读取歌词…" else if(selected && wordCount>=0){SpannableStringBuilder(line.text).apply{LyricDisplayPolicy.wordRanges(line).forEachIndexed{n,r->setSpan(ForegroundColorSpan(if(n<wordCount)WatchColors.PRIMARY else WatchColors.ON_SURFACE_VARIANT),r.first,r.last+1,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)}}}else line.text
   h.text.setOnClickListener{line?.let{a.player?.seekTo((it.timeMs+adjustment).coerceAtLeast(0));followAt=0;followPending=true;tick()}};h.text.isClickable=line!=null && a.player!=null
  }
 }
 private class LyricHolder(val text:TextView):RecyclerView.ViewHolder(text)
}
