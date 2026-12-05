package io.github.senk39.droid39.ui.components

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.github.senk39.droid39.ui.Icons39
import io.github.senk39.droid39.ui.theme.C39
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Przeciąganie elementów listy (LazyColumn) za uchwyt. Ekran podaje [keys] – klucze przesuwanych elementów w kolejności
 * wyświetlania – i w [onSwap] zamienia je u siebie (lista przebudowuje się na bieżąco); po puszczeniu [onDrop] dostaje
 * pozycję początkową i końcową (w [keys]). Przy górnej / dolnej krawędzi lista przewija się sama.
 */
@Stable
class DragReorder internal constructor(
    private val state: LazyListState,
    private val scope: CoroutineScope,
    private val edge: Float,
) {
    var keys: List<Any> = emptyList()
    var onSwap: (from: Int, to: Int) -> Unit = { _, _ -> }
    var onDrop: (from: Int, to: Int) -> Unit = { _, _ -> }

    var draggingKey by mutableStateOf<Any?>(null)
        private set
    private var offset by mutableFloatStateOf(0f)
    private var startPos = -1

    /** Przesuwany element: nad innymi, podąża za palcem. */
    fun itemModifier(key: Any): Modifier {
        val dragging = key == draggingKey
        return Modifier.zIndex(if (dragging) 1f else 0f).graphicsLayer {
            translationY = if (dragging) offset else 0f
            shadowElevation = if (dragging) 10f else 0f
        }
    }

    fun handleModifier(key: Any): Modifier = Modifier.pointerInput(key) {
        detectDragGestures(
            onDragStart = {
                draggingKey = key
                offset = 0f
                startPos = keys.indexOf(key)
            },
            onDrag = { change, amount ->
                change.consume()
                offset += amount.y
                val info = state.layoutInfo
                val me = info.visibleItemsInfo.firstOrNull { it.key == key } ?: return@detectDragGestures
                val center = me.offset + offset + me.size / 2f
                val target = info.visibleItemsInfo.firstOrNull {
                    it.key != key && it.key in keys && center >= it.offset && center <= it.offset + it.size
                }
                if (target != null) {
                    val from = keys.indexOf(key)
                    val to = keys.indexOf(target.key)
                    if (from >= 0 && to >= 0) {
                        onSwap(from, to)
                        offset += me.offset - target.offset
                    }
                }
                if (center < info.viewportStartOffset + edge) scope.launch { state.scrollBy(-24f) }
                else if (center > info.viewportEndOffset - edge) scope.launch { state.scrollBy(24f) }
            },
            onDragEnd = { finish(key) },
            onDragCancel = { finish(key) },
        )
    }

    private fun finish(key: Any) {
        val end = keys.indexOf(key)
        if (startPos >= 0 && end >= 0 && end != startPos) onDrop(startPos, end)
        draggingKey = null
        offset = 0f
        startPos = -1
    }
}

@Composable
fun rememberDragReorder(state: LazyListState): DragReorder {
    val scope = rememberCoroutineScope()
    val edge = with(LocalDensity.current) { 72.dp.toPx() }
    return remember(state) { DragReorder(state, scope, edge) }
}

/** Uchwyt do przeciągania (przytrzymaj i przesuń w górę lub w dół). */
@Composable
fun DragHandle(reorder: DragReorder, key: Any) {
    Box(reorder.handleModifier(key).size(44.dp), contentAlignment = Alignment.Center) {
        Icon(Icons39.DragHandle, "Przytrzymaj i przeciągnij, aby zmienić kolejność",
            tint = if (reorder.draggingKey == key) C39.Text else C39.Text3)
    }
}
