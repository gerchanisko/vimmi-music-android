package dev.gerchanisko.vimmimusic

import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import dev.gerchanisko.vimmimusic.ui.Root
import dev.gerchanisko.vimmimusic.ui.VimmiTheme

class MainActivity : ComponentActivity() {
    private var controller: ListenableFuture<MediaController>? = null
    private val state get() = (application as VimmiApp).ui

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) receive(intent)
        setContent { VimmiTheme { Root(state) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        receive(intent)
    }

    private fun receive(intent: Intent) {
        if (intent.action != Intent.ACTION_SEND) return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
        val url = Regex("https?://\\S+").find(text)?.value ?: return
        state.nowPlaying = false
        state.sheet = Sheet.Import(url)
    }

    /** Připojený ovladač rozběhne službu, která drží hudbu na pozadí. */
    override fun onStart() {
        super.onStart()
        state.updater.inForeground = true
        state.updater.checkQuietly()
        controller = MediaController.Builder(this, SessionToken(this, ComponentName(this, PlaybackService::class.java))).buildAsync()
    }

    override fun onStop() {
        controller?.let(MediaController::releaseFuture)
        controller = null
        state.updater.inForeground = false
        state.stats.save()
        if (!isChangingConfigurations) state.updater.installIfIdle(state.player.isPlaying)
        super.onStop()
    }
}
