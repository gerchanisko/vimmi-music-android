package dev.gerchanisko.vimmimusic

import org.json.JSONArray
import org.json.JSONObject

/** Jméno playlistu oblíbených v playlists.json (anglicky kvůli driftu). */
const val LIKED = "Liked Songs"
const val UNKNOWN_ARTIST = "Unknown artist"

fun playlistTitle(name: String) = if (name == LIKED) "Oblíbené skladby" else name

/** „1 skladba“, „3 skladby“, „12 skladeb“. */
fun songCount(n: Int) = "$n " + when (n) {
    1 -> "skladba"
    2, 3, 4 -> "skladby"
    else -> "skladeb"
}

fun formatTime(ms: Long): String {
    if (ms <= 0) return "0:00"
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

/** Chyba, jejíž text se může ukázat uživateli. */
class Failure(message: String) : java.io.IOException(message)

/** Skladba; `id` je YouTube video id. Stejný JSON jako v driftu. */
data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val artists: List<String> = emptyList(),
    val album: String? = null,
    val duration: Int? = null,
) {
    val subtitle get() = listOfNotNull(artist, album).joinToString(" · ")

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("title", title).put("artist", artist)
        .put("artists", JSONArray(artists))
        .apply {
            album?.let { put("album", it) }
            duration?.let { put("duration", it) }
        }

    companion object {
        fun fromJson(o: JSONObject) = Track(
            id = o.getString("id"),
            title = o.getString("title"),
            artist = o.str("artist") ?: UNKNOWN_ARTIST,
            artists = o.optJSONArray("artists")?.let { a -> List(a.length()) { a.getString(it) } } ?: emptyList(),
            album = o.str("album"),
            duration = (o.opt("duration") as? Number)?.toInt(),
        )
    }
}

fun JSONObject.str(key: String): String? = opt(key) as? String

fun tracksToJson(tracks: List<Track>) = JSONArray().apply { tracks.forEach { put(it.toJson()) } }
fun tracksFromJson(a: JSONArray) = List(a.length()) { Track.fromJson(a.getJSONObject(it)) }

/** Album (`MPRE…`), playlist (`VL…`) nebo interpret (`UC…`). */
data class MediaCollection(
    val browseId: String,
    val title: String,
    val subtitle: String,
    val artist: String,
    val thumbnail: String?,
) {
    val isAlbum get() = browseId.startsWith("MPRE")
    val isArtist get() = browseId.startsWith("UC")
    val kindLabel get() = if (isArtist) "Interpret" else if (isAlbum) "Album" else "Playlist"

    /** Obrázkový server Googlu umí velikost na přání. */
    val largeThumbnail: String?
        get() = thumbnail?.let {
            if ("googleusercontent.com" in it && '=' in it) it.substringBeforeLast('=') + "=w544-h544-l90-rj" else it
        }
}

data class PlaylistSummary(val name: String, val count: Int, val cover: String?) {
    val isLiked get() = name == LIKED
}

enum class SearchKind(val title: String) {
    Songs("Skladby"), Albums("Alba"), Artists("Interpreti"), Playlists("Playlisty")
}
