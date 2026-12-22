package dev.gerchanisko.vimmimusic

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/** Najde ke skladbě adresu zvuku AAC. Klient `VISIONOS` nepotřebuje JS přehrávač ani PO token. */
object StreamResolver {
    const val AGENT = "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15"
    private const val ENDPOINT = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false"

    /**
     * Klient pro samotný zvuk. Bez hlavičky Range ho YouTube škrtí na rychlost přehrávání
     * nebo rovnou vrátí 403, a ExoPlayer ji u začátku skladby sám neposílá.
     */
    val audio: okhttp3.OkHttpClient = Http.client.newBuilder().addInterceptor { chain ->
        val r = chain.request()
        chain.proceed(if (r.header("Range") == null) r.newBuilder().header("Range", "bytes=0-").build() else r)
    }.build()

    private class Entry(val url: String, val expires: Long)

    private val cache = ConcurrentHashMap<String, Entry>()
    private val running = ConcurrentHashMap<String, Deferred<String>>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /** Bez id návštěvníka chce YouTube potvrdit, že nejsi robot. */
    @Volatile private var visitor: String? = null

    suspend fun url(id: String): String {
        cache[id]?.let { if (it.expires > System.currentTimeMillis()) return it.url }
        // dva zájemci o stejnou skladbu (přehrávač a přednačtení) sdílí jeden dotaz
        val job = synchronized(running) {
            running.getOrPut(id) {
                scope.async(start = CoroutineStart.LAZY) {
                    try {
                        playable(id).also { cache[id] = Entry(it, expiry(it)) }
                    } finally {
                        running.remove(id)
                    }
                }
            }
        }
        return job.await()
    }

    fun invalidate(id: String) { cache.remove(id) }

    /** Pro test: příště si říct o nové id. */
    internal fun forgetVisitor() { visitor = null }

    fun isCached(id: String) = cache[id]?.let { it.expires > System.currentTimeMillis() } == true

    /**
     * Adresa, kterou YouTube opravdu vydá. Zhruba třetina id návštěvníka je natrvalo vadná: adresu dostane,
     * ale zvuk skladby z YouTube Music skončí chybou 403. Pomůže jen jiné id.
     */
    private suspend fun playable(id: String): String {
        repeat(6) {
            val url = pickAudio(player(id))
            val used = visitor
            if (!refused(url)) return url
            if (visitor == used) visitor = null
        }
        throw Failure("YouTube teď skladbu odmítá vydat, zkus to za chvíli.")
    }

    /** Ptá se na celý soubor (malý rozsah projde i s vadným id), tělo se ale nestahuje. */
    private fun refused(url: String): Boolean = try {
        audio.newCall(Request.Builder().url(url).header("User-Agent", AGENT).build()).execute().use { it.code == 403 }
    } catch (e: java.io.IOException) {
        false // výpadek sítě ohlásí přehrávač
    }

    /** Název, kanál a délka jednoho videa. */
    suspend fun details(id: String): Track {
        val d = player(id).optJSONObject("videoDetails")
        val title = d?.str("title") ?: throw Failure("YouTube k videu neposlal údaje.")
        return Track(id, title, (d.str("author") ?: UNKNOWN_ARTIST).removeSuffix(" - Topic"),
            duration = d.str("lengthSeconds")?.toIntOrNull())
    }

    private suspend fun player(id: String): JSONObject {
        for (attempt in 0 until 5) {
            if (attempt > 0) kotlinx.coroutines.delay(attempt * 400L)
            if (visitor == null || attempt > 0) visitor = runCatching { fetchVisitor() }.getOrNull()
            val json = request(id, visitor)
            val status = YTMusic.at(json, "playabilityStatus", "status") as? String
            if (status == "OK") return json
            if (status == "LOGIN_REQUIRED") continue
            val reason = YTMusic.at(json, "playabilityStatus", "reason") as? String
            throw Failure(reason ?: "YouTube skladbu odmítl (${status ?: "neznámý stav"}).")
        }
        throw Failure("YouTube teď chce potvrdit, že nejsi robot. Zkus to za chvíli znovu.")
    }

    private suspend fun fetchVisitor(): String {
        val (_, text) = Http.text(Request.Builder().url("https://www.youtube.com/sw.js_data").header("User-Agent", AGENT).build())
        val json = JSONArray(text.substring(text.indexOf('[')))
        return (YTMusic.at(json, 0, 2, 0, 0, 13) as? String)?.ifEmpty { null } ?: throw Failure("no visitor id")
    }

    private suspend fun request(id: String, visitor: String?): JSONObject {
        val client = JSONObject()
            .put("clientName", "VISIONOS").put("clientVersion", "1.02")
            .put("deviceMake", "Apple").put("deviceModel", "RealityDevice17,1")
            .put("userAgent", AGENT).put("osName", "visionOS").put("osVersion", "26.5.23O471")
            .put("hl", "en").put("gl", "US")
        visitor?.let { client.put("visitorData", it) }
        val body = JSONObject()
            .put("context", JSONObject().put("client", client))
            .put("videoId", id).put("contentCheckOk", true).put("racyCheckOk", true)
        val request = Request.Builder().url(ENDPOINT)
            .post(body.toString().toRequestBody(Http.JSON))
            .header("User-Agent", AGENT)
            .header("X-YouTube-Client-Name", "101")
            .header("X-YouTube-Client-Version", "1.02")
            .header("Origin", "https://www.youtube.com")
            .apply { visitor?.let { header("X-Goog-Visitor-Id", it) } }
            .build()
        val (code, text) = Http.text(request)
        if (code != 200) throw Failure("YouTube u skladby odpověděl chybou $code.")
        return runCatching { JSONObject(text) }.getOrElse { throw Failure("YouTube poslal neplatnou odpověď.") }
    }

    private fun pickAudio(json: JSONObject): String {
        val formats = YTMusic.at(json, "streamingData", "adaptiveFormats") as? JSONArray ?: JSONArray()
        val aac = List(formats.length()) { formats.getJSONObject(it) }
            .filter { it.str("mimeType")?.startsWith("audio/mp4") == true && it.str("url") != null }
        val best = aac.firstOrNull { it.optInt("itag") == 140 } ?: aac.maxByOrNull { it.optInt("bitrate") }
        return best?.str("url") ?: throw Failure("YouTube ke skladbě nenabídl zvuk AAC.")
    }

    /** Adresa nese `expire=<čas>`; deset minut rezerva. */
    private fun expiry(url: String): Long {
        val now = System.currentTimeMillis()
        val expire = url.toHttpUrlOrNull()?.queryParameter("expire")?.toLongOrNull() ?: return now + 3 * 3_600_000L
        return maxOf(now + 60_000, expire * 1000 - 600_000)
    }
}
