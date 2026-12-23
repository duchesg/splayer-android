package app.splayer.mobile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.shadow
import java.time.LocalDate
import kotlin.random.Random
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.splayer.mobile.CoreBridge
import app.splayer.mobile.Library
import app.splayer.mobile.R
import app.splayer.mobile.SongItem
import app.splayer.mobile.player.PlaybackHub
import app.splayer.mobile.player.PlaybackSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun OnlineDiscovery(
    lib: Library, ui: AppUiState, playback: PlaybackSnapshot, vm: AppViewModel, onRequestNotify: () -> Unit,
) {
    val loggedIn = remember(ui.dataVersion, ui.sheet) { CoreBridge.hasNeteaseSession(lib) }
    val compact = LocalConfiguration.current.screenHeightDp < 690
    val colors = MaterialTheme.colorScheme
    val fmActive = playback.fmLabel.isNotEmpty() && playback.current != null
    val day = LocalDate.now().toEpochDay()
    val shelves by produceState(DiscoveryShelves(), ui.dataVersion, ui.libraryRevision, day) {
        // This is a snapshot, never a remote recommendation request.
        val songs = ui.songs
        value = withContext(Dispatchers.Default) {
            val history = songs.mapNotNull { song ->
                CoreBridge.lastPlayed(lib, song.id).takeIf { it > 0 }?.let { it to song }
            }.sortedByDescending { it.first }.take(40).map { it.second }
            val likes = songs.filter { CoreBridge.isLiked(lib, it.id) }
            DiscoveryShelves(history.take(10), makeDailyMix(likes, history, day))
        }
    }
    val recent = shelves.recent
    val mix = shelves.mix
    Column(Modifier.fillMaxWidth().padding(top = if (compact) 8.dp else 13.dp)) {
        val radio: @Composable (Modifier) -> Unit = { modifier ->
            DiscoveryFeatures(modifier, lib, compact, mix, onMix = {
                onRequestNotify()
                PlaybackHub.open(lib, mix.first(), mix, 0)
                vm.setExpanded(true)
            }) {
                RadioFeature(
                    Modifier.fillMaxWidth(), loggedIn, compact,
                    current = playback.current.takeIf { fmActive },
                    playing = fmActive && playback.isPlaying,
                ) {
                    onRequestNotify()
                    if (fmActive) {
                        if (!playback.isPlaying) PlaybackHub.play(lib)
                        vm.setExpanded(true)
                    } else vm.loadNeteaseFm()
                }
            }
        }
        val shortcuts: @Composable (Modifier) -> Unit = { modifier ->
            DiscoveryShortcuts(modifier, loggedIn, vm, onRequestNotify)
        }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            if (maxWidth >= 620.dp || (compact && maxWidth >= 432.dp)) {
                val radioWeight = if (maxWidth < 620.dp) .83f else 1f
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    radio(Modifier.weight(radioWeight))
                    shortcuts(Modifier.weight(1f))
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(if (compact) 7.dp else 10.dp)) {
                    radio(Modifier.fillMaxWidth())
                    shortcuts(Modifier.fillMaxWidth())
                }
            }
        }
        if (recent.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 1.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("最近播放", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.goTab(3) }) {
                    Text("全部", style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                    Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(16.dp), tint = colors.onSurfaceVariant)
                }
            }
            val open: (SongItem) -> Unit = { song ->
                onRequestNotify()
                if (playback.current?.id == song.id && playback.failure.isEmpty()) PlaybackHub.play(lib)
                else if (playback.current != null && CoreBridge.getString(lib, "play.listClickMode", "replace") == "single") {
                    PlaybackHub.playInPlace(lib, song, 0)
                } else PlaybackHub.open(lib, song, recent, 0)
                vm.setExpanded(true)
            }
            if (recent.size == 1) {
                val song = recent.first()
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(16.dp))
                        .clickable { open(song) }.padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SongArtwork(lib, song, Modifier.size(58.dp), preloaded = playback.cover.takeIf { playback.current?.id == song.id })
                    Column(Modifier.weight(1f)) { RecentLabel(song) }
                    Icon(painterResource(R.drawable.ic_play_fill), "播放", Modifier.padding(end = 12.dp).size(20.dp), tint = colors.onSurfaceVariant)
                }
            } else BoxWithConstraints(Modifier.fillMaxWidth()) {
                val coverSize = ((maxWidth - 52.dp) / 3.24f).coerceIn(92.dp, 144.dp)
                LazyRow(contentPadding = PaddingValues(horizontal = 17.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                    items(recent, key = { it.id }) { song ->
                        Column(Modifier.width(coverSize).clip(RoundedCornerShape(12.dp)).clickable { open(song) }) {
                            SongArtwork(lib, song, Modifier.size(coverSize), cornerRadius = 14.dp,
                                preloaded = playback.cover.takeIf { playback.current?.id == song.id })
                            Spacer(Modifier.height(7.dp))
                            RecentLabel(song)
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DiscoveryLink(Modifier.weight(1f), R.drawable.ic_user_round, if (loggedIn) "网易云账号" else "登录网易云") {
                vm.openSheet(ActiveSheet.NeteaseAccount)
            }
            DiscoveryLink(Modifier.weight(1f), R.drawable.ic_link, "打开链接") { vm.openSheet(ActiveSheet.OpenLink) }
        }
    }
}

private data class DiscoveryShelves(
    val recent: List<SongItem> = emptyList(),
    val mix: List<SongItem> = emptyList(),
)

// Alternate favourites and familiar tracks. A stable seed keeps the same library in the same order today.
private fun makeDailyMix(likes: List<SongItem>, recent: List<SongItem>, day: Long): List<SongItem> {
    val random = Random(day)
    val favourites = likes.sortedBy { it.id }.shuffled(random).iterator()
    val history = recent.sortedBy { it.id }.shuffled(random).iterator()
    val selected = linkedMapOf<String, SongItem>()
    while (selected.size < 16 && (favourites.hasNext() || history.hasNext())) {
        if (favourites.hasNext()) favourites.next().let { selected[it.id] = it }
        if (history.hasNext() && selected.size < 16) history.next().let { selected[it.id] = it }
    }
    return if (selected.size < 3) emptyList() else selected.values.toList()
}

@Composable
private fun DiscoveryFeatures(
    modifier: Modifier, lib: Library, compact: Boolean, mix: List<SongItem>, onMix: () -> Unit, radio: @Composable () -> Unit,
) {
    val pager = rememberPagerState { if (mix.isEmpty()) 1 else 2 }
    val scope = rememberCoroutineScope()
    Box(modifier) {
        HorizontalPager(state = pager, pageSpacing = 12.dp, modifier = Modifier.fillMaxWidth(),
            userScrollEnabled = mix.isNotEmpty()) { page ->
            if (page == 0 || mix.isEmpty()) radio()
            else MixFeature(lib, mix, compact, onMix)
        }
        if (mix.isNotEmpty()) {
            val next = 1 - pager.currentPage
            Row(
                Modifier.align(Alignment.BottomEnd).padding(end = 4.dp, bottom = 1.dp)
                    .size(64.dp, 48.dp).clip(CircleShape)
                    .semantics { contentDescription = if (next == 0) "查看私人 FM" else "查看今日精选" }
                    .clickable {
                        scope.launch { pager.animateScrollToPage(next) }
                    }.padding(top = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)
            ) {
                repeat(2) { index ->
                    val selected = index == pager.currentPage
                    Spacer(Modifier.size(if (selected) 17.dp else 5.dp, 5.dp)
                        .background(Color.White.copy(alpha = if (selected) .98f else .55f), CircleShape))
                }
            }
        }
    }
}

@Composable
private fun MixFeature(lib: Library, mix: List<SongItem>, compact: Boolean, onClick: () -> Unit) {
    val ink = Color(0xFF122D3D)
    Surface(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp), color = ink) {
        BoxWithConstraints(Modifier.background(Brush.linearGradient(listOf(ink, Color(0xFF285561), Color(0xFF536380))))
            .heightIn(min = if (compact) 108.dp else 141.dp)) {
            val narrow = maxWidth < 255.dp || maxWidth.value / LocalDensity.current.fontScale < 205f
            val edge = minOf(maxWidth * (if (narrow) .215f else .264f), if (compact) 65.dp else 84.dp)
            val art = remember(mix) { mix.sortedByDescending { it.hasArt }.take(3) }
            for (index in 2 downTo 0) {
                Box(Modifier.align(Alignment.CenterEnd).padding(end = edge * (.66f - index * .21f), bottom = 15.dp)
                    .size(edge).graphicsLayer { rotationZ = -10f + 13f * index }
                    .shadow(8.dp, RoundedCornerShape(12.dp)).background(Color.White, RoundedCornerShape(12.dp)).padding(1.dp)) {
                    SongArtwork(lib, art[index], Modifier.fillMaxSize(), cornerRadius = 11.dp, fetchOnline = false)
                }
            }
            Column(Modifier.fillMaxWidth(if (narrow) .61f else .56f).heightIn(min = if (compact) 108.dp else 141.dp)
                .padding(start = if (compact) 14.dp else 21.dp, top = if (compact) 11.dp else 16.dp, bottom = if (compact) 11.dp else 16.dp),
                verticalArrangement = Arrangement.SpaceBetween) {
                Column {
                    Text("今日精选", style = MaterialTheme.typography.headlineMedium,
                        fontSize = if (compact) 20.sp else 25.sp, maxLines = 1, color = Color.White)
                    if (!compact) Text("喜欢与最近播放", Modifier.padding(top = 4.dp),
                        maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = .9f))
                }
                Row(Modifier.padding(top = 14.dp).background(Color.White, CircleShape)
                    .padding(horizontal = 13.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Icon(painterResource(R.drawable.ic_play_fill), null, Modifier.size(15.dp), tint = ink)
                    Text(if (narrow) "播放" else "播放 ${mix.size} 首", style = MaterialTheme.typography.labelMedium, maxLines = 1,
                        fontWeight = FontWeight.SemiBold, color = ink)
                }
            }
        }
    }
}

@Composable
private fun RecentLabel(song: SongItem) {
    Text(song.title, style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Spacer(Modifier.height(2.dp))
    Text(song.artist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun RadioFeature(
    modifier: Modifier, loggedIn: Boolean, compact: Boolean, current: SongItem?, playing: Boolean, onClick: () -> Unit,
) {
    Surface(onClick = onClick, modifier = modifier, shape = RoundedCornerShape(24.dp), color = Color(0xFF34355E)) {
        Column(
            Modifier.radioLandscape().heightIn(min = if (compact) 108.dp else 141.dp)
                .padding(horizontal = if (compact) 14.dp else 21.dp, vertical = if (compact) 11.dp else 16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text("私人 FM", style = MaterialTheme.typography.headlineMedium, fontSize = if (compact) 20.sp else 25.sp, maxLines = 1, color = Color.White)
                    Icon(painterResource(R.drawable.ic_audio_lines), null, Modifier.size(20.dp), tint = Color.White)
                }
                if (!compact) Text(current?.title ?: if (loggedIn) "根据你的听歌偏好推荐" else "访客试听",
                    modifier = Modifier.fillMaxWidth(.63f).padding(top = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = .91f))
            }
            Row(Modifier.padding(top = 14.dp).background(Color.White, CircleShape)
                .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                val ink = Color(0xFF292B50)
                Icon(painterResource(if (playing) R.drawable.ic_radio else R.drawable.ic_play_fill), null, Modifier.size(15.dp), tint = ink)
                Text(when { playing -> "正在播放"; current != null -> "继续收听"; else -> "开始收听" },
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = ink)
            }
        }
    }
}

private class Shortcut(
    val label: String, val shortLabel: String, val icon: Int, val accent: Color, val onClick: () -> Unit,
)

@Composable
private fun DiscoveryShortcuts(modifier: Modifier, loggedIn: Boolean, vm: AppViewModel, onRequestNotify: () -> Unit) {
    val actions = buildList {
        if (loggedIn) {
            add(Shortcut("每日推荐", "推荐", R.drawable.ic_sun, Color(0xFFD77A2C)) { vm.loadNeteaseDaily() })
            add(Shortcut("心动模式", "心动", R.drawable.ic_heart_fill, Color(0xFFE25376)) {
                onRequestNotify()
                vm.loadNeteaseIntelligence()
            })
        } else {
            add(Shortcut("公开歌单", "歌单", R.drawable.ic_list_music, Color(0xFFE25376)) {
                vm.openDialog(ActiveDialog.TextPrompt("网易云公开歌单", "粘贴完整链接或输入歌单编号", "", "读取", isUrl = true) {
                    vm.openNeteasePlaylist(it)
                })
            })
        }
        add(Shortcut("排行榜", "榜单", R.drawable.ic_chart_no_axes_column, Color(0xFF8263D0)) { vm.openWyCharts() })
        if (loggedIn) add(Shortcut("云歌单", "云端", R.drawable.ic_cloud, Color(0xFF397CDD)) { vm.loadNeteasePlaylists() })
        add(Shortcut("自建库", "自建", R.drawable.ic_server, Color(0xFF26988E)) { vm.openSheet(ActiveSheet.Servers) })
    }
    val colors = MaterialTheme.colorScheme
    val dark = colors.surface.luminance() < .4f
    BoxWithConstraints(modifier) {
        val cell = maxWidth / actions.size
        val shortLabels = cell.value < LocalDensity.current.fontScale * 50f
        Row(Modifier.fillMaxWidth()) {
            actions.forEach { action ->
                val tint = androidx.compose.ui.graphics.lerp(action.accent, if (dark) Color.White else Color.Black, if (dark) .35f else .13f)
                Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).clickable(onClick = action.onClick)
                    .padding(vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Box(Modifier.size(if (cell < 55.dp) 38.dp else 43.dp).background(action.accent.copy(alpha = if (dark) .19f else .115f), CircleShape),
                        contentAlignment = Alignment.Center) {
                        Icon(painterResource(action.icon), null, Modifier.size(22.dp), tint = tint)
                    }
                    Text(if (shortLabels) action.shortLabel else action.label,
                        Modifier.clearAndSetSemantics { contentDescription = action.label },
                        style = MaterialTheme.typography.labelMedium, maxLines = 2,
                        overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun DiscoveryLink(modifier: Modifier, icon: Int, label: String, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(modifier.clip(RoundedCornerShape(16.dp)).background(colors.surfaceContainerLow)
        .clickable(onClick = onClick).heightIn(min = 50.dp).padding(horizontal = 13.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(painterResource(icon), null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(15.dp), tint = colors.onSurfaceVariant)
    }
}
