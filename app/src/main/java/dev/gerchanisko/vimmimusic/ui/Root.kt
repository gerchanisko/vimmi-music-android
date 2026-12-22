package dev.gerchanisko.vimmimusic.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.gerchanisko.vimmimusic.*

/** Místo, které dole zabírá lišta a přehrávač. */
val LocalBottom = compositionLocalOf { PaddingValues() }

@Composable
fun Root(app: AppState) = CompositionLocalProvider(LocalApp provides app) {
    val holder = rememberSaveableStateHolder()
    BackHandler(app.stack.isNotEmpty() || app.tab != TabId.Home) { app.back() }

    Box(Modifier.fillMaxSize().ambient()) {
        val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val bottom = nav + 64.dp + if (app.player.current != null) 72.dp else 0.dp
        CompositionLocalProvider(LocalBottom provides PaddingValues(bottom = bottom + 12.dp)) {
            AnimatedContent(app.tab to app.stack.lastOrNull(), transitionSpec = {
                (fadeIn(tween(200)) + slideInVertically(tween(240)) { it / 30 }) togetherWith fadeOut(tween(120))
            }, label = "obrazovka") { (tab, screen) ->
                holder.SaveableStateProvider("$tab-${screen?.key}") {
                    Box(Modifier.fillMaxSize().statusBarsPadding()) {
                        when (screen) {
                            is Screen.Playlist -> PlaylistScreen(screen)
                            is Screen.Collection -> CollectionScreen(screen)
                            is Screen.Artist -> ArtistScreen(screen)
                            null -> when (tab) {
                                TabId.Home -> HomeScreen()
                                TabId.Library -> LibraryScreen()
                                TabId.Search -> SearchScreen()
                            }
                        }
                    }
                }
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Ink.copy(alpha = .6f))))
) {
            app.player.current?.let { MiniPlayer(it); Spacer(Modifier.height(8.dp)) }
            TabBar()
        }
        AnimatedVisibility(app.nowPlaying && app.player.current != null,
            enter = slideInVertically(tween(320)) { it }, exit = slideOutVertically(tween(260)) { it }) { NowPlaying() }
        Sheets()
        AnimatedVisibility(app.recap, enter = fadeIn(tween(300)) + scaleIn(tween(300), .96f), exit = fadeOut(tween(220))) { RecapScreen() }
        AnimatedVisibility(app.toast != null, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(12.dp),
            enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
            // při mizení držet poslední text
            var text by remember { mutableStateOf("") }
            app.toast?.let { text = it }
            Row(Modifier.glass(CircleShape, Color(0xF2262626)).padding(horizontal = 18.dp, vertical = 12.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(Red, CircleShape))
                Spacer(Modifier.width(10.dp))
                Text(text, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            }
        }
    }
}

@Composable
private fun TabBar() {
    val app = LocalApp.current
    Row(Modifier.fillMaxWidth().background(Ink.copy(alpha = .96f)).height(64.dp)) {
        val icons = mapOf(TabId.Home to Icons.Rounded.Home, TabId.Library to Icons.Rounded.LibraryMusic, TabId.Search to Icons.Rounded.Search)
        TabId.entries.forEach { tab ->
            val on = app.tab == tab
            Column(Modifier.weight(1f).fillMaxHeight().clickable(role = Role.Tab) { app.select(tab) }.semantics { selected = on },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(icons.getValue(tab), null, Modifier.size(26.dp), tint = if (on) Red else Color.White)
                Text(tab.title, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = if (on) Red else Color.White)
            }
        }
    }
    Spacer(Modifier.fillMaxWidth().background(Ink.copy(alpha = .96f)).windowInsetsBottomHeight(WindowInsets.navigationBars))
}

@Composable
private fun MiniPlayer(track: Track) {
    val app = LocalApp.current
    val p = app.player
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.padding(horizontal = 10.dp).fillMaxWidth().height(64.dp)
            .glass(shape, Color(0xF0232323))
            .clickable(onClickLabel = "Otevřít přehrávač") { app.nowPlaying = true }
            .drawWithContent {
                drawContent()
                val done = if (p.duration > 0) (p.position.toFloat() / p.duration).coerceIn(0f, 1f) else 0f
                drawRect(Red, Offset(0f, size.height - 3.dp.toPx()), Size(size.width * done, 3.dp.toPx()))
            }
            .padding(start = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(Covers.url(track.id, 150), Modifier.size(46.dp), RoundedCornerShape(9.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(track.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, color = Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton({ p.toggle() }) {
            if (p.isBuffering) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.5.dp)
            else Icon(if (p.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (p.isPlaying) "Pozastavit" else "Přehrát", Modifier.size(30.dp))
        }
        IconButton({ p.next() }) { Icon(Icons.Rounded.SkipNext, "Další skladba", Modifier.size(28.dp)) }
    }
}
