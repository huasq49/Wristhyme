package cn.tolike.watchmusic

import android.content.Context
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[28],manifest=Config.NONE)
class LibraryStorageTest {
 private lateinit var context:Context
 private lateinit var store:PlaylistStore
 private fun song(id:String)=SavedTrack("qq",id,"song-$id","artist","signed-$id")
 @Before fun setup(){
  context=RuntimeEnvironment.getApplication();context.filesDir.listFiles()?.forEach{it.deleteRecursively()}
  context.getSharedPreferences("lyric-calibration-v1",Context.MODE_PRIVATE).edit().clear().commit()
  store=PlaylistStore(context)
 }
 @Test fun schemaOneRoundTrip(){val p=store.create("Music");store.add(p.id,song("a"));assertEquals(store.read(),PlaylistStore.decode(store.exportJson()))}
 @Test fun duplicateHasIndependentIdentity(){val p=store.create("Music");store.add(p.id,song("a"));store.duplicate(p.id,"Copy");val lists=store.read();assertEquals(2,lists.size);assertNotEquals(lists[0].id,lists[1].id);assertEquals(lists[0].tracks,lists[1].tracks)}
 @Test fun importDoesNotReplaceExistingLibrary(){val p=store.create("Music");store.add(p.id,song("a"));store.importJson(store.exportJson());assertEquals(2,store.read().size);assertEquals(p.id,store.read()[0].id);assertNotEquals(p.id,store.read()[1].id)}
 @Test fun favoriteTogglesWithoutDuplicates(){assertTrue(store.favorite(song("a")));assertFalse(store.favorite(song("a")));assertTrue(store.read().single().tracks.isEmpty())}
 @Test fun favoriteAcrossInstancesSharesOneList(){store.favorite(song("a"));PlaylistStore(context).favorite(song("b"));assertEquals(2,store.read().single().tracks.size)}
 @Test fun corruptedFileIsNotOverwritten(){val f=File(context.filesDir,"wristhyme-playlists-v1.json");f.writeText("broken");assertThrows(Exception::class.java){store.create("New")};assertEquals("broken",f.readText())}
 @Test fun unsupportedSchemaIsProtected(){val f=File(context.filesDir,"wristhyme-playlists-v1.json");val raw="{\"schema\":99,\"playlists\":[]}";f.writeText(raw);assertThrows(Exception::class.java){store.create("New")};assertEquals(raw,f.readText())}
 @Test fun emptyNameCannotOverwrite(){store.create("Music");val raw=store.exportJson();assertThrows(IllegalArgumentException::class.java){store.create(" ")};assertEquals(raw,store.exportJson())}
 @Test fun limitFailureLeavesLibraryUnchanged(){repeat(20){store.create("List $it")};val raw=store.exportJson();assertThrows(IllegalArgumentException::class.java){store.create("Extra")};assertEquals(raw,store.exportJson())}
 @Test fun concurrentInstancesDoNotLoseEdits(){
  val p=store.create("Music");val pool=Executors.newFixedThreadPool(4);val start=CountDownLatch(1)
  try{val jobs=(0..39).map{i->pool.submit{start.await();PlaylistStore(context).add(p.id,song(i.toString()))}};start.countDown();jobs.forEach{it.get(10,TimeUnit.SECONDS)}}finally{pool.shutdownNow()}
  assertEquals(40,store.read().single().tracks.size)
 }
 @Test fun reorderedSongsSurviveReload(){val p=store.create("Music");listOf("a","b","c").forEach{store.add(p.id,song(it))};store.editTracks(p.id){PlaylistEdits.move(it,"qq","c",0)};assertEquals(listOf("c","a","b"),PlaylistStore(context).read().single().tracks.map{it.sourceId})}
 @Test fun clearDoesNotDeletePlaylist(){val p=store.create("Music");store.add(p.id,song("a"));store.editTracks(p.id){emptyList()};assertEquals(p.id,store.read().single().id);assertTrue(store.read().single().tracks.isEmpty())}
 @Test fun publicPlaylistSavesLoadedSongsInOneWrite(){store.createWithTracks("Public",listOf(song("a"),song("b"),song("a")));assertEquals(listOf("a","b"),store.read().single().tracks.map{it.sourceId})}
 @Test fun publicPlaylistLimitDoesNotLeaveAnEmptyPartialList(){store.create("Existing");val raw=store.exportJson();assertThrows(IllegalArgumentException::class.java){store.createWithTracks("Too big",(0..500).map{song(it.toString())})};assertEquals(raw,store.exportJson())}
 @Test fun legacyDuplicateRowsAreNormalizedOnRead(){val p=SavedPlaylist("legacy","Old",listOf(song("a"),song("a"),song("b")));File(context.filesDir,"wristhyme-playlists-v1.json").writeText(PlaylistStore.encode(listOf(p)).toString());assertEquals(listOf("a","b"),store.read().single().tracks.map{it.sourceId})}
 @Test fun lyricCacheRoundTrip(){val cache=LyricStore(context);val t=Track("a","a","a","qq",ref="identity.signature");cache.write(t,"[00:01]word");assertEquals("[00:01]word",LyricStore(context).read(t))}
 @Test fun signatureRotationKeepsLyrics(){val cache=LyricStore(context);val t=Track("a","a","a","qq",ref="identity.first");cache.write(t,"words");assertEquals("words",cache.read(t.copy(key="new",ref="identity.second")))}
 @Test fun calibrationPersistsAndIsBounded(){val cache=LyricStore(context);val t=Track("a","a","a","qq");cache.delay(t,20000);assertEquals(10000L,LyricStore(context).delay(t));cache.delay(t,-20000);assertEquals(-10000L,cache.delay(t))}
 @Test fun localLyricsAreSeparatedByUri(){val cache=LyricStore(context);val t=Track("a","a","a","local",uri="content://chosen/a");cache.write(t,"chosen");assertNull(cache.read(t.copy(uri="content://chosen/b")))}
 @Test fun oversizedLyricsDoNotOverwrite(){val cache=LyricStore(context);val t=Track("a","a","a","qq");cache.write(t,"original");assertThrows(IllegalArgumentException::class.java){cache.write(t,"x".repeat(LyricStore.MAX_BYTES+1))};assertEquals("original",cache.read(t))}
}
