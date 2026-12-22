package dev.gerchanisko.vimmimusic.ui

import android.content.Context
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Jeden barevný motiv: signální barva a tmavá pozadí pod ní. Stejné jako v iPhonu. */
class Palette(
    val id: String, val name: String,
    accent: Long, deep: Long, dark: Long,
    background: Long, surface: Long, elevated: Long,
    val onAccent: Color = Color.White,
) {
    val accent = Color(accent)
    val deep = Color(deep)
    val dark = Color(dark)
    val background = Color(background)
    val surface = Color(surface)
    val elevated = Color(elevated)
}

object Themes {
    val all = listOf(
        Palette("plakat", "Plakát", 0xFFFF3B2A, 0xFFE8200F, 0xFF730A05, 0xFF0A0A0A, 0xFF171717, 0xFF1E1E1E),
        Palette("pulnoc", "Půlnoc", 0xFF4D8DFF, 0xFF2563EB, 0xFF0B2A6B, 0xFF060912, 0xFF0C1220, 0xFF151D30),
        Palette("mech", "Mech", 0xFF2FD67A, 0xFF16A34A, 0xFF0A4A24, 0xFF050D08, 0xFF0B1610, 0xFF14231A, Color.Black),
        Palette("safran", "Šafrán", 0xFFFFB020, 0xFFE88A00, 0xFF6B3D00, 0xFF0D0A04, 0xFF17120A, 0xFF221B10, Color.Black),
        Palette("ruze", "Růže", 0xFFFF4F8B, 0xFFE11D63, 0xFF6B0A2C, 0xFF10060A, 0xFF1A0C12, 0xFF26141C),
        Palette("led", "Led", 0xFF22D3EE, 0xFF0891B2, 0xFF064E5F, 0xFF040D10, 0xFF09171B, 0xFF112328, Color.Black),
        Palette("mono", "Mono", 0xFFF2F2F2, 0xFFA3A3A3, 0xFF3A3A3A, 0xFF000000, 0xFF101010, 0xFF1A1A1A, Color.Black),
    )

    /** Čte se při kreslení, takže změna přebarví celou appku hned. */
    var current by mutableStateOf(all[0])
        private set

    private const val PREFS = "vzhled"

    fun load(context: Context) {
        val id = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("motiv", null)
        current = all.firstOrNull { it.id == id } ?: all[0]
    }

    fun pick(context: Context, p: Palette) {
        current = p
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("motiv", p.id).apply()
    }
}

/** Vzorníky do Nastavení. */
@Composable
fun ThemePicker(context: Context) {
    val haptic = LocalHapticFeedback.current
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Themes.all.chunked(4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { p ->
                    val picked = p.id == Themes.current.id
                    val shift by animateDpAsState(if (picked) 5.dp else 0.dp, spring(dampingRatio = .5f), label = "posun")
                    val size by animateFloatAsState(if (picked) 1f else .94f, spring(dampingRatio = .5f), label = "velikost")
                    Column(
                        Modifier.weight(1f)
                            .clickable(role = Role.Button) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); Themes.pick(context, p) }
                            .semantics { contentDescription = "Motiv ${p.name}"; selected = picked },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(Modifier.fillMaxWidth().height(64.dp).scale(size)) {
                            Box(Modifier.matchParentSize().offset(shift, shift).background(p.accent))
                            Box(Modifier.matchParentSize().background(p.background)
                                .border(if (picked) 3.dp else 1.dp, if (picked) p.accent else Color.White.copy(alpha = .15f))) {
                                Box(Modifier.align(Alignment.BottomEnd).padding(8.dp).size(28.dp).background(p.accent))
                                Box(Modifier.align(Alignment.BottomEnd).padding(end = 42.dp, bottom = 8.dp).size(13.dp).background(p.dark))
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(p.name, fontSize = 12.sp, fontWeight = if (picked) FontWeight.Black else FontWeight.Medium,
                            color = if (picked) Color.White else Muted)
                    }
                }
                repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
