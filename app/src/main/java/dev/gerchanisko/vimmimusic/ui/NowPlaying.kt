package dev.gerchanisko.vimmimusic.ui

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import androidx.mediarouter.app.SystemOutputSwitcherDialogController
import dev.gerchanisko.vimmimusic.*
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun NowPlaying() {
    val app = LocalApp.current
    val track = app.player.current ?: return
    val scope = rememberCoroutineScope()
    val drag = remember { Animatable(0f) }
    BackHandler { app.nowPlaying = false }

    Box(
        Modifier.fillMaxSize().offset { IntOffset(0, drag.value.roundToInt()) }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = { if (drag.value > size.height * .18f) app.nowPlaying = false else scope.launch { drag.animateTo(0f, spring(stiffness = Spring.StiffnessMediumLow)) } },
                    onDragCancel = { scope.launch { drag.animateTo(0f) } },
                ) { change, dy -> change.consume(); scope.launch { drag.snapTo((drag.value + dy).coerceAtLeast(0f)) } }
            }
            .background(Ink),
    ) {
        Backdrop(track)
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp, vertical = 10.dp)) {
            TopRow(track)
            if (LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Art(track, Modifier.weight(.8f).fillMaxHeight())
                    Spacer(Modifier.width(28.dp))
                    Column(Modifier.weight(1.2f), verticalArrangement = Arrangement.Center) { Controls(track, compact = true) }
                }
            } else {
                Art(track, Modifier.weight(1f).fillMaxWidth())
                Controls(track, compact = false)
            }
        }
    }
}

/** Rozmazaný obal: zmenšený na pár bodů a zase roztažený, funguje na každém Androidu. */
@Composable
private fun Backdrop(track: Track) {
    val cover = rememberCover(Covers.url(track.id, 1000))
    Crossfade(cover, animationSpec = tween(600), label = "pozadí") { c ->
        if (c != null) {
            val tiny = remember(c) {
                val small = android.graphics.Bitmap.createScaledBitmap(c, 64, 64, true)
                android.graphics.Bitmap.createScaledBitmap(small, 7, 7, true).asImageBitmap()
            }
            Image(tiny, null, Modifier.fillMaxSize().scale(1.25f), contentScale = ContentScale.Crop, alpha = .8f, filterQuality = FilterQuality.High)
        }
    }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Ink.copy(alpha = .35f), Ink.copy(alpha = .5f), Ink.copy(alpha = .95f)))))
}

@Composable
private fun TopRow(track: Track) {
    val app = LocalApp.current
    var menu by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        GlassButton(Icons.Rounded.KeyboardArrowDown, "Zavřít přehrávač") { app.nowPlaying = false }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("HRAJE Z", style = Label, color = Red)
            Text(app.player.source.ifEmpty { track.album ?: track.artist }, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box {
            GlassButton(Icons.Rounded.MoreVert, "Nabídka skladby") { menu = true }
            TrackMenu(track, menu, { menu = false })
        }
    }
}

@Composable
private fun Art(track: Track, modifier: Modifier) {
    val playing = LocalApp.current.player.isPlaying
    val scale by animateFloatAsState(if (playing) 1f else .86f, spring(.6f, Spring.StiffnessLow), label = "obal")
    BoxWithConstraints(modifier.padding(vertical = 18.dp), contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight) - 16.dp
        Box(Modifier.scale(scale).padding(end = 14.dp, bottom = 14.dp)) {
            Cover(Covers.url(track.id, 1000), Modifier.size(side).posterShadow(14.dp))
        }
    }
}

@Composable
private fun Controls(track: Track, compact: Boolean) {
    val app = LocalApp.current
    val p = app.player
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(track.title, style = display(24), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(track.artist, color = Color.White.copy(alpha = .75f), fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val liked = app.library.isLiked(track.id)
        GlassButton(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (liked) "Odebrat z oblíbených" else "Přidat do oblíbených",
            iconTint = if (liked) Red else Color.White) { app.attempt { app.library.toggleLike(track) } }
    }
    Spacer(Modifier.height(if (compact) 6.dp else 16.dp))
    Scrubber()
    Spacer(Modifier.height(if (compact) 4.dp else 12.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        IconButton(p::toggleShuffle, Modifier.semantics { stateDescription = if (p.shuffle) "Zapnuto" else "Vypnuto" }) {
            Icon(Icons.Rounded.Shuffle, "Míchání", tint = if (p.shuffle) Red else Color.White.copy(alpha = .75f))
        }
        GlassButton(Icons.Rounded.SkipPrevious, "Předchozí skladba", size = 60.dp, iconSize = 32.dp, onClick = p::previous)
        Box(contentAlignment = Alignment.Center) {
            GlassButton(if (p.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (p.isPlaying) "Pozastavit" else "Přehrát",
                size = 82.dp, iconSize = 46.dp, tint = Red, iconTint = if (p.isBuffering) Color.Transparent else Color.White, onClick = p::toggle)
            if (p.isBuffering) CircularProgressIndicator(Modifier.size(38.dp), color = Color.White)
        }
        GlassButton(Icons.Rounded.SkipNext, "Další skladba", size = 60.dp, iconSize = 32.dp, onClick = p::next)
        IconButton(p::cycleRepeat, Modifier.semantics {
            stateDescription = when (p.repeat) { Player.REPEAT_MODE_ONE -> "Jedna skladba"; Player.REPEAT_MODE_ALL -> "Celá fronta"; else -> "Vypnuto" }
        }) {
            Icon(if (p.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Opakování",
                tint = if (p.repeat == Player.REPEAT_MODE_OFF) Color.White.copy(alpha = .75f) else Red)
        }
    }
    Spacer(Modifier.height(if (compact) 4.dp else 14.dp))
    Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        GlassButton(Icons.Rounded.Speaker, "Kam se přehrává") {
            if (!SystemOutputSwitcherDialogController.showDialog(context)) app.show("Výstup vyber v nastavení Bluetooth")
        }
        GlassButton(Icons.AutoMirrored.Rounded.QueueMusic, "Fronta") { app.sheet = Sheet.Queue }
    }
}

/** Tlustá červená lišta, při tažení ztloustne. */
@Composable
private fun Scrubber() {
    val p = LocalApp.current.player
    var scrub by remember { mutableStateOf<Float?>(null) }
    val total = p.duration.coerceAtLeast(1)
    val shown = scrub?.let { (it * total).toLong() } ?: p.position
    val height by animateDpAsState(if (scrub != null) 12.dp else 6.dp, label = "lišta")
    Box(
        Modifier.fillMaxWidth().height(40.dp)
            .semantics {
                contentDescription = "Pozice ve skladbě"
                stateDescription = "${formatTime(shown)} z ${formatTime(p.duration)}"
                progressBarRangeInfo = ProgressBarRangeInfo(shown.toFloat().coerceIn(0f, total.toFloat()), 0f..total.toFloat())
                setProgress { p.seek(it.toLong()); true }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    fun at(x: Float) = (x / size.width).coerceIn(0f, 1f)
                    scrub = at(down.position.x)
                    val finished = horizontalDrag(down.id) { scrub = at(it.position.x); it.consume() }
                    if (finished) scrub?.let { p.seek((it * p.duration).toLong()) }
                    scrub = null
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().height(height).clip(CircleShape).background(Color.White.copy(alpha = .2f))) {
            Box(Modifier.fillMaxWidth((shown.toFloat() / total).coerceIn(0.015f, 1f)).fillMaxHeight().clip(CircleShape).background(Red))
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        val color = Color.White.copy(alpha = if (scrub != null) 1f else .7f)
        Text(formatTime(shown), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = color)
        Text("−" + formatTime((p.duration - shown).coerceAtLeast(0)), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = color)
    }
}
