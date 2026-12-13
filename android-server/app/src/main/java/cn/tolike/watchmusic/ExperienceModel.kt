package cn.tolike.watchmusic

import android.app.Application
import android.content.Context
import android.os.Build
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** UI preferences are independent of playlists, download records and playback state. */
class ExperienceModel(app:Application):AndroidViewModel(app) {
 private val prefs=app.getSharedPreferences("wristhyme-experience",Context.MODE_PRIVATE)
 val mode:DeviceMode=if(BuildConfig.WATCH_BUILD)DeviceMode.WATCH else DeviceMode.PHONE
 private var wordLyricsChoice by mutableStateOf<Boolean?>(if(prefs.contains(LyricDisplayPolicy.PREFERENCE_KEY))prefs.getBoolean(LyricDisplayPolicy.PREFERENCE_KEY,false)else null)
 val wordLyricsEnabled:Boolean get()=LyricDisplayPolicy.enabled(wordLyricsChoice,mode==DeviceMode.WATCH)
 var lyricSaving by mutableStateOf(false);private set
 var lyricSettingsError by mutableStateOf("");private set
 var checking by mutableStateOf(false);private set
 var updateStatus by mutableStateOf("");private set
 var available by mutableStateOf<ReleaseInfo?>(null);private set
 var prompt by mutableStateOf<ReleaseInfo?>(null);private set
 private var attemptedAutomatic=false
 private val client=OkHttpClient.Builder().connectTimeout(5,TimeUnit.SECONDS).readTimeout(8,TimeUnit.SECONDS).callTimeout(10,TimeUnit.SECONDS).followRedirects(false).build()
 fun setWordLyrics(value:Boolean) {
  if(lyricSaving)return
  lyricSaving=true;lyricSettingsError=""
  viewModelScope.launch {
   try {
    check(withContext(Dispatchers.IO){prefs.edit().putBoolean(LyricDisplayPolicy.PREFERENCE_KEY,value).commit()}){"歌词设置保存失败，请重试"}
    wordLyricsChoice=value
   }catch(e:CancellationException){throw e}catch(e:Exception){lyricSettingsError=e.message ?: "歌词设置保存失败"}finally{lyricSaving=false}
  }
 }
 fun dismissUpdate(skip:Boolean=false) {
  if(skip)prompt?.let{prefs.edit().putInt("skip_version",it.versionCode).apply()}
  prompt=null
 }
 fun showUpdate(){prompt=available}
 fun checkUpdates(manual:Boolean=false) {
  if(checking || (!manual && attemptedAutomatic))return
  if(!manual)attemptedAutomatic=true
  if(!UpdatePolicy.shouldCheck(System.currentTimeMillis(),prefs.getLong("last_update_check",0),manual))return
  checking=true;if(manual)updateStatus="正在检查更新…"
  viewModelScope.launch {
   try {
    val release=withContext(Dispatchers.IO) {
     val request=Request.Builder().url("https://wristhyme.tolike.cn/downloads/"+BuildConfig.UPDATE_FEED).header("Cache-Control","no-cache").build()
     client.newCall(request).execute().use { response ->
      check(response.isSuccessful){"更新服务暂不可用（${response.code}）"}
      val body=response.body ?: error("更新信息为空")
      require(body.contentLength()<=32768){"更新信息过大"}
      val input=body.byteStream();val out=java.io.ByteArrayOutputStream();val buf=ByteArray(2048)
      while(true){val n=input.read(buf);if(n<0)break;require(out.size()+n<=32768){"更新信息过大"};out.write(buf,0,n)}
      val j=JSONObject(out.toString("UTF-8"))
      ReleaseInfo(j.getInt("versionCode"),j.getString("versionName"),j.getInt("minSdk"),j.getString("apkUrl"),j.getString("sha256"),j.optString("notes"),j.optString("applicationId","")).validate()
     }
    }
    prefs.edit().putLong("last_update_check",System.currentTimeMillis()).apply()
    available=release.takeIf{it.newerThan(BuildConfig.VERSION_CODE)}
    updateStatus=when { !release.newerThan(BuildConfig.VERSION_CODE)->"已是最新版本 ${BuildConfig.VERSION_NAME}";!release.compatible(Build.VERSION.SDK_INT)->"新版本 ${release.versionName} 需要 Android API ${release.minSdk} 或以上";else->"发现新版本 ${release.versionName}" }
    if(release.shouldPrompt(BuildConfig.VERSION_CODE,Build.VERSION.SDK_INT,prefs.getInt("skip_version",0),manual))prompt=release
   }catch(e:CancellationException){throw e}catch(e:Exception){if(manual)updateStatus="检查失败，请稍后重试：${e.message}"}
   finally{checking=false}
  }
 }
}