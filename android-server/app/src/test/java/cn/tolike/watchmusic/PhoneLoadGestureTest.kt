package cn.tolike.watchmusic
import org.junit.Assert.*
import org.junit.Test
class PhoneLoadGestureTest {
 @Test fun noPrefetchOnIdle(){val g=PhoneLoadGesture(40f);assertFalse(g.drag(0f,true))}
 @Test fun downwardGestureDoesNotLoad(){val g=PhoneLoadGesture(40f);assertFalse(g.drag(100f,true))}
 @Test fun shortDragDoesNotLoad(){val g=PhoneLoadGesture(40f);assertFalse(g.drag(-20f,true))}
 @Test fun accumulatedDragLoadsOnce(){val g=PhoneLoadGesture(40f);assertFalse(g.drag(-20f,true));assertTrue(g.drag(-20f,true));assertFalse(g.drag(-80f,true))}
 @Test fun newGestureCanLoadNextBatch(){val g=PhoneLoadGesture(40f);assertTrue(g.drag(-40f,true));g.reset();assertTrue(g.drag(-40f,true))}
 @Test fun notAtBottomDoesNotLoad(){val g=PhoneLoadGesture(40f);assertFalse(g.drag(-200f,false))}
 @Test fun busyOrNoMoreDoesNotAccumulate(){val g=PhoneLoadGesture(40f);g.drag(-30f,true);g.drag(-200f,false);assertFalse(g.drag(-20f,true))}
 @Test fun directionChangeResetsDistance(){val g=PhoneLoadGesture(40f);g.drag(-30f,true);g.drag(2f,true);assertFalse(g.drag(-20f,true))}
}