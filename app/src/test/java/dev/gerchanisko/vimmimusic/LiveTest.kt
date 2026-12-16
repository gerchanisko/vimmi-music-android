package dev.gerchanisko.vimmimusic

import kotlinx.coroutines.runBlocking
import okhttp3.Request
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Proti opravdovému YouTube Music: pozná, když YouTube něco změní. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class LiveTest {
    @Test fun catalogue() = runBlocking {
        val page = YTMusic.searchSongs("Smetana Vltava")
        assertTrue(page.tracks.size >= 10)
        assertTrue(page.tracks.all { it.duration != null })
        val more = YTMusic.searchMore(page.next!!)
        assertTrue(more.tracks.isNotEmpty())
        val albums = YTMusic.searchCollections("Dvořák New World Symphony", YTMusic.Kind.Album)
        val tracks = YTMusic.browse(albums[0].browseId, albums[0].title, albums[0].artist)
        assertEquals(albums[0].title, tracks[0].album)
        assertTrue(YTMusic.searchCollections("klasická hudba", YTMusic.Kind.Playlist).isNotEmpty())
        val artist = YTMusic.searchArtists("Antonín Dvořák")[0]
        assertTrue(YTMusic.artistTop(artist).isNotEmpty())
        assertTrue(YTMusic.radio(page.tracks[0].id).size > 20)
        println("OK songs=${page.tracks.size} more=${more.tracks.size} album=${tracks.size} first=${page.tracks[0]}")
    }

    /** Přehrávač si řekne o zvuk naráz, takhle to musí projít celé a v rozumném čase. */
    @Test fun stream() = runBlocking {
        val track = YTMusic.searchSongs("Satie Gymnopedie No. 1").tracks[0]
        val url = StreamResolver.url(track.id)
        val t = System.nanoTime()
        StreamResolver.audio.newCall(Request.Builder().url(url).header("User-Agent", StreamResolver.AGENT).build()).execute().use {
            val size = it.body.bytes().size
            println("STREAM code=${it.code} type=${it.header("Content-Type")} bytes=$size ms=${(System.nanoTime() - t) / 1_000_000}")
            assertEquals(206, it.code)
            assertTrue(size > 500_000)
        }
    }

    /** Vadná id návštěvníka: skladby z YouTube Music musí projít pokaždé, i po výměně id. */
    @Test fun visitors() = runBlocking {
        val ids = YTMusic.searchSongs("Daft Punk Discovery").tracks.take(3).map { it.id }
        repeat(8) {
            StreamResolver.forgetVisitor()
            for (id in ids) {
                StreamResolver.invalidate(id)
                val request = Request.Builder().url(StreamResolver.url(id)).header("User-Agent", StreamResolver.AGENT).build()
                StreamResolver.audio.newCall(request).execute().use { r -> assertEquals(206, r.code) }
            }
        }
        println("VISITORS ok")
    }

    @Test fun library() {
        val file = File.createTempFile("playlists", ".json").apply { delete() }
        val t = Track("aaaaaaaaaaa", "Vltava", "Smetana", listOf("Smetana"), "Má vlast", 712)
        val lib = Library(file)
        lib.toggleLike(t); lib.create("Na kolo", listOf(t, t))
        assertThrows(Failure::class.java) { lib.create("na KOLO") }
        val again = Library(file)
        assertEquals(listOf(LIKED, "Na kolo"), again.summaries.map { it.name })
        assertEquals(listOf(t), again.playlists["Na kolo"])
        assertEquals(1, again.import("""{"playlists":{"NA KOLO":[{"id":"bbbbbbbbbbb","title":"x","artist":"y"}],"Liked Songs":[]}}"""))
        assertEquals(2, again.playlists["Na kolo"]!!.size)
        assertThrows(Failure::class.java) { again.import("nesmysl") }
        assertEquals(2, Library(file).playlists["Na kolo"]!!.size)
        again.rename("Na kolo", "Na Kolo"); again.delete("na kolo")
        assertEquals(setOf(LIKED), again.playlists.keys)
    }
}
