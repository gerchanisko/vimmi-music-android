package dev.gerchanisko.vimmimusic.ui

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import dev.gerchanisko.vimmimusic.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.cos
import kotlin.math.sin

private const val PAGES = 7
private const val PAGE_MS = 7000L

/** „Tvůj rok ve Vimmi“ přes celou obrazovku: klepnutí vpravo dál, vlevo zpět, podržení zastaví. */
@Composable
fun RecapScreen(year: Int = ListeningStats.recapYear) {
    val app = LocalApp.current
    BackHandler { app.closeRecap() }
    val recap = remember(year) { app.recapDemo ?: app.stats.recap(year) }
    Box(Modifier.fillMaxSize().background(Ink)) {
        var page by remember { mutableIntStateOf(0) }
        RecapBackdrop(page)
        if (recap == null) EmptyRecap(year)
        else {
            var progress by remember { mutableFloatStateOf(0f) }
            var held by remember { mutableStateOf(false) }
            val haptic = LocalHapticFeedback.current
            fun go(step: Int) {
                val next = (page + step).coerceIn(0, PAGES - 1)
                progress = 0f
                if (next != page) { page = next; haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
            }
            LaunchedEffect(page) {
                progress = 0f
                if (page == PAGES - 1) return@LaunchedEffect
                while (progress < 1f) {
                    delay(50)
                    if (!held) progress = (progress + 50f / PAGE_MS).coerceAtMost(1f)
                }
                go(1)
            }
            val tapZones = Modifier.pointerInput(Unit) {
                detectTapGestures(
                    onPress = { held = true; tryAwaitRelease(); held = false },
                    onTap = { if (it.x < size.width * .3f) go(-1) else go(1) },
                )
            }
            AnimatedContent(page, Modifier.fillMaxSize().then(if (page < PAGES - 1) tapZones else Modifier),
                transitionSpec = { (fadeIn(tween(450)) + scaleIn(tween(450), 1.06f)) togetherWith (fadeOut(tween(250)) + scaleOut(tween(250), .96f)) },
                label = "stránka") { p ->
                Box(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(top = 70.dp, start = 24.dp, end = 24.dp, bottom = 24.dp)) {
                    when (p) {
                        0 -> IntroPage(recap)
                        1 -> MinutesPage(recap)
                        2 -> TopArtistPage(recap)
                        3 -> SongsPage(recap)
                        4 -> ArtistsPage(recap)
                        5 -> ClockPage(recap)
                        else -> SummaryPage(recap) { page = 0 }
                    }
                }
            }
            Row(Modifier.statusBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp).fillMaxWidth().height(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(PAGES) { i ->
                    val f = when { i < page -> 1f; i > page -> 0f; page == PAGES - 1 -> 1f; else -> progress }
                    Box(Modifier.weight(1f).fillMaxHeight().clip(CircleShape).background(Color.White.copy(alpha = .25f))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(f).background(Color.White))
                    }
                }
            }
        }
        GlassButton(Icons.Rounded.Close, "Zavřít", Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 22.dp, end = 12.dp), size = 44.dp) {
            app.closeRecap()
        }
    }
}

// ---------- stránky ----------

@Composable
private fun IntroPage(r: Recap) = Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
    val spin by rememberInfiniteTransition(label = "deska").animateFloat(0f, 360f, infiniteRepeatable(tween(6000, easing = LinearEasing)), label = "otáčení")
    Vinyl(200.dp, Modifier.align(Alignment.CenterHorizontally).rotate(spin).appear(0, Edge.Scale))
    Spacer(Modifier.height(36.dp))
    Text("TVŮJ ROK", style = display(54), modifier = Modifier.appear(100, Edge.Start))
    Text("${r.year}", style = display(104), color = Red, maxLines = 1, modifier = Modifier.appear(250, Edge.End))
    Box(Modifier.padding(vertical = 16.dp).fillMaxWidth().height(3.dp).background(Color.White).appear(450, Edge.Start))
    if (r.demo) DemoBadge(Modifier.padding(bottom = 12.dp).appear(650))
    Text(if (r.demo) "Vymyšlená čísla na tvých skladbách, jen na vyzkoušení. Skutečné statistiky se nemění."
        else "Co ti letos hrálo, kdy a kolik. Všechno spočítané jen u tebe v telefonu.", fontSize = 19.sp,
        fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = .8f), modifier = Modifier.appear(600))
}

@Composable
private fun MinutesPage(r: Recap) = Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
    Kicker("Letos ti hrálo", Modifier.appear(100))
    CountUp(r.minutes, 300, display(92), Red)
    Text("${plural(r.minutes, "MINUTA", "MINUTY", "MINUT")} HUDBY", style = display(32), modifier = Modifier.appear(500, Edge.Start))
    val hours = r.minutes / 60.0
    Text(when {
        hours < 1 -> "To je začátek. Do konce roku se to ještě nasčítá."
        hours < 48 -> "To je ${"%.1f".format(Locale.forLanguageTag("cs"), hours)} hodin hudby v kuse."
        else -> "To je ${(hours / 24).toInt()} celých dní nonstop hudby."
    }, Modifier.padding(top = 14.dp).appear(900), fontSize = 19.sp, fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = .8f))
    Row(Modifier.padding(top = 22.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatChip(r.plays, "přehrání", Modifier.weight(1f).appear(1100, Edge.Bottom))
        StatChip(r.songs, plural(r.songs, "skladba", "skladby", "skladeb"), Modifier.weight(1f).appear(1200, Edge.Bottom))
        StatChip(r.days, plural(r.days, "den", "dny", "dní"), Modifier.weight(1f).appear(1300, Edge.Bottom))
    }
}

@Composable
private fun TopArtistPage(r: Recap) = Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
    val top = r.artistsTop.firstOrNull()
    Kicker("Tvůj interpret roku", Modifier.appear(100))
    Spacer(Modifier.height(28.dp))
    val t = rememberInfiniteTransition(label = "vlny")
    val wave by t.animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "vlna")
    val spin by t.animateFloat(0f, 360f, infiniteRepeatable(tween(30000, easing = LinearEasing)), label = "otáčení")
    Box(Modifier.size(290.dp).appear(250, Edge.Scale), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            for (i in 0..2) {
                val k = (wave + i / 3f) % 1f
                drawCircle(Red.copy(alpha = (1 - k) * .5f), radius = size.minDimension / 2 * (.78f + .35f * k), style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
            }
        }
        Box(Modifier.size(224.dp).drawBehind { drawCircle(Red, center = center + Offset(12.dp.toPx(), 12.dp.toPx())) }) {
            Cover(top?.cover?.let { Covers.url(it, 544) }, Modifier.matchParentSize().rotate(spin).border(3.dp, Color.White, CircleShape), CircleShape, Icons.Rounded.Mic)
        }
    }
    Spacer(Modifier.height(24.dp))
    if (top != null) {
        Text(top.name.uppercase(), style = display(38).copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center), maxLines = 2,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.appear(550, Edge.Bottom))
        Text("${minuteCount(top.minutes)} · ${top.plays}× přehráno", Modifier.padding(top = 8.dp).appear(750),
            color = Red, fontWeight = FontWeight.Bold, fontSize = 17.sp)
    }
}

@Composable
private fun SongsPage(r: Recap) = Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
    Text("TOP SKLADBY", style = display(42), modifier = Modifier.appear(100, Edge.Start))
    r.songsTop.forEachIndexed { i, s ->
        RankRow(i + 1, s.track.title, "${s.track.artist} · ${s.plays}× přehráno", Covers.url(s.track.id, 240), false,
            Modifier.appear(300 + i * 140, Edge.End))
    }
}

@Composable
private fun ArtistsPage(r: Recap) = Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
    Text("TOP INTERPRETI", style = display(42), maxLines = 1, modifier = Modifier.appear(100, Edge.Start))
    r.artistsTop.forEachIndexed { i, a ->
        RankRow(i + 1, a.name, minuteCount(a.minutes), a.cover?.let { Covers.url(it, 240) }, true, Modifier.appear(300 + i * 140, Edge.End))
    }
    Text("Celkem ${r.artistCount} ${plural(r.artistCount, "interpret", "různí interpreti", "různých interpretů")}.",
        Modifier.padding(top = 4.dp).appear(1100), color = Color.White.copy(alpha = .75f), fontWeight = FontWeight.Medium)
}

@Composable
private fun ClockPage(r: Recap) = Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
    val (title, line) = r.persona
    Kicker("Jsi typ", Modifier.appear(100))
    Text(title.uppercase(), style = display(46), color = Red, maxLines = 2, modifier = Modifier.padding(vertical = 10.dp).appear(250, Edge.Start))
    Text(line, fontSize = 19.sp, fontWeight = FontWeight.Medium, color = Color.White.copy(alpha = .85f), modifier = Modifier.appear(450))
    val top = (r.hours.maxOrNull() ?: 1.0).coerceAtLeast(1.0)
    Row(Modifier.padding(top = 24.dp).fillMaxWidth().height(150.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
        r.hours.forEachIndexed { h, secs ->
            var grown by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { delay(600L + h * 30L); grown = true }
            val height by animateDpAsState(if (grown) (150 * secs / top).toFloat().coerceAtLeast(4f).dp else 4.dp, spring(dampingRatio = .55f), label = "sloupec")
            Box(Modifier.weight(1f).height(height).background(if (h == r.peakHour) Red else Color.White.copy(alpha = .5f)))
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        listOf("0:00", "12:00", "23:00").forEachIndexed { i, t ->
            if (i > 0) Spacer(Modifier.weight(1f))
            Text(t, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = .6f))
        }
    }
    r.topDay?.let { day ->
        val date = day.format(DateTimeFormatter.ofPattern("d. MMMM", Locale.forLanguageTag("cs")))
        Text("Nejvíc hudby ti hrálo $date: ${minuteCount(r.topDayMinutes)}.", Modifier.padding(top = 18.dp).appear(1400),
            fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun SummaryPage(r: Recap, restart: () -> Unit) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val layer = rememberGraphicsLayer()
    val name = "Moje top ${r.year}"
    var saved by remember { mutableStateOf(app.library.summaries.any { it.name == name }) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.padding(end = 10.dp, bottom = 10.dp).appear(50, Edge.Scale)
            .drawWithContent { layer.record { this@drawWithContent.drawContent() }; drawLayer(layer) }) {
            RecapCard(r)
        }
        Spacer(Modifier.height(8.dp))
        Action("Sdílet obrázek", Icons.Rounded.Share, filled = true, modifier = Modifier.appear(350)) {
            scope.launch {
                val bitmap = layer.toImageBitmap().asAndroidBitmap()
                val uri = withContext(Dispatchers.IO) {
                    val file = File(File(context.cacheDir, "sdileni").apply { mkdirs() }, "muj-rok-${r.year}.png")
                    file.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                    FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                }
                share(context, uri)
            }
        }
        Action("Přehrát top skladby", Icons.Rounded.PlayArrow, modifier = Modifier.appear(420)) {
            app.player.play(r.allTop, from = "Top ${r.year}")
            app.closeRecap()
        }
        Action(if (saved) "Uloženo do Knihovny" else "Uložit jako playlist", if (saved) Icons.Rounded.Check else Icons.Rounded.Add,
            enabled = !saved, modifier = Modifier.appear(490)) {
            if (app.attempt("Uloženo do Knihovny") { app.library.create(name, r.allTop) }) saved = true
        }
        Text("Pustit znovu od začátku", Modifier.align(Alignment.CenterHorizontally).clickable(role = Role.Button, onClick = restart)
            .padding(14.dp), color = Muted, fontWeight = FontWeight.SemiBold)
    }
}

private fun share(context: Context, uri: android.net.Uri) {
    val send = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, "Sdílet můj rok").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@Composable
private fun EmptyRecap(year: Int) = Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
    Vinyl(130.dp)
    Spacer(Modifier.height(24.dp))
    Text("TVŮJ ROK $year", style = display(40))
    Text("Zatím tu nic není. Pusť si pár skladeb, Vimmi si v telefonu zapisuje, co posloucháš, a tady ti to na konci roku shrne.",
        Modifier.padding(top = 12.dp), fontSize = 18.sp, color = Color.White.copy(alpha = .8f))
}

// ---------- kousky ----------

/** Plakát, který se sdílí. */
@Composable
fun RecapCard(r: Recap) {
    Column(Modifier.fillMaxWidth().posterShadow(10.dp).background(Surface).border(3.dp, Color.White).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("VIMMI", style = display(14))
            Box(Modifier.padding(horizontal = 6.dp).size(6.dp).background(Red, CircleShape))
            Text("MŮJ ROK ${r.year}", style = Label)
            if (r.demo) { Spacer(Modifier.weight(1f)); DemoBadge() }
        }
        r.artistsTop.firstOrNull()?.cover?.let { id ->
            Box(Modifier.fillMaxWidth().height(170.dp)) {
                Cover(Covers.url(id, 544), Modifier.matchParentSize(), androidx.compose.ui.graphics.RectangleShape)
                Text(r.persona.first.uppercase(), Modifier.align(Alignment.BottomStart).padding(10.dp).background(Red)
                    .padding(horizontal = 10.dp, vertical = 6.dp), style = display(16), color = OnRed)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            CardColumn("INTERPRETI", r.artistsTop.map { it.name }, Modifier.weight(1f))
            CardColumn("SKLADBY", r.songsTop.map { it.track.title }, Modifier.weight(1f))
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(Color.White))
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text("MINUT", style = Label, color = Muted)
                Text(spaced(r.minutes), style = display(34), color = Red)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("PŘEHRÁNÍ", style = Label, color = Muted)
                Text(spaced(r.plays), style = display(34))
            }
        }
    }
}

@Composable
private fun CardColumn(title: String, items: List<String>, modifier: Modifier) = Column(modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
    Text(title, style = Label, color = Muted)
    items.take(5).forEachIndexed { i, s ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${i + 1}", style = display(13), color = Red, modifier = Modifier.width(18.dp))
            Text(s, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun RankRow(rank: Int, title: String, subtitle: String, image: String?, round: Boolean, modifier: Modifier) =
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("$rank", style = display(if (rank == 1) 34 else 26), color = if (rank == 1) Red else Color.White, modifier = Modifier.width(40.dp))
        val shape = if (round) CircleShape else androidx.compose.ui.graphics.RectangleShape
        Box(Modifier.size(58.dp).then(if (rank == 1) Modifier.posterShadow(5.dp, round) else Modifier)) {
            Cover(image, Modifier.matchParentSize(), shape)
        }
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, fontSize = 14.sp, color = Color.White.copy(alpha = .7f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }

@Composable
private fun StatChip(value: Int, label: String, modifier: Modifier) =
    Column(modifier.glass(androidx.compose.foundation.shape.RoundedCornerShape(6.dp)).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Text(spaced(value), style = display(22))
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = .7f))
    }

@Composable
private fun Kicker(text: String, modifier: Modifier = Modifier) = Row(modifier, verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.size(12.dp).background(Red))
    Spacer(Modifier.width(10.dp))
    Text(text.uppercase(), style = Label.copy(fontSize = 15.sp, letterSpacing = 2.sp))
}

@Composable
private fun Action(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector, filled: Boolean = false, enabled: Boolean = true,
                   modifier: Modifier = Modifier, onClick: () -> Unit) {
    val fg = if (filled) OnRed else Color.White
    Row(modifier.fillMaxWidth().heightIn(min = 52.dp)
        .then(if (filled) Modifier.background(Red) else Modifier.background(Color.White.copy(alpha = .08f)).border(1.5.dp, Color.White.copy(alpha = .25f)))
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = fg)
        Spacer(Modifier.width(8.dp))
        Text(text, color = fg, fontWeight = FontWeight.Bold, fontSize = 17.sp)
    }
}

@Composable
private fun CountUp(value: Int, delayMs: Int, style: androidx.compose.ui.text.TextStyle, color: Color) {
    var go by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { go = true }
    val shown by animateIntAsState(if (go) value else 0, tween(1800, delayMs, FastOutSlowInEasing), label = "počet")
    Text(spaced(shown), style = style, color = color, maxLines = 1)
}

private fun spaced(n: Int) = "%,d".format(n).replace(',', ' ')

/** Gramodeska v barvě motivu, jako ikona appky. */
@Composable
fun Vinyl(size: Dp, modifier: Modifier = Modifier) = Canvas(modifier.size(size)) {
    val r = this.size.minDimension / 2
    drawCircle(Color(0xFF0F0F0F), r)
    for (i in 1..5) drawCircle(Color.White.copy(alpha = .08f), r * (1 - .12f * i), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
    drawCircle(Red, r * .36f)
    drawCircle(Ink, r * .06f)
    drawRect(Color.White.copy(alpha = .18f), Offset(center.x - r * .02f, center.y - r * .78f), androidx.compose.ui.geometry.Size(r * .04f, r * .36f))
}

/** Pomalu plující skvrny v barvách motivu; každá stránka je posune. */
@Composable
private fun RecapBackdrop(page: Int) {
    val t by rememberInfiniteTransition(label = "pozadí").animateFloat(0f, 1000f, infiniteRepeatable(tween(1_000_000, easing = LinearEasing)), label = "čas")
    val shift by animateFloatAsState(page.toFloat(), tween(900), label = "stránka")
    Canvas(Modifier.fillMaxSize().blur(40.dp)) {
        val colours = listOf(Red, RedDeep, RedDark, Red)
        for (i in 0..3) {
            val phase = i * 1.7f + shift * .9f
            val x = size.width * (.5f + .42f * sin(t * .21f + phase))
            val y = size.height * (.45f + .4f * cos(t * .17f + phase * 1.3f))
            val r = size.width * (.55f + .15f * sin(t * .3f + phase))
            drawCircle(Brush.radialGradient(listOf(colours[i].copy(alpha = if (i == 0) .55f else .42f), Color.Transparent), Offset(x, y), r), r, Offset(x, y))
        }
    }
}

enum class Edge { None, Start, End, Bottom, Scale }

/** Jednou najede a zprůhlední se, `delay` ms potom, co se ukáže. */
fun Modifier.appear(delay: Int = 0, from: Edge = Edge.None) = composed {
    val k = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(delay.toLong()); k.animateTo(1f, spring(dampingRatio = .7f, stiffness = 220f)) }
    graphicsLayer {
        val v = k.value
        alpha = v.coerceIn(0f, 1f)
        val d = (1 - v) * 48.dp.toPx()
        translationX = when (from) { Edge.Start -> -d; Edge.End -> d * 1.4f; else -> 0f }
        translationY = when (from) { Edge.Bottom -> d; Edge.None -> d * .3f; else -> 0f }
        val s = if (from == Edge.Scale) .6f + .4f * v else 1f
        scaleX = s; scaleY = s
    }
}

/** Pruh „Tvůj rok je tu“ na Domů v prosinci a začátkem ledna. */
@Composable
fun RecapBanner(modifier: Modifier = Modifier) {
    val app = LocalApp.current
    app.stats.version // překreslit, když přibude přehrání
    val year = ListeningStats.recapYear
    if (!ListeningStats.recapSeason && !Admin.bannerAlways) return
    val r = remember(app.stats.version) { app.stats.recap(year) } ?: return
    val sweep by rememberInfiniteTransition(label = "lesk").animateFloat(-.6f, 1.6f, infiniteRepeatable(tween(2600, 1200, FastOutSlowInEasing)), label = "lesk")
    Row(modifier.fillMaxWidth().padding(end = 6.dp, bottom = 6.dp)
        .drawBehind { drawRect(Color.White, Offset(6.dp.toPx(), 6.dp.toPx()), size) }
        .clipToBounds()
        .background(Brush.linearGradient(listOf(Red, RedDeep)))
        .drawWithContent {
            drawContent()
            val w = size.width * .4f
            drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = .3f), Color.Transparent), sweep * size.width, sweep * size.width + w),
                Offset(sweep * size.width, 0f), androidx.compose.ui.geometry.Size(w, size.height))
        }
        .clickable(onClickLabel = "Otevřít Tvůj rok") { app.recap = true }
        .padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("TVŮJ ROK $year", style = display(22), color = OnRed)
            Text("${minuteCount(r.minutes)} hudby. Podívej se, co tě letos bavilo.", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = OnRed)
        }
        Box(Modifier.size(44.dp).background(Ink, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.PlayArrow, null, tint = Red)
        }
    }
}

/** „UKÁZKA“ na vymyšlených číslech, ať se ukázka nikdy nevydává za skutečnost. */
@Composable
fun DemoBadge(modifier: Modifier = Modifier) =
    Text("UKÁZKA", modifier.background(Red).padding(horizontal = 10.dp, vertical = 5.dp), style = Label.copy(letterSpacing = 2.sp), color = OnRed)
