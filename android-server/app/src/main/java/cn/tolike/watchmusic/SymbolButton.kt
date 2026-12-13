package cn.tolike.watchmusic

import androidx.compose.foundation.layout.size
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

/** Fixed vector symbols avoid emoji font fallback; keep readable accessibility labels. */
@Composable fun ActionLabel(label:String,icon:Int){
 if(BuildConfig.WATCH_BUILD)Icon(painterResource(icon),label,Modifier.size(22.dp))else Text(label)
}
@Composable fun SymbolButton(label:String,icon:Int,enabled:Boolean=true,onClick:()->Unit){
 IconButton(onClick=onClick,enabled=enabled,modifier=Modifier.size(48.dp)){
  Icon(painterResource(icon),label,Modifier.size(22.dp))
 }
}