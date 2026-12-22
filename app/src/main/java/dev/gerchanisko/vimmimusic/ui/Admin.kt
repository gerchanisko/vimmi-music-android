package dev.gerchanisko.vimmimusic.ui

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.gerchanisko.vimmimusic.ListeningStats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.MessageDigest

/**
 * „Admin a experimenty“ v Nastavení, odemyká se heslem. Zdrojáky jsou veřejné,
 * proto je v kódu jen otisk hesla, ne heslo samo.
 */
object Admin {
    private const val HASH = "d2b8906c97328340b035505fc5da42942d1024e7696c9b22d9b8de10e7f087e7"
    private const val PREFS = "admin"

    var unlocked by mutableStateOf(false)
        private set
    /** Pruh Tvůj rok na Domů i mimo prosinec. */
    var bannerAlways by mutableStateOf(false)
        private set

    fun load(context: Context) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        unlocked = p.getBoolean("odemceno", false)
        bannerAlways = unlocked && p.getBoolean("pruh", false)
    }

    fun unlock(context: Context, password: String): Boolean {
        val digest = MessageDigest.getInstance("SHA-256").digest("vimmi-admin:$password".toByteArray())
        if (digest.joinToString("") { "%02x".format(it) } != HASH) return false
        unlocked = true
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("odemceno", true).apply()
        return true
    }

    fun setBanner(context: Context, on: Boolean) {
        bannerAlways = on
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("pruh", on).apply()
    }

    fun lock(context: Context) {
        unlocked = false
        bannerAlways = false
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }
}

@Composable
fun AdminSection() {
    val app = LocalApp.current
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf<String?>(null) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val text = app.stats.export()
            note = runCatching {
                withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) } }
                "Uloženo."
            }.getOrElse { it.message ?: "Nepodařilo se uložit." }
        }
    }

    PosterHeading("Admin a experimenty", Modifier.padding(top = 16.dp), 17)
    if (!Admin.unlocked) {
        var password by remember { mutableStateOf("") }
        var wrong by remember { mutableStateOf(false) }
        fun attempt() {
            wrong = !Admin.unlock(context, password)
            if (!wrong) password = ""
            haptic.performHapticFeedback(if (wrong) HapticFeedbackType.Reject else HapticFeedbackType.Confirm)
        }
        Text("Věci, které se teprve zkoušejí. Potřebuješ heslo.", color = Muted, fontSize = 14.sp)
        OutlinedTextField(password, { password = it; wrong = false }, Modifier.fillMaxWidth(), label = { Text("Heslo") },
            singleLine = true, isError = wrong, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { attempt() }),
            supportingText = if (wrong) ({ Text("Špatné heslo.") }) else null)
        Button(::attempt, Modifier.fillMaxWidth(), enabled = password.isNotEmpty()) { Text("Odemknout") }
    } else {
        Text("Ukázková data jsou jen pro náhled, do statistik se neuloží.", color = Muted, fontSize = 14.sp)
        val year = ListeningStats.recapYear
        Button({ app.sheet = null; app.recap = true }, Modifier.fillMaxWidth()) { Text("Tvůj rok $year kdykoli") }
        OutlinedButton({
            val tracks = app.history.tracks + app.library.liked
            val installed = java.time.Instant.ofEpochMilli(context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime)
                .atZone(java.time.ZoneId.systemDefault()).toLocalDate()
            val demo = ListeningStats.demo(tracks, year, listOfNotNull(installed, app.stats.firstDay).min())
            if (demo == null) note = "Na ukázku potřebuju aspoň jednu skladbu v Naposledy hraných nebo v Oblíbených."
            else { note = null; app.recapDemo = demo; app.sheet = null; app.recap = true }
        }, Modifier.fillMaxWidth()) { Text("Tvůj rok s ukázkovými daty", color = Color.White) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Pruh Tvůj rok na Domů celý rok", Modifier.weight(1f))
            Switch(Admin.bannerAlways, { Admin.setBanner(context, it) })
        }
        OutlinedButton({ save.launch("stats.json") }, Modifier.fillMaxWidth()) { Text("Exportovat stats.json", color = Color.White) }
        note?.let { Text(it, fontWeight = FontWeight.SemiBold) }
        TextButton({ Admin.lock(context) }) { Text("Zamknout admin", color = MaterialTheme.colorScheme.error) }
    }
}
