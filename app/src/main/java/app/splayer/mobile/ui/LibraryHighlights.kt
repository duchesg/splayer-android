package app.splayer.mobile.ui

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.splayer.mobile.CoreBridge
import app.splayer.mobile.Library
import app.splayer.mobile.R
import app.splayer.mobile.SongItem
import app.splayer.mobile.StatEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Reusable vinyl artwork. No textures, animation timers or remote downloads. */
@Composable
internal fun Vinyl(modifier: Modifier, label: Color) {
    Spacer(modifier.drawWithCache {
        val radius = size.minDimension / 2f
        val light = Color(0xFF51515C)
        val mid = Color(0xFF272733)
        val dark = Color(0xFF13131A)
        val surface = Brush.sweepGradient(
            listOf(mid, dark, dark, light, mid, dark, mid, dark, dark, light, mid, dark, mid),
        )
        val groove = Stroke(width = radius * .009f)
        onDrawBehind {
            drawCircle(surface, radius)
            drawCircle(Color.White.copy(alpha = .20f), radius * .985f, style = groove)
            repeat(21) { i ->
                drawCircle(Color.Black.copy(alpha = .32f), radius * (.415f + i * .026f), style = groove)
            }
            drawCircle(label, radius * .345f)
            drawCircle(Color.White.copy(alpha = .48f), radius * .26f, style = groove)
            drawCircle(dark, radius * .056f)
        }
    })
}

/**
 * For a one-song library this is the track row itself, including its long press and overflow.
 * Larger collections get a shortcut to an actual local album above the complete track list.
 */
@Composable
internal fun LibrarySleeve(
    lib: Library,
    song: SongItem,
    album: LocalGroup?,
    preloaded: Bitmap?,
    active: Boolean,
    onOpen: () -> Unit,
    onSelect: (() -> Unit)?,
    onMore: (() -> Unit)?,
) {
    var artwork by remember(song.id, song.hasArt, preloaded) { mutableStateOf(preloaded) }
    LaunchedEffect(song.id, song.hasArt, preloaded) {
        if (preloaded == null) {
            val image = if (song.hasArt) CoreBridge.loadArtwork(lib, song, large = true, fetchOnline = false) else null
            artwork = image ?: withContext(Dispatchers.Default) { CoreBridge.fallbackArtBitmap(song, 480) }
        }
    }
    val palette = remember(artwork, song.id) { coverPalette(artwork, song) }
    val ink = Color(0xFF191724)
    val top by animateColorAsState(lerp(palette.first, ink, .20f), tween(400), label = "sleeveTop")
    val bottom by animateColorAsState(lerp(palette.second, ink, .32f), tween(400), label = "sleeveBottom")
    val label = if (album != null) "查看专辑" else if (active) "正在播放" else "播放"
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
        .clip(RoundedCornerShape(24.dp))
        .background(Brush.linearGradient(listOf(bottom, top)))
        .combinedClickable(onClickLabel = label, onClick = onOpen,
            onLongClickLabel = if (onSelect != null) "多选" else null, onLongClick = onSelect)) {
        val narrow = maxWidth < 310.dp || LocalDensity.current.fontScale > 1.18f
        val sleeve = (maxWidth * (if (narrow) .31f else .35f)).coerceIn(82.dp, 134.dp)
        val artworkSpace = sleeve * 1.33f
        Box(Modifier.align(Alignment.CenterEnd).width(artworkSpace).height(sleeve)) {
            Vinyl(Modifier.align(Alignment.CenterStart).offset(x = sleeve * .43f).size(sleeve * .95f),
                label = lerp(top, Color.White, .6f))
            val image = artwork
            Box(Modifier.size(sleeve).rotate(-7f).shadow(12.dp, RoundedCornerShape(11.dp))
                .background(lerp(top, Color.White, .15f))) {
                if (image != null && !image.isRecycled) Image(
                    bitmap = image.asImageBitmap(), contentDescription = null,
                    contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth().heightIn(min = sleeve + 48.dp)
                .padding(start = 19.dp, end = artworkSpace + 10.dp, top = 17.dp, bottom = 9.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            val secondary = Color.White.copy(alpha = .85f)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(painterResource(if (album != null) R.drawable.ic_album else R.drawable.ic_audio_lines),
                    null, Modifier.size(15.dp), tint = secondary)
                Text(if (album != null) "来自专辑" else CoreBridge.formatTime(song.durationMs),
                    style = MaterialTheme.typography.labelMedium, color = secondary, maxLines = 1)
            }
            Spacer(Modifier.height(8.dp))
            Text(album?.title?.ifBlank { "未知专辑" } ?: song.title, style = MaterialTheme.typography.headlineMedium,
                fontSize = if (narrow) 20.sp else 24.sp, fontWeight = FontWeight.Bold, color = Color.White,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(album?.owner?.ifBlank { song.artist } ?: song.artist, style = MaterialTheme.typography.bodyMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis, color = secondary)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
                Row(Modifier.weight(1f, fill = false).background(Color.White, CircleShape)
                    .padding(horizontal = if (narrow) 11.dp else 15.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    if (album == null) Icon(
                        painterResource(if (active) R.drawable.ic_audio_lines else R.drawable.ic_play_fill),
                        null, Modifier.size(15.dp), tint = ink,
                    )
                    if (album != null || !narrow || !active) {
                        Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                            color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (album != null) Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(14.dp), tint = ink)
                }
                if (onMore != null) IconButton(onClick = onMore) {
                    Icon(painterResource(R.drawable.ic_ellipsis), "${song.title} 的选项", Modifier.size(21.dp), tint = Color.White)
                }
            }
        }
    }
}

@Composable
internal fun ListeningPicks(
    lib: Library,
    songs: List<SongItem>,
    revision: Int,
    excludedId: String,
    vm: AppViewModel,
    onPlay: (SongItem, List<SongItem>) -> Unit,
) {
    val picks by produceState<List<StatEntry>?>(null, songs, revision, excludedId) {
        value = withContext(Dispatchers.Default) {
            CoreBridge.stats(lib, songs).asSequence().filter { it.song.id != excludedId }.take(4).toList()
        }
    }
    val entries = picks ?: return
    val colors = MaterialTheme.colorScheme
    if (entries.isEmpty()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
            .clip(RoundedCornerShape(18.dp)).clickable { vm.openSheet(ActiveSheet.Imports) }
            .padding(vertical = 12.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(painterResource(R.drawable.ic_folder_plus), null, Modifier.size(26.dp), tint = colors.primary)
            Text("添加更多音乐", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(17.dp), tint = colors.onSurfaceVariant)
        }
        return
    }
    val tracks = remember(entries) { entries.map { it.song } }
    Row(Modifier.fillMaxWidth().padding(start = 19.dp, end = 9.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text("常听歌曲", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        TextButton(onClick = { vm.openSheet(ActiveSheet.Stats) }) {
            Text("听歌统计", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(16.dp), tint = colors.onSurfaceVariant)
        }
    }
    entries.forEachIndexed { index, entry ->
        val track = entry.song
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(15.dp)).clickable { onPlay(track, tracks) }
            .padding(horizontal = 7.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text((index + 1).toString().padStart(2, '0'), style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant)
            SongArtwork(lib, track, Modifier.size(46.dp), cornerRadius = 10.dp, fetchOnline = false)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(track.artist, style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(if (entry.listenedMs > 0) CoreBridge.formatDurationLong(entry.listenedMs) else "${entry.plays} 次",
                style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        }
    }
}
