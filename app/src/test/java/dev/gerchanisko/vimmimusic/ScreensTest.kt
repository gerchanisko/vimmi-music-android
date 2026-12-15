package dev.gerchanisko.vimmimusic

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.gerchanisko.vimmimusic.ui.Root
import dev.gerchanisko.vimmimusic.ui.VimmiTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

/** Vyfotí každou obrazovku s daty z YouTube Music do build/shots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w392dp-h850dp-xhdpi")
class ScreensTest {
    @get:Rule val rule = createComposeRule()

    @Test fun shoot() {
        val app = RuntimeEnvironment.getApplication() as VimmiApp
        val ui = app.ui
        val songs = runBlocking { YTMusic.searchSongs("Dvořák").tracks }
        val calm = runBlocking { YTMusic.searchSongs("Debussy").tracks }
        (songs.take(4) + calm.take(5)).forEach(app.history::played)
        songs.take(3).forEach { app.library.toggleLike(it) }
        app.library.create("Na večer", calm.take(9)); app.library.create("Na kolo", songs.take(7))
        rule.mainClock.autoAdvance = false
        rule.setContent { VimmiTheme { Root(ui) } }

        fun settle(ms: Long = 5000) {
            val end = System.currentTimeMillis() + ms
            while (System.currentTimeMillis() < end) {
                Thread.sleep(60); ShadowLooper.idleMainLooper(); rule.mainClock.advanceTimeBy(60)
            }
        }
        fun shot(name: String, ms: Long = 5000) {
            settle(ms)
            captureScreenRoboImage(File("build/shots/$name.png").path)
        }
        shot("01-domu", 8000)
        ui.tab = TabId.Library; shot("02-knihovna", 1500)
        ui.open(Screen.Playlist("Na večer")); shot("03-playlist", 3000)
        ui.tab = TabId.Search; shot("04-hledat", 1000)
        ui.search.type("Dvořák"); shot("05-skladby")
        ui.search.pick(SearchKind.Artists); settle(3000)
        ui.open(ui.search.items[0]); shot("06-interpret", 7000)
        (ui.stack[0] as Screen.Artist).albums.firstOrNull()?.let { ui.open(it); shot("07-album", 6000) }
        app.player.play(calm, 0, from = "Na večer"); shot("08-mini", 2500)
        ui.nowPlaying = true; shot("09-prehravac", 4000)
        println("PLAYER state=${app.player.exo.playbackState} err=${app.player.exo.playerError} toast=${ui.toast}")
        ui.sheet = Sheet.Queue; shot("10-fronta", 3000)
        // přetažení první čekající skladby o dvě místa níž; přehrávač musí mít stejné pořadí jako fronta
        fun inPlayer() = List(app.player.exo.mediaItemCount) { app.player.exo.getMediaItemAt(it).mediaId }
        val before = app.player.queue.map { it.id }
        val handles = rule.onAllNodesWithContentDescription("Přesunout", useUnmergedTree = true)
        val start = handles[0].fetchSemanticsNode().boundsInRoot.center
        val sheet = rule.onAllNodes(isRoot()).let { r -> r[r.fetchSemanticsNodes().size - 1] }
        sheet.performTouchInput { down(start) }
        repeat(26) { sheet.performTouchInput { moveBy(Offset(0f, 5.dp.toPx())) }; settle(70) }
        sheet.performTouchInput { up() }
        settle(800)
        val after = app.player.queue.map { it.id }
        assertEquals(listOf(before[0], before[2], before[3], before[1]), after.take(4))
        assertEquals(after, inPlayer())
        app.player.toggleShuffle(); settle(300); assertEquals(app.player.queue.map { it.id }, inPlayer()); assertEquals(0, app.player.index)
        app.player.toggleShuffle(); settle(300); assertEquals(after, inPlayer())
        app.player.jump(2); settle(300); app.player.toggleShuffle(); settle(300); app.player.toggleShuffle(); settle(300)
        assertEquals(after, inPlayer()); assertEquals(2, app.player.index)
        app.player.playNext(songs[0]); app.player.removeAt(4); settle(300)
        assertEquals(app.player.queue.map { it.id }, inPlayer()); assertEquals(songs[0].id, app.player.upNext[0].id)
        println("FRONTA OK")
        ui.sheet = null; ui.nowPlaying = false
        ui.sheet = Sheet.Settings; shot("11-nastaveni", 1500)
        ui.sheet = Sheet.AddTo(songs.take(1)); shot("12-pridat", 1500)
        ui.sheet = Sheet.Import("https://music.youtube.com/watch?v=${songs[0].id}"); shot("13-import", 4000)
    }
}
