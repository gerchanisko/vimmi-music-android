package dev.gerchanisko.vimmimusic

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

enum class TabId(val title: String) { Home("Domů"), Library("Knihovna"), Search("Hledat") }

/** Obrazovka otevřená nad kartou; drží si svá data, takže návrat nic nenačítá znovu. */
sealed class Screen {
    val key = counter++
    private companion object { var counter = 0 }

    class Playlist(name: String) : Screen() { var name by mutableStateOf(name) }

    class Collection(val item: MediaCollection) : Screen() {
        var tracks by mutableStateOf<List<Track>>(emptyList())
        var loading by mutableStateOf(false)
        var error by mutableStateOf<String?>(null)
    }

    class Artist(val item: MediaCollection) : Screen() {
        var top by mutableStateOf<List<Track>>(emptyList())
        var albums by mutableStateOf<List<MediaCollection>>(emptyList())
        var loading by mutableStateOf(false)
        var error by mutableStateOf<String?>(null)
    }
}

sealed interface Sheet {
    data object Queue : Sheet
    data object Settings : Sheet
    data class Import(val url: String) : Sheet
    data class AddTo(val tracks: List<Track>) : Sheet
}

class AppState(val library: Library, val history: History, val player: PlayerStore, private val scope: CoroutineScope, val updater: AppUpdater, val stats: ListeningStats) {
    var tab by mutableStateOf(TabId.Home)
    private val stacks = TabId.entries.associateWith { mutableStateListOf<Screen>() }
    val stack get() = stacks.getValue(tab)
    var nowPlaying by mutableStateOf(false)
    /** Celoobrazovkový Tvůj rok. */
    var recap by mutableStateOf(false)
    /** Vymyšlená čísla z Adminu místo skutečných; null = skutečná. */
    var recapDemo by mutableStateOf<Recap?>(null)

    fun closeRecap() { recap = false; recapDemo = null }
    var sheet by mutableStateOf<Sheet?>(null)
    var toast by mutableStateOf<String?>(null)
        private set
    private var toastJob: Job? = null

    val search = SearchState(scope)

    var mix by mutableStateOf<List<Track>>(emptyList())
        private set
    private var mixSeed: String? = null

    init { player.onError = ::show }

    fun show(message: String) {
        toastJob?.cancel()
        toast = message
        toastJob = scope.launch { delay(2800); toast = null }
    }

    /** Spustí úpravu knihovny; chybu ukáže. */
    fun attempt(done: String? = null, block: () -> Unit): Boolean = try {
        block()
        done?.let(::show)
        true
    } catch (e: Failure) {
        show(e.message!!)
        false
    }

    fun open(screen: Screen) {
        nowPlaying = false
        stack.add(screen)
        when (screen) {
            is Screen.Collection -> load(screen)
            is Screen.Artist -> load(screen)
            is Screen.Playlist -> {}
        }
    }

    fun open(item: MediaCollection) = open(if (item.isArtist) Screen.Artist(item) else Screen.Collection(item))

    /** Klepnutí na aktivní kartu vrátí na její začátek. */
    fun select(t: TabId) { if (t == tab) stack.clear() else tab = t }

    fun back(): Boolean {
        if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex)
        else if (tab != TabId.Home) tab = TabId.Home
        else return false
        return true
    }

    fun load(s: Screen.Collection) {
        if (s.loading || s.tracks.isNotEmpty()) return
        s.loading = true; s.error = null
        scope.launch {
            guard({ s.error = it }) {
                s.tracks = if (s.item.isAlbum) YTMusic.browse(s.item.browseId, s.item.title, s.item.artist) else YTMusic.browse(s.item.browseId)
            }
            s.loading = false
        }
    }

    fun load(s: Screen.Artist) {
        if (s.loading || s.top.isNotEmpty()) return
        s.loading = true; s.error = null
        scope.launch {
            val albums = async { runCatching { YTMusic.searchCollections(s.item.title, YTMusic.Kind.Album) }.getOrDefault(emptyList()) }
            guard({ s.error = it }) {
                s.top = YTMusic.artistTop(s.item)
                if (s.top.isEmpty()) s.error = "U tohoto interpreta se nenašly žádné skladby."
            }
            s.albums = albums.await().filter { it.artist.equals(s.item.title, ignoreCase = true) }
            s.loading = false
        }
    }

    /** Řada „Namícháno pro tebe“: rádio z naposledy hrané skladby. */
    suspend fun loadMix() {
        val seed = history.tracks.firstOrNull()?.id ?: return
        if (seed == mixSeed) return
        runCatching { YTMusic.radio(seed) }.onSuccess {
            mix = it.filter { t -> t.id != seed }.take(20)
            mixSeed = seed
        }.onFailure { if (it is CancellationException) throw it }
    }
}

internal suspend fun guard(onError: (String) -> Unit, block: suspend () -> Unit) = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    onError(e.message ?: "Něco se nepovedlo.")
}

class SearchState(private val scope: CoroutineScope) {
    var query by mutableStateOf("")
        private set
    var kind by mutableStateOf(SearchKind.Songs)
        private set
    var tracks by mutableStateOf<List<Track>>(emptyList())
    var items by mutableStateOf<List<MediaCollection>>(emptyList())
    var loading by mutableStateOf(false)
        private set
    var loadingMore by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
    private var next: String? = null
    private var job: Job? = null

    val term get() = query.trim()

    fun type(text: String) {
        val before = term
        query = text
        if (term != before) run(350)
    }

    fun pick(k: SearchKind) {
        if (k == kind) return
        kind = k
        tracks = emptyList(); items = emptyList()
        run(0)
    }

    fun retry() = run(0)

    private fun run(wait: Long) {
        job?.cancel()
        next = null
        loadingMore = false
        error = null
        val q = term
        if (q.isEmpty()) { tracks = emptyList(); items = emptyList(); loading = false; return }
        loading = true
        job = scope.launch {
            delay(wait) // počkat, až se dopíše
            guard({ error = it; tracks = emptyList(); items = emptyList() }) {
                when (kind) {
                    SearchKind.Songs -> YTMusic.searchSongs(q).let { tracks = it.tracks; next = it.next }
                    SearchKind.Albums -> items = YTMusic.searchCollections(q, YTMusic.Kind.Album)
                    SearchKind.Playlists -> items = YTMusic.searchCollections(q, YTMusic.Kind.Playlist)
                    SearchKind.Artists -> items = YTMusic.searchArtists(q)
                }
            }
            loading = false
        }
    }

    fun more() {
        val token = next ?: return
        if (loadingMore || loading || kind != SearchKind.Songs) return
        loadingMore = true
        job = scope.launch {
            next = null
            guard({}) {
                val page = YTMusic.searchMore(token)
                tracks = (tracks + page.tracks).distinctBy { it.id }
                next = page.next
            }
            loadingMore = false
        }
    }
}
