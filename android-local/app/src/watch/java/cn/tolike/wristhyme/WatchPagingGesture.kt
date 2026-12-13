package cn.tolike.wristhyme
import android.view.MotionEvent
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.abs
/** One load per deliberate vertical gesture. No idle prefetch or repeated fling requests. */
internal fun pagingGestures(list:RecyclerView,refresh:()->Unit,more:()->Unit) {
 var x=0f;var y=0f;var top=false;var fired=false;var vertical=false
 list.addOnItemTouchListener(object:RecyclerView.SimpleOnItemTouchListener(){
  override fun onInterceptTouchEvent(rv:RecyclerView,e:MotionEvent):Boolean {
   when(e.actionMasked){
    MotionEvent.ACTION_DOWN->{x=e.x;y=e.y;top=!rv.canScrollVertically(-1);fired=false;vertical=false}
    MotionEvent.ACTION_MOVE->{val dy=e.y-y;vertical=abs(dy)>abs(e.x-x)*1.3f&&abs(dy)>dp(rv.context,16)
     if(vertical)rv.parent?.requestDisallowInterceptTouchEvent(true)
     if(!fired&&vertical&&dy < -dp(rv.context,36)&&!rv.canScrollVertically(1)){fired=true;more()}
    }
    MotionEvent.ACTION_UP->{if(!fired&&top&&vertical&&e.y-y>dp(rv.context,64)){fired=true;refresh()};rv.parent?.requestDisallowInterceptTouchEvent(false)}
    MotionEvent.ACTION_CANCEL->{fired=true;rv.parent?.requestDisallowInterceptTouchEvent(false)}
   }
   return false
  }
 })
}