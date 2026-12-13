package cn.tolike.watchmusic

import androidx.media3.common.Player
import org.junit.Assert.*
import org.junit.Test
import java.lang.reflect.Proxy

class ManagedPlaybackTest {
 @Test fun unsetModeIsOrdered(){assertEquals(PlaybackMode.ORDERED,PlaybackMode.saved(null))}
 @Test fun invalidModeDoesNotCrash(){assertEquals(PlaybackMode.ORDERED,PlaybackMode.saved("future"))}
 @Test fun allModesRestore(){PlaybackMode.entries.forEach{assertEquals(it,PlaybackMode.saved(it.name))}}
 @Test fun modeUsesMedia3InsteadOfUiTimers(){
  PlaybackMode.entries.forEach{mode->
   val calls=mutableMapOf<String,Any?>()
   val p=Proxy.newProxyInstance(Player::class.java.classLoader,arrayOf(Player::class.java)){_,m,args->calls[m.name]=args?.firstOrNull();null} as Player
   mode.apply(p);assertEquals(mode.repeat,calls["setRepeatMode"]);assertEquals(mode.shuffle,calls["setShuffleModeEnabled"])
  }
 }
 @Test fun orderedStopsAtEnd(){assertEquals(Player.REPEAT_MODE_OFF,PlaybackMode.ORDERED.repeat);assertFalse(PlaybackMode.ORDERED.shuffle)}
 @Test fun loopRepeatsList(){assertEquals(Player.REPEAT_MODE_ALL,PlaybackMode.LOOP.repeat);assertFalse(PlaybackMode.LOOP.shuffle)}
 @Test fun singleRepeatsCurrent(){assertEquals(Player.REPEAT_MODE_ONE,PlaybackMode.SINGLE.repeat);assertFalse(PlaybackMode.SINGLE.shuffle)}
 @Test fun randomUsesShuffleAndListRepeat(){assertEquals(Player.REPEAT_MODE_ALL,PlaybackMode.SHUFFLE.repeat);assertTrue(PlaybackMode.SHUFFLE.shuffle)}
 @Test fun defaultNotConfiguredUsesPlatform(){assertEquals("",ManagedResolution.plugin("qq",""))}
 @Test fun allSupportedSourcesFollowStableAlias(){ManagedResolution.pluginSources.forEach{assertEquals(ManagedResolution.DEFAULT_ALIAS,ManagedResolution.plugin(it,"a".repeat(16)))}}
 @Test fun backendChangesNeverPersistPluginId(){assertEquals(ManagedResolution.plugin("qq","a".repeat(16)),ManagedResolution.plugin("qq","b".repeat(16)))}
 @Test fun unsupportedAndLocalSourcesNeverUsePlugin(){listOf("soda","bilibili","local","offline").forEach{assertEquals("",ManagedResolution.plugin(it,"a".repeat(16)))}}
}
