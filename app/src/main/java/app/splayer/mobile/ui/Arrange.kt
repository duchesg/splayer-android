package app.splayer.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import app.splayer.mobile.CoreBridge
import app.splayer.mobile.Library
import app.splayer.mobile.R
import app.splayer.mobile.player.PlaybackHub
import app.splayer.mobile.player.PlaybackSnapshot
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@Composable
internal fun ArrangeContent(lib: Library, sheet: ActiveSheet.Arrange, ui: AppUiState,
                            playback: PlaybackSnapshot, vm: AppViewModel) {
    val lists = remember(sheet) { CoreBridge.orderedLists(lib) }
    val songs = remember(sheet) {
        when {
            sheet.allLists -> emptyList()
            sheet.playlist != null -> CoreBridge.playlistSongs(lib, sheet.playlist)
            else -> playback.queue
        }.associateBy { it.id }
    }
    val original = remember(sheet) { (if (sheet.allLists) lists.keys else songs.keys).toList() }
    val order = remember(sheet) { original.toMutableStateList() }
    val state = rememberLazyListState()
    var dragging by remember { mutableStateOf<String?>(null) }
    var center by remember { mutableFloatStateOf(0f) }
    val queue = !sheet.allLists && sheet.playlist == null
    val parent = when {
        sheet.allLists -> ActiveSheet.Playlists
        queue -> ActiveSheet.Queue
        else -> ActiveSheet.EditPlaylist(sheet.playlist!!)
    }
    fun move(id: String, to: Int): Boolean {
        val from = order.indexOf(id)
        if (from < 0 || to !in order.indices || from == to) return false
        order.add(to, order.removeAt(from))
        return true
    }
    fun updateTarget() {
        val selected = dragging ?: return
        val row = state.layoutInfo.visibleItemsInfo.firstOrNull { center >= it.offset && center < it.offset + it.size }
        if (row != null) move(selected, row.index)
    }
    LaunchedEffect(dragging) {
        if (dragging == null) return@LaunchedEffect
        while (isActive) {
            val layout = state.layoutInfo
            val threshold = (layout.visibleItemsInfo.firstOrNull()?.size ?: 0) * 0.65f
            val amount = when {
                center < threshold -> -threshold / 6
                center > layout.viewportEndOffset - threshold -> threshold / 6
                else -> 0f
            }
            if (amount != 0f && state.scrollBy(amount) != 0f) updateTarget()
            delay(20)
        }
    }
    val title = if (sheet.allLists) "调整歌单顺序" else if (queue) "调整播放顺序" else "调整歌曲顺序"
    SheetHeader(title) { vm.openSheet(parent) }
    Text(if (queue && playback.shuffle) "拖动右侧手柄。退出随机播放后将恢复原顺序。" else "拖动右侧手柄调整顺序，保存后生效。",
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
    val counts = ui.playlistNames.toMap()
    Column(Modifier.fillMaxWidth().heightIn(max = 494.dp)) {
        LazyColumn(state = state, modifier = Modifier.fillMaxWidth().weight(1f, fill = false)) {
            itemsIndexed(order, key = { _, id -> id }) { index, id ->
                val song = songs[id]
                val name = song?.title ?: lists[id].orEmpty()
                val active = dragging == id
                val current = song != null && playback.current?.id == id
                Row(Modifier.fillMaxWidth().height(64.dp).zIndex(if (active) 2f else 0f)
                    .graphicsLayer {
                        val row = if (active) state.layoutInfo.visibleItemsInfo.find { it.key == id } else null
                        translationY = if (row == null) 0f else center - row.offset - row.size / 2f
                    }
                    .background(if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(start = 16.dp, end = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text((index + 1).toString(), Modifier.width(34.dp), style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (song != null) SongArtwork(lib, song, Modifier.size(40.dp), 9.dp)
                    else Icon(painterResource(R.drawable.ic_list_music), null, Modifier.size(32.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall,
                            color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        Text(song?.artist ?: ((counts[name] ?: 0).toString() + " 首"), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    val handle = rememberDraggableState { distance ->
                        if (dragging == id) {
                            center = (center + distance).coerceIn(1f, (state.layoutInfo.viewportEndOffset - 1).coerceAtLeast(1).toFloat())
                            updateTarget()
                        }
                    }
                    Box(Modifier.size(52.dp).semantics {
                        contentDescription = "拖动排序，第 " + (index + 1) + " 项"
                        customActions = listOf(
                            CustomAccessibilityAction("上移") { move(id, index - 1) },
                            CustomAccessibilityAction("下移") { move(id, index + 1) },
                            CustomAccessibilityAction("置顶") { move(id, 0) },
                        )
                    }.draggable(handle, Orientation.Vertical,
                        onDragStarted = {
                            state.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id }?.let {
                                center = it.offset + it.size / 2f
                                dragging = id
                            }
                        }, onDragStopped = { dragging = null }), contentAlignment = Alignment.Center) {
                        Icon(painterResource(R.drawable.ic_arrow_up_down), null, Modifier.size(21.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TextButton(onClick = { vm.openSheet(parent) }, modifier = Modifier.weight(1f)) { Text("取消") }
            Button(onClick = {
                val next = order.toList()
                val ok = if (queue) PlaybackHub.reorder(original, next)
                    else CoreBridge.reorderPlaylist(lib, sheet.playlist, original, next)
                vm.openSheet(parent)
                vm.showMessage(if (ok) "已保存顺序" else "列表已变化，请重新排序")
            }, enabled = dragging == null && original != order, modifier = Modifier.weight(1f)) { Text("保存顺序") }
        }
    }
}
