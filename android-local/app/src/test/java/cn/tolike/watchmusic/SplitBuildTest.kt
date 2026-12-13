package cn.tolike.watchmusic
import org.junit.Assert.*
import org.junit.Test

class SplitBuildTest {
 private fun release()=ReleaseInfo(216,"2.1.6",23,"https://wristhyme.tolike.cn/downloads/${BuildConfig.APK_PREFIX}-2.1.6.apk","a".repeat(64),"update")
 @Test fun correctIdentity(){assertEquals(if(BuildConfig.WATCH_BUILD)"cn.tolike.wristhyme.local" else "cn.tolike.wristhyme.local.phone",BuildConfig.APPLICATION_ID)}
 @Test fun releaseVersionMatchesBothVariants(){assertEquals(222,BuildConfig.VERSION_CODE);assertEquals("2.2.2",BuildConfig.VERSION_NAME)}
 @Test fun independentFeed(){assertEquals(if(BuildConfig.WATCH_BUILD)"latest-watch.json" else "latest-phone.json",BuildConfig.UPDATE_FEED)}
 @Test fun ownReleaseAccepted(){assertEquals(release(),release().validate())}
 @Test fun otherAppRejected(){assertThrows(IllegalArgumentException::class.java){release().copy(applicationId=if(BuildConfig.WATCH_BUILD)"cn.tolike.wristhyme.local.phone" else "cn.tolike.wristhyme.local").validate()}}
 @Test fun otherApkRejected(){val prefix=if(BuildConfig.WATCH_BUILD)"Wristhyme-Phone" else "Wristhyme";assertThrows(IllegalArgumentException::class.java){release().copy(apkUrl="https://wristhyme.tolike.cn/downloads/$prefix-2.1.6.apk").validate()}}
 @Test fun watchNoCover(){assertFalse(ArtworkPolicy.requestAllowed(true,"https://cover.test/a.png"));assertFalse(ArtworkPolicy.enabled(true))}
 @Test fun phoneRetainsCover(){assertTrue(ArtworkPolicy.requestAllowed(false,"https://cover.test/a.png"));assertFalse(ArtworkPolicy.requestAllowed(false,"http://cover.test/a.png"))}
 @Test fun ordinaryLineChangeIsSmooth(){assertTrue(LyricFollowPolicy.shouldAnimate(4,5,true,52f,300))}
 @Test fun smallRewindIsSmooth(){assertTrue(LyricFollowPolicy.shouldAnimate(5,4,true,-52f,300))}
 @Test fun initialPositionIsNotAnimated(){assertFalse(LyricFollowPolicy.shouldAnimate(-1,40,true,52f,300))}
 @Test fun longSeekDoesNotTraverseSong(){assertFalse(LyricFollowPolicy.shouldAnimate(5,80,false,5000f,300))}
 @Test fun longDistanceNotAnimated(){assertFalse(LyricFollowPolicy.shouldAnimate(5,6,true,800f,300))}
 @Test fun invisibleTargetNotAnimated(){assertFalse(LyricFollowPolicy.shouldAnimate(5,6,false,0f,300))}
 @Test fun invalidMeasurementsRejected(){assertFalse(LyricFollowPolicy.shouldAnimate(5,6,true,Float.NaN,300));assertFalse(LyricFollowPolicy.shouldAnimate(5,6,true,50f,0))}
 @Test fun boundedDuration(){assertTrue(LyricFollowPolicy.duration(true) in 200..300);assertTrue(LyricFollowPolicy.HIGHLIGHT_MS<=200)}
 @Test fun rankingKeepsAllResults(){val songs=(0..999).map{Track("$it","歌曲$it","歌手","qq")};assertEquals(1000,SearchRanking.sort(songs,"歌曲").size)}
 @Test fun rankingDedupIsStable(){val songs=listOf(Track("b","Ａ song","Artist","qq"),Track("a","A song","Artist","qq"));assertEquals(listOf("a","b"),SearchRanking.sort(songs+songs,"A song").map{it.key})}
 @Test fun matchingPathStillRequired(){assertThrows(IllegalArgumentException::class.java){release().copy(apkUrl=release().apkUrl+"?flavor=phone").validate()}}
}
