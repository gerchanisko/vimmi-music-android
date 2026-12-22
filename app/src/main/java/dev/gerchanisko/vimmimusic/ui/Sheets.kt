package dev.gerchanisko.vimmimusic.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.gerchanisko.vimmimusic.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheets() {
    val app = LocalApp.current
    val sheet = app.sheet ?: return
    ModalBottomSheet({ app.sheet = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = sheet !is Sheet.Queue),
        containerColor = Color(0xFF141414), shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)) {
        when (sheet) {
            Sheet.Queue -> QueueSheet()
            Sheet.Settings -> SettingsSheet()
            is Sheet.Import -> ImportSheet(sheet.url)
            is Sheet.AddTo -> AddToSheet(sheet.tracks)
        }
    }
}

@Composable
private fun SheetTitle(text: String) = Text(text.uppercase(), Modifier.padding(16.dp, 0.dp, 16.dp, 14.dp), style = display(24))

@Composable
fun QueueSheet() {
    val p = LocalApp.current.player
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val drag = remember { ReorderState(list, scope) }
    val first = p.index + 1
    // stejná skladba může být ve frontě víckrát, klíč proto nese i pořadí výskytu
    val rows = remember(p.queue, p.index) {
        val seen = HashMap<String, Int>()
        p.upNext.map { t -> "${t.id}#${seen.merge(t.id, 1, Int::plus)}" to t }
    }
    drag.keys = rows.map { it.first }
    drag.move = { from, to -> p.move(first + from, first + to) }
    LazyColumn(state = list, contentPadding = PaddingValues(bottom = 28.dp)) {
        p.current?.let { t ->
            item { PosterHeading("Právě hraje", Modifier.padding(16.dp, 4.dp), 17) }
            item { TrackRow(t) {} }
        }
        item { PosterHeading(if (p.source.isEmpty()) "Další na řadě" else "Další · ${p.source}", Modifier.padding(16.dp, 18.dp, 16.dp, 6.dp), 17) }
        if (rows.isEmpty()) item { Text("Za touhle skladbou už nic není.", Modifier.padding(16.dp), color = Muted) }
        itemsIndexed(rows, key = { _, r -> r.first }) { i, (key, t) ->
            TrackRow(t, Modifier.dragged(drag, key).then(if (drag.dragged == key) Modifier.background(Color(0xFF242424)) else Modifier.animateItem()),
                onRemove = { p.removeAt(first + i) }, removeLabel = "Odebrat z fronty",
                trailing = { DragHandle(drag, key) }) { p.jump(first + i) }
        }
    }
}

@Composable
private fun AddToSheet(tracks: List<Track>) {
    val app = LocalApp.current
    var naming by remember { mutableStateOf(false) }
    Column {
        SheetTitle("Přidat do playlistu")
        LazyColumn(contentPadding = PaddingValues(bottom = 28.dp)) {
            item {
                Row(Modifier.fillMaxWidth().clickable { naming = true }.padding(16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).background(Red), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Add, null, tint = OnRed) }
                    Text("Nový playlist", Modifier.padding(start = 12.dp), fontWeight = FontWeight.SemiBold)
                }
            }
            items(app.library.summaries, key = { it.name }) { s ->
                Row(Modifier.fillMaxWidth().clickable {
                    if (app.attempt("Přidáno do: ${playlistTitle(s.name)}") { app.library.add(tracks, s.name) }) app.sheet = null
                }.padding(16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    PlaylistCover(s.name, s.cover, Modifier.size(48.dp))
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(playlistTitle(s.name), fontWeight = FontWeight.SemiBold)
                        Text(songCount(s.count), color = Muted, fontSize = 14.sp)
                    }
                }
            }
        }
    }
    if (naming) NameDialog("Nový playlist", "", "Vytvořit", { naming = false }) {
        if (app.attempt("Přidáno do: ${it.trim()}") { app.library.create(it, tracks) }) { naming = false; app.sheet = null }
    }
}

/** Odkaz z YouTube: přehrát hned, nebo uložit jako playlist. */
@Composable
private fun ImportSheet(initial: String) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var url by remember(initial) { mutableStateOf(initial) }
    var name by remember { mutableStateOf("Importováno") }
    var tracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    var working by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun load() {
        if (working) return
        working = true; error = null; tracks = emptyList()
        scope.launch { guard({ error = it }) { tracks = YTMusic.importUrl(url) }; working = false }
    }
    LaunchedEffect(initial) { if (initial.isNotEmpty()) load() }

    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 28.dp)) {
        SheetTitle("Import z odkazu")
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), label = { Text("Odkaz") }, singleLine = true,
                supportingText = { Text("Playlist, album nebo video z YouTube či YouTube Music.") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false))
            Button(::load, enabled = url.isNotBlank() && !working) {
                Text("Načíst skladby")
                if (working) CircularProgressIndicator(Modifier.padding(start = 10.dp).size(18.dp), color = Color.White, strokeWidth = 2.dp)
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (tracks.isNotEmpty()) {
                PosterHeading("Nalezeno: ${songCount(tracks.size)}", Modifier.padding(top = 8.dp), 17)
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Název playlistu") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button({ app.player.play(tracks, from = name); app.sheet = null }) { Text("Přehrát hned") }
                    OutlinedButton({ if (app.attempt("Uloženo: ${name.trim()}") { app.library.create(name, tracks) }) app.sheet = null }, enabled = name.isNotBlank()) {
                        Text("Uložit do knihovny", color = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSheet() {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf<String?>(null) }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            guard({ message = it }) {
                val text = withContext(Dispatchers.IO) { context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }
                message = "Změněno playlistů: ${app.library.import(text)}"
            }
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            guard({ message = it }) {
                val text = app.library.export()
                withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) } }
                message = "Uloženo."
            }
        }
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 28.dp)) {
        SheetTitle("Nastavení")
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PosterHeading("Knihovna", size = 17)
            Text("Playlisty a oblíbené skladby jsou uložené v tomhle telefonu. Z iPhonu nebo z driftu v počítači je přeneseš souborem playlists.json. Skladby, které už tu máš, zůstanou.", color = Muted, fontSize = 14.sp)
            Button({ open.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }, Modifier.fillMaxWidth()) { Text("Importovat playlists.json") }
            OutlinedButton({ save.launch("playlists.json") }, Modifier.fillMaxWidth()) { Text("Exportovat playlists.json", color = Color.White) }
            message?.let { Text(it, fontWeight = FontWeight.SemiBold) }
            PosterHeading("Vzhled", Modifier.padding(top = 16.dp), 17)
            Text("Barva celé appky. Klepni a hned se přebarví.", color = Muted, fontSize = 14.sp)
            ThemePicker(context)
            PosterHeading("Statistiky poslechu", Modifier.padding(top = 16.dp), 17)
            Text("Vimmi si pamatuje, co a kdy posloucháš, a v prosinci ti z toho poskládá Tvůj rok (k vidění od 1. prosince do 15. ledna). Ukládá se jen v tomhle telefonu, nikam se neposílá.", color = Muted, fontSize = 14.sp)
            val year = ListeningStats.recapYear
            val recap = remember(app.stats.version) { app.stats.recap(year) }
            recap?.let { Text("V roce $year: ${minuteCount(it.minutes)}, ${it.plays}× přehráno", fontWeight = FontWeight.SemiBold) }
            if (ListeningStats.recapSeason) Button({ app.sheet = null; app.recap = true }, Modifier.fillMaxWidth()) { Text("Tvůj rok $year") }
            var clearing by remember { mutableStateOf(false) }
            OutlinedButton({ clearing = true }, Modifier.fillMaxWidth(), enabled = app.stats.years.isNotEmpty()) {
                Text("Smazat statistiky", color = MaterialTheme.colorScheme.error)
            }
            if (clearing) AlertDialog({ clearing = false },
                title = { Text("Smazat všechny statistiky poslechu?") },
                text = { Text("Tvůj rok pak začne od nuly. Playlisty zůstanou.") },
                confirmButton = { TextButton({ clearing = false; app.stats.clear() }) { Text("Smazat", color = MaterialTheme.colorScheme.error) } },
                dismissButton = { TextButton({ clearing = false }) { Text("Zrušit", color = Color.White) } })
            AdminSection()
            PosterHeading("O aplikaci", Modifier.padding(top = 16.dp), 17)
            Text("Verze ${BuildConfig.VERSION_NAME}")
            if (app.updater.release != null) UpdateBanner()
            else {
                OutlinedButton({ app.updater.check() }, Modifier.fillMaxWidth(), enabled = app.updater.phase == AppUpdater.Phase.Idle) {
                    Text(if (app.updater.phase == AppUpdater.Phase.Checking) "Hledá se…" else "Zkontrolovat aktualizace", color = Color.White)
                }
                app.updater.message?.let { Text(it, fontWeight = FontWeight.SemiBold) }
            }
            Text("Hudba jde přímo z YouTube Music. Postaveno na driftu (GPL-3.0).", color = Muted, fontSize = 14.sp)
        }
    }
}
