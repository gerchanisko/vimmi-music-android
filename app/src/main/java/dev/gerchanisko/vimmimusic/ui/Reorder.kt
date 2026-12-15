package dev.gerchanisko.vimmimusic.ui

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Přetahování řádků v LazyColumn. Přesunout jde jen řádky, jejichž klíč je v `keys`. */
class ReorderState(private val list: LazyListState, private val scope: CoroutineScope) {
    var dragged by mutableStateOf<Any?>(null); private set
    var offset by mutableFloatStateOf(0f); private set
    var keys: List<Any> = emptyList()
    var move: (from: Int, to: Int) -> Unit = { _, _ -> }
    var drop: () -> Unit = {}
    /** Pořadí, ze kterého se naposledy přesouvalo; než se seznam překreslí, pozice řádků neplatí. */
    private var moved: List<Any>? = null

    fun start(key: Any) { dragged = key; offset = 0f; moved = null }

    fun drag(dy: Float) {
        offset += dy
        if (moved === keys) return
        val info = list.layoutInfo
        val me = info.visibleItemsInfo.firstOrNull { it.key == dragged } ?: return
        val middle = me.offset + offset + me.size / 2
        info.visibleItemsInfo.firstOrNull { it.key != dragged && it.key in keys && middle.toInt() in it.offset..(it.offset + it.size) }?.let { over ->
            moved = keys
            move(keys.indexOf(dragged), keys.indexOf(over.key))
            offset += me.offset - over.offset
        }
        // u kraje seznam popojede
        val edge = me.size
        val scroll = when {
            middle < info.viewportStartOffset + edge -> -edge / 4f
            middle > info.viewportEndOffset - edge -> edge / 4f
            else -> 0f
        }
        if (scroll != 0f) scope.launch { offset += list.scrollBy(scroll) }
    }

    fun end() { if (dragged != null) drop(); dragged = null; offset = 0f }
}

fun Modifier.dragged(state: ReorderState, key: Any) =
    if (state.dragged == key) zIndex(1f).graphicsLayer { translationY = state.offset; scaleX = 1.02f; scaleY = 1.02f } else this

@Composable
fun DragHandle(state: ReorderState, key: Any) {
    Icon(Icons.Rounded.DragHandle, "Přesunout", tint = Muted, modifier = Modifier.size(28.dp).pointerInput(key) {
        detectDragGestures({ state.start(key) }, { state.end() }, { state.end() }) { change, d -> change.consume(); state.drag(d.y) }
    })
}
