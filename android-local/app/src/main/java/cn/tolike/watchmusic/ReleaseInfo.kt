package cn.tolike.watchmusic

import java.net.URI

data class ReleaseInfo(val versionCode:Int,val versionName:String,val minSdk:Int,val apkUrl:String,val sha256:String,val notes:String,val applicationId:String=BuildConfig.APPLICATION_ID) {
 fun validate():ReleaseInfo {
  require(versionCode>0 && versionName.matches(Regex("[0-9]+\\.[0-9]+\\.[0-9]+"))) { "版本信息无效" }
  require(minSdk>=23 && notes.length<=4000) { "更新说明无效" }
  require(applicationId==BuildConfig.APPLICATION_ID) { "更新包不属于当前应用" }
  val uri=URI(apkUrl)
  require(uri.scheme=="https" && uri.host=="wristhyme.tolike.cn" && uri.port==-1 && uri.userInfo==null && uri.query==null && uri.fragment==null && uri.path=="/downloads/${BuildConfig.APK_PREFIX}-$versionName.apk") { "更新地址不是官方安装包" }
  require(sha256.matches(Regex("[a-fA-F0-9]{64}"))) { "缺少有效的安装包校验值" }
  return this
 }
 fun newerThan(installed:Int)=versionCode>installed
 fun compatible(sdk:Int)=sdk>=minSdk
 fun shouldPrompt(installed:Int,sdk:Int,skipped:Int,manual:Boolean)=newerThan(installed) && compatible(sdk) && (manual || skipped!=versionCode)
}

object UpdatePolicy {
 const val INTERVAL_MS=24*60*60*1000L
 fun shouldCheck(now:Long,lastSuccess:Long,manual:Boolean)=manual || lastSuccess<=0 || now<lastSuccess || now-lastSuccess>=INTERVAL_MS
}