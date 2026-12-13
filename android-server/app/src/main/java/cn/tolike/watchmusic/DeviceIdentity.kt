package cn.tolike.watchmusic

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl

/** Installation-scoped, opt-in credential. Never placed in URLs or third-party requests. */
class DeviceIdentity(context:Context) {
 private val prefs=context.applicationContext.getSharedPreferences("admin-device-v1",Context.MODE_PRIVATE)
 val enabled:Boolean get()=prefs.getBoolean("enabled",false) && valid(prefs.getString("token","").orEmpty())
 val pendingForget:Boolean get()=valid(prefs.getString("pending_forget","").orEmpty())
 val pendingToken:String get()=prefs.getString("pending_forget","").orEmpty()
 fun headers(url:HttpUrl):Map<String,String> {
  if(!official(url))return emptyMap()
  val headers=mutableMapOf("X-Wristhyme-Version" to BuildConfig.VERSION_NAME,"X-Wristhyme-Variant" to if(BuildConfig.WATCH_BUILD)"watch" else "phone")
  if(enabled)headers["X-Wristhyme-Device"]=prefs.getString("token","").orEmpty()
  return headers
 }
 suspend fun save(token:String)=withContext(Dispatchers.IO) {
  require(valid(token)){"设备凭证格式无效"}
  check(prefs.edit().putString("token",token).putBoolean("enabled",true).commit()){"无法保存统计设置"}
 }
 suspend fun disable()=withContext(Dispatchers.IO) {
  val token=prefs.getString("token","").orEmpty()
  val edit=prefs.edit().putBoolean("enabled",false).remove("token")
  if(valid(token))edit.putString("pending_forget",token)
  check(edit.commit()){"无法保存统计设置"}
 }
 suspend fun forgotten()=withContext(Dispatchers.IO) { check(prefs.edit().remove("pending_forget").commit()){"无法保存清除状态"} }
 companion object {
  const val NOTICE="自愿开启匿名安装设备统计。仅向本站发送随机安装ID、最后IP、版本、手机/手表类型及活动时间，保存30天；最近5分钟API活动计为在线，不表示正在播放。不采集硬件标识、搜索词或本地音乐库。关闭后停止发送ID并请求删除设备统计；普通访问IP统计仍保留。匿名ID不等于真实人数。"
  fun valid(token:String)=token.matches(Regex("[a-f0-9]{32}\\.[a-f0-9]{64}"))
  fun official(url:HttpUrl)=url.scheme=="https" && url.host=="wristhyme.tolike.cn" && url.port==443 && url.username.isEmpty() && url.password.isEmpty() && url.encodedPath.startsWith("/api/")
 }
}
