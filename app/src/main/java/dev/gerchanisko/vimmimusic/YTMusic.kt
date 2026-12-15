package dev.gerchanisko.vimmimusic

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object Http {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    /** Pošle požadavek; zrušení korutiny zruší i síť. */
    suspend fun text(request: Request): Pair<Int, String> {
        val call = client.newCall(request)
        return try {
            suspendCancellableCoroutine { cont ->
                cont.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        if (cont.isActive) cont.resumeWithException(e)
                    }
                    override fun onResponse(call: Call, response: Response) {
                        val r = runCatching { response.use { it.code to it.body.string() } }
                        if (cont.isActive) r.fold({ cont.resume(it) }, { cont.resumeWithException(it) })
                    }
                })
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: java.net.UnknownHostException) {
            throw Failure("Nejde se připojit k internetu.")
        } catch (e: java.net.SocketTimeoutException) {
            throw Failure("YouTube neodpověděl včas.")
        }
    }

    val JSON = "application/json".toMediaType()
}

/** YouTube Music přímo z telefonu (InnerTube). Stejná logika jako v iOS verzi a v driftu. */
object YTMusic {
    data class Page(val tracks: List<Track>, val next: String?)
    enum class Kind { Album, Playlist }

    private const val SEARCH = "https://music.youtube.com/youtubei/v1/search?prettyPrint=false"
    private const val BROWSE = "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false"
    private const val NEXT = "https://music.youtube.com/youtubei/v1/next?prettyPrint=false"
    private const val SONGS = "EgWKAQIIAWoMEA4QChADEAQQCRAF"
    private const val ALBUMS = "EgWKAQIYAWoMEA4QChADEAQQCRAF"
    private const val PLAYLISTS = "Eg-KAQwIABAAGAAgACgBMABqChAEEAMQCRAFEAo%3D"
    private const val ARTISTS = "EgWKAQIgAWoMEA4QChADEAQQCRAF"
    private const val RADIO_TARGET = 50
    private const val RADIO_PAGES = 4
    private const val AGENT = "Mozilla/5.0 (X11; Linux x86_64; rv:128.0) Gecko/20100101 Firefox/128.0"

    // ---------- katalog ----------

    suspend fun searchSongs(q: String) = page(search(q, SONGS))

    suspend fun searchMore(token: String) = page(post(continuation(SEARCH, token), JSONObject()))

    suspend fun searchCollections(q: String, kind: Kind) =
        parseCollections(search(q, if (kind == Kind.Album) ALBUMS else PLAYLISTS), kind)

    suspend fun searchArtists(q: String) = parseArtists(search(q, ARTISTS))

    /** `MPRE…` je album, `VL…` playlist (načtou se všechny stránky). */
    suspend fun browse(id: String, album: String = "", artist: String = ""): List<Track> {
        val playlist = id.startsWith("VL")
        val first = post(BROWSE, JSONObject().put("browseId", id))
        val tracks = parseBrowse(first, playlist).toMutableList()
        val known = tracks.mapTo(HashSet()) { it.id }
        val seen = HashSet<String>()
        var token = if (playlist) findContinuation(first) else null
        while (token != null) {
            if (!seen.add(token)) throw Failure("YouTube Music poslal stejnou stránku playlistu dvakrát, nenačetly se všechny skladby.")
            val next = post(continuation(BROWSE, token), JSONObject())
            tracks += parseBrowse(next, playlist).filter { known.add(it.id) }
            token = findContinuation(next)
        }
        if (tracks.isEmpty()) throw Failure("Nenašlo se nic k přehrání.")
        if (playlist) return tracks
        return tracks.map {
            it.copy(
                album = it.album ?: album.ifEmpty { null },
                artist = if (it.artist == UNKNOWN_ARTIST && artist.isNotEmpty()) artist else it.artist,
            )
        }
    }

    suspend fun radio(seed: String): List<Track> {
        val body = JSONObject()
            .put("videoId", seed).put("playlistId", "RDAMVM$seed").put("params", "wAEB")
            .put("isAudioOnly", true).put("enablePersistentPlaylistPanel", true)
            .put("tunerSettingValue", "AUTOMIX_SETTING_NORMAL")
        var url = NEXT
        val tracks = LinkedHashMap<String, Track>()
        for (i in 0 until RADIO_PAGES) {
            val v = post(url, body)
            val before = tracks.size
            parseRadio(v).forEach { tracks.putIfAbsent(it.id, it) }
            val token = findContinuation(v) ?: break
            if (tracks.size >= RADIO_TARGET || tracks.size == before) break
            url = continuation(NEXT, token)
        }
        if (tracks.isEmpty()) throw Failure("Nenašly se žádné podobné skladby.")
        return tracks.values.toList()
    }

    suspend fun artistTop(item: MediaCollection): List<Track> =
        parseSearch(post(BROWSE, JSONObject().put("browseId", item.browseId)))

    /** Odkaz na playlist, album nebo jedno video. */
    suspend fun importUrl(raw: String): List<Track> {
        val url = raw.trim().toHttpUrlOrNull()
        val host = url?.host
        if (url == null || host == null || !(host == "youtube.com" || host.endsWith(".youtube.com") || host == "youtu.be")) {
            throw Failure("Vlož odkaz z youtube.com, music.youtube.com nebo youtu.be.")
        }
        val list = url.queryParameter("list")
        if (list != null && !list.startsWith("RD")) return browse(if (list.startsWith("VL")) list else "VL$list")
        val parts = url.pathSegments.filter { it.isNotEmpty() }
        if (parts.firstOrNull() == "browse" && parts.size > 1 && (parts[1].startsWith("MPRE") || parts[1].startsWith("VL"))) {
            return browse(parts[1])
        }
        val video = when {
            host == "youtu.be" -> parts.firstOrNull()
            else -> url.queryParameter("v") ?: if (parts.firstOrNull() == "shorts") parts.getOrNull(1) else null
        }
        if (video == null || !isValidId(video)) throw Failure("V odkazu není playlist ani video.")
        return listOf(StreamResolver.details(video))
    }

    // ---------- síť ----------

    private suspend fun search(q: String, filter: String) = post(SEARCH, JSONObject().put("query", q).put("params", filter))

    private fun continuation(base: String, token: String): String {
        val t = URLEncoder.encode(token, "UTF-8")
        return "$base&ctoken=$t&continuation=$t"
    }

    private suspend fun post(url: String, body: JSONObject): JSONObject {
        val day = LocalDate.now(ZoneOffset.UTC).minusDays(1).toString().replace("-", "")
        body.put("context", JSONObject().put("client", JSONObject()
            .put("clientName", "WEB_REMIX").put("clientVersion", "1.$day.01.00").put("hl", "en").put("gl", "US")))
        val request = Request.Builder().url(url)
            .post(body.toString().toRequestBody(Http.JSON))
            .header("Origin", "https://music.youtube.com")
            .header("Referer", "https://music.youtube.com/")
            .header("Cookie", "SOCS=CAI")
            .header("User-Agent", AGENT)
            .build()
        val (code, text) = Http.text(request)
        if (code != 200) throw Failure("YouTube Music odpověděl chybou $code.")
        return withContext(Dispatchers.Default) {
            try { JSONObject(text) } catch (e: JSONException) { throw Failure("YouTube Music poslal neplatnou odpověď.") }
        }
    }

    // ---------- čtení odpovědí ----------

    private val ID = Regex("[A-Za-z0-9_-]{11}")
    fun isValidId(id: String) = ID.matches(id)

    fun parseClock(raw: String): Int? {
        val s = raw.trim().trimEnd('s')
        if (s.isEmpty()) return null
        var total = 0.0
        for (part in s.split(':')) {
            val v = part.trim().toDoubleOrNull() ?: return null
            if (!v.isFinite() || v < 0) return null
            total = total * 60 + v
        }
        return total.toInt()
    }

    /** Projde JSON po klíčích a indexech. */
    fun at(v: Any?, vararg path: Any): Any? {
        var cur = v
        for (step in path) cur = when {
            step is String && cur is JSONObject -> cur.opt(step)
            step is Int && cur is JSONArray -> cur.opt(step)
            else -> return null
        }
        return cur.takeIf { it != JSONObject.NULL }
    }

    /** Klíče seřazené, ať procházení vychází vždy stejně. */
    private fun children(v: Any?): List<Any> = when (v) {
        is JSONObject -> v.keys().asSequence().toList().sorted().mapNotNull { v.opt(it) }
        is JSONArray -> List(v.length()) { v.opt(it) }.filterNotNull()
        else -> emptyList()
    }

    fun findContinuation(v: Any?): String? {
        if (v is JSONObject) {
            val token = at(v, "nextContinuationData", "continuation")
                ?: at(v, "nextRadioContinuationData", "continuation")
                ?: at(v, "continuationCommand", "token")
            if (token is String) return token
        }
        return children(v).firstNotNullOfOrNull { findContinuation(it) }
    }

    private fun items(v: Any?, out: MutableList<JSONObject> = ArrayList()): List<JSONObject> {
        val item = at(v, "musicResponsiveListItemRenderer")
        if (item is JSONObject) out += item else children(v).forEach { items(it, out) }
        return out
    }

    private fun findStr(v: Any?, key: String): String? =
        (at(v, key) as? String) ?: children(v).firstNotNullOfOrNull { findStr(it, key) }

    private fun runs(v: Any?): List<JSONObject> =
        (v as? JSONArray)?.let { a -> List(a.length()) { a.optJSONObject(it) }.filterNotNull() } ?: emptyList()

    private fun columnRuns(item: JSONObject, col: Int) =
        runs(at(item, "flexColumns", col, "musicResponsiveListItemFlexColumnRenderer", "text", "runs"))

    private fun segments(runs: List<JSONObject>): List<String> {
        val out = mutableListOf(StringBuilder())
        for (run in runs) {
            val text = run.str("text") ?: continue
            if (text.trim() == "•") out += StringBuilder() else out.last().append(text)
        }
        return out.map { it.toString().trim() }.filter { it.isNotEmpty() }
    }

    private fun columnSegments(item: JSONObject, col: Int) = segments(columnRuns(item, col))

    /** Interpreti jsou odkazy na `UC…`, takže jména s „&“ zůstanou celá. */
    private fun artistNames(runs: List<JSONObject>, credit: String) = runs.mapNotNull { run ->
        val id = at(run, "navigationEndpoint", "browseEndpoint", "browseId") as? String
        val text = run.str("text")?.trim()
        text?.takeIf { id?.startsWith("UC") == true && it.isNotEmpty() && it in credit }
    }.distinct()

    private val CLOCK = Regex("[0-9:]*:[0-9:]*")
    private val YEAR = Regex("[0-9]{4}")
    private fun isPlays(s: String) = " views" in s || " plays" in s

    private fun parseItem(item: JSONObject): Track? {
        val id = (at(item, "playlistItemData", "videoId") as? String) ?: findStr(item, "videoId") ?: return null
        val title = columnSegments(item, 0).firstOrNull()
        if (!isValidId(id) || title == null) return null
        var meta = columnSegments(item, 1)
        if (meta.firstOrNull() in setOf("Song", "Video", "Episode")) meta = meta.drop(1)
        var duration: Int? = null
        meta.lastOrNull()?.let { if (CLOCK.matches(it)) { duration = parseClock(it); meta = meta.dropLast(1) } }
        if (duration == null) {
            val fixed = at(item, "fixedColumns", 0, "musicResponsiveListItemFixedColumnRenderer", "text", "runs", 0, "text")
            duration = (fixed as? String)?.let(::parseClock)
        }
        val artist = meta.firstOrNull() ?: UNKNOWN_ARTIST
        return Track(id, title, artist, artistNames(columnRuns(item, 1), artist),
            meta.getOrNull(1)?.takeUnless(::isPlays), duration)
    }

    fun parseSearch(v: Any?) = items(v).mapNotNull(::parseItem).distinctBy { it.id }

    private fun page(v: Any?) = Page(parseSearch(v), findContinuation(v))

    private fun parseBrowse(v: Any?, playlist: Boolean) = items(v).mapNotNull { item ->
        val t = parseItem(item)
        if (playlist && t != null && t.album == null) t.copy(album = columnSegments(item, 2).firstOrNull()) else t
    }.distinctBy { it.id }

    private fun thumbnail(item: JSONObject): String? =
        runs(at(item, "thumbnail", "musicThumbnailRenderer", "thumbnail", "thumbnails"))
            .maxByOrNull { it.optInt("width") }?.str("url")

    private fun browseId(item: JSONObject) = at(item, "navigationEndpoint", "browseEndpoint", "browseId") as? String

    fun parseCollections(v: Any?, kind: Kind) = items(v).mapNotNull { item ->
        val id = browseId(item)
        val title = columnSegments(item, 0).firstOrNull()
        if (id == null || title == null || !id.startsWith(if (kind == Kind.Album) "MPRE" else "VL")) return@mapNotNull null
        var meta = columnSegments(item, 1)
        if (meta.firstOrNull() in setOf("Album", "EP", "Single", "Playlist")) meta = meta.drop(1)
        MediaCollection(id, title, meta.joinToString(" · "),
            if (kind == Kind.Album) meta.firstOrNull().orEmpty() else "", thumbnail(item))
    }.distinctBy { it.browseId }

    fun parseArtists(v: Any?) = items(v).mapNotNull { item ->
        val id = browseId(item)
        val title = columnSegments(item, 0).firstOrNull()
        if (id == null || title == null || !id.startsWith("UC")) return@mapNotNull null
        var meta = columnSegments(item, 1)
        if (meta.firstOrNull() == "Artist") meta = meta.drop(1)
        val about = meta.joinToString(" · ").replace(" subscribers", " odběratelů").replace(" monthly audience", " posluchačů měsíčně")
            .replace(Regex("([0-9.]+)K")) { it.groupValues[1].replace('.', ',') + " tis." }
            .replace(Regex("([0-9.]+)M\\b")) { it.groupValues[1].replace('.', ',') + " mil." }
        MediaCollection(id, title, about, title, thumbnail(item))
    }.distinctBy { it.browseId }

    private fun panel(v: Any?, out: MutableList<JSONObject> = ArrayList()): List<JSONObject> {
        val wrapper = at(v, "playlistPanelVideoWrapperRenderer")
        val plain = at(v, "playlistPanelVideoRenderer")
        when {
            wrapper != null -> (at(wrapper, "primaryRenderer", "playlistPanelVideoRenderer") as? JSONObject)?.let { out += it }
            plain is JSONObject -> out += plain
            else -> children(v).forEach { panel(it, out) }
        }
        return out
    }

    fun parseRadio(v: Any?) = panel(v).mapNotNull { item ->
        val id = item.str("videoId") ?: return@mapNotNull null
        val title = runs(at(item, "title", "runs")).mapNotNull { it.str("text") }.joinToString("").trim()
        if (!isValidId(id) || title.isEmpty()) return@mapNotNull null
        val byline = runs(at(item, "longBylineText", "runs"))
        val meta = segments(byline)
        val artist = meta.firstOrNull() ?: UNKNOWN_ARTIST
        val length = (at(item, "lengthText", "runs", 0, "text") ?: at(item, "lengthText", "simpleText")) as? String
        Track(id, title, artist, artistNames(byline, artist),
            meta.getOrNull(1)?.takeUnless { isPlays(it) || YEAR.matches(it) }, length?.let(::parseClock))
    }.distinctBy { it.id }
}
