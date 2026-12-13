package cn.tolike.watchmusic
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.compose.runtime.*
import kotlinx.coroutines.*

data class PhoneRecommendedList(val id:String,val source:String,val name:String,val creator:String)
data class PhoneBrowseState(val source:String="",val query:String="",val id:String="",val title:String="",val songs:List<Track> = emptyList(),val lists:List<PhoneRecommendedList> = emptyList(),val page:Int=0,val more:Boolean=false,val busy:Boolean=false,val started:Boolean=false,val error:String="",val note:String="")
/** Generation and append decisions are independent of Android and covered by unit tests. */
internal class PhonePageGeneration {
 private var value=0L
 fun next():Long=++value
 fun current(token:Long)=value==token
}
internal object PhonePaging {
 const val SIZE=10
 const val MAX_ITEMS=200
 fun <T> append(old:List<T>,next:List<T>,id:(T)->String):List<T> = (old+next.take(SIZE)).distinctBy(id).take(MAX_ITEMS)
 fun canContinue(serverMore:Boolean,count:Int)=serverMore && count<MAX_ITEMS
}
class PhoneBrowseModel(app:Application):AndroidViewModel(app) {
 // Reuse the existing ten-item public catalogue contract; no server migration.
 private val api=MusicApi(app)
 var search by mutableStateOf(PhoneBrowseState());private set
 var recommendations by mutableStateOf(PhoneBrowseState());private set
 var playlist by mutableStateOf(PhoneBrowseState());private set
 var chart by mutableStateOf(PhoneBrowseState());private set
 private val jobs=mutableMapOf<String,Job>()
 private val generations=mutableMapOf<String,PhonePageGeneration>()
 private fun get(kind:String)=when(kind){"search"->search;"recommend"->recommendations;"chart"->chart;else->playlist}
 private fun set(kind:String,s:PhoneBrowseState){when(kind){"search"->search=s;"recommend"->recommendations=s;"chart"->chart=s;else->playlist=s}}
 fun search(source:String,q:String){if(source.isBlank()||q.isBlank())return;reset("search",PhoneBrowseState(source=source,query=q.trim().take(100),title="搜索结果"))}
 fun selectSource(source:String){if(search.source!=source){cancel("search");search=PhoneBrowseState(source=source)}}
 fun recommend(source:String){reset("recommend",PhoneBrowseState(source=source,title=if(source=="qq")"QQ每日推荐歌单" else "网易云每日推荐歌单"))}
 fun hotChart(source:String){val title=HotChartContract.title(source) ?: return;reset("chart",PhoneBrowseState(source=source,title=title))}
 fun openPlaylist(p:PhoneRecommendedList){reset("playlist",PhoneBrowseState(source=p.source,id=p.id,title=p.name))}
 fun refresh(kind:String){val s=get(kind);if(s.busy||s.source.isBlank()||(kind=="search"&&s.query.isBlank()))return;reset(kind,s.copy(page=0,more=false,error="",started=false))}
 private fun reset(kind:String,s:PhoneBrowseState){cancel(kind);set(kind,s.copy(busy=false));load(kind,true)}
 fun more(kind:String){val s=get(kind);if(!s.busy&&s.more)load(kind,false)}
 fun retry(kind:String){val s=get(kind);if(!s.busy)load(kind,s.page==0)}
 fun cancel(kind:String){generations.getOrPut(kind){PhonePageGeneration()}.next();jobs.remove(kind)?.cancel();set(kind,get(kind).copy(busy=false))}
 fun enforceSources(allowed:Set<String>){
  listOf("search","recommend","playlist","chart").forEach{kind->val state=get(kind);if(state.source.isNotEmpty()&&state.source !in allowed){cancel(kind);set(kind,PhoneBrowseState(error="该音源已禁用或不在目录中"))}}
 }
 fun cancelAll(){listOf("search","recommend","playlist","chart").forEach(::cancel)}
 private fun load(kind:String,first:Boolean){
  val old=get(kind);if(old.busy||old.source.isBlank())return
  val generation=generations.getOrPut(kind){PhonePageGeneration()};val token=generation.next();val page=if(first)1 else old.page+1
  set(kind,old.copy(busy=true,error="",started=true))
  jobs[kind]=viewModelScope.launch {
   try {
    val parameters=mutableMapOf("source" to old.source,"page" to page.toString())
    if(first)parameters["refresh"]="1"
    if(kind=="search")parameters["q"]=old.query
    if(kind=="playlist")parameters["id"]=old.id
    val next=withTimeout(25000){
     val response=api.get(if(kind=="chart")HotChartContract.PATH else "api/watch/$kind",parameters)
     withContext(Dispatchers.Default){
      ensureActive()
      val tracks=response.optJSONArray("songs");val pls=response.optJSONArray("playlists")
      val songs=if(tracks==null)emptyList() else (0 until minOf(tracks.length(),PhonePaging.SIZE)).map{api.track(tracks.getJSONObject(it),old.source,old.query.takeIf{q->q.isNotBlank()})}
      val lists=if(pls==null)emptyList() else (0 until minOf(pls.length(),PhonePaging.SIZE)).map{val p=pls.getJSONObject(it);PhoneRecommendedList(p.getString("id"),p.getString("source"),p.optString("name","歌单"),p.optString("creator"))}
      val combined=PhonePaging.append(if(first)emptyList() else old.songs,songs){it.key}
      val combinedLists=PhonePaging.append(if(first)emptyList() else old.lists,lists){it.source+":"+it.id}
      val count=if(kind=="recommend")combinedLists.size else combined.size
      // A repeated upstream page must not create an endless load loop.
      val progressed=first || count>(if(kind=="recommend")old.lists.size else old.songs.size)
      old.copy(songs=combined,lists=combinedLists,page=page,more=PhonePaging.canContinue(response.optBoolean("has_more"),count)&&progressed,busy=false,started=true,error="",note=response.optString("note"))
     }
    }
    ensureActive();if(generation.current(token))set(kind,next)
   }catch(e:TimeoutCancellationException){if(generation.current(token))set(kind,get(kind).copy(error="加载超时，点击重试",busy=false))}
   catch(e:CancellationException){throw e}
   catch(e:Exception){if(generation.current(token))set(kind,get(kind).copy(error="加载失败：${e.message}",busy=false))}
   finally{if(generation.current(token)){set(kind,get(kind).copy(busy=false));jobs.remove(kind)}}
  }
 }
}