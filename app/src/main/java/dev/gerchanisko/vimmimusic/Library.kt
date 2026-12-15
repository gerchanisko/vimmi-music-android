package dev.gerchanisko.vimmimusic

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Playlisty a oblíbené v telefonu, ve stejném souboru playlists.json jako má drift.
 * Volá se z hlavního vlákna; obrazovky sledují [playlists].
 */
class Library(private val file: File) {
    /** Neměnná mapa: každá změna ji celou vymění, takže si toho Compose všimne. */
    var playlists by mutableStateOf<Map<String, List<Track>>>(emptyMap())
        private set

    init {
        if (file.exists()) {
            runCatching { playlists = parse(file.readText()) }.onFailure {
                // poškozený soubor nepřepsat, nechat stranou
                file.copyTo(File(file.path + ".bad"), overwrite = true)
            }
        }
    }

    val liked get() = playlists[LIKED].orEmpty()
    fun isLiked(id: String) = liked.any { it.id == id }

    /** Oblíbené první, pak podle abecedy. */
    val summaries: List<PlaylistSummary>
        get() = playlists.keys.sortedWith(compareBy({ it != LIKED }, { it.lowercase() }))
            .map { PlaylistSummary(it, playlists[it]!!.size, playlists[it]!!.firstOrNull()?.id) }

    fun create(raw: String, tracks: List<Track> = emptyList()): String {
        val name = checkName(raw)
        resolve(name)?.let { throw Failure("Playlist „$it“ už existuje.") }
        save(playlists + (name to clean(tracks)))
        return name
    }

    fun rename(name: String, raw: String): String {
        val key = existing(name)
        val new = checkName(raw)
        if (new == key) return key
        resolve(new)?.let { if (it != key) throw Failure("Playlist „$it“ už existuje.") }
        save(playlists - key + (new to playlists[key]!!))
        return new
    }

    fun setTracks(name: String, tracks: List<Track>) = save(playlists + (existing(name) to clean(tracks)))

    fun delete(name: String) = save(playlists - existing(name))

    fun add(tracks: List<Track>, name: String) {
        val key = if (name == LIKED) LIKED else existing(name)
        save(playlists + (key to clean(playlists[key].orEmpty() + tracks)))
    }

    fun remove(id: String, name: String) {
        val key = existing(name)
        save(playlists + (key to playlists[key]!!.filter { it.id != id }))
    }

    /** Vrací, jestli je skladba teď oblíbená. */
    fun toggleLike(track: Track): Boolean {
        val was = isLiked(track.id)
        if (was) remove(track.id, LIKED) else add(listOf(track), LIKED)
        return !was
    }

    // ---------- playlists.json ----------

    fun export(): String = serialize(playlists)

    /** Sloučí soubor z driftu: nové playlisty přidá, do stávajících doplní chybějící skladby. */
    fun import(text: String): Int {
        val incoming = runCatching { parse(text) }.getOrElse { throw Failure("Tohle není soubor playlists.json z driftu.") }
        val merged = playlists.toMutableMap()
        var changed = 0
        for ((name, tracks) in incoming) {
            val key = resolve(name, merged) ?: name
            val list = clean(merged[key].orEmpty() + tracks)
            if (list.size != merged[key]?.size) changed++
            merged[key] = list
        }
        save(merged)
        return changed
    }

    private fun parse(text: String): Map<String, List<Track>> {
        val o = JSONObject(text).getJSONObject("playlists")
        return o.keys().asSequence().associateWith { tracksFromJson(o.getJSONArray(it)) }
    }

    private fun serialize(map: Map<String, List<Track>>): String {
        val o = JSONObject()
        map.toSortedMap().forEach { (name, tracks) -> o.put(name, tracksToJson(tracks)) }
        return JSONObject().put("playlists", o).toString(2)
    }

    private fun save(new: Map<String, List<Track>>) {
        writeSafely(file, serialize(new)) // když zápis selže, stav zůstane původní
        playlists = new
    }

    private fun resolve(name: String, map: Map<String, *> = playlists): String? =
        if (name in map) name else map.keys.filter { it.equals(name, ignoreCase = true) }.singleOrNull()

    private fun existing(name: String) = resolve(name) ?: throw Failure("Playlist „${playlistTitle(name)}“ neexistuje.")

    private fun checkName(raw: String): String {
        val name = raw.trim()
        if (name.isEmpty() || name.length > 100 || name.any { it.isISOControl() }) {
            throw Failure("Název playlistu musí mít 1–100 běžných znaků.")
        }
        return name
    }

    private fun clean(tracks: List<Track>) = tracks.filter { YTMusic.isValidId(it.id) }.distinctBy { it.id }
}

/** Zápis přes dočasný soubor, ať po pádu nezůstane půlka. */
internal fun writeSafely(file: File, text: String) {
    val tmp = File(file.path + ".tmp")
    try {
        tmp.writeText(text)
        if (!tmp.renameTo(file)) throw java.io.IOException("rename")
    } catch (e: java.io.IOException) {
        throw Failure("Nepodařilo se uložit: ${e.message}")
    }
}

/** Naposledy hrané skladby a hledané výrazy. */
class History(private val file: File) {
    var tracks by mutableStateOf<List<Track>>(emptyList())
        private set
    var searches by mutableStateOf<List<String>>(emptyList())
        private set

    init {
        runCatching {
            val o = JSONObject(file.readText())
            tracks = tracksFromJson(o.getJSONArray("tracks"))
            val s = o.getJSONArray("searches")
            searches = List(s.length()) { s.getString(it) }
        }
    }

    fun played(track: Track) {
        if (tracks.firstOrNull()?.id == track.id) return
        tracks = (listOf(track) + tracks.filter { it.id != track.id }).take(30)
        save()
    }

    fun searched(term: String) {
        if (term.isBlank()) return
        searches = (listOf(term) + searches.filter { !it.equals(term, ignoreCase = true) }).take(10)
        save()
    }

    fun clearSearches() { searches = emptyList(); save() }

    private fun save() {
        runCatching {
            writeSafely(file, JSONObject().put("tracks", tracksToJson(tracks)).put("searches", JSONArray(searches)).toString())
        }
    }
}
