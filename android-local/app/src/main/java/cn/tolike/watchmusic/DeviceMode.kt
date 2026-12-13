package cn.tolike.watchmusic

import androidx.compose.runtime.staticCompositionLocalOf

enum class DeviceMode(val key:String,val title:String) {
 WATCH("watch","手表版"), PHONE("phone","手机版");
 companion object { fun parse(value:String?):DeviceMode?=entries.firstOrNull{it.key==value} }
}
val LocalDeviceMode=staticCompositionLocalOf { DeviceMode.PHONE }
