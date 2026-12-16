package dev.gerchanisko.vimmimusic

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.CacheControl
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * Aktualizace z webu Vimmi Music. Nová verze se stáhne sama; nainstaluje se po klepnutí, nebo na Androidu 12+
 * bez ptaní, když je appka na pozadí a nic nehraje. Že je APK podepsané stejným klíčem, hlídá systém.
 */
class AppUpdater(private val context: Context, private val scope: CoroutineScope) {
    class Release(val code: Int, val name: String, val notes: String, val url: String, val sha256: String)

    enum class Phase { Idle, Checking, Downloading, Ready, Installing }

    var release by mutableStateOf<Release?>(null); private set
    var phase by mutableStateOf(Phase.Idle); private set
    /** Výsledek pro Nastavení („Máš nejnovější verzi.“). */
    var message by mutableStateOf<String?>(null); private set
    var inForeground = false
    private var checked = 0L
    private var job: Job? = null
    private val file = File(context.cacheDir, "update.apk")

    /** Při otevření appky, nejvýš jednou za šest hodin; chyby sítě nechá být. */
    fun checkQuietly() {
        if (System.currentTimeMillis() - checked > 6 * 3600_000L) check(quiet = true)
    }

    fun check(quiet: Boolean = false) {
        if (job?.isActive == true || phase == Phase.Installing) return
        job = scope.launch {
            message = null
            if (release == null) phase = Phase.Checking
            try {
                val found = latest()
                checked = System.currentTimeMillis()
                if (found.code <= BuildConfig.VERSION_CODE) {
                    release = null; phase = Phase.Idle
                    withContext(Dispatchers.IO) { file.delete() }
                    if (!quiet) message = "Máš nejnovější verzi."
                    return@launch
                }
                release = found
                phase = Phase.Downloading
                withContext(Dispatchers.IO) { download(found) }
                phase = Phase.Ready
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                phase = Phase.Idle
                release = null
                if (!quiet) message = (e as? Failure)?.message ?: "Aktualizaci se nepodařilo stáhnout. Zkontroluj připojení."
            }
        }
    }

    private suspend fun latest(): Release {
        val (code, text) = Http.text(Request.Builder().url(BuildConfig.UPDATE_URL).cacheControl(CacheControl.FORCE_NETWORK).build())
        if (code != 200) throw Failure("Web s aktualizacemi odpověděl chybou $code.")
        val o = JSONObject(text).getJSONObject("android")
        return Release(o.getInt("versionCode"), o.getString("version"), o.optString("notes"), o.getString("url"), o.getString("sha256"))
    }

    private fun download(r: Release) {
        if (file.exists() && sha256(file) == r.sha256) return
        val part = File(context.cacheDir, "update.part")
        Http.client.newCall(Request.Builder().url(r.url).build()).execute().use { response ->
            if (!response.isSuccessful) throw Failure("Aktualizaci nejde stáhnout (chyba ${response.code}).")
            part.outputStream().use { response.body.byteStream().copyTo(it) }
        }
        if (sha256(part) != r.sha256) { part.delete(); throw Failure("Stažená aktualizace je poškozená, zkus to později.") }
        file.delete()
        if (!part.renameTo(file)) throw Failure("Aktualizaci se nepodařilo uložit.")
    }

    private fun sha256(f: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input ->
            val buffer = ByteArray(65536)
            while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /** Appka odešla na pozadí: když nic nehraje a systém to dovolí, vymění se potichu. */
    fun installIfIdle(playing: Boolean) {
        if (!playing && phase == Phase.Ready && Build.VERSION.SDK_INT >= 31 && context.packageManager.canRequestPackageInstalls()) install()
    }

    fun install() {
        if (phase != Phase.Ready) return
        phase = Phase.Installing
        scope.launch {
            try {
                withContext(Dispatchers.IO) { commit() }
            } catch (e: Exception) {
                failed("Instalace se nepovedla: ${e.message}")
            }
        }
    }

    private fun commit() {
        val installer = context.packageManager.packageInstaller
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(file.length())
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("vimmi", 0, file.length()).use { out ->
                file.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val intent = Intent(context, InstallReceiver::class.java)
            session.commit(PendingIntent.getBroadcast(context, id, intent, flags).intentSender)
        }
    }

    /** Odpověď systému. Po úspěchu už tenhle proces neběží. */
    fun onStatus(intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                phase = Phase.Ready
                @Suppress("DEPRECATION") val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                // na pozadí se ptát nejde, počká to na klepnutí
                if (inForeground && confirm != null) context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS -> phase = Phase.Idle
            PackageInstaller.STATUS_FAILURE_ABORTED -> phase = Phase.Ready
            else -> failed("Instalace se nepovedla: ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "neznámá chyba"}")
        }
    }

    private fun failed(why: String) { phase = Phase.Ready; message = why }
}

class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = (context.applicationContext as VimmiApp).updater.onStatus(intent)
}
