package dev.gerchanisko.vimmimusic

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

/** Jedna sada dat a jeden přehrávač na celou appku. */
class VimmiApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val library by lazy { Library(File(filesDir, "playlists.json")) }
    val history by lazy { History(File(filesDir, "history.json")) }
    val stats by lazy { ListeningStats(File(filesDir, "stats.json")) }
    val player by lazy { PlayerStore(this, history, stats, scope) }
    val updater by lazy { AppUpdater(this, scope) }
    val ui by lazy { AppState(library, history, player, scope, updater, stats) }

    override fun onCreate() {
        super.onCreate()
        Covers.init(this)
        dev.gerchanisko.vimmimusic.ui.Themes.load(this)
        dev.gerchanisko.vimmimusic.ui.Admin.load(this)
    }
}
