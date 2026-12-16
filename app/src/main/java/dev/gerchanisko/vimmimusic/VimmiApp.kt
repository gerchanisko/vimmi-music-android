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
    val player by lazy { PlayerStore(this, history, scope) }
    val updater by lazy { AppUpdater(this, scope) }
    val ui by lazy { AppState(library, history, player, scope, updater) }

    override fun onCreate() {
        super.onCreate()
        Covers.init(this)
    }
}
