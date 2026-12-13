package cn.tolike.watchmusic

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/** Short, interruptible transitions; no infinite decorative animations on the watch. */
object AppMotion {
 const val PRESS=110
 const val COLOR=160
 const val PAGE=220
}
enum class ActionStyle { Secondary, Primary, Tonal }
val AppColors=darkColorScheme(
 primary=Color(0xFFC8BAFF),onPrimary=Color(0xFF241A43),
 primaryContainer=Color(0xFF42345F),onPrimaryContainer=Color(0xFFF0E8FF),
 secondary=Color(0xFFB9CBE7),onSecondary=Color(0xFF182738),
 secondaryContainer=Color(0xFF303E55),onSecondaryContainer=Color(0xFFE4EDFF),
 background=Color(0xFF0C1017),onBackground=Color(0xFFEAF0FA),
 surface=Color(0xFF151C28),onSurface=Color(0xFFEAF0FA),
 surfaceVariant=Color(0xFF253044),onSurfaceVariant=Color(0xFFBBC6D8),
 outline=Color(0xFF7B8AA3),outlineVariant=Color(0xFF58677F),
 error=Color(0xFFFFB4B0),errorContainer=Color(0xFF582A30),onErrorContainer=Color(0xFFFFDAD8)
)

@Composable
fun AppButton(
 onClick:()->Unit, modifier:Modifier=Modifier, enabled:Boolean=true,
 kind:ActionStyle=ActionStyle.Secondary, selected:Boolean=false,
 content:@Composable RowScope.()->Unit
) {
 val watch=LocalDeviceMode.current==DeviceMode.WATCH
 val interactions=remember { MutableInteractionSource() }
 val pressed by interactions.collectIsPressedAsState()
 val scale=if(watch)1f else animateFloatAsState(if(pressed && enabled)0.97f else 1f,tween(AppMotion.PRESS),label="buttonPress").value
 val colors=MaterialTheme.colorScheme
 val target=when { selected->colors.primaryContainer;kind==ActionStyle.Primary->colors.primary;kind==ActionStyle.Tonal->colors.secondaryContainer;else->colors.surfaceVariant }
 val fillTarget=if(watch) { if(selected)colors.primaryContainer else Color.Transparent }else if(enabled)target else colors.surface
 val fill=if(watch)fillTarget else animateColorAsState(fillTarget,tween(AppMotion.COLOR),label="buttonFill").value
 val inkTarget=when { watch && enabled->colors.primary; !enabled->colors.onSurface.copy(alpha=.38f);selected->colors.onPrimaryContainer;kind==ActionStyle.Primary->colors.onPrimary;else->colors.onSurface }
 val ink=if(watch)inkTarget else animateColorAsState(inkTarget,tween(AppMotion.COLOR),label="buttonInk").value
 Button(onClick=onClick,enabled=enabled,interactionSource=interactions,
  modifier=modifier.padding(if(watch)0.dp else 2.dp).heightIn(min=48.dp).then(if(watch)Modifier else Modifier.graphicsLayer { scaleX=scale;scaleY=scale }),
  shape=RoundedCornerShape(if(watch)0.dp else 13.dp),
  border=if(watch)null else BorderStroke(1.dp,when { !enabled->colors.outlineVariant.copy(alpha=.3f);selected->colors.primary;kind==ActionStyle.Primary->colors.primary;else->colors.outline }),
  colors=ButtonDefaults.buttonColors(containerColor=fill,contentColor=ink,disabledContainerColor=fill,disabledContentColor=ink),
  contentPadding=PaddingValues(horizontal=if(watch)6.dp else 10.dp,vertical=if(watch)4.dp else 8.dp),content=content)
}

/** Layout identity comes from targetState, never a live navigation variable. */
@Composable
fun <T> MotionPage(target:T,modifier:Modifier=Modifier,content:@Composable (T)->Unit) {
 if(LocalDeviceMode.current==DeviceMode.WATCH){Box(modifier){content(target)};return}
 AnimatedContent(targetState=target,modifier=modifier,transitionSpec={
  (fadeIn(tween(AppMotion.PAGE))+slideInVertically(tween(AppMotion.PAGE)){it/30}) togetherWith fadeOut(tween(100)) using SizeTransform(clip=true,sizeAnimationSpec={_,_->tween(AppMotion.PAGE)})
 },label="pageTransition") { state -> content(state) }
}