package dev.gerchanisko.vimmimusic

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime

/** Co se v jednom roce poslouchalo. */
class YearStats {
    var seconds = 0.0
    var plays = 0
    val tracks = HashMap<String, TrackStat>()
    val artists = HashMap<String, ArtistStat>()
    /** Vteřiny za den, klíč „MM-dd“. */
    val days = HashMap<String, Double>()
    /** Vteřiny podle hodiny dne. */
    val hours = DoubleArray(24)
    var first: String? = null
}

class TrackStat(val track: Track) { var plays = 0; var seconds = 0.0 }
class ArtistStat { var plays = 0; var seconds = 0.0 }

/**
 * Počítá, co hraje: jen opravdu odposlouchané vteřiny (přetočení se nepočítá) a jedno přehrání,
 * když skladba hrála 30 s (u krátké polovinu). Leží jen v telefonu (stats.json), stejně jako v iPhonu.
 */
class ListeningStats(private val file: File) {
    val years = HashMap<Int, YearStats>()
    /** Zvedne se při každé změně, ať se obrazovky překreslí. */
    var version by mutableIntStateOf(0)
        private set

    private var item: Any? = null
    private var itemSeconds = 0.0
    private var itemCounted = false
    private var dirty = false
    private var lastSave = 0L

    init {
        runCatching { read(JSONObject(file.readText())) }
    }

    fun listened(track: Track, item: Any, seconds: Double, duration: Double, now: LocalDateTime = LocalDateTime.now()) {
        if (seconds <= 0 || seconds >= 3) return
        if (item != this.item) { this.item = item; itemSeconds = 0.0; itemCounted = false }
        val y = years.getOrPut(now.year) { YearStats() }
        y.seconds += seconds
        y.hours[now.hour] += seconds
        val day = "%02d-%02d".format(now.monthValue, now.dayOfMonth)
        y.days[day] = (y.days[day] ?: 0.0) + seconds
        if (y.first == null) y.first = "%04d-%s".format(now.year, day)
        val t = y.tracks.getOrPut(track.id) { TrackStat(track) }
        t.seconds += seconds
        val names = artistsOf(track)
        names.forEach { y.artists.getOrPut(it) { ArtistStat() }.seconds += seconds }
        itemSeconds += seconds
        val needed = if (duration > 0) minOf(30.0, maxOf(duration * .5, 10.0)) else 30.0
        if (!itemCounted && itemSeconds >= needed) {
            itemCounted = true
            y.plays++
            t.plays++
            names.forEach { y.artists.getValue(it).plays++ }
            version++
        }
        dirty = true
        if (System.currentTimeMillis() - lastSave > 20_000) save()
    }

    /** Stejná skladba jede znovu od začátku a může se započítat znovu. */
    fun restart() { item = null }

    fun save() {
        if (!dirty) return
        runCatching { writeSafely(file, toJson().toString()) }
        dirty = false
        lastSave = System.currentTimeMillis()
    }

    /** První den, kdy se něco počítalo, nebo null. */
    val firstDay: LocalDate? get() = years.values.mapNotNull { y -> y.first?.let { runCatching { LocalDate.parse(it) }.getOrNull() } }.minOrNull()

    /** Uložený soubor, jak je (pro Admin). */
    fun export(): String { dirty = true; save(); return toJson().toString(2) }

    fun clear() {
        years.clear()
        dirty = true
        save()
        version++
    }

    fun recap(year: Int): Recap? {
        val y = years[year] ?: return null
        if (y.plays == 0) return null
        val songs = y.tracks.values.filter { it.plays > 0 }
            .sortedWith(compareByDescending<TrackStat> { it.plays }.thenByDescending { it.seconds })
            .map { Recap.Song(it.track, it.plays, (it.seconds / 60).toInt()) }
        val artists = y.artists.filter { it.value.plays > 0 }
            .entries.sortedWith(compareByDescending<Map.Entry<String, ArtistStat>> { (it.value.seconds / 60).toInt() }.thenByDescending { it.value.plays })
            .take(5)
            .map { (name, a) -> Recap.Artist(name, a.plays, (a.seconds / 60).toInt(), songs.firstOrNull { name in artistsOf(it.track) }?.track?.id) }
        val peak = y.hours.indices.maxByOrNull { y.hours[it] } ?: 20
        val top = y.days.maxByOrNull { it.value }
        return Recap(
            year = year,
            minutes = (y.seconds / 60).toInt(),
            plays = y.plays,
            songs = songs.size,
            artistCount = y.artists.values.count { it.plays > 0 },
            days = y.days.size,
            songsTop = songs.take(5),
            allTop = songs.take(50).map { it.track },
            artistsTop = artists,
            peakHour = peak,
            hours = y.hours.toList(),
            topDay = top?.let { runCatching { LocalDate.of(year, it.key.take(2).toInt(), it.key.takeLast(2).toInt()) }.getOrNull() },
            topDayMinutes = ((top?.value ?: 0.0) / 60).toInt(),
        )
    }

    private fun toJson() = JSONObject().apply {
        years.forEach { (year, y) ->
            put(year.toString(), JSONObject()
                .put("seconds", y.seconds).put("plays", y.plays)
                .put("tracks", JSONObject().apply {
                    y.tracks.forEach { (id, t) ->
                        put(id, t.track.toJson().put("plays", t.plays).put("seconds", t.seconds))
                    }
                })
                .put("artists", JSONObject().apply {
                    y.artists.forEach { (name, a) -> put(name, JSONObject().put("plays", a.plays).put("seconds", a.seconds)) }
                })
                .put("days", JSONObject(y.days as Map<*, *>))
                .put("hours", JSONArray(y.hours.toList()))
                .apply { y.first?.let { put("first", it) } })
        }
    }

    private fun read(o: JSONObject) {
        for (key in o.keys()) {
            val year = key.toIntOrNull() ?: continue
            val j = o.getJSONObject(key)
            val y = YearStats()
            y.seconds = j.optDouble("seconds", 0.0)
            y.plays = j.optInt("plays")
            j.optJSONObject("tracks")?.let { t ->
                for (id in t.keys()) {
                    val e = t.getJSONObject(id)
                    if (!e.has("id")) e.put("id", id)
                    y.tracks[id] = TrackStat(Track.fromJson(e)).apply { plays = e.optInt("plays"); seconds = e.optDouble("seconds", 0.0) }
                }
            }
            j.optJSONObject("artists")?.let { a ->
                for (name in a.keys()) {
                    val e = a.getJSONObject(name)
                    y.artists[name] = ArtistStat().apply { plays = e.optInt("plays"); seconds = e.optDouble("seconds", 0.0) }
                }
            }
            j.optJSONObject("days")?.let { d -> for (k in d.keys()) y.days[k] = d.getDouble(k) }
            j.optJSONArray("hours")?.let { h -> for (i in 0 until minOf(24, h.length())) y.hours[i] = h.getDouble(i) }
            y.first = j.optString("first").ifEmpty { null }
            years[year] = y
        }
    }

    companion object {
        /**
         * Vymyšlený rok na těchhle skladbách, na vyzkoušení obrazovek (Admin). Velký jen tak,
         * jak dlouho appka v telefonu opravdu je (`installed`), zhruba 40 minut denně.
         */
        fun demo(tracks: List<Track>, year: Int, installed: LocalDate, today: LocalDate = LocalDate.now()): Recap? {
            val picked = tracks.distinctBy { it.id }.take(12)
            if (picked.isEmpty()) return null
            val since = maxOf(installed, LocalDate.of(year, 1, 1)).coerceAtMost(today)
            val days = (java.time.temporal.ChronoUnit.DAYS.between(since, today) + 1).toInt().coerceAtLeast(1)
            val minutes = days * 41
            val plays = maxOf(minutes * 10 / 36, picked.size)
            // nejhranější skladba má zhruba desetinu přehrání, další míň a míň
            val top = maxOf(plays / 10, 3)
            val songs = picked.mapIndexed { i, t -> val n = maxOf(top - i * maxOf(top / 8, 1), 1); Recap.Song(t, n, n * 7 / 2) }
            val byArtist = LinkedHashMap<String, IntArray>()
            songs.forEach { s -> artistsOf(s.track).forEach { n -> byArtist.getOrPut(n) { IntArray(2) }.let { it[0] += s.plays; it[1] += s.minutes } } }
            val artists = byArtist.entries.sortedByDescending { it.value[1] }.take(5)
                .map { (n, v) -> Recap.Artist(n, v[0], v[1], songs.firstOrNull { n in artistsOf(it.track) }?.track?.id) }
            // večery naplno, něco v poledne, v noci ticho
            val hours = List(24) { h ->
                Math.exp(-Math.pow(h - 21.0, 2.0) / 6) * 5400 + Math.exp(-Math.pow(h - 12.5, 2.0) / 3) * 2200 + 120
            }
            return Recap(year, minutes, plays, minOf(plays, maxOf(picked.size, plays / 3)), maxOf(byArtist.size, 1), days,
                songs.take(5), picked, artists, 21, hours, since.plusDays((days * 2 / 3).toLong()).coerceAtMost(today),
                if (days == 1) minutes else 41 * 5 / 2, demo = true)
        }

        fun artistsOf(track: Track): List<String> =
            (track.artists.ifEmpty { listOf(track.artist) })
                .map { it.trim() }.filter { it.isNotEmpty() && it != "Unknown artist" }.distinct().sorted()

        /** O kterém roce přehled je: začátkem ledna o minulém, jinak o letošním. */
        val recapYear: Int get() {
            val d = LocalDate.now()
            return if (d.monthValue == 1 && d.dayOfMonth <= 15) d.year - 1 else d.year
        }

        /** Na Domů se nabízí od 1. prosince do 15. ledna. */
        val recapSeason: Boolean get() {
            val d = LocalDate.now()
            return d.monthValue == 12 || (d.monthValue == 1 && d.dayOfMonth <= 15)
        }
    }
}

/** Všechno, co ukazuje Tvůj rok. */
data class Recap(
    val year: Int,
    val minutes: Int,
    val plays: Int,
    val songs: Int,
    val artistCount: Int,
    val days: Int,
    val songsTop: List<Song>,
    val allTop: List<Track>,
    val artistsTop: List<Artist>,
    val peakHour: Int,
    val hours: List<Double>,
    val topDay: LocalDate?,
    val topDayMinutes: Int,
    /** Vymyšlená čísla z Adminu, označená na každé obrazovce. */
    val demo: Boolean = false,
) {
    data class Song(val track: Track, val plays: Int, val minutes: Int)
    data class Artist(val name: String, val plays: Int, val minutes: Int, val cover: String?)

    /** Jaký jsi posluchač podle nejsilnější hodiny. */
    val persona: Pair<String, String> get() = when (peakHour) {
        in 5..10 -> "Ranní ptáče" to "Nejvíc hraješ ráno, nejčastěji kolem $peakHour:00."
        in 11..16 -> "Odpolední směna" to "Hudba ti nejvíc jede přes den, hlavně kolem $peakHour:00."
        in 17..22 -> "Večerní rozjezd" to "Večer je tvůj čas, nejvíc kolem $peakHour:00."
        else -> "Noční sova" to "Když ostatní spí, ty posloucháš. Nejvíc kolem $peakHour:00."
    }
}

/** 1 skladba, 2–4 skladby, 5+ skladeb. */
fun plural(n: Int, one: String, few: String, many: String) = when (n) { 1 -> one; in 2..4 -> few; else -> many }

fun minuteCount(n: Int) = "%,d".format(n).replace(',', ' ') + " " + plural(n, "minuta", "minuty", "minut")
