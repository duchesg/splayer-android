package app.splayer.mobile.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.splayer.mobile.Library
import app.splayer.mobile.R
import app.splayer.mobile.SongItem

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
    val minWidth = with(LocalDensity.current) { 32.sp.toDp() + 14.dp }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        val cell = (maxWidth / labels.size).coerceAtLeast(minWidth)
        val offset by animateDpAsState(cell * chosen, tween(225), label = "libraryTab")
        Box(Modifier.horizontalScroll(rememberScrollState())) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                labels.forEachIndexed { index, label ->
                    val selected = chosen == index
                    val tint by animateColorAsState(
                        if (selected) colors.primary else colors.onSurfaceVariant,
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
            Box(Modifier.align(Alignment.BottomStart).offset(x = offset).width(cell),
                contentAlignment = Alignment.Center) {
                Box(Modifier.size(26.dp, 3.dp).background(colors.primary, CircleShape))
            }
        }
    }
}

@Composable
internal fun LocalGroups(lib: Library, rows: List<SongItem>, ui: AppUiState, vm: AppViewModel) {
    val view = ui.localView
    val groups = remember(view, rows) {
        val result = linkedMapOf<LocalGroup, MutableList<SongItem>>()
        val artists = hashMapOf<String, LocalGroup>()
        rows.forEach { song -> song.groups(view).forEach { group ->
            val key = if (view == LocalView.Artists) artists.getOrPut(group.title.lowercase()) { group } else group
            result.getOrPut(key) { mutableListOf() }.add(song)
        } }
        result.entries.sortedWith(compareBy({ it.key.title.lowercase() }, { it.key.owner }))
    }
    Text(view.label + " · " + groups.size, Modifier.padding(start = 20.dp, top = 10.dp, bottom = 6.dp),
        style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    LazyColumn(Modifier.fillMaxWidth()) {
        items(groups, key = { it.key.title.length.toString() + "/" + it.key.title + it.key.owner }) { (key, tracks) ->
            val artist = view == LocalView.Artists
            Row(Modifier.fillMaxWidth().clickable { vm.browseLocal(view, key) }
                .padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                SongArtwork(lib, tracks.firstOrNull { it.hasArt } ?: tracks.first(), Modifier.size(56.dp),
                    cornerRadius = if (artist) 28.dp else 12.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(key.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val desc = if (artist) tracks.distinctBy { it.groups(LocalView.Albums).first() }.size.toString() + " 张专辑"
                        else key.owner.ifEmpty { tracks.flatMap { it.artistNames() }.distinct().take(3).joinToString(" / ") }
                    Text(desc + " · " + tracks.size + " 首", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(19.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
