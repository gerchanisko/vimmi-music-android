package dev.gerchanisko.vimmimusic.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.gerchanisko.vimmimusic.*
import java.time.LocalTime

@Composable
private fun ScreenTitle(text: String, actions: @Composable RowScope.() -> Unit = {}) =
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text.uppercase(), Modifier.weight(1f), style = display(34), maxLines = 1)
        actions()
    }

// ---------- Domů ----------

@Composable
fun HomeScreen() {
    val app = LocalApp.current
    val recent = app.history.tracks
    LaunchedEffect(recent.firstOrNull()?.id) { app.loadMix() }
    val hour = remember { LocalTime.now().hour }
    val greeting = when (hour) { in 5..11 -> "Dobré\nráno"; in 12..17 -> "Dobré\nodpoledne"; else -> "Dobrý\nvečer" }

    LazyColumn(contentPadding = LocalBottom.current, verticalArrangement = Arrangement.spacedBy(28.dp)) {
        item {
            Column(Modifier.padding(16.dp, 10.dp, 16.dp, 0.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("VIMMI", style = display(16))
                    Box(Modifier.padding(horizontal = 7.dp).size(7.dp).background(Red, CircleShape))
                    Text("MUSIC", style = Label, color = Muted)
                    Spacer(Modifier.weight(1f))
                    GlassButton(Icons.Rounded.Settings, "Nastavení") { app.sheet = Sheet.Settings }
                }
                Text(greeting.uppercase(), Modifier.padding(top = 12.dp, bottom = 16.dp), style = display(46))
                Box(Modifier.fillMaxWidth().height(3.dp).background(Color.White))
            }
        }
        if (app.updater.release != null) item { UpdateBanner(Modifier.padding(horizontal = 16.dp)) }
        if (ListeningStats.recapSeason || Admin.bannerAlways) item { RecapBanner(Modifier.padding(horizontal = 16.dp)) }
        val lists = app.library.summaries.filter { it.count > 0 || !it.isLiked }.take(8)
        if (lists.isNotEmpty()) item {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                lists.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair.forEach { s ->
                            Row(Modifier.weight(1f).height(58.dp).glass(RoundedCornerShape(10.dp)).clickable { app.open(Screen.Playlist(s.name)) },
                                verticalAlignment = Alignment.CenterVertically) {
                                PlaylistCover(s.name, s.cover, Modifier.size(58.dp))
                                Text(playlistTitle(s.name), Modifier.padding(horizontal = 10.dp), fontWeight = FontWeight.Bold, fontSize = 14.sp,
                                    lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        if (recent.isNotEmpty()) item { Carousel("Naposledy hrané", recent.take(15), "Naposledy hrané", 140) }
        if (app.mix.isNotEmpty()) item { Carousel("Namícháno pro tebe", app.mix, "Namícháno pro tebe", 170) }
        if (recent.isEmpty() && lists.isEmpty()) item {
            Notice("Pusť si něco", "Vyhledej skladbu nebo si v Knihovně naimportuj playlist.", Icons.Rounded.MusicNote)
        }
    }
}

@Composable
private fun Carousel(title: String, tracks: List<Track>, from: String, side: Int) {
    val app = LocalApp.current
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PosterHeading(title, Modifier.padding(horizontal = 16.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            itemsIndexed(tracks, key = { _, t -> t.id }) { i, t ->
                var menu by remember { mutableStateOf(false) }
                Column(Modifier.width(side.dp).combinedClickable(onLongClickLabel = "Nabídka skladby", onLongClick = { menu = true }) {
                    app.player.play(tracks, i, from = from)
                }) {
                    Box {
                        Cover(Covers.url(t.id, 400), Modifier.size(side.dp))
                        if (app.player.current?.id == t.id) Box(Modifier.align(Alignment.BottomEnd).padding(8.dp).background(Ink.copy(alpha = .85f), CircleShape).padding(8.dp)) { Bars(app.player.isPlaying) }
                        TrackMenu(t, menu, { menu = false })
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(t.title, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(t.artist, color = Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

// ---------- Knihovna ----------

@Composable
fun LibraryScreen() {
    val app = LocalApp.current
    var naming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<String?>(null) }
    val lists = app.library.summaries.let { s -> if (s.any { it.isLiked }) s else listOf(PlaylistSummary(LIKED, 0, null)) + s }
    Column {
        ScreenTitle("Knihovna") {
            var menu by remember { mutableStateOf(false) }
            Box {
                GlassButton(Icons.Rounded.Add, "Přidat") { menu = true }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Nový playlist") }, { menu = false; naming = true }, leadingIcon = { Icon(Icons.Rounded.LibraryMusic, null) })
                    DropdownMenuItem({ Text("Importovat z odkazu") }, { menu = false; app.sheet = Sheet.Import("") }, leadingIcon = { Icon(Icons.Rounded.Link, null) })
                }
            }
            GlassButton(Icons.Rounded.Settings, "Nastavení") { app.sheet = Sheet.Settings }
        }
        LazyColumn(contentPadding = LocalBottom.current) {
            items(lists, key = { it.name }) { s ->
                Row(Modifier.animateItem().fillMaxWidth().combinedClickable(
                        onLongClickLabel = "Smazat playlist", onLongClick = { if (!s.isLiked) deleting = s.name }) { app.open(Screen.Playlist(s.name)) }
                    .padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    PlaylistCover(s.name, s.cover, Modifier.size(64.dp))
                    Column(Modifier.padding(start = 14.dp)) {
                        Text(playlistTitle(s.name), style = display(17), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(4.dp))
                        Text("PLAYLIST · ${songCount(s.count).uppercase()}", style = Label, color = Muted)
                    }
                }
            }
        }
    }
    if (naming) NameDialog("Nový playlist", "", "Vytvořit", { naming = false }) {
        if (app.attempt("Vytvořeno: ${it.trim()}") { app.library.create(it) }) naming = false
    }
    deleting?.let { name -> DeleteDialog(name, { deleting = null }) { app.attempt { app.library.delete(name) } } }
}

@Composable
private fun DeleteDialog(name: String, dismiss: () -> Unit, delete: () -> Unit) = AlertDialog(dismiss,
    title = { Text("Smazat „$name“?") },
    text = { Text("Playlist zmizí z telefonu. Vrátit to nejde.") },
    confirmButton = { TextButton({ dismiss(); delete() }) { Text("Smazat playlist", color = MaterialTheme.colorScheme.error) } },
    dismissButton = { TextButton(dismiss) { Text("Zrušit", color = Color.White) } })

// ---------- hlavičky alb, playlistů a interpretů ----------

@Composable
private fun TopBar(actions: @Composable RowScope.() -> Unit = {}) {
    val app = LocalApp.current
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        GlassButton(Icons.AutoMirrored.Rounded.ArrowBack, "Zpět") { app.back() }
        Spacer(Modifier.weight(1f))
        actions()
    }
}

@Composable
private fun Header(title: String, subtitle: String, round: Boolean = false, cover: @Composable (Modifier) -> Unit, actions: @Composable RowScope.() -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        Box(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 30.dp, end = 12.dp), contentAlignment = Alignment.Center) {
            cover(Modifier.size(230.dp).posterShadow(12.dp, round))
        }
        Text(title, style = display(30), maxLines = 3, overflow = TextOverflow.Ellipsis)
        if (subtitle.isNotEmpty()) Text(subtitle.uppercase(), Modifier.padding(top = 10.dp), style = Label, color = Muted, maxLines = 2)
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp), content = actions)
    }
}

@Composable
fun PlaylistScreen(s: Screen.Playlist) {
    val app = LocalApp.current
    val lib = app.library
    val stored = lib.playlists[s.name].orEmpty()
    var order by remember(stored) { mutableStateOf(stored) }
    var editing by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val title = playlistTitle(s.name)

    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val drag = remember { ReorderState(list, scope) }
    drag.keys = order.map { it.id }
    drag.move = { from, to -> order = order.toMutableList().apply { add(to, removeAt(from)) } }
    drag.drop = { if (order != stored) app.attempt { lib.setTracks(s.name, order) } }

    Column {
        TopBar {
            if (order.size > 1) TextButton({ editing = !editing }) { Text(if (editing) "Hotovo" else "Seřadit", color = Color.White, fontWeight = FontWeight.Bold) }
            if (s.name != LIKED) {
                var menu by remember { mutableStateOf(false) }
                Box {
                    GlassButton(Icons.Rounded.MoreVert, "Nabídka playlistu") { menu = true }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text("Přejmenovat") }, { menu = false; renaming = true }, leadingIcon = { Icon(Icons.Rounded.Edit, null) })
                        DropdownMenuItem({ Text("Smazat playlist", color = MaterialTheme.colorScheme.error) }, { menu = false; deleting = true },
                            leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error) })
                    }
                }
            }
        }
        LazyColumn(state = list, contentPadding = LocalBottom.current) {
            item {
                Header(title, songCount(order.size), cover = { PlaylistCover(s.name, order.firstOrNull()?.id, it, 600) }) {
                    Spacer(Modifier.weight(1f))
                    PlayShuffle(order.isNotEmpty(), { app.player.play(order, shuffled = true, from = title) }, { app.player.play(order, from = title) })
                }
            }
            if (order.isEmpty()) item {
                Text(if (s.name == LIKED) "Tady se objeví skladby, které si dáš do oblíbených." else "Skladby přidáš přes nabídku se třemi tečkami u kterékoli skladby.",
                    Modifier.padding(16.dp), color = Muted)
            }
            itemsIndexed(order, key = { _, t -> t.id }) { i, t ->
                TrackRow(t, Modifier.dragged(drag, t.id).then(if (drag.dragged == t.id) Modifier.background(Surface) else Modifier.animateItem()),
                    onRemove = { app.attempt { lib.remove(t.id, s.name) } },
                    trailing = { if (editing) DragHandle(drag, t.id) }) { app.player.play(order, i, from = title) }
            }
        }
    }
    if (renaming) NameDialog("Přejmenovat playlist", s.name, "Uložit", { renaming = false }) {
        if (app.attempt { s.name = lib.rename(s.name, it) }) renaming = false
    }
    if (deleting) DeleteDialog(s.name, { deleting = false }) { app.attempt { lib.delete(s.name); app.back() } }
}

@Composable
fun CollectionScreen(s: Screen.Collection) {
    val app = LocalApp.current
    val subtitle = listOfNotNull(s.item.kindLabel, s.item.subtitle.ifEmpty { null }, s.tracks.size.takeIf { it > 0 }?.let(::songCount)).joinToString(" · ")
    Column {
        TopBar()
        LazyColumn(contentPadding = LocalBottom.current) {
            item {
                Header(s.item.title, subtitle, cover = { Cover(s.item.largeThumbnail, it) }) {
                    GlassButton(Icons.Rounded.Add, "Uložit do knihovny", enabled = s.tracks.isNotEmpty()) {
                        app.attempt("Uloženo do knihovny") { app.library.create(s.item.title.take(100), s.tracks) }
                    }
                    Spacer(Modifier.weight(1f))
                    PlayShuffle(s.tracks.isNotEmpty(), { app.player.play(s.tracks, shuffled = true, from = s.item.title) }, { app.player.play(s.tracks, from = s.item.title) })
                }
            }
            if (s.loading) item { Loading() }
            s.error?.let { item { ErrorNotice(it) { app.load(s) } } }
            itemsIndexed(s.tracks, key = { _, t -> t.id }) { i, t ->
                TrackRow(t, number = i + 1, showCover = !s.item.isAlbum) { app.player.play(s.tracks, i, from = s.item.title) }
            }
        }
    }
}

@Composable
fun ArtistScreen(s: Screen.Artist) {
    val app = LocalApp.current
    Column {
        TopBar()
        LazyColumn(contentPadding = LocalBottom.current) {
            item {
                Header(s.item.title, s.item.subtitle, round = true, cover = { Cover(s.item.largeThumbnail, it, CircleShape, Icons.Rounded.Person) }) {
                    GlassButton(Icons.Rounded.Radio, "Spustit rádio", enabled = s.top.isNotEmpty()) { app.player.startRadio(s.top.first()) }
                    Spacer(Modifier.weight(1f))
                    PlayShuffle(s.top.isNotEmpty(), { app.player.play(s.top, shuffled = true, from = s.item.title) }, { app.player.play(s.top, from = s.item.title) })
                }
            }
            if (s.loading && s.top.isEmpty()) item { Loading() }
            s.error?.let { item { ErrorNotice(it) { app.load(s) } } }
            if (s.top.isNotEmpty()) {
                item { PosterHeading("Populární", Modifier.padding(16.dp, 8.dp)) }
                itemsIndexed(s.top, key = { _, t -> t.id }) { i, t -> TrackRow(t) { app.player.play(s.top, i, from = s.item.title) } }
            }
            if (s.albums.isNotEmpty()) {
                item { PosterHeading("Alba", Modifier.padding(16.dp, 22.dp, 16.dp, 12.dp)) }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(s.albums, key = { it.browseId }) { a ->
                            Column(Modifier.width(150.dp).clickable { app.open(a) }) {
                                Cover(a.largeThumbnail, Modifier.size(150.dp))
                                Text(a.title, Modifier.padding(top = 8.dp), fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(a.subtitle, color = Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------- Hledat ----------

@Composable
fun SearchScreen() {
    val app = LocalApp.current
    val s = app.search
    val keyboard = LocalSoftwareKeyboardController.current
    Column {
        ScreenTitle("Hledat")
        OutlinedTextField(s.query, s::type, Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            placeholder = { Text("Skladby, alba, interpreti") }, singleLine = true, shape = RoundedCornerShape(14.dp),
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = { if (s.query.isNotEmpty()) IconButton({ s.type("") }) { Icon(Icons.Rounded.Close, "Vymazat hledání") } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, autoCorrectEnabled = false),
            keyboardActions = KeyboardActions(onSearch = { app.history.searched(s.term); keyboard?.hide() }),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Color.White, unfocusedBorderColor = Color.White.copy(alpha = .25f),
                focusedContainerColor = Surface, unfocusedContainerColor = Surface))
        if (s.term.isEmpty()) return@Column RecentSearches()

        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SearchKind.entries.forEach { k ->
                Box(Modifier.heightIn(min = 48.dp).clickable { s.pick(k) }, contentAlignment = Alignment.Center) {
                    Text(k.title.uppercase(), Modifier.glass(CircleShape, if (s.kind == k) Red else Color.White.copy(alpha = .11f)).padding(horizontal = 16.dp, vertical = 10.dp), style = Label, color = if (s.kind == k) OnRed else Color.White)
                }
            }
        }
        val error = s.error
        when {
            error != null -> ErrorNotice(error, s::retry)
            s.tracks.isEmpty() && s.items.isEmpty() ->
                if (s.loading) Loading() else Notice("Nic se nenašlo", "Pro „${s.term}“ tu nic není. Zkus jiný výraz.", Icons.Rounded.SearchOff)
            s.kind == SearchKind.Songs -> LazyColumn(contentPadding = LocalBottom.current) {
                itemsIndexed(s.tracks, key = { _, t -> t.id }) { i, t ->
                    if (i >= s.tracks.size - 5) LaunchedEffect(s.tracks.size) { s.more() }
                    TrackRow(t) { keyboard?.hide(); app.history.searched(s.term); app.player.play(s.tracks, i, from = "Hledání · ${s.term}") }
                }
                if (s.loadingMore) item { Loading() }
            }
            else -> LazyColumn(contentPadding = LocalBottom.current) {
                items(s.items, key = { it.browseId }) { item ->
                    Row(Modifier.fillMaxWidth().clickable { keyboard?.hide(); app.history.searched(s.term); app.open(item) }.padding(horizontal = 16.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Cover(item.thumbnail, Modifier.size(56.dp), if (item.isArtist) CircleShape else RoundedCornerShape(3.dp),
                            if (item.isArtist) Icons.Rounded.Person else Icons.Rounded.Album)
                        Column(Modifier.padding(start = 12.dp)) {
                            Text(item.title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(listOf(item.kindLabel, item.subtitle).filter { it.isNotEmpty() }.joinToString(" · "), color = Muted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentSearches() {
    val app = LocalApp.current
    val terms = app.history.searches
    if (terms.isEmpty()) return Notice("Najdi svou hudbu", "Skladby, alba, interpreti a playlisty z YouTube Music.", Icons.Rounded.Search)
    LazyColumn(contentPadding = LocalBottom.current) {
        item { PosterHeading("Naposledy hledané", Modifier.padding(16.dp, 22.dp, 16.dp, 8.dp), 18) }
        items(terms, key = { it }) { term ->
            Row(Modifier.animateItem().fillMaxWidth().clickable { app.search.type(term) }.padding(16.dp, 13.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.History, null, tint = Red)
                Text(term, Modifier.padding(start = 14.dp))
            }
        }
        item { TextButton(app.history::clearSearches, Modifier.padding(start = 4.dp)) { Text("Vymazat historii hledání", color = Muted) } }
    }
}
