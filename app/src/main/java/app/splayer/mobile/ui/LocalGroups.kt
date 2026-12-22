package app.splayer.mobile.ui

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
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LocalView.entries.forEach { view ->
            val chosen = ui.tab == 0 && ui.localView == view
            Surface(
                onClick = { vm.browseLocal(view) },
                shape = CircleShape,
                color = if (chosen) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent,
                contentColor = if (chosen) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.height(34.dp),
            ) {
                Box(Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                    Text(
                        view.label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
        Surface(
            onClick = { vm.openSheet(ActiveSheet.Playlists) },
            shape = CircleShape,
            color = androidx.compose.ui.graphics.Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.height(34.dp),
        ) {
            Box(Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                Text("歌单", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        }
        val recentChosen = ui.tab == 3
        Surface(
            onClick = { vm.goTab(3) },
            shape = CircleShape,
            color = if (recentChosen) MaterialTheme.colorScheme.secondaryContainer else androidx.compose.ui.graphics.Color.Transparent,
            contentColor = if (recentChosen) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.height(34.dp),
        ) {
            Box(Modifier.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                Text(
                    "最近",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (recentChosen) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                )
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
