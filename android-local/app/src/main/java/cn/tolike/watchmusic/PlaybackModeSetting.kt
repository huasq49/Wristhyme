package cn.tolike.watchmusic

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.media3.session.MediaController

@Composable fun PlaybackModeSetting(model:AppModel,player:MediaController?) {
 var open by remember{mutableStateOf(false)}
 Box {
  TextButton(onClick={open=true}){Text(model.playbackMode.title)}
  DropdownMenu(open,{open=false}){PlaybackMode.entries.forEach{mode->
   DropdownMenuItem(text={Text((if(model.playbackMode==mode)"✓ " else "")+mode.title)},onClick={model.setPlaybackMode(mode,player);open=false})
  }}
 }
}
