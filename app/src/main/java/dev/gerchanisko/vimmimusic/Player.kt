package dev.gerchanisko.vimmimusic

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/**
 * Fronta a přehrávání. ExoPlayer žije po celou dobu procesu; [PlaybackService] ho jen obalí
 * do MediaSession, takže hraje i na pozadí a ovládá se ze zamčené obrazovky.
 *
 * Do přehrávače jdou adresy `vimmi://<id>`; skutečnou (časem propadající) adresu najde
 * [StreamResolver] až ve chvíli, kdy se má skladba načíst.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlayerStore(context: Context, private val history: History, private val stats: ListeningStats, private val scope: CoroutineScope) {
    var queue by mutableStateOf<List<Track>>(emptyList()); private set
    var index by mutableStateOf(-1); private set
    var isPlaying by mutableStateOf(false); private set
    var isBuffering by mutableStateOf(false); private set
    var position by mutableLongStateOf(0L); private set
    var duration by mutableLongStateOf(0L); private set
    var shuffle by mutableStateOf(false); private set
    var repeat by mutableStateOf(Player.REPEAT_MODE_OFF); private set
    /** Odkud fronta je („Rádio · …“). */
    var source by mutableStateOf(""); private set
    var onError: (String) -> Unit = {}

    val current: Track? get() = queue.getOrNull(index)
    val upNext: List<Track> get() = if (index < 0) emptyList() else queue.drop(index + 1)

    /** Původní pořadí, když je zapnuté míchání. */
    private var ordered: List<Track>? = null
    private var retried: String? = null
    private var radioJob: Job? = null
    /** Zvedá se s každou novou skladbou (i tou samou znovu), pro statistiky. */
    private var itemToken = 0

    val exo: ExoPlayer = run {
        val http = OkHttpDataSource.Factory(StreamResolver.audio).setUserAgent(StreamResolver.AGENT)
        val resolving = ResolvingDataSource.Factory(http) { spec ->
            if (spec.uri.scheme != "vimmi") spec
            else spec.withUri(Uri.parse(runBlocking { StreamResolver.url(spec.uri.host!!) }))
        }
        // odmítnutou skladbu nezkoušet dokola, o nový pokus se stará onPlayerError
        val policy = object : DefaultLoadErrorHandlingPolicy() {
            override fun getRetryDelayMsFor(info: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
                val hopeless = generateSequence<Throwable>(info.exception) { it.cause }
                    .any { it is Failure || it is HttpDataSource.InvalidResponseCodeException }
                return if (hopeless) C.TIME_UNSET else super.getRetryDelayMsFor(info)
            }
        }
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(resolving).setLoadErrorHandlingPolicy(policy))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
    }

    init {
        exo.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = sync()

            override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                sync() // tenhle posluchač přijde dřív než onEvents
                itemToken++
                if (item?.mediaId != retried) retried = null
                current?.let(history::played)
                prefetch()
            }

            override fun onPlayerError(error: PlaybackException) {
                val track = exo.currentMediaItem?.mediaId ?: return
                // adresa mohla propadnout: jednou zkusit novou
                if (retried != track) {
                    retried = track
                    StreamResolver.invalidate(track)
                    exo.prepare()
                } else {
                    val why = generateSequence<Throwable>(error) { it.cause }.firstOrNull { it is Failure }?.message
                    onError("Skladbu nejde přehrát: ${why ?: "zkontroluj připojení"}")
                }
            }
        })
        scope.launch {
            var lastToken = -1
            var lastPos = 0L
            while (true) {
                if (exo.isPlaying) {
                    val pos = exo.currentPosition
                    position = pos
                    val track = current
                    if (track != null && lastToken == itemToken) {
                        // zpátky na začátku (opakování, přetočení): nové přehrání
                        if (pos < 3000 && lastPos > 20_000) stats.restart()
                        stats.listened(track, itemToken, (pos - lastPos) / 1000.0, duration / 1000.0)
                    }
                    lastToken = itemToken
                    lastPos = pos
                } else lastToken = -1
                delay(250)
            }
        }
    }

    private fun sync() {
        index = if (queue.isEmpty()) -1 else exo.currentMediaItemIndex.coerceAtMost(queue.lastIndex)
        isPlaying = exo.playWhenReady && exo.playbackState != Player.STATE_ENDED && exo.playbackState != Player.STATE_IDLE
        isBuffering = exo.playbackState == Player.STATE_BUFFERING && exo.playWhenReady
        position = exo.currentPosition
        duration = exo.duration.takeIf { it != C.TIME_UNSET } ?: ((current?.duration ?: 0) * 1000L)
        repeat = exo.repeatMode
    }

    private fun item(t: Track) = MediaItem.Builder()
        .setMediaId(t.id)
        .setUri("vimmi://${t.id}")
        .setMimeType("audio/mp4")
        .setMediaMetadata(MediaMetadata.Builder()
            .setTitle(t.title).setArtist(t.artist).setAlbumTitle(t.album)
            .setArtworkUri(Uri.parse("https://i.ytimg.com/vi/${t.id}/hqdefault.jpg"))
            .setIsPlayable(true).setIsBrowsable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .build())
        .build()

    // ---------- spuštění ----------

    fun play(tracks: List<Track>, startAt: Int = 0, shuffled: Boolean = false, from: String = "") {
        if (tracks.isEmpty()) return
        radioJob?.cancel()
        val start = startAt.coerceIn(tracks.indices)
        source = from
        if (shuffled || shuffle) {
            val first = if (shuffled) tracks.indices.random() else start
            ordered = tracks
            shuffle = true
            load(listOf(tracks[first]) + tracks.filterIndexed { i, _ -> i != first }.shuffled(), 0)
        } else {
            ordered = null
            load(tracks, start)
        }
    }

    private fun load(tracks: List<Track>, start: Int) {
        queue = tracks
        retried = null
        exo.setMediaItems(tracks.map(::item), start, 0)
        exo.prepare()
        exo.play()
        history.played(tracks[start])
    }

    fun playNext(track: Track) {
        if (current == null) return play(listOf(track))
        queue = queue.toMutableList().apply { add(index + 1, track) }
        ordered = ordered?.plus(track)
        exo.addMediaItem(index + 1, item(track))
        prefetch()
    }

    fun addToQueue(track: Track) {
        if (current == null) return play(listOf(track))
        queue = queue + track
        ordered = ordered?.plus(track)
        exo.addMediaItem(item(track))
    }

    /** Podobné skladby. Když už skladba hraje, hraje dál a vymění se jen to po ní. */
    fun startRadio(track: Track) {
        radioJob?.cancel()
        radioJob = scope.launch {
            try {
                val similar = YTMusic.radio(track.id).filter { it.id != track.id }
                val label = "Rádio · ${track.title}"
                if (current?.id == track.id) {
                    ordered = null
                    shuffle = false
                    source = label
                    replaceAround(track, similar)
                } else {
                    shuffle = false
                    play(listOf(track) + similar, from = label)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onError(e.message ?: "Rádio se nepodařilo načíst.")
            }
        }
    }

    // ---------- ovládání ----------

    fun toggle() = if (isPlaying) exo.pause() else resume()

    private fun resume() {
        if (current == null) return
        if (exo.playbackState == Player.STATE_ENDED) exo.seekTo(index, 0)
        if (exo.playbackState == Player.STATE_IDLE) { retried = null; exo.prepare() }
        exo.play()
    }

    fun next() {
        if (exo.hasNextMediaItem()) exo.seekToNextMediaItem()
        else if (repeat != Player.REPEAT_MODE_OFF && queue.isNotEmpty()) exo.seekTo(0, 0)
        ready()
    }

    fun previous() { exo.seekToPrevious(); ready() }

    fun jump(to: Int) { if (to in queue.indices) { exo.seekTo(to, 0); ready(); exo.play() } }

    fun seek(ms: Long) { position = ms; exo.seekTo(ms) }

    /** Po chybě je přehrávač zastavený a přeskočení by ho samo nerozjelo. */
    private fun ready() { if (exo.playbackState == Player.STATE_IDLE && queue.isNotEmpty()) exo.prepare() }

    fun cycleRepeat() {
        exo.repeatMode = when (exo.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun toggleShuffle() {
        val now = current
        shuffle = !shuffle
        if (now == null) return
        if (shuffle) {
            ordered = queue
            replaceAround(now, queue.filterIndexed { i, _ -> i != index }.shuffled())
        } else {
            val original = ordered ?: return
            ordered = null
            val at = original.indexOfFirst { it.id == now.id }.coerceAtLeast(0)
            replaceAround(now, original.drop(at + 1), original.take(at))
        }
    }

    /** Nová fronta kolem hrající skladby, zvuk se nepřeruší. */
    private fun replaceAround(now: Track, after: List<Track>, before: List<Track> = emptyList()) {
        val i = exo.currentMediaItemIndex
        queue = before + now + after
        index = before.size
        exo.removeMediaItems(i + 1, exo.mediaItemCount)
        exo.removeMediaItems(0, i)
        exo.addMediaItems(after.map(::item))
        exo.addMediaItems(0, before.map(::item))
        prefetch()
    }

    /** Pozice jsou v celé frontě. */
    fun move(from: Int, to: Int) {
        if (from <= index || to <= index || from !in queue.indices || to !in queue.indices) return
        queue = queue.toMutableList().apply { add(to, removeAt(from)) }
        exo.moveMediaItem(from, to)
        prefetch()
    }

    fun removeAt(i: Int) {
        if (i <= index || i !in queue.indices) return
        val gone = queue[i]
        queue = queue.filterIndexed { n, _ -> n != i }
        ordered = ordered?.toMutableList()?.apply { remove(gone) }
        exo.removeMediaItem(i)
        prefetch()
    }

    /** Adresu další skladby najít už teď, ať naváže bez čekání. */
    private fun prefetch() {
        val id = queue.getOrNull(index + 1)?.id ?: return
        if (!StreamResolver.isCached(id)) scope.launch { runCatching { StreamResolver.url(id) } }
    }
}
