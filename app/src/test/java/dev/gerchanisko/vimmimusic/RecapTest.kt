package dev.gerchanisko.vimmimusic

import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.captureScreenRoboImage
import dev.gerchanisko.vimmimusic.ui.Root
import dev.gerchanisko.vimmimusic.ui.Themes
import dev.gerchanisko.vimmimusic.ui.VimmiTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.nio.file.Files
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w392dp-h850dp-xhdpi")
class RecapTest {
    @get:Rule val rule = createComposeRule()

    private val song = Track("a1", "Píseň", "Kapela", listOf("Kapela", "Host"), duration = 200)

    /** Pustí `seconds` vteřin po čtvrtvteřinách, jako přehrávač. */
    private fun ListeningStats.play(t: Track, item: Any, seconds: Int, at: LocalDateTime) {
        repeat(seconds * 4) { listened(t, item, .25, (t.duration ?: 0).toDouble(), at) }
    }

    @Test fun counting() {
        val dir = Files.createTempDirectory("stats").toFile()
        val s = ListeningStats(File(dir, "stats.json"))
        val at = LocalDateTime.of(2026, 3, 14, 22, 5)
        s.play(song, 1, 20, at)
        assertNull("20 s ještě není přehrání", s.recap(2026))
        s.play(song, 1, 20, at)
        assertEquals(1, s.recap(2026)!!.plays)
        s.play(song, 1, 100, at)
        assertEquals("pořád stejné přehrání", 1, s.recap(2026)!!.plays)
        s.restart(); s.play(song, 1, 31, at)
        assertEquals("opakování se počítá znovu", 2, s.recap(2026)!!.plays)
        s.listened(song, 1, 40.0, 200.0, at) // přetočení: nepočítat
        val r = s.recap(2026)!!
        assertEquals((20 + 20 + 100 + 31) / 60, r.minutes)
        assertEquals(listOf("Host", "Kapela"), r.artistsTop.map { it.name }.sorted())
        assertEquals(22, r.peakHour)
        assertEquals("Večerní rozjezd", r.persona.first)
        assertEquals(14, r.topDay!!.dayOfMonth)
        s.save()
        val again = ListeningStats(File(dir, "stats.json")).recap(2026)!!
        assertEquals(r.copy(topDay = null), again.copy(topDay = null))
        assertEquals(r.topDay, again.topDay)
    }

    @Test fun admin() {
        val app = RuntimeEnvironment.getApplication() as VimmiApp
        assertEquals(false, dev.gerchanisko.vimmimusic.ui.Admin.unlock(app, "spatne"))
        assertEquals(false, dev.gerchanisko.vimmimusic.ui.Admin.unlocked)
        assertEquals(true, dev.gerchanisko.vimmimusic.ui.Admin.unlock(app, System.getenv("VIMMI_ADMIN") ?: return))
        assertEquals(true, dev.gerchanisko.vimmimusic.ui.Admin.unlocked)
        dev.gerchanisko.vimmimusic.ui.Admin.lock(app)
        val tracks = listOf(song, song.copy(id = "b2", artist = "Jiná", artists = emptyList()))
        val today = java.time.LocalDate.of(2026, 12, 22)
        val demo = ListeningStats.demo(tracks, 2026, java.time.LocalDate.of(2026, 12, 14), today)!!
        assertEquals(listOf("Kapela", "Host", "Jiná").sorted(), demo.artistsTop.map { it.name }.sorted())
        assertEquals(21, demo.peakHour)
        assertEquals("od instalace 14. 12. do 22. 12.", 9, demo.days)
        assertEquals(9 * 41, demo.minutes)
        assertEquals(true, demo.demo)
        val day = demo.topDay!!
        assert(!day.isBefore(java.time.LocalDate.of(2026, 12, 14)) && !day.isAfter(today)) { "nejsilnější den $day mimo dobu s appkou" }
        // instalace loni: počítá se jen letošek
        assertEquals(356, ListeningStats.demo(tracks, 2026, java.time.LocalDate.of(2025, 5, 1), today)!!.days)
    }

    @Test fun shoot() {
        val app = RuntimeEnvironment.getApplication() as VimmiApp
        val ui = app.ui
        val year = ListeningStats.recapYear
        val songs = runBlocking { YTMusic.searchSongs("Daft Punk").tracks.take(6) + YTMusic.searchSongs("Dvořák").tracks.take(4) }
        songs.forEachIndexed { i, t ->
            repeat(10 - i) { n -> app.stats.play(t, "$i-$n", 120 + i * 7, LocalDateTime.of(year, 1 + (i + n) % 11, 1 + n, (19 + i) % 24, 0)) }
        }
        rule.mainClock.autoAdvance = false
        rule.setContent { VimmiTheme { Root(ui) } }
        fun settle(ms: Long) {
            val end = System.currentTimeMillis() + ms
            while (System.currentTimeMillis() < end) { Thread.sleep(60); ShadowLooper.idleMainLooper(); rule.mainClock.advanceTimeBy(60) }
        }
        fun shot(name: String, ms: Long = 2500) { settle(ms); captureScreenRoboImage(File("build/shots/$name.png").path) }
        assertNotNull(app.stats.recap(year))
        shot("r0-domu", 6000)
        ui.recap = true
        // stránky se přepínají samy po 7 s
        for (p in 0 until 7) { shot("r${p + 1}-strana", if (p == 0) 3500 else 7000) }
        ui.recap = false
        for (p in listOf("mech", "safran", "mono")) {
            Themes.pick(app, Themes.all.first { it.id == p })
            shot("t-$p", 1500)
        }
        ui.sheet = Sheet.Settings; shot("t-nastaveni", 2000)
        Themes.pick(app, Themes.all[0])
    }
}
