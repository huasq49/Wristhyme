package cn.tolike.wristhyme

/** Only changed page inputs trigger a new list diff; playback/download ticks are not inputs. */
internal class WatchRenderGate {
 private var previous:List<Any?>?=null
 fun reset(){previous=null}
 fun changed(vararg inputs:Any?):Boolean {
  val next=inputs.toList()
  if(previous==next)return false
  previous=next
  return true
 }
}

internal object WatchLyricNavigation {
 /** Before the first timestamp, return to the first line rather than retaining a future viewport. */
 fun followTarget(active:Int,lineCount:Int):Int? =
  if(lineCount<=0)null else (active.coerceAtLeast(0)-1).coerceIn(0,lineCount-1)
}
