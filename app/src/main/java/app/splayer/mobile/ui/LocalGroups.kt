package app.splayer.mobile.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.splayer.mobile.Library
import app.splayer.mobile.SongItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class LocalView(val label: String) { Songs("歌曲"), Artists("歌手"), Albums("专辑") }
data class LocalGroup(val title: String, val owner: String = "")
// Same artist separators as electron/main/utils/metadata.ts in SPlayer-Next v1.2.1.
private val separators = Regex("""\s*(?:\bfeat\.?|\bft\.?)\s+|\s*[/&;,×|、，]\s*""", RegexOption.IGNORE_CASE)
internal fun SongItem.artistNames() = artist.split(separators).map { it.trim() }
    .filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.ifEmpty { listOf("未知歌手") }

internal fun SongItem.groups(view: LocalView) =
    if (view == LocalView.Artists) artistNames().map { LocalGroup(it) }
    else listOf(LocalGroup(album, albumArtist.ifBlank { if (album == "未知专辑") artist else "" }))

internal val albumOrder = compareBy<SongItem>({ it.discNo.coerceAtLeast(1) },
    { if (it.trackNo <= 0) Int.MAX_VALUE else it.trackNo }, { it.uri.lowercase() }, { it.id })

@Composable
internal fun LocalTabs(ui: AppUiState, vm: AppViewModel) {
    val chosen = if (ui.tab == 3) LocalView.entries.size + 1 else ui.localView.ordinal
    val labels = remember { LocalView.entries.map { it.label } + listOf("歌单", "最近") }
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val minWidth = with(density) { (32.sp.toDp() + 14.dp).coerceAtLeast(56.dp) }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        val cell = (maxWidth / labels.size).coerceAtLeast(minWidth)
        val offset by animateDpAsState(cell * chosen, tween(225), label = "libraryTab")
        val scroll = rememberScrollState()
        val center = with(density) { (cell * (chosen + 0.5f) - maxWidth / 2).roundToPx() }
        LaunchedEffect(center, scroll.maxValue) {
            scroll.animateScrollTo(center.coerceIn(0, scroll.maxValue))
        }
        Box(Modifier.horizontalScroll(scroll)) {
            Box(Modifier.matchParentSize().offset(x = offset).padding(vertical = 6.dp)) {
                Spacer(Modifier.fillMaxHeight().width(cell).padding(horizontal = 3.dp)
                    .background(colors.primaryContainer, CircleShape))
            }
            Row(Modifier.selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
                labels.forEachIndexed { index, label ->
                    val selected = chosen == index
                    val tint by animateColorAsState(
                        if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                        tween(160), label = "libraryLabel",
                    )
                    Box(
                        Modifier.width(cell).heightIn(min = 48.dp).clip(CircleShape)
                            .selectable(selected, role = Role.Tab) {
                                when (index) {
                                    LocalView.entries.size -> vm.openSheet(ActiveSheet.Playlists)
                                    LocalView.entries.size + 1 -> vm.goTab(3)
                                    else -> vm.browseLocal(LocalView.entries[index])
                                }
                            }.padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(label, style = MaterialTheme.typography.labelLarge, color = tint,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
                    }
                }
            }
        }
    }
}

private data class ShelfItem(val key: LocalGroup, val cover: SongItem, val description: String)

private fun buildShelf(view: LocalView, rows: List<SongItem>): List<ShelfItem> {
    val result = linkedMapOf<LocalGroup, MutableList<SongItem>>()
    val artists = hashMapOf<String, LocalGroup>()
    rows.forEach { song -> song.groups(view).forEach { group ->
        val key = if (view == LocalView.Artists) artists.getOrPut(group.title.lowercase()) { group } else group
        result.getOrPut(key) { mutableListOf() }.add(song)
    } }
    return result.map { (key, tracks) ->
        val description = if (view == LocalView.Artists) {
            val count = tracks.mapTo(hashSetOf()) { it.groups(LocalView.Albums).first() }.size
            "${tracks.size} 首 · $count 张专辑"
        } else {
            val owner = key.owner.ifBlank {
                tracks.asSequence().flatMap { it.artistNames().asSequence() }.distinct().take(3).joinToString(" / ")
            }
            "$owner · ${tracks.size} 首"
        }
        ShelfItem(key, tracks.firstOrNull { it.hasArt } ?: tracks.first(), description)
    }.sortedWith(compareBy({ it.key.title.lowercase() }, { it.key.owner }))
}

@Composable
internal fun LocalGroups(lib: Library, rows: List<SongItem>, ui: AppUiState, vm: AppViewModel) {
    val view = ui.localView
    val artist = view == LocalView.Artists
    val shelf by produceState<List<ShelfItem>?>(null, view, rows) {
        value = withContext(Dispatchers.Default) { buildShelf(view, rows) }
    }
    val groups = shelf ?: return
    val minSize = if (artist && LocalDensity.current.fontScale < 1.12f) 96.dp else 136.dp
    Text(
        if (artist) "${groups.size} 位歌手" else "${groups.size} 张专辑",
        Modifier.padding(start = 20.dp, top = 14.dp, bottom = 6.dp),
        style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(groups, key = { it.key.title.length.toString() + "/" + it.key.title + it.key.owner }) { item ->
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(15.dp))
                    .clickable { vm.browseLocal(view, item.key) }.padding(2.dp),
                horizontalAlignment = if (artist) Alignment.CenterHorizontally else Alignment.Start,
            ) {
                if (artist && !item.cover.hasArt) ArtistInitial(item.key.title)
                else SongArtwork(lib, item.cover, Modifier.fillMaxWidth().aspectRatio(1f),
                    cornerRadius = if (artist) 200.dp else 14.dp, large = !artist)
                Spacer(Modifier.height(9.dp))
                Text(item.key.title, style = MaterialTheme.typography.titleMedium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(item.description, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

private val artistTones = listOf(
    0xFF425699 to 0xFF8A5486, 0xFF276763 to 0xFF3D557D, 0xFF913D57 to 0xFFB46846,
    0xFF624190 to 0xFFA25177, 0xFF265583 to 0xFF377D94, 0xFF41586E to 0xFF46774D,
)

@Composable
private fun ArtistInitial(name: String) {
    val seed = name.hashCode() and Int.MAX_VALUE
    val (a,b) = artistTones[seed % artistTones.size]
    val initial = remember(name) {
        val title = name.trim().ifEmpty { "♪" }
        val end = java.text.BreakIterator.getCharacterInstance().apply { setText(title) }.next()
        title.substring(0, end).uppercase()
    }
    Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(CircleShape)
        .background(Brush.linearGradient(listOf(Color(a), Color(b))))
        .clearAndSetSemantics { }
        .drawBehind {
            val center = Offset(size.width * (if (seed % 2 == 0) .13f else .87f), size.height * .89f)
            repeat(6) { i ->
                drawCircle(Color.White.copy(alpha = .105f), size.width * (.24f + i * .055f), center, style = Stroke(1.dp.toPx()))
            }
        }, contentAlignment = Alignment.Center) {
        Text(initial, style = MaterialTheme.typography.headlineLarge, fontSize = 31.sp,
            color = Color.White, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}
