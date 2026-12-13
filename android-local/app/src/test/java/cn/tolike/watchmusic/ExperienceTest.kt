package cn.tolike.watchmusic

import org.junit.Assert.*
import org.junit.Test

class ExperienceTest {
 private fun release(code:Int=214)=ReleaseInfo(code,"2.1.4",23,"https://wristhyme.tolike.cn/downloads/${BuildConfig.APK_PREFIX}-2.1.4.apk","a".repeat(64),"更新说明")
 @Test fun firstLaunchRequiresSelection(){assertNull(DeviceMode.parse(null));assertNull(DeviceMode.parse("unknown"))}
 @Test fun modesRoundTrip(){DeviceMode.entries.forEach{assertEquals(it,DeviceMode.parse(it.key))}}
 @Test fun versionCodeComparison(){assertTrue(release().newerThan(213));assertFalse(release(213).newerThan(213));assertFalse(release(212).newerThan(213))}
 @Test fun officialReleaseIsValid(){assertEquals(release(),release().validate())}
 @Test fun invalidUrlsRejected(){listOf("http://wristhyme.tolike.cn/downloads/Wristhyme-2.1.4.apk","https://evil.invalid/downloads/Wristhyme-2.1.4.apk","https://wristhyme.tolike.cn@evil.invalid/a.apk","https://wristhyme.tolike.cn/downloads/../a.apk","https://wristhyme.tolike.cn/downloads/Wristhyme-2.1.4.apk?redirect=evil").forEach{url->assertThrows(IllegalArgumentException::class.java){release().copy(apkUrl=url).validate()}}}
 @Test fun badHashRejected(){assertThrows(IllegalArgumentException::class.java){release().copy(sha256="bad").validate()}}
 @Test fun ignoredVersionIsSilent(){assertFalse(release().shouldPrompt(213,30,214,false));assertTrue(release().shouldPrompt(213,30,214,true))}
 @Test fun incompatibleVersionNeverPrompts(){assertFalse(release().copy(minSdk=31).shouldPrompt(213,30,0,true))}
 @Test fun nextVersionPromptsAfterSkip(){assertTrue(release(215).shouldPrompt(213,30,214,false))}
 @Test fun noDowngradePrompt(){assertFalse(release(212).shouldPrompt(213,30,0,true))}
 @Test fun checkThrottle(){val now=200000000L;assertFalse(UpdatePolicy.shouldCheck(now,now-1000,false));assertTrue(UpdatePolicy.shouldCheck(now,now-UpdatePolicy.INTERVAL_MS,false));assertTrue(UpdatePolicy.shouldCheck(now,now-1000,true));assertTrue(UpdatePolicy.shouldCheck(now,0,false))}
 @Test fun clockRollbackChecksAgain(){assertTrue(UpdatePolicy.shouldCheck(100,200,false))}
 @Test fun oldApplicationUpdateRejected(){assertThrows(IllegalArgumentException::class.java){release().copy(applicationId="cn.tolike.watchmusic").validate()}}
 @Test fun missingApplicationIdentityRejected(){assertThrows(IllegalArgumentException::class.java){release().copy(applicationId="").validate()}}
}