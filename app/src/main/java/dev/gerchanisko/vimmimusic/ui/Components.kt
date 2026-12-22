package dev.gerchanisko.vimmimusic.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.gerchanisko.vimmimusic.*
import dev.gerchanisko.vimmimusic.R

// Vzhled „Plakát“ z webu Vimmi: černá, bílá, signální barva, Archivo Black, tvrdé posunuté stíny.
// Signální barvu a tmavé pozadí bere z motivu vybraného v Nastavení ([Themes]).
val Red: Color get() = Themes.current.accent
val RedDeep: Color get() = Themes.current.deep
val RedDark: Color get() = Themes.current.dark
/** Text a ikony na signální barvě. */
val OnRed: Color get() = Themes.current.onAccent
val Ink: Color get() = Themes.current.background
val Surface: Color get() = Themes.current.surface
val Muted = Color(0xFFA8A8A8)
val Archivo = FontFamily(Font(R.font.archivo_black))

val LocalApp = staticCompositionLocalOf<AppState> { error("bez stavu") }

@Composable
fun VimmiTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Red, onPrimary = OnRed, background = Ink, onBackground = Color.White,
            surface = Ink, onSurface = Color.White, onSurfaceVariant = Muted,
            surfaceContainerLow = Surface, surfaceContainer = Surface, surfaceContainerHigh = Themes.current.elevated,
            surfaceContainerHighest = Themes.current.elevated, outline = Color(0xFF4A4A4A), error = Color(0xFFFF8A7E),
        ),
        content = { CompositionLocalProvider(LocalContentColor provides Color.White, content = content) },
    )
}

fun display(size: Int) = TextStyle(fontFamily = Archivo, fontSize = size.sp, lineHeight = (size * 1.04f).sp, letterSpacing = (-0.02f).em)
val Label = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.06.em)

/** Jemné červené světlo shora. */
fun Modifier.ambient() = background(Ink).drawBehind {
    drawRect(Brush.radialGradient(listOf(Red.copy(alpha = .30f), Red.copy(alpha = .07f), Color.Transparent),
        center = Offset.Zero, radius = size.width * 1.4f))
}

/** Tvrdý červený stín. */
fun Modifier.posterShadow(offset: Dp, round: Boolean = false) = drawBehind {
    val d = Offset(offset.toPx(), offset.toPx())
    if (round) drawCircle(Red, center = center + d) else drawRect(Red, topLeft = d, size = size)
}

/** Průsvitné „sklo“ s tenkou hranou. */
fun Modifier.glass(shape: Shape, tint: Color = Color.White.copy(alpha = .11f)) =
    clip(shape).background(tint).border(1.dp, Color.White.copy(alpha = .16f), shape)

@Composable
fun PosterHeading(text: String, modifier: Modifier = Modifier, size: Int = 22) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size((size * .42f).dp).background(Red))
        Spacer(Modifier.width(10.dp))
        Text(text.uppercase(), style = display(size), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Pruh s novou verzí; bez ní nic. */
@Composable
fun UpdateBanner(modifier: Modifier = Modifier) {
    val updater = LocalApp.current.updater
    val release = updater.release ?: return
    val busy = updater.phase != AppUpdater.Phase.Ready
    Column(modifier.fillMaxWidth().background(Red).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("NOVÁ VERZE ${release.name}", style = display(18), color = Ink)
        if (release.notes.isNotEmpty()) Text(release.notes, color = Ink, fontSize = 14.sp)
        Text("Appka se při instalaci zavře, playlisty zůstanou.", color = Ink, fontSize = 14.sp)
        updater.message?.let { Text(it, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
        Button({ updater.install() }, Modifier.padding(top = 4.dp), enabled = !busy,
            colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Color.White, disabledContainerColor = Ink, disabledContentColor = Color.White)) {
            Text(when (updater.phase) {
                AppUpdater.Phase.Ready -> "Aktualizovat"
                AppUpdater.Phase.Installing -> "Instaluje se…"
                else -> "Stahuje se…"
            })
        }
    }
}

@Composable
fun GlassButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, size: Dp = 48.dp, iconSize: Dp = 24.dp,
                tint: Color = Color.White.copy(alpha = .11f), iconTint: Color = Color.White, enabled: Boolean = true, onClick: () -> Unit) {
    Box(modifier.size(size).glass(CircleShape, tint).clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center) {
        Icon(icon, label, Modifier.size(iconSize), tint = if (enabled) iconTint else iconTint.copy(alpha = .4f))
    }
}

@Composable
fun PlayShuffle(enabled: Boolean, onShuffle: () -> Unit, onPlay: () -> Unit) {
    GlassButton(Icons.Rounded.Shuffle, "Zamíchat a přehrát", enabled = enabled, onClick = onShuffle)
    GlassButton(Icons.Rounded.PlayArrow, "Přehrát", size = 60.dp, iconSize = 34.dp, tint = Red, iconTint = OnRed, enabled = enabled, onClick = onPlay)
}

// ---------- obrázky ----------

@Composable
fun rememberCover(url: String?): Bitmap? {
    var image by remember(url) { mutableStateOf(url?.let(Covers::cached)) }
    LaunchedEffect(url) { if (image == null && url != null) image = Covers.load(url) }
    return image
}

@Composable
fun Cover(url: String?, modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(3.dp), placeholder: ImageVector = Icons.Rounded.MusicNote) {
    val image = rememberCover(url)
    Box(modifier.clip(shape).background(Color(0xFF1C1C1C)), contentAlignment = Alignment.Center) {
        if (image != null) Image(remember(image) { image.asImageBitmap() }, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        else Icon(placeholder, null, tint = Muted)
    }
}

@Composable
fun PlaylistCover(name: String, cover: String?, modifier: Modifier = Modifier, px: Int = 300) {
    if (name == LIKED) {
        Box(modifier.clip(RoundedCornerShape(3.dp)).background(Brush.linearGradient(listOf(Red, RedDeep, RedDark))),
            contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Favorite, null, Modifier.fillMaxSize(.42f), tint = OnRed) }
    } else Cover(cover?.let { Covers.url(it, px) }, modifier, placeholder = Icons.AutoMirrored.Rounded.QueueMusic)
}

/** Červené sloupečky, které se při hraní hýbou. */
@Composable
fun Bars(playing: Boolean, modifier: Modifier = Modifier) {
    val heights = if (playing) {
        val t = rememberInfiniteTransition(label = "bars")
        listOf(420, 560, 360, 480).map { t.animateFloat(.25f, 1f, infiniteRepeatable(tween(it), RepeatMode.Reverse), label = "bar") }
    } else null
    Box(modifier.size(18.dp).drawBehind {
        val w = size.width / 4
        for (i in 0..3) {
            val h = size.height * (heights?.get(i)?.value ?: .3f)
            drawRect(Red, Offset(i * w, size.height - h), Size(w * .62f, h))
        }
    })
}

// ---------- skladby ----------

@Composable
fun TrackRow(track: Track, modifier: Modifier = Modifier, number: Int? = null, showCover: Boolean = true,
             onRemove: (() -> Unit)? = null, removeLabel: String = "Odebrat z playlistu",
             trailing: @Composable () -> Unit = {}, onClick: () -> Unit) {
    val app = LocalApp.current
    val haptic = LocalHapticFeedback.current
    var menu by remember { mutableStateOf(false) }
    val isCurrent = app.player.current?.id == track.id
    Row(
        modifier.fillMaxWidth()
            .combinedClickable(onLongClickLabel = "Nabídka skladby",
                onLongClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); menu = true }, onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showCover) {
            Box(Modifier.size(50.dp), contentAlignment = Alignment.Center) {
                Cover(Covers.url(track.id, 150), Modifier.matchParentSize())
                if (isCurrent) Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = .6f)), contentAlignment = Alignment.Center) { Bars(app.player.isPlaying) }
            }
        } else Box(Modifier.width(28.dp), contentAlignment = Alignment.Center) {
            if (isCurrent) Bars(app.player.isPlaying) else Text("${number ?: ""}", style = display(15), color = Muted)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(track.title, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (isCurrent) Red else Color.White)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (app.library.isLiked(track.id)) Icon(Icons.Rounded.Favorite, "V oblíbených", Modifier.padding(end = 4.dp).size(12.dp), tint = Red)
                Text(if (showCover) track.subtitle else track.artist, fontSize = 14.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        trailing()
        Box {
            IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "Nabídka skladby", tint = Muted) }
            TrackMenu(track, menu, { menu = false }, onRemove, removeLabel)
        }
    }
}

@Composable
fun TrackMenu(track: Track, open: Boolean, close: () -> Unit, onRemove: (() -> Unit)? = null, removeLabel: String = "") {
    val app = LocalApp.current
    DropdownMenu(open, close) {
        @Composable
        fun Item(text: String, icon: ImageVector, color: Color = Color.White, action: () -> Unit) =
            DropdownMenuItem({ Text(text, color = color) }, { close(); action() }, leadingIcon = { Icon(icon, null, tint = color) })
        Item("Přehrát jako další", Icons.AutoMirrored.Rounded.PlaylistPlay) { app.player.playNext(track); app.show("Hraje jako další") }
        Item("Přidat do fronty", Icons.AutoMirrored.Rounded.QueueMusic) { app.player.addToQueue(track); app.show("Přidáno do fronty") }
        Item("Spustit rádio", Icons.Rounded.Radio) { app.player.startRadio(track) }
        HorizontalDivider(color = Color.White.copy(alpha = .12f))
        val liked = app.library.isLiked(track.id)
        Item(if (liked) "Odebrat z oblíbených" else "Přidat do oblíbených", if (liked) Icons.Rounded.HeartBroken else Icons.Rounded.FavoriteBorder) {
            app.attempt { app.library.toggleLike(track) }
        }
        Item("Přidat do playlistu…", Icons.AutoMirrored.Rounded.PlaylistAdd) { app.sheet = Sheet.AddTo(listOf(track)) }
        if (onRemove != null) Item(removeLabel, Icons.Rounded.Delete, Color(0xFFFF8A7E), onRemove)
    }
}

// ---------- různé ----------

@Composable
fun Notice(title: String, text: String, icon: ImageVector, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, Modifier.size(44.dp), tint = Red)
        Spacer(Modifier.height(14.dp))
        Text(title.uppercase(), style = display(20).copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center))
        Spacer(Modifier.height(6.dp))
        Text(text, color = Muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

@Composable
fun Loading(modifier: Modifier = Modifier) = Box(modifier.fillMaxWidth().padding(28.dp), contentAlignment = Alignment.Center) {
    CircularProgressIndicator(color = Red)
}

@Composable
fun ErrorNotice(message: String, retry: () -> Unit) = Column(Modifier.padding(16.dp)) {
    Text(message, color = Muted)
    TextButton(retry, contentPadding = PaddingValues(0.dp)) { Text("Zkusit znovu") }
}

@Composable
fun NameDialog(title: String, initial: String, confirm: String, dismiss: () -> Unit, done: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(dismiss,
        title = { Text(title) },
        text = { OutlinedTextField(text, { text = it }, label = { Text("Název") }, singleLine = true) },
        confirmButton = { TextButton({ done(text) }, enabled = text.isNotBlank()) { Text(confirm) } },
        dismissButton = { TextButton(dismiss) { Text("Zrušit", color = Color.White) } })
}
