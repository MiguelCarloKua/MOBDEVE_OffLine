package com.kua.miguel.mobdeve.s11.argamosakuamp.ui

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.kua.miguel.mobdeve.s11.argamosakuamp.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class RowAction(val label: String, val icon: Int, val color: Color, val run: () -> Unit)

/**
 * A row that shows its actions when swiped to the left. Swiping is never the only way: the same actions are on the
 * screen a tap opens, and screen readers get them in their actions menu.
 */
@Composable
fun SwipeRow(open: Boolean, onOpen: (Boolean) -> Unit, actions: List<RowAction>, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val width = with(LocalDensity.current) { (88 * actions.size).dp.toPx() }
    val shown = remember { Animatable(if (open) width else 0f) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(open, width) { shown.animateTo(if (open) width else 0f, tween(200)) }
    Box(modifier.fillMaxWidth().height(IntrinsicSize.Min).clipToBounds()) {
        Row(
            Modifier.fillMaxWidth().draggable(
                rememberDraggableState { d -> scope.launch { shown.snapTo((shown.value - d).coerceIn(0f, width)) } }, Orientation.Horizontal,
                onDragStopped = { v ->
                    val to = if (v < -600) true else if (v > 600) false else shown.value > width / 2
                    if (to != open) onOpen(to) else scope.launch { shown.animateTo(if (to) width else 0f) }
                },
            ).semantics { customActions = actions.map { a -> CustomAccessibilityAction(a.label) { a.run(); true } } },
            verticalAlignment = Alignment.CenterVertically, content = content,
        )
        if (shown.value > 0f) Row(Modifier.align(Alignment.CenterEnd).fillMaxHeight().offset { IntOffset((width - shown.value).roundToInt(), 0) }) {
            for (a in actions) Column(
                Modifier.width(88.dp).fillMaxHeight().background(a.color).clickable(role = Role.Button) { onOpen(false); a.run() },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
            ) {
                Icon(painterResource(a.icon), null, tint = Color(0xFFFFFEED), modifier = Modifier.size(24.dp))
                Text(a.label, style = Type.tiny, color = Color(0xFFFFFEED))
            }
        }
    }
}

val EditGreen = Color(0xFF1F5E38)
val DeleteRed = Color(0xFFA3211A)

@Composable
fun editDelete(onEdit: () -> Unit, onDelete: () -> Unit) = listOf(
    RowAction(stringResource(R.string.edit), R.drawable.ic_edit, EditGreen, onEdit), RowAction(stringResource(R.string.delete), R.drawable.ic_trash, DeleteRed, onDelete),
)

/** The picture and name every list in the app starts its rows with. */
@Composable
fun RowScope.TileAndName(
    name: String, icon: String?, photo: String?, under: String?, size: Dp = 88.dp, faded: Boolean = false, struck: Boolean = false, warn: Boolean = false,
) {
    val p = LocalPalette.current
    Tile(name, icon, photo, Modifier.size(size), faded)
    Column(Modifier.weight(1f).padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)) {
        Text(
            name, style = Type.item, color = if (struck) p.muted else p.ink,
            textDecoration = if (struck) androidx.compose.ui.text.style.TextDecoration.LineThrough else null,
        )
        if (!under.isNullOrEmpty()) Text(under, style = Type.small, color = if (warn) p.red else p.muted, modifier = Modifier.padding(top = 2.dp))
    }
}

/** Dragging rows of a lazy list by a handle. Keys of rows that can move must be strings. */
class DragState(private val list: LazyListState, private val scope: CoroutineScope) {
    var key by mutableStateOf<String?>(null)
    var shift by mutableFloatStateOf(0f)

    /** Where the dragged row should be once the list is drawn again. */
    private var expected: Int? = null

    fun start(row: String) { key = row; shift = 0f; expected = null }

    /** Moves the finger by [dy]. Calls [swap] with the row it is now over. */
    fun drag(dy: Float, swap: (String, String) -> Unit) {
        val mine = key ?: return
        shift += dy
        val info = list.layoutInfo
        val rows = info.visibleItemsInfo
        val me = rows.firstOrNull { it.key == mine } ?: return
        // The list still shows the order from before the last swap.
        if (expected != null && me.index != expected) return
        val top = me.offset + shift
        if (dy > 0 && top + me.size > info.viewportEndOffset || dy < 0 && top < info.viewportStartOffset) scope.launch { shift += list.scrollBy(dy) }
        val middle = me.offset + shift + me.size / 2f
        val over = rows.firstOrNull { it.key != mine && it.key is String && it.contentType == ROW && middle >= it.offset && middle < it.offset + it.size } ?: return
        // Only once the finger is past the middle of the other row, so rows of different heights do not flicker.
        if (if (over.offset > me.offset) middle < over.offset + over.size / 2f else middle > over.offset + over.size / 2f) return
        shift += if (over.offset > me.offset) -over.size.toFloat() else over.size.toFloat()
        expected = over.index
        // A list keeps its first row in place by its key, which would make it scroll along with that row.
        val first = list.firstVisibleItemIndex
        if (me.index == first || over.index == first) { val offset = list.firstVisibleItemScrollOffset; scope.launch { list.scrollToItem(first, offset) } }
        swap(mine, over.key as String)
    }

    companion object {
        const val ROW = "row"
    }
}

@Composable
fun DragHandle(state: DragState, key: String, name: String, onSwap: (String, String) -> Unit, onEnd: () -> Unit) {
    val swap by rememberUpdatedState(onSwap)
    val end by rememberUpdatedState(onEnd)
    val haptic = rememberHaptic()
    val label = stringResource(R.string.drag_row, name)
    Box(
        Modifier.size(48.dp).pointerInput(key) {
            detectDragGestures(
                onDragStart = { state.start(key); haptic() },
                onDragEnd = { state.key = null; end() }, onDragCancel = { state.key = null; end() },
            ) { change, d -> change.consume(); state.drag(d.y) { a, b -> haptic(); swap(a, b) } }
        }.clearAndSetSemantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(R.drawable.ic_drag), null, tint = LocalPalette.current.muted, modifier = Modifier.size(24.dp)) }
}

/** The order while dragging, before it is saved. */
fun <T> List<T>.swapped(a: String, b: String, id: (T) -> String): List<T> {
    val from = indexOfFirst { id(it) == a }; val to = indexOfFirst { id(it) == b }
    if (from < 0 || to < 0) return this
    return toMutableList().apply { add(to, removeAt(from)) }
}

/**
 * The first row of a list that can change while it is open. A list keeps its first visible row where it is, so
 * without this something new at the top (a notice, a new item) would appear just out of sight.
 */
fun LazyListScope.top() = item(key = "top") { Spacer(Modifier.height(1.dp)) }
