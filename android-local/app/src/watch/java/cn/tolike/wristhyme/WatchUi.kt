package cn.tolike.wristhyme

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView

internal object WatchColors {
 val BACKGROUND=0xFF0C1017.toInt()
 val ON_SURFACE=0xFFEAF0FA.toInt()
 val ON_SURFACE_VARIANT=0xFFBBC6D8.toInt()
 val PRIMARY=0xFFC8BAFF.toInt()
 val PRIMARY_CONTAINER=0xFF42345F.toInt()
 val ERROR=0xFFFFB4B0.toInt()
}
internal fun dp(c:Context,n:Int)=(c.resources.displayMetrics.density*n+.5f).toInt()
internal fun textView(c:Context,s:String="",size:Float=14f)=TextView(c).apply {
 text=s; textSize=size; setTextColor(WatchColors.ON_SURFACE); includeFontPadding=false
}
internal fun column(c:Context)=LinearLayout(c).apply {orientation=LinearLayout.VERTICAL}
internal fun row(c:Context)=LinearLayout(c).apply {orientation=LinearLayout.HORIZONTAL;gravity=Gravity.CENTER_VERTICAL}
internal fun ripple()=RippleDrawable(ColorStateList.valueOf(0x22ffffff),null,android.graphics.drawable.ColorDrawable(Color.WHITE))
internal fun symbolButton(c:Context,icon:Int,label:String,action:()->Unit)=ImageButton(c).apply {
 setImageResource(icon); imageTintList=ColorStateList.valueOf(WatchColors.PRIMARY)
 contentDescription=label; background=ripple(); setPadding(dp(c,13),dp(c,13),dp(c,13),dp(c,13))
 scaleType=ImageView.ScaleType.FIT_CENTER
 layoutParams=LinearLayout.LayoutParams(dp(c,48),dp(c,48));setOnClickListener{action()}
}
internal data class WatchRow(val id:String,val title:String,val subtitle:String="",val enabled:Boolean=true,
 val heading:Boolean=false,val click:(()->Unit)?=null,val more:(()->Unit)?=null)

/** Only visible rows allocate Views. Callbacks resolve the current diffed row, never stale indices. */
internal class WatchRows:ListAdapter<WatchRow,WatchRows.Holder>(object:DiffUtil.ItemCallback<WatchRow>(){
 override fun areItemsTheSame(a:WatchRow,b:WatchRow)=a.id==b.id
 override fun areContentsTheSame(a:WatchRow,b:WatchRow)=a.title==b.title && a.subtitle==b.subtitle && a.enabled==b.enabled && a.heading==b.heading && (a.click==null)==(b.click==null) && (a.more==null)==(b.more==null)
}) {
 class Holder(val box:LinearLayout,val title:TextView,val subtitle:TextView):RecyclerView.ViewHolder(box)
 override fun onCreateViewHolder(parent:ViewGroup,type:Int):Holder {
  val c=parent.context;val box=column(c);val title=textView(c);val sub=textView(c,size=11f)
  sub.setTextColor(WatchColors.ON_SURFACE_VARIANT);title.maxLines=2;title.ellipsize=TextUtils.TruncateAt.END
  sub.maxLines=3;sub.ellipsize=TextUtils.TruncateAt.END;box.gravity=Gravity.CENTER_VERTICAL
  box.setPadding(dp(c,6),dp(c,8),dp(c,6),dp(c,8));box.minimumHeight=dp(c,52)
  box.addView(title);box.addView(sub);box.background=ripple()
  box.layoutParams=RecyclerView.LayoutParams(-1,-2)
  val h=Holder(box,title,sub)
  box.setOnClickListener{val i=h.bindingAdapterPosition;currentList.getOrNull(i)?.takeIf{it.enabled}?.click?.invoke()}
  box.setOnLongClickListener{val i=h.bindingAdapterPosition;val item=currentList.getOrNull(i);if(item?.enabled==true && item.more!=null){item.more.invoke();true}else false}
  return h
 }
 override fun onBindViewHolder(h:Holder,i:Int){val v=getItem(i)
  h.title.text=v.title;h.subtitle.text=v.subtitle;h.subtitle.visibility=if(v.subtitle.isBlank())View.GONE else View.VISIBLE
  h.title.setTextColor(if(v.heading)WatchColors.PRIMARY else WatchColors.ON_SURFACE)
  h.box.isEnabled=v.enabled;h.box.alpha=if(v.enabled)1f else .4f
  h.box.isClickable=v.click!=null;h.box.isLongClickable=v.more!=null;h.box.isFocusable=v.click!=null || v.more!=null
  h.box.contentDescription=listOf(v.title,v.subtitle,if(v.more!=null)"长按更多操作" else "").filter{it.isNotBlank()}.joinToString("，")
 }
}
internal fun listView(c:Context,a:WatchRows)=RecyclerView(c).apply {
 layoutManager=LinearLayoutManager(c);adapter=a;itemAnimator=null;overScrollMode=View.OVER_SCROLL_NEVER
}
internal class WatchDots(c:Context):LinearLayout(c) {
 init {orientation=HORIZONTAL;gravity=Gravity.CENTER;isClickable=false;isFocusable=false
  repeat(3){addView(View(c),LayoutParams(dp(c,5),dp(c,5)).apply{setMargins(dp(c,3),0,dp(c,3),0)})}
 }
 fun select(index:Int){for(i in 0..2)getChildAt(i).background=GradientDrawable().apply{shape=GradientDrawable.OVAL;setColor(if(i==index)WatchColors.PRIMARY else 0xFF58677F.toInt())}
  contentDescription="${listOf("首页","搜索","我的")[index]}，${index+1}/3，左右滑动切换"
 }
}