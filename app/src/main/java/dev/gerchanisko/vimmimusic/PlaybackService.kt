package dev.gerchanisko.vimmimusic

import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.media3.common.util.BitmapLoader
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.launch

/** Přehrávání na pozadí, oznámení a ovládání ze zamčené obrazovky nebo sluchátek. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val app = application as VimmiApp
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        session = MediaSession.Builder(this, app.player.exo)
            .setSessionActivity(open)
            .setBitmapLoader(CacheBitmapLoader(CoverLoader(app)))
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!(application as VimmiApp).player.isPlaying) pauseAllPlayersAndStopSelf()
    }

    override fun onDestroy() {
        session?.release() // přehrávač patří aplikaci, ten zůstává
        session = null
        super.onDestroy()
    }

    /** Obal do oznámení bez černých pruhů. */
    private class CoverLoader(private val app: VimmiApp) : BitmapLoader {
        override fun supportsMimeType(mimeType: String) = mimeType.startsWith("image/")

        override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> =
            BitmapFactory.decodeByteArray(data, 0, data.size)?.let { Futures.immediateFuture(it) }
                ?: Futures.immediateFailedFuture(Failure("Neplatný obrázek"))

        override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
            val result = SettableFuture.create<Bitmap>()
            val id = uri.pathSegments.getOrNull(1).orEmpty()
            app.scope.launch {
                val image = Covers.load(Covers.url(id, 1000))
                if (image != null) result.set(image) else result.setException(Failure("Obal se nenačetl"))
            }
            return result
        }
    }
}
